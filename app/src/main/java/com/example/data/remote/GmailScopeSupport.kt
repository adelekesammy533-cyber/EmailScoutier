package com.example.data.remote

/**
 * Pure Kotlin helper for Gmail OAuth scope constants, granted-scope checks,
 * upgrade detection, and plain-English consent/decline messages.
 */
object GmailScopeSupport {
    const val SCOPE_OPENID = "openid"
    const val SCOPE_EMAIL = "email"
    const val SCOPE_PROFILE = "profile"
    const val SCOPE_GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly"
    const val SCOPE_GMAIL_SEND = "https://www.googleapis.com/auth/gmail.send"
    const val SCOPE_GMAIL_MODIFY = "https://www.googleapis.com/auth/gmail.modify"

    val REQUESTED_SCOPES: List<String> = listOf(
        SCOPE_OPENID,
        SCOPE_EMAIL,
        SCOPE_PROFILE,
        SCOPE_GMAIL_SEND,
        SCOPE_GMAIL_READONLY,
        SCOPE_GMAIL_MODIFY
    )

    const val IN_APP_SCOPE_EXPLANATION =
        "Gmail permissions requested: gmail.readonly (view Inbox, Sent, Drafts, and replies), " +
            "gmail.send (send outreach campaigns and replies), and gmail.modify " +
            "(Mark Read/Unread and Archive threads)."

    const val MODIFY_SCOPE_UPGRADE_BANNER =
        "This Gmail account is missing gmail.modify permission. Reading and sending still work, " +
            "but Mark Read/Unread and Archive require reconnecting to approve modify access."

    const val MODIFY_SCOPE_DECLINED_MESSAGE =
        "Archive and Mark Read/Unread require gmail.modify permission. " +
            "You can continue reading and sending with your existing permissions, " +
            "or reconnect anytime to enable message actions."

    /**
     * Checks whether the granted OAuth scopes include `gmail.modify` (or full `mail.google.com`).
     */
    fun hasModifyScope(grantedScopes: Collection<String>?): Boolean {
        if (grantedScopes.isNullOrEmpty()) return false
        return grantedScopes.any { raw ->
            val clean = raw.trim().lowercase()
            clean == SCOPE_GMAIL_MODIFY || clean == "https://mail.google.com/"
        }
    }

    /**
     * Checks whether the granted scopes satisfy core read + send functionality.
     */
    fun hasCoreReadAndSendScopes(grantedScopes: Collection<String>?): Boolean {
        if (grantedScopes.isNullOrEmpty()) return false
        val normalized = grantedScopes.map { it.trim().lowercase() }.toSet()
        val hasFull = "https://mail.google.com/" in normalized
        val hasModify = SCOPE_GMAIL_MODIFY in normalized
        val hasRead = hasFull || hasModify || SCOPE_GMAIL_READONLY in normalized
        val hasSend = hasFull || hasModify || SCOPE_GMAIL_SEND in normalized
        return hasRead && hasSend
    }

    /**
     * Determines whether an already-connected account should show an upgrade/reconnect prompt
     * for missing `gmail.modify` access.
     */
    fun needsModifyScopeUpgrade(isConnected: Boolean, hasModifyScope: Boolean): Boolean =
        isConnected && !hasModifyScope

    fun isInsufficientScopeError(httpCode: Int, errorBody: String?): Boolean {
        if (httpCode != 403) return false
        val lower = errorBody.orEmpty().lowercase()
        return lower.isBlank() ||
            "insufficient" in lower ||
            "scope" in lower ||
            "permission" in lower ||
            "access_denied" in lower
    }

    fun formatOAuthFailureMessage(raw: String?): String {
        val msg = raw?.trim().orEmpty()
        val lower = msg.lowercase()
        return when {
            lower.contains("access_denied") || lower.contains("403") ->
                "Google declined or blocked access (Error 403: access_denied). " +
                    "If this is a test app, add this Gmail address under Google Cloud Console → " +
                    "OAuth consent screen → Audience (Test Users), and ensure gmail.modify, " +
                    "gmail.readonly, and gmail.send are listed in Data Access (Scopes)."
            lower.contains("cancel") || lower.contains("user denied") || lower.contains("declined") ->
                "Gmail permission request was declined. No changes were made — you can reconnect anytime to grant access."
            lower.contains("network") || lower.contains("timed out") ->
                "Network error while contacting Google. Please check your connection and try again."
            msg.isNotBlank() -> com.example.util.AppErrorMapper.mapGmailError(rawBody = msg)
            else -> "Gmail authorization failed. Please try reconnecting."
        }
    }
}
