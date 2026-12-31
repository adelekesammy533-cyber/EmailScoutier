package com.example

import com.example.data.auth.friendlyAuthError
import com.example.data.auth.friendlyAuthErrorForCode
import com.example.data.local.HistoryClearState
import com.example.data.remote.GmailApiClient
import com.example.data.remote.GmailFolderTab
import com.example.data.remote.GmailMessageBody
import com.example.data.remote.GmailMessagePayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class V22AdditionsTest {

    @Test
    fun friendlyAuthError_mapsCommonMessagesPlainEnglish() {
        assertTrue(
            friendlyAuthError(IOException("Unable to resolve host identitytoolkit.googleapis.com"))
                .contains("internet connection", ignoreCase = true)
        )
        assertTrue(
            friendlyAuthError(RuntimeException("EMAIL_EXISTS"))
                .contains("already exists", ignoreCase = true)
        )
        assertTrue(
            friendlyAuthError(RuntimeException("EMAIL_NOT_FOUND"))
                .contains("No account found", ignoreCase = true)
        )
        assertTrue(
            friendlyAuthError(RuntimeException("WEAK_PASSWORD : Password should be at least 6 characters"))
                .contains("too weak", ignoreCase = true)
        )
        assertTrue(
            friendlyAuthError(RuntimeException("INVALID_LOGIN_CREDENTIALS"))
                .contains("Incorrect email or password", ignoreCase = true)
        )
        assertTrue(
            friendlyAuthError(RuntimeException("The supplied password is invalid"))
                .contains("Incorrect email or password", ignoreCase = true)
        )
        assertEquals(
            "Authentication failed. Please try again.",
            friendlyAuthError(RuntimeException(""))
        )
    }

    @Test
    fun friendlyAuthError_mapsFirebaseAuthExceptionCodes() {
        assertTrue(friendlyAuthErrorForCode("ERROR_WRONG_PASSWORD").contains("Incorrect email or password", ignoreCase = true))
        assertTrue(friendlyAuthErrorForCode("ERROR_INVALID_CREDENTIAL").contains("Incorrect email or password", ignoreCase = true))
        assertTrue(friendlyAuthErrorForCode("ERROR_EMAIL_ALREADY_IN_USE").contains("already exists", ignoreCase = true))
        assertTrue(friendlyAuthErrorForCode("ERROR_USER_NOT_FOUND").contains("No account found", ignoreCase = true))
        assertTrue(friendlyAuthErrorForCode("ERROR_WEAK_PASSWORD").contains("too weak", ignoreCase = true))
        assertTrue(friendlyAuthErrorForCode("ERROR_USER_DISABLED").contains("disabled", ignoreCase = true))
        assertTrue(friendlyAuthErrorForCode("ERROR_TOO_MANY_REQUESTS").contains("Too many attempts", ignoreCase = true))
        assertTrue(friendlyAuthErrorForCode("ERROR_OPERATION_NOT_ALLOWED").contains("not enabled", ignoreCase = true))
        assertTrue(friendlyAuthErrorForCode("ERROR_INVALID_EMAIL").contains("valid email", ignoreCase = true))
        assertTrue(friendlyAuthErrorForCode("ERROR_NETWORK_REQUEST_FAILED").contains("internet connection", ignoreCase = true))
        assertEquals("Authentication failed. Please try again.", friendlyAuthErrorForCode("ERROR_UNKNOWN", ""))
    }

    @Test
    fun historyClearState_filtersItemsRelativeToLocalReset() {
        val defaultState = HistoryClearState()
        assertTrue(defaultState.isVisibleAfterLocalReset(1_000L))
        assertTrue(defaultState.isVisibleAfterLocalReset(null))

        val resetState = HistoryClearState(localResetAtMs = 5_000L)
        assertFalse(resetState.isVisibleAfterLocalReset(4_999L))
        assertTrue(resetState.isVisibleAfterLocalReset(5_000L))
        assertTrue(resetState.isVisibleAfterLocalReset(6_000L))
        // Pending local write with null timestamp should stay visible
        assertTrue(resetState.isVisibleAfterLocalReset(null))
        assertTrue(resetState.isVisibleAfterLocalReset(0L))
    }

    @Test
    fun gmailApiClient_extractMimeDataHandlesNullBodyAndNestedParts() {
        val nullBodyPayload = GmailMessagePayload(
            mimeType = "text/plain",
            body = null,
            parts = emptyList()
        )
        assertEquals("", GmailApiClient.extractMimeDataForTest(nullBodyPayload, "text/plain"))

        val multipart = GmailMessagePayload(
            mimeType = "multipart/alternative",
            body = null,
            parts = listOf(
                GmailMessagePayload(mimeType = "text/plain", body = null),
                GmailMessagePayload(
                    mimeType = "text/plain",
                    body = GmailMessageBody(size = 5, data = "SGVsbG8")
                )
            )
        )
        assertEquals("SGVsbG8", GmailApiClient.extractMimeDataForTest(multipart, "text/plain"))
    }

    @Test
    fun gmailApiClient_syntheticThreadIdAndSentDisplayLabel() {
        assertTrue(GmailApiClient.isSyntheticThreadId("msg_abc123"))
        assertTrue(GmailApiClient.isSyntheticThreadId("log_xyz789"))
        assertFalse(GmailApiClient.isSyntheticThreadId("18f2a9c4b0e12345"))

        val sentLabel = GmailApiClient.formatThreadDisplaySender(
            fromHeader = "Me <me@example.com>",
            fromEmail = "me@example.com",
            toEmail = "owner@store.com",
            isSent = true,
            isInInbox = false,
            folder = GmailFolderTab.SENT
        )
        assertEquals("To: owner@store.com", sentLabel)

        val allSentLabel = GmailApiClient.formatThreadDisplaySender(
            fromHeader = "Me <me@example.com>",
            fromEmail = "me@example.com",
            toEmail = "owner@store.com",
            isSent = true,
            isInInbox = false,
            folder = GmailFolderTab.ALL
        )
        assertEquals("To: owner@store.com", allSentLabel)

        val inboxLabel = GmailApiClient.formatThreadDisplaySender(
            fromHeader = "\"Jane Doe\" <jane@store.com>",
            fromEmail = "jane@store.com",
            toEmail = "me@example.com",
            isSent = false,
            isInInbox = true,
            folder = GmailFolderTab.INBOX
        )
        assertEquals("Jane Doe", inboxLabel)
    }
}
