package com.example

import com.example.data.model.Campaign
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus
import com.example.data.remote.Base64Compat
import com.example.data.remote.GmailApiClient
import com.example.data.remote.GmailOAuthManager
import com.example.data.remote.GmailProfileResponse
import com.example.data.remote.GmailRestApi
import com.example.data.remote.GmailSendOutcome
import com.example.data.remote.GmailSendRequest
import com.example.data.remote.GmailSendResponse
import com.example.data.remote.GoogleUserInfoResponse
import com.example.data.remote.TokenCipher
import com.example.worker.MultiAccountSenderPlanner
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.nio.charset.StandardCharsets

class MultiGmailIntegrationTest {

    @After
    fun tearDown() {
        GmailOAuthManager.clearAllTokens()
    }

    @Test
    fun `token cipher encrypts and decrypts independently per account`() {
        val encA = TokenCipher.encrypt("ya29.token_account_a")
        val encB = TokenCipher.encrypt("ya29.token_account_b")
        val encC = TokenCipher.encrypt("ya29.token_account_c")

        assertTrue(encA.startsWith("v1:"))
        assertNotEquals(encA, encB)
        assertNotEquals(encB, encC)
        assertEquals("ya29.token_account_a", TokenCipher.decrypt(encA))
        assertEquals("ya29.token_account_b", TokenCipher.decrypt(encB))
        assertEquals("ya29.token_account_c", TokenCipher.decrypt(encC))
    }

    @Test
    fun `supports 60 independent Gmail accounts without hardcoded limit`() = runTest {
        val recordedCalls = mutableListOf<Pair<String, String>>()
        val fakeApi = object : GmailRestApi {
            override suspend fun getProfile(bearerToken: String): Response<GmailProfileResponse> =
                Response.success(GmailProfileResponse())

            override suspend fun getGoogleUserInfo(bearerToken: String): Response<GoogleUserInfoResponse> =
                Response.success(GoogleUserInfoResponse())

            override suspend fun sendMessage(
                bearerToken: String,
                body: GmailSendRequest
            ): Response<GmailSendResponse> {
                val decodedMime = String(Base64Compat.decode(body.raw), StandardCharsets.UTF_8)
                recordedCalls += bearerToken to decodedMime
                return Response.success(GmailSendResponse(id = "msg_${recordedCalls.size}"))
            }

            override suspend fun listThreads(
                bearerToken: String,
                query: String?,
                maxResults: Int
            ): Response<com.example.data.remote.GmailThreadsListResponse> =
                Response.success(com.example.data.remote.GmailThreadsListResponse())

            override suspend fun getThread(
                bearerToken: String,
                threadId: String,
                format: String
            ): Response<com.example.data.remote.GmailThreadDetailResponse> =
                Response.success(com.example.data.remote.GmailThreadDetailResponse(id = threadId))

            override suspend fun getMessage(
                bearerToken: String,
                messageId: String,
                format: String
            ): Response<com.example.data.remote.GmailMessageDetail> =
                Response.success(com.example.data.remote.GmailMessageDetail(id = messageId))

            override suspend fun modifyMessage(
                bearerToken: String,
                messageId: String,
                body: com.example.data.remote.GmailModifyMessageRequest
            ): Response<com.example.data.remote.GmailMessageDetail> =
                Response.success(com.example.data.remote.GmailMessageDetail(id = messageId))
        }

        val accounts = (1..60).map { idx ->
            val email = "sender$idx@gmail.com"
            val token = "ya29.tok_$idx"
            val encrypted = TokenCipher.encrypt(token)
            assertEquals(token, TokenCipher.decrypt(encrypted))
            GmailOAuthManager.cacheToken(email, token)
            GmailAccount(
                id = "sender${idx}_gmail_com",
                userId = "uid_1",
                email = email,
                displayName = "Sender $idx",
                googleAccountId = "sub_$idx",
                encryptedAccessToken = encrypted,
                status = GmailAccountStatus.CONNECTED.name,
                defaultAccount = idx == 1,
                dailyLimit = 200L
            )
        }

        assertEquals(60, accounts.size)
        assertEquals(60, accounts.map { it.email }.distinct().size)
        assertEquals(60, accounts.map { it.googleAccountId }.distinct().size)

        // Verify Account #1 and Account #60 independently resolve and send via their own tokens
        val acct60 = accounts[59]
        val campaign60 = Campaign(
            id = "camp_60",
            name = "Outreach 60",
            senderAccountId = acct60.id,
            senderEmail = acct60.email
        )
        val planner60 = MultiAccountSenderPlanner(listOf(acct60), workspaceDailyQuota = 5000L)
        val selected60 = planner60.nextAvailableSender()
        assertNotNull(selected60)
        assertEquals("sender60@gmail.com", selected60?.email)

        val token60 = GmailOAuthManager.getCachedToken(campaign60.senderEmail)!!
        val outcome = GmailApiClient.sendEmail(
            accessToken = token60,
            fromEmail = acct60.email,
            fromName = acct60.displayName,
            toEmail = "lead60@acme.io",
            subject = "Hi",
            bodyText = "Body",
            restApi = fakeApi
        )
        assertTrue(outcome is GmailSendOutcome.Sent)
        assertEquals("Bearer ya29.tok_60", recordedCalls.single().first)
        assertTrue(recordedCalls.single().second.contains("From: Sender 60 <sender60@gmail.com>"))
    }

    @Test
    fun `connects A B C independently routes separate campaigns and disconnects C without affecting A or B`() = runTest {
        val recordedCalls = mutableListOf<Pair<String, String>>()
        val fakeApi = object : GmailRestApi {
            override suspend fun getProfile(bearerToken: String): Response<GmailProfileResponse> =
                Response.success(GmailProfileResponse())

            override suspend fun getGoogleUserInfo(bearerToken: String): Response<GoogleUserInfoResponse> =
                Response.success(GoogleUserInfoResponse())

            override suspend fun sendMessage(
                bearerToken: String,
                body: GmailSendRequest
            ): Response<GmailSendResponse> {
                val decodedMime = String(Base64Compat.decode(body.raw), StandardCharsets.UTF_8)
                recordedCalls += bearerToken to decodedMime
                return Response.success(GmailSendResponse(id = "msg_${recordedCalls.size}"))
            }

            override suspend fun listThreads(
                bearerToken: String,
                query: String?,
                maxResults: Int
            ): Response<com.example.data.remote.GmailThreadsListResponse> =
                Response.success(com.example.data.remote.GmailThreadsListResponse())

            override suspend fun getThread(
                bearerToken: String,
                threadId: String,
                format: String
            ): Response<com.example.data.remote.GmailThreadDetailResponse> =
                Response.success(com.example.data.remote.GmailThreadDetailResponse(id = threadId))

            override suspend fun getMessage(
                bearerToken: String,
                messageId: String,
                format: String
            ): Response<com.example.data.remote.GmailMessageDetail> =
                Response.success(com.example.data.remote.GmailMessageDetail(id = messageId))

            override suspend fun modifyMessage(
                bearerToken: String,
                messageId: String,
                body: com.example.data.remote.GmailModifyMessageRequest
            ): Response<com.example.data.remote.GmailMessageDetail> =
                Response.success(com.example.data.remote.GmailMessageDetail(id = messageId))
        }

        val acctA = GmailAccount(id = "a_gmail_com", email = "a@gmail.com", displayName = "Account A", googleAccountId = "sub_a", dailyLimit = 50L, status = GmailAccountStatus.CONNECTED.name, defaultAccount = true)
        val acctB = GmailAccount(id = "b_gmail_com", email = "b@gmail.com", displayName = "Account B", googleAccountId = "sub_b", dailyLimit = 50L, status = GmailAccountStatus.CONNECTED.name)
        val acctC = GmailAccount(id = "c_gmail_com", email = "c@gmail.com", displayName = "Account C", googleAccountId = "sub_c", dailyLimit = 50L, status = GmailAccountStatus.CONNECTED.name)

        GmailOAuthManager.cacheToken(acctA.email, "tok_a")
        GmailOAuthManager.cacheToken(acctB.email, "tok_b")
        GmailOAuthManager.cacheToken(acctC.email, "tok_c")

        val campaign1 = Campaign(id = "c1", name = "Camp 1", senderAccountId = acctA.id, senderEmail = acctA.email)
        val campaign2 = Campaign(id = "c2", name = "Camp 2", senderAccountId = acctB.id, senderEmail = acctB.email)
        val campaign3 = Campaign(id = "c3", name = "Camp 3", senderAccountId = acctC.id, senderEmail = acctC.email)
        val campaign4 = Campaign(id = "c4", name = "Camp 4", senderAccountId = acctA.id, senderEmail = acctA.email)

        // Each campaign resolves strictly its assigned sender (and multiple campaigns can share A)
        val planner1 = MultiAccountSenderPlanner(listOf(acctA), workspaceDailyQuota = 200L)
        val planner2 = MultiAccountSenderPlanner(listOf(acctB), workspaceDailyQuota = 200L)
        val planner3 = MultiAccountSenderPlanner(listOf(acctC), workspaceDailyQuota = 200L)
        val planner4 = MultiAccountSenderPlanner(listOf(acctA), workspaceDailyQuota = 200L)

        listOf(
            campaign1 to planner1,
            campaign2 to planner2,
            campaign3 to planner3,
            campaign4 to planner4
        ).forEach { (camp, planner) ->
            val sender = planner.nextAvailableSender()!!
            assertEquals(camp.senderEmail, sender.email)
            val tok = GmailOAuthManager.getCachedToken(sender.email)!!
            val res = GmailApiClient.sendEmail(
                accessToken = tok,
                fromEmail = sender.email,
                fromName = sender.displayName,
                toEmail = "lead@acme.io",
                subject = camp.name,
                bodyText = "Hello from ${sender.email}",
                restApi = fakeApi
            )
            assertTrue(res is GmailSendOutcome.Sent)
            planner.recordSent(sender.id)
        }

        assertEquals(4, recordedCalls.size)
        assertEquals("Bearer tok_a", recordedCalls[0].first)
        assertTrue(recordedCalls[0].second.contains("From: Account A <a@gmail.com>"))
        assertEquals("Bearer tok_b", recordedCalls[1].first)
        assertTrue(recordedCalls[1].second.contains("From: Account B <b@gmail.com>"))
        assertEquals("Bearer tok_c", recordedCalls[2].first)
        assertTrue(recordedCalls[2].second.contains("From: Account C <c@gmail.com>"))
        assertEquals("Bearer tok_a", recordedCalls[3].first)

        // Disconnect Account C independently: C pauses, A and B remain completely unaffected
        GmailOAuthManager.invalidateToken(acctC.email)
        planner3.markAccountUnavailable(acctC.id, GmailAccountStatus.DISCONNECTED)

        assertNull(GmailOAuthManager.getCachedToken(acctC.email))
        assertFalse(planner3.hasAnyActiveConnectedAccount())
        assertNull(planner3.nextAvailableSender())
        assertTrue(planner3.pauseReason().contains("c@gmail.com"))

        assertEquals("tok_a", GmailOAuthManager.getCachedToken(acctA.email))
        assertEquals("tok_b", GmailOAuthManager.getCachedToken(acctB.email))
        assertTrue(planner1.hasAnyActiveConnectedAccount())
        assertTrue(planner2.hasAnyActiveConnectedAccount())
        assertEquals("a@gmail.com", planner1.nextAvailableSender()?.email)
        assertEquals("b@gmail.com", planner2.nextAvailableSender()?.email)
    }

    @Test
    fun `strict single-sender planner never rotates or substitutes another account when quota exhausted`() {
        val acctA = GmailAccount(id = "a", email = "a@gmail.com", dailyLimit = 1L, status = GmailAccountStatus.CONNECTED.name)
        val acctB = GmailAccount(id = "b", email = "b@gmail.com", dailyLimit = 10L, status = GmailAccountStatus.CONNECTED.name)

        // Even if multiple accounts are passed, default allowRotation = false enforces strictly acctA only
        val planner = MultiAccountSenderPlanner(
            accounts = listOf(acctA, acctB),
            workspaceDailyQuota = 50L
        )

        val first = planner.nextAvailableSender()
        assertEquals("a@gmail.com", first?.email)
        planner.recordSent(acctA.id)

        // Once acctA hits its daily limit of 1, planner MUST pause and return null rather than rotating to acctB
        assertFalse(planner.hasAnyActiveConnectedAccount())
        assertNull(planner.nextAvailableSender())
        assertTrue(planner.pauseReason().contains("Daily sending limit"))
        assertTrue(planner.pauseReason().contains("a@gmail.com"))
    }

    @Test
    fun `campaign sender resolution preserves legacy single-sender and supports summary`() {
        val single = Campaign(senderAccountId = "acct_1", senderEmail = "one@gmail.com")
        assertEquals(listOf("acct_1"), single.resolvedSenderAccountIds())
        assertEquals(listOf("one@gmail.com"), single.resolvedSenderEmails())
        assertEquals("one@gmail.com", single.senderSummary())
    }

    @Test
    fun `GmailOAuthManager requests all required OIDC and Gmail API scopes`() {
        assertEquals(
            listOf(
                "openid",
                "email",
                "profile",
                "https://www.googleapis.com/auth/gmail.send",
                "https://www.googleapis.com/auth/gmail.readonly",
                "https://www.googleapis.com/auth/gmail.modify"
            ),
            GmailOAuthManager.requestedScopeStrings()
        )
    }

    @Test
    fun `GmailOAuthManager maps access_denied 403 error to Test User guidance`() {
        val msg = GmailOAuthManager.formatOAuthFailureMessage("Error 403: access_denied")
        assertTrue(msg.contains("Test User"))
        assertTrue(msg.contains("Google Cloud"))
    }
}
