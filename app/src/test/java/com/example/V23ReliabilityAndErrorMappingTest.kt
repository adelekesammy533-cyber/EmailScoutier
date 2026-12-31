package com.example

import com.example.ai.AiStreamResult
import com.example.ai.AiTextBackend
import com.example.ai.GeminiAiService
import com.example.auth.VerificationGate
import com.example.auth.VerificationGateStep
import com.example.auth.VerificationSupport
import com.example.data.model.UserSettings
import com.example.data.remote.GmailApiClient
import com.example.data.remote.GmailModifyMessageRequest
import com.example.data.remote.GmailProfileResponse
import com.example.data.remote.GmailRestApi
import com.example.data.remote.GmailSendOutcome
import com.example.data.remote.GmailSendRequest
import com.example.data.remote.GmailSendResponse
import com.example.data.remote.GoogleUserInfoResponse
import com.example.data.remote.InboxActionOutcome
import com.example.util.AppErrorMapper
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class V23ReliabilityAndErrorMappingTest {

    private fun assertNoRawTechnicalLeak(message: String) {
        val lower = message.lowercase()
        assertFalse("Leaked 'internal error' in: $message", "internal error" in lower)
        assertFalse("Leaked exception class in: $message", "exception" in lower)
        assertFalse("Leaked 'statuscode=' in: $message", "statuscode=" in lower)
        assertFalse("Leaked stack trace in: $message", "\tat " in lower)
        assertFalse("Leaked package name in: $message", "com.google." in lower || "java." in lower)
        assertFalse("Leaked raw HTTP 500 header in: $message", "http 500" in lower)
    }

    @Test
    fun `AppErrorMapper never leaks internal error or technical stack traces across domains`() {
        val rawSamples = listOf(
            "An internal error has occurred.",
            "An internal error has occurred. [ INTERNAL_ERROR ]",
            "com.google.firebase.FirebaseException: An internal error has occurred.",
            "java.lang.IllegalStateException: Status{statusCode=DEVELOPER_ERROR, resolution=null}",
            "{\"error\":{\"code\":500,\"message\":\"Internal error encountered.\"}}",
            "HTTP 500 Internal Server Error\n\tat com.example.Foo.bar(Foo.kt:12)"
        )

        rawSamples.forEach { sample ->
            val sanitized = AppErrorMapper.sanitizeUserMessage(sample)
            assertNoRawTechnicalLeak(sanitized)

            val authMsg = AppErrorMapper.mapAuthMessage("ERROR_INTERNAL_ERROR", sample, isSignUp = true)
            assertNoRawTechnicalLeak(authMsg)

            val verifyMsg = AppErrorMapper.mapVerificationError(
                error = IllegalStateException(sample),
                errorCode = "ERROR_INTERNAL_ERROR",
                rawMessage = sample
            )
            assertNoRawTechnicalLeak(verifyMsg)

            val fsMsg = AppErrorMapper.mapFirestoreError(IllegalStateException(sample), "save workspace")
            assertNoRawTechnicalLeak(fsMsg)

            val aiMsg = AppErrorMapper.mapAiError(IllegalStateException(sample))
            assertNoRawTechnicalLeak(aiMsg)

            val gmailMsg = AppErrorMapper.mapGmailError(httpCode = 500, error = IllegalStateException(sample), rawBody = sample)
            assertNoRawTechnicalLeak(gmailMsg)
        }
    }

    @Test
    fun `AppErrorMapper maps GMS developer error and network errors cleanly`() {
        val devError = ApiException(Status(10))
        val devMapped = AppErrorMapper.mapAuthError(devError, isSignUp = false)
        assertTrue(devMapped.contains("SHA-1", ignoreCase = true))
        assertNoRawTechnicalLeak(devMapped)

        val timeoutMapped = AppErrorMapper.mapVerificationError(error = SocketTimeoutException("connect timed out"))
        assertTrue(timeoutMapped.contains("timed out", ignoreCase = true))
        assertNoRawTechnicalLeak(timeoutMapped)

        val offlineMapped = AppErrorMapper.mapFirestoreError(UnknownHostException("firestore.googleapis.com"), "load workspace settings")
        assertTrue(offlineMapped.contains("Offline", ignoreCase = true) || offlineMapped.contains("connection", ignoreCase = true))
        assertNoRawTechnicalLeak(offlineMapped)
    }

    @Test
    fun `AppErrorMapper identifies external verification blockers cleanly`() {
        assertTrue(AppErrorMapper.isExternalVerificationFailure(errorCode = "ERROR_INTERNAL_ERROR"))
        assertTrue(AppErrorMapper.isExternalVerificationFailure(rawMessage = "Firebase App Check token failed"))
        assertTrue(AppErrorMapper.isExternalVerificationFailure(rawMessage = "Play Integrity check failed"))
        assertTrue(AppErrorMapper.isExternalVerificationFailure(error = SocketTimeoutException("timeout")))
        assertFalse(AppErrorMapper.isExternalVerificationFailure(errorCode = "ERROR_INVALID_VERIFICATION_CODE", rawMessage = "wrong code"))
    }

    @Test
    fun `VerificationGate fail-open pending flags enter workspace without falsely marking verified`() {
        val unverifiedSettings = UserSettings(
            userId = "u1",
            displayName = "Sam Reed",
            email = "sam@example.com",
            profileCompleted = true,
            phoneNumber = "+15552345678",
            country = "United States",
            city = "Seattle",
            businessRole = "Founder",
            avatarType = "PRESET",
            avatarValue = "portrait_1",
            verificationGateEnforced = true,
            emailVerified = false,
            phoneVerified = false
        )

        // Initially blocked at Email Verification
        val initial = VerificationGate.evaluate(unverifiedSettings, authEmailVerified = false, authPhoneNumber = null)
        assertEquals(VerificationGateStep.EMAIL_VERIFICATION, initial.step)
        assertFalse(initial.emailVerified)
        assertFalse(initial.phoneVerified)

        // User chooses "Continue for now" on Email -> proceeds to Phone Verification (email stays unverified + pending)
        val afterEmailPending = VerificationGate.evaluate(
            settings = unverifiedSettings,
            authEmailVerified = false,
            authPhoneNumber = null,
            emailVerificationPending = true
        )
        assertEquals(VerificationGateStep.PHONE_VERIFICATION, afterEmailPending.step)
        assertFalse(afterEmailPending.emailVerified)
        assertTrue(afterEmailPending.emailVerificationPending)

        // User chooses "Continue for now" on Phone -> enters READY, both verified flags remain false!
        val bothPending = VerificationGate.evaluate(
            settings = unverifiedSettings,
            authEmailVerified = false,
            authPhoneNumber = null,
            emailVerificationPending = true,
            phoneVerificationPending = true
        )
        assertEquals(VerificationGateStep.READY, bothPending.step)
        assertTrue(bothPending.canEnterApp)
        assertFalse(bothPending.emailVerified)
        assertFalse(bothPending.phoneVerified)
        assertTrue(bothPending.hasPendingVerification)

        // Once verified later, pending flags automatically clear in the decision
        val verifiedLater = VerificationGate.evaluate(
            settings = unverifiedSettings.copy(phoneVerified = true, phoneVerifiedNumber = "+15552345678"),
            authEmailVerified = true,
            authPhoneNumber = "+15552345678",
            emailVerificationPending = true,
            phoneVerificationPending = true
        )
        assertTrue(verifiedLater.emailVerified)
        assertTrue(verifiedLater.phoneVerified)
        assertFalse(verifiedLater.emailVerificationPending)
        assertFalse(verifiedLater.phoneVerificationPending)
        assertFalse(verifiedLater.hasPendingVerification)
    }

    @Test
    fun `GeminiAiService falls back cleanly without leaking raw internal errors`() = runTest {
        val throwingBackend = object : AiTextBackend {
            override suspend fun streamText(
                systemInstructionText: String,
                userPrompt: String,
                maxOutputTokens: Int,
                onPartialText: ((String) -> Unit)?
            ): AiStreamResult {
                throw IllegalStateException("An internal error has occurred from com.google.firebase.ai")
            }
        }
        val service = GeminiAiService(backend = throwingBackend, aiEnabled = true)
        val outcome = service.handleChatTurn(
            rawInput = "What are the best follow-up email tips for local coffee shops?",
            activeScoutDraft = null,
            activeScoutStage = null,
            connectedAccounts = emptyList()
        )
        assertFalse(outcome.usedGemini)
        assertTrue(outcome.turnResult.message.isNotBlank())
        assertNotNull(outcome.fallbackReason)
        assertNoRawTechnicalLeak(outcome.fallbackReason.orEmpty())
    }

    @Test
    fun `GmailApiClient sanitizes HTTP error bodies and exceptions`() = runTest {
        val fakeErrorApi = object : GmailRestApi {
            override suspend fun getProfile(bearerToken: String): Response<GmailProfileResponse> =
                Response.success(GmailProfileResponse())

            override suspend fun getGoogleUserInfo(bearerToken: String): Response<GoogleUserInfoResponse> =
                Response.success(GoogleUserInfoResponse())

            override suspend fun sendMessage(bearerToken: String, body: GmailSendRequest): Response<GmailSendResponse> =
                Response.error(
                    500,
                    "{\"error\":{\"code\":500,\"message\":\"An internal error has occurred\"}}"
                        .toResponseBody("application/json".toMediaType())
                )

            override suspend fun listThreads(bearerToken: String, query: String?, maxResults: Int) =
                Response.error<com.example.data.remote.GmailThreadsListResponse>(
                    401,
                    "{\"error\":{\"message\":\"Invalid Credentials\"}}"
                        .toResponseBody("application/json".toMediaType())
                )

            override suspend fun getThread(bearerToken: String, threadId: String, format: String) =
                Response.success(com.example.data.remote.GmailThreadDetailResponse(id = threadId))

            override suspend fun getMessage(bearerToken: String, messageId: String, format: String) =
                Response.success(com.example.data.remote.GmailMessageDetail(id = messageId))

            override suspend fun modifyMessage(
                bearerToken: String,
                messageId: String,
                body: GmailModifyMessageRequest
            ) = Response.error<com.example.data.remote.GmailMessageDetail>(
                403,
                "{\"error\":{\"message\":\"Insufficient Permission\"}}"
                    .toResponseBody("application/json".toMediaType())
            )
        }

        val sendRes = GmailApiClient.sendEmail(
            accessToken = "tok",
            fromEmail = "a@gmail.com",
            fromName = "Sender",
            toEmail = "b@example.com",
            subject = "Hello",
            bodyText = "Hi",
            restApi = fakeErrorApi
        )
        assertTrue(sendRes is GmailSendOutcome.Error)
        assertNoRawTechnicalLeak((sendRes as GmailSendOutcome.Error).message)

        val listRes = GmailApiClient.fetchInboxThreads(accessToken = "tok", restApi = fakeErrorApi)
        assertTrue(listRes.isFailure)
        val listErrMsg = listRes.exceptionOrNull()?.message.orEmpty()
        assertTrue(listErrMsg.contains("Reconnect", ignoreCase = true))
        assertNoRawTechnicalLeak(listErrMsg)

        val modifyRes = GmailApiClient.modifyMessageLabels(
            accessToken = "tok",
            messageId = "m1",
            removeLabels = listOf("UNREAD"),
            restApi = fakeErrorApi
        )
        assertTrue(modifyRes is InboxActionOutcome.ScopeRequired)
        assertTrue((modifyRes as InboxActionOutcome.ScopeRequired).message.contains("gmail.modify"))
    }
}
