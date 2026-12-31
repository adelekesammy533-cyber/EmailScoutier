package com.example.data.remote

import com.example.BuildConfig
import com.example.util.AppErrorMapper
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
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
    val raw: String,
    val threadId: String? = null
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

@JsonClass(generateAdapter = true)
data class GmailThreadsListResponse(
    val threads: List<GmailThreadRef> = emptyList(),
    val resultSizeEstimate: Long = 0L
)

@JsonClass(generateAdapter = true)
data class GmailThreadRef(
    val id: String = "",
    val snippet: String = "",
    val historyId: String = ""
)

@JsonClass(generateAdapter = true)
data class GmailThreadDetailResponse(
    val id: String = "",
    val historyId: String = "",
    val messages: List<GmailMessageDetail> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GmailMessageDetail(
    val id: String = "",
    val threadId: String = "",
    val labelIds: List<String> = emptyList(),
    val snippet: String = "",
    val internalDate: String = "",
    val payload: GmailMessagePayload? = null
)

@JsonClass(generateAdapter = true)
data class GmailMessagePayload(
    val mimeType: String = "",
    val headers: List<GmailMessageHeader> = emptyList(),
    val body: GmailMessageBody? = null,
    val parts: List<GmailMessagePayload> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GmailMessageHeader(
    val name: String = "",
    val value: String = ""
)

@JsonClass(generateAdapter = true)
data class GmailMessageBody(
    val size: Long = 0L,
    val data: String = ""
)

@JsonClass(generateAdapter = true)
data class GmailModifyMessageRequest(
    val addLabelIds: List<String> = emptyList(),
    val removeLabelIds: List<String> = emptyList()
)

enum class GmailFolderTab(val label: String, val gmailQuery: String) {
    INBOX("Inbox", "in:inbox"),
    SENT("Sent", "in:sent"),
    DRAFTS("Drafts", "in:drafts"),
    ALL("All", "in:anywhere")
}

data class InboxThreadItem(
    val threadId: String,
    val latestMessageId: String,
    val rfcMessageId: String,
    val sender: String,
    val senderEmail: String,
    val subject: String,
    val snippet: String,
    val timestampMs: Long,
    val isUnread: Boolean,
    val messageCount: Int,
    val isInInbox: Boolean,
    val recipientEmail: String = "",
    val isSent: Boolean = false,
    val isDraft: Boolean = false,
    val isFromCampaignLog: Boolean = false,
    val campaignName: String = ""
)

data class InboxMessageItem(
    val messageId: String,
    val rfcMessageId: String,
    val from: String,
    val to: String,
    val subject: String,
    val bodyText: String,
    val timestampMs: Long,
    val isUnread: Boolean
)

sealed interface InboxActionOutcome {
    data object Success : InboxActionOutcome
    data class ScopeRequired(val message: String) : InboxActionOutcome
    data class Failed(val message: String) : InboxActionOutcome
}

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

    @GET("gmail/v1/users/me/threads")
    suspend fun listThreads(
        @Header("Authorization") bearerToken: String,
        @Query("q") query: String? = null,
        @Query("maxResults") maxResults: Int = 20
    ): Response<GmailThreadsListResponse>

    @GET("gmail/v1/users/me/threads/{id}")
    suspend fun getThread(
        @Header("Authorization") bearerToken: String,
        @Path("id") threadId: String,
        @Query("format") format: String = "full"
    ): Response<GmailThreadDetailResponse>

    @GET("gmail/v1/users/me/messages/{id}")
    suspend fun getMessage(
        @Header("Authorization") bearerToken: String,
        @Path("id") messageId: String,
        @Query("format") format: String = "full"
    ): Response<GmailMessageDetail>

    @POST("gmail/v1/users/me/messages/{id}/modify")
    suspend fun modifyMessage(
        @Header("Authorization") bearerToken: String,
        @Path("id") messageId: String,
        @Body body: GmailModifyMessageRequest
    ): Response<GmailMessageDetail>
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
        threadId: String? = null,
        inReplyTo: String? = null,
        restApi: GmailRestApi = api
    ): GmailSendOutcome {
        val rawMime = buildRawMimeMessage(
            fromEmail = fromEmail,
            fromName = fromName,
            toEmail = toEmail,
            subject = subject,
            bodyText = bodyText,
            inReplyTo = inReplyTo
        )
        return try {
            val response = withTimeout(25_000L) {
                restApi.sendMessage(
                    bearerToken = "Bearer $accessToken",
                    body = GmailSendRequest(raw = rawMime, threadId = threadId?.takeIf { it.isNotBlank() })
                )
            }
            if (response.isSuccessful) {
                val msgId = response.body()?.id.orEmpty()
                if (msgId.isNotBlank()) {
                    GmailSendOutcome.Sent(msgId)
                } else {
                    GmailSendOutcome.Error(response.code(), "Gmail did not confirm the message ID. Check Sent before retrying.")
                }
            } else {
                val errBody = runCatching { response.errorBody()?.string()?.take(240) }.getOrNull()
                val friendly = AppErrorMapper.mapGmailError(
                    httpCode = response.code(),
                    rawBody = errBody ?: response.message()
                )
                when (response.code()) {
                    401, 403 -> GmailSendOutcome.AuthError(response.code(), friendly)
                    429 -> GmailSendOutcome.RateLimited(response.code(), friendly)
                    else -> GmailSendOutcome.Error(response.code(), friendly)
                }
            }
        } catch (e: TimeoutCancellationException) {
            GmailSendOutcome.Error(-1, AppErrorMapper.mapGmailError(error = e))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            GmailSendOutcome.Error(-1, AppErrorMapper.mapGmailError(error = t))
        }
    }

    suspend fun fetchInboxThreads(
        accessToken: String,
        query: String = "",
        maxResults: Int = 30,
        folder: GmailFolderTab = GmailFolderTab.INBOX,
        restApi: GmailRestApi = api
    ): Result<List<InboxThreadItem>> {
        return try {
            val trimmed = query.trim()
            val effectiveQuery = when {
                trimmed.isBlank() -> folder.gmailQuery
                folder == GmailFolderTab.ALL -> trimmed
                else -> "${folder.gmailQuery} ($trimmed)"
            }
            val listResp = withTimeout(15_000L) {
                restApi.listThreads(
                    bearerToken = "Bearer $accessToken",
                    query = effectiveQuery,
                    maxResults = maxResults.coerceIn(1, 50)
                )
            }
            if (!listResp.isSuccessful) {
                val errBody = runCatching { listResp.errorBody()?.string()?.take(200) }.getOrNull()
                return Result.failure(
                    IllegalStateException(
                        AppErrorMapper.mapGmailError(
                            httpCode = listResp.code(),
                            rawBody = errBody ?: listResp.message()
                        )
                    )
                )
            }
            val refs = listResp.body()?.threads.orEmpty()
            val items = mutableListOf<InboxThreadItem>()
            withTimeout(25_000L) {
                for (ref in refs) {
                    val detailResp = restApi.getThread("Bearer $accessToken", ref.id, format = "full")
                    if (!detailResp.isSuccessful) continue
                    val messages = detailResp.body()?.messages.orEmpty()
                    if (messages.isEmpty()) continue
                    val latest = messages.last()
                    val headers = latest.payload?.headers.orEmpty()
                    val fromHeader = headerValue(headers, "From")
                    val toHeader = headerValue(headers, "To")
                    val subject = headerValue(headers, "Subject").ifBlank { "(No Subject)" }
                    val rfcId = headerValue(headers, "Message-ID")
                    val isUnread = messages.any { "UNREAD" in it.labelIds }
                    val isInInbox = messages.any { "INBOX" in it.labelIds }
                    val isSent = messages.any { "SENT" in it.labelIds }
                    val isDraft = messages.any { "DRAFT" in it.labelIds }
                    val ts = latest.internalDate.toLongOrNull() ?: 0L
                    val emailOnly = extractEmailAddress(fromHeader)
                    val toEmailOnly = extractEmailAddress(toHeader)
                    val senderLabel = formatThreadDisplaySender(
                        fromHeader = fromHeader,
                        fromEmail = emailOnly,
                        toEmail = toEmailOnly,
                        isSent = isSent,
                        isInInbox = isInInbox,
                        folder = folder
                    )
                    items.add(
                        InboxThreadItem(
                            threadId = ref.id,
                            latestMessageId = latest.id,
                            rfcMessageId = rfcId,
                            sender = senderLabel,
                            senderEmail = emailOnly,
                            subject = subject,
                            snippet = decodeBasicHtmlEntities(latest.snippet.ifBlank { ref.snippet }),
                            timestampMs = ts,
                            isUnread = isUnread,
                            messageCount = messages.size,
                            isInInbox = isInInbox,
                            recipientEmail = toEmailOnly,
                            isSent = isSent,
                            isDraft = isDraft
                        )
                    )
                }
            }
            Result.success(items.sortedByDescending { it.timestampMs })
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException(AppErrorMapper.mapGmailError(error = e), e))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(AppErrorMapper.mapGmailError(error = t), t))
        }
    }

    suspend fun fetchMessageById(
        accessToken: String,
        messageId: String,
        restApi: GmailRestApi = api
    ): Result<InboxMessageItem> {
        return try {
            val resp = withTimeout(20_000L) {
                restApi.getMessage("Bearer $accessToken", messageId, format = "full")
            }
            if (!resp.isSuccessful) {
                val errBody = runCatching { resp.errorBody()?.string()?.take(200) }.getOrNull()
                return Result.failure(
                    IllegalStateException(
                        AppErrorMapper.mapGmailError(
                            httpCode = resp.code(),
                            rawBody = errBody ?: resp.message()
                        )
                    )
                )
            }
            val msg = resp.body() ?: return Result.failure(IllegalStateException("Message content could not be loaded."))
            val headers = msg.payload?.headers.orEmpty()
            Result.success(
                InboxMessageItem(
                    messageId = msg.id,
                    rfcMessageId = headerValue(headers, "Message-ID"),
                    from = headerValue(headers, "From").ifBlank { "Unknown" },
                    to = headerValue(headers, "To"),
                    subject = headerValue(headers, "Subject").ifBlank { "(No Subject)" },
                    bodyText = extractReadableBody(msg.payload).ifBlank { decodeBasicHtmlEntities(msg.snippet) },
                    timestampMs = msg.internalDate.toLongOrNull() ?: 0L,
                    isUnread = "UNREAD" in msg.labelIds
                )
            )
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException(AppErrorMapper.mapGmailError(error = e), e))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(AppErrorMapper.mapGmailError(error = t), t))
        }
    }

    fun mergeAndDedupeSentItems(
        gmailThreads: List<InboxThreadItem>,
        campaignLogs: List<com.example.data.model.CampaignLog>,
        campaignNamesById: Map<String, String>,
        campaignSubjectsById: Map<String, String>,
        accountEmail: String,
        searchFilter: String = ""
    ): List<InboxThreadItem> {
        val seenMessageIds = mutableSetOf<String>()
        val seenRecipientSubjects = mutableSetOf<String>()
        val result = mutableListOf<InboxThreadItem>()

        gmailThreads.forEach { thread ->
            if (thread.latestMessageId.isNotBlank()) seenMessageIds.add(thread.latestMessageId)
            val recKey = "${thread.recipientEmail.lowercase()}|${thread.subject.lowercase().trim()}"
            if (thread.recipientEmail.isNotBlank()) seenRecipientSubjects.add(recKey)
            result.add(thread)
        }

        val needle = searchFilter.trim().lowercase()
        campaignLogs
            .filter { it.senderEmail.equals(accountEmail, ignoreCase = true) }
            .forEach { log ->
                val msgId = log.gmailMessageId.orEmpty()
                val campName = campaignNamesById[log.campaignId].orEmpty()
                val subject = campaignSubjectsById[log.campaignId].orEmpty().ifBlank { campName.ifBlank { "Campaign Email" } }
                val recKey = "${log.recipientEmail.lowercase()}|${subject.lowercase().trim()}"

                val matchesFilter = needle.isBlank() ||
                    log.recipientEmail.lowercase().contains(needle) ||
                    subject.lowercase().contains(needle) ||
                    campName.lowercase().contains(needle)

                val alreadyPresent = (msgId.isNotBlank() && msgId in seenMessageIds) ||
                    (recKey in seenRecipientSubjects)

                if (matchesFilter && !alreadyPresent) {
                    if (msgId.isNotBlank()) seenMessageIds.add(msgId)
                    seenRecipientSubjects.add(recKey)
                    val tsMs = log.createdAt?.toDate()?.time ?: 0L
                    result.add(
                        InboxThreadItem(
                            threadId = if (msgId.isNotBlank()) "msg_$msgId" else "log_${log.id.ifBlank { recKey }}",
                            latestMessageId = msgId,
                            rfcMessageId = "",
                            sender = "To: ${log.recipientEmail}",
                            senderEmail = log.recipientEmail,
                            subject = subject,
                            snippet = if (campName.isNotBlank()) "Campaign: $campName · Sent via ${log.senderEmail}" else "Sent via ${log.senderEmail}",
                            timestampMs = tsMs,
                            isUnread = false,
                            messageCount = 1,
                            isInInbox = false,
                            recipientEmail = log.recipientEmail,
                            isSent = true,
                            isDraft = false,
                            isFromCampaignLog = true,
                            campaignName = campName
                        )
                    )
                }
            }

        return result.sortedByDescending { it.timestampMs }
    }

    suspend fun fetchThreadMessages(
        accessToken: String,
        threadId: String,
        restApi: GmailRestApi = api
    ): Result<List<InboxMessageItem>> {
        return try {
            val resp = withTimeout(20_000L) {
                restApi.getThread("Bearer $accessToken", threadId, format = "full")
            }
            if (!resp.isSuccessful) {
                val errBody = runCatching { resp.errorBody()?.string()?.take(200) }.getOrNull()
                return Result.failure(
                    IllegalStateException(
                        AppErrorMapper.mapGmailError(
                            httpCode = resp.code(),
                            rawBody = errBody ?: resp.message()
                        )
                    )
                )
            }
            val parsed = resp.body()?.messages.orEmpty().map { msg ->
                val headers = msg.payload?.headers.orEmpty()
                InboxMessageItem(
                    messageId = msg.id,
                    rfcMessageId = headerValue(headers, "Message-ID"),
                    from = headerValue(headers, "From").ifBlank { "Unknown" },
                    to = headerValue(headers, "To"),
                    subject = headerValue(headers, "Subject").ifBlank { "(No Subject)" },
                    bodyText = extractReadableBody(msg.payload).ifBlank { decodeBasicHtmlEntities(msg.snippet) },
                    timestampMs = msg.internalDate.toLongOrNull() ?: 0L,
                    isUnread = "UNREAD" in msg.labelIds
                )
            }
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException(AppErrorMapper.mapGmailError(error = e), e))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(AppErrorMapper.mapGmailError(error = t), t))
        }
    }

    suspend fun modifyMessageLabels(
        accessToken: String,
        messageId: String,
        addLabels: List<String> = emptyList(),
        removeLabels: List<String> = emptyList(),
        restApi: GmailRestApi = api
    ): InboxActionOutcome {
        return try {
            val resp = withTimeout(20_000L) {
                restApi.modifyMessage(
                    bearerToken = "Bearer $accessToken",
                    messageId = messageId,
                    body = GmailModifyMessageRequest(addLabelIds = addLabels, removeLabelIds = removeLabels)
                )
            }
            when {
                resp.isSuccessful -> InboxActionOutcome.Success
                resp.code() == 403 -> InboxActionOutcome.ScopeRequired(
                    "Mark read/unread and Archive need the gmail.modify scope. This account currently uses read + send access only."
                )
                resp.code() == 401 -> InboxActionOutcome.Failed("Gmail authorization expired. Reconnect this account in Gmail Accounts.")
                else -> InboxActionOutcome.Failed(
                    AppErrorMapper.mapGmailError(
                        httpCode = resp.code(),
                        rawBody = runCatching { resp.errorBody()?.string()?.take(200) }.getOrNull() ?: resp.message()
                    )
                )
            }
        } catch (e: TimeoutCancellationException) {
            InboxActionOutcome.Failed(AppErrorMapper.mapGmailError(error = e))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            InboxActionOutcome.Failed(AppErrorMapper.mapGmailError(error = t))
        }
    }

    private fun headerValue(headers: List<GmailMessageHeader>, name: String): String {
        return headers.firstOrNull { it.name.equals(name, ignoreCase = true) }?.value.orEmpty().trim()
    }

    private fun extractEmailAddress(header: String): String {
        val inside = Regex("<([^>]+)>").find(header)?.groupValues?.get(1)
        return (inside ?: header).trim()
    }

    private fun extractReadableBody(payload: GmailMessagePayload?): String {
        if (payload == null) return ""
        val plain = findMimeData(payload, "text/plain")
        if (plain.isNotBlank()) return decodeBase64Url(plain).trim()
        val html = findMimeData(payload, "text/html")
        if (html.isNotBlank()) {
            val rawHtml = decodeBase64Url(html)
            return decodeBasicHtmlEntities(
                rawHtml.replace(Regex("<(script|style)[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n\n")
                    .replace(Regex("<[^>]+>"), " ")
            ).replace(Regex("[ \\t]{2,}"), " ").trim()
        }
        return payload.body?.data?.takeIf { it.isNotBlank() }?.let { decodeBase64Url(it).trim() }.orEmpty()
    }

    fun isSyntheticThreadId(threadId: String): Boolean {
        return threadId.startsWith("msg_") || threadId.startsWith("log_")
    }

    fun formatThreadDisplaySender(
        fromHeader: String,
        fromEmail: String,
        toEmail: String,
        isSent: Boolean,
        isInInbox: Boolean,
        folder: GmailFolderTab
    ): String {
        if ((folder == GmailFolderTab.SENT || (isSent && !isInInbox)) && toEmail.isNotBlank()) {
            return "To: $toEmail"
        }
        return fromHeader.substringBefore('<').trim().trim('"')
            .ifBlank { fromEmail.ifBlank { "Unknown sender" } }
    }

    fun extractMimeDataForTest(part: GmailMessagePayload, mimeType: String): String =
        findMimeData(part, mimeType)

    private fun findMimeData(part: GmailMessagePayload, mimeType: String): String {
        val data = part.body?.data
        if (part.mimeType.equals(mimeType, ignoreCase = true) && !data.isNullOrBlank()) {
            return data
        }
        for (child in part.parts) {
            val found = findMimeData(child, mimeType)
            if (found.isNotBlank()) return found
        }
        return ""
    }

    private fun decodeBase64Url(data: String): String {
        return try {
            val bytes = android.util.Base64.decode(
                data,
                android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
            )
            String(bytes, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    private fun decodeBasicHtmlEntities(text: String): String {
        return text
            .replace("&#39;", "'")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }

    fun buildRawMimeMessage(
        fromEmail: String,
        fromName: String,
        toEmail: String,
        subject: String,
        bodyText: String,
        inReplyTo: String? = null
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
            if (!inReplyTo.isNullOrBlank()) {
                val safeRef = inReplyTo.replace("\r", "").replace("\n", "").trim()
                append("In-Reply-To: ").append(safeRef).append("\r\n")
                append("References: ").append(safeRef).append("\r\n")
            }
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
