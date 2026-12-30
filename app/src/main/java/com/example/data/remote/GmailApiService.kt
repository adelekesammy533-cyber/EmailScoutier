package com.example.data.remote

import com.example.BuildConfig
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GmailProfileResponse(
    val emailAddress: String = "",
    val messagesTotal: Long = 0L,
    val threadsTotal: Long = 0L,
    val historyId: String = ""
)

@JsonClass(generateAdapter = true)
data class GmailSendRequest(
    val raw: String
)

@JsonClass(generateAdapter = true)
data class GmailSendResponse(
    val id: String = "",
    val threadId: String = "",
    val labelIds: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GoogleUserInfoResponse(
    val id: String = "",
    val email: String = "",
    val name: String = "",
    val picture: String = ""
)

sealed interface GmailSendOutcome {
    data class Sent(val messageId: String) : GmailSendOutcome
    data class AuthError(val code: Int, val message: String) : GmailSendOutcome
    data class RateLimited(val code: Int, val message: String) : GmailSendOutcome
    data class Error(val code: Int, val message: String) : GmailSendOutcome
}

interface GmailRestApi {
    @GET("gmail/v1/users/me/profile")
    suspend fun getProfile(
        @Header("Authorization") bearerToken: String
    ): Response<GmailProfileResponse>

    @GET("https://www.googleapis.com/oauth2/v2/userinfo")
    suspend fun getGoogleUserInfo(
        @Header("Authorization") bearerToken: String
    ): Response<GoogleUserInfoResponse>

    @POST("gmail/v1/users/me/messages/send")
    suspend fun sendMessage(
        @Header("Authorization") bearerToken: String,
        @Body body: GmailSendRequest
    ): Response<GmailSendResponse>
}

object GmailApiClient {
    private val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    private val okHttp: OkHttpClient by lazy {
        val logger = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .addInterceptor(logger)
            .build()
    }

    val api: GmailRestApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://gmail.googleapis.com/")
            .client(okHttp)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GmailRestApi::class.java)
    }

    suspend fun sendEmail(
        accessToken: String,
        fromEmail: String,
        fromName: String,
        toEmail: String,
        subject: String,
        bodyText: String,
        restApi: GmailRestApi = api
    ): GmailSendOutcome {
        val rawMime = buildRawMimeMessage(
            fromEmail = fromEmail,
            fromName = fromName,
            toEmail = toEmail,
            subject = subject,
            bodyText = bodyText
        )
        return try {
            val response = restApi.sendMessage(
                bearerToken = "Bearer $accessToken",
                body = GmailSendRequest(raw = rawMime)
            )
            if (response.isSuccessful) {
                val msgId = response.body()?.id.orEmpty()
                if (msgId.isNotBlank()) {
                    GmailSendOutcome.Sent(msgId)
                } else {
                    GmailSendOutcome.Error(response.code(), "Gmail API returned empty message ID.")
                }
            } else {
                val errBody = response.errorBody()?.string()?.take(240)
                    ?: "HTTP ${response.code()} ${response.message()}"
                when (response.code()) {
                    401, 403 -> GmailSendOutcome.AuthError(
                        response.code(),
                        "Gmail API HTTP ${response.code()}: Authorization rejected or Gmail API disabled."
                    )
                    429 -> GmailSendOutcome.RateLimited(
                        response.code(),
                        "Gmail API rate limit reached (HTTP 429): $errBody"
                    )
                    else -> GmailSendOutcome.Error(response.code(), errBody)
                }
            }
        } catch (e: Exception) {
            GmailSendOutcome.Error(-1, e.localizedMessage ?: "Network failure submitting to Gmail API")
        }
    }

    fun buildRawMimeMessage(
        fromEmail: String,
        fromName: String,
        toEmail: String,
        subject: String,
        bodyText: String
    ): String {
        val safeFromName = fromName.replace("\r", "").replace("\n", "").trim()
        val fromHeader = if (safeFromName.isNotBlank()) {
            "$safeFromName <$fromEmail>"
        } else {
            fromEmail
        }
        val safeSubject = subject.replace("\r", "").replace("\n", " ")
        val mime = buildString {
            append("From: ").append(fromHeader).append("\r\n")
            append("To: ").append(toEmail.trim()).append("\r\n")
            append("Subject: ").append(safeSubject).append("\r\n")
            append("MIME-Version: 1.0\r\n")
            append("Content-Type: text/plain; charset=\"UTF-8\"\r\n")
            append("Content-Transfer-Encoding: 8bit\r\n")
            append("\r\n")
            append(bodyText)
        }
        val bytes = mime.toByteArray(StandardCharsets.UTF_8)
        return Base64Compat.encodeUrlSafeNoPad(bytes)
    }
}
