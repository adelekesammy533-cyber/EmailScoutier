package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class GmailAccountStatus(val label: String) {
    CONNECTED("Connected"),
    TOKEN_EXPIRED("Token Expired"),
    ERROR("Auth Error"),
    DISCONNECTED("Disconnected");

    companion object {
        fun fromRaw(raw: String): GmailAccountStatus =
            entries.firstOrNull { it.name == raw } ?: DISCONNECTED
    }
}

enum class ContactStatus(val label: String) {
    ACTIVE("Active"),
    UNSUBSCRIBED("Unsubscribed"),
    BOUNCED("Bounced"),
    SUPPRESSED("Suppressed");

    companion object {
        fun fromRaw(raw: String): ContactStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

enum class ContactSource {
    MANUAL,
    CSV_IMPORT
}

enum class CampaignStatus(val label: String) {
    DRAFT("Draft"),
    SCHEDULED("Scheduled"),
    QUEUED("Queued"),
    RUNNING("Running"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled");

    val isTerminal: Boolean
        get() = this == COMPLETED || this == CANCELLED

    val isActiveExecution: Boolean
        get() = this == QUEUED || this == RUNNING || this == SCHEDULED

    companion object {
        fun fromRaw(raw: String): CampaignStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

enum class CampaignLogStatus(val label: String) {
    SUBMITTED("Submitted"),
    FAILED("Failed"),
    SKIPPED_SUPPRESSED("Skipped (Suppressed)");

    companion object {
        fun fromRaw(raw: String): CampaignLogStatus =
            entries.firstOrNull { it.name == raw } ?: FAILED
    }
}

enum class NotificationType(val label: String) {
    CAMPAIGN_STARTED("Campaign Started"),
    CAMPAIGN_COMPLETED("Campaign Completed"),
    CAMPAIGN_PAUSED("Campaign Paused"),
    CAMPAIGN_FAILED("Campaign Failed"),
    GMAIL_AUTH_EXPIRED("Gmail Auth Expired"),
    QUOTA_REACHED("Sending Limit Reached"),
    IMPORT_COMPLETED("CSV Import Completed"),
    ACCOUNT_ACTIVITY("Account Activity");

    companion object {
        fun fromRaw(raw: String): NotificationType =
            entries.firstOrNull { it.name == raw } ?: ACCOUNT_ACTIVITY
    }
}

@Keep
@IgnoreExtraProperties
data class UserSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val dailySendQuota: Long = 200L,
    val defaultSendIntervalSec: Long = 15L,
    val notifyCampaignStart: Boolean = true,
    val notifyCampaignComplete: Boolean = true,
    val notifyCampaignError: Boolean = true,
    val notifyGmailAuth: Boolean = true,
    val unsubscribeFooterEnabled: Boolean = true,
    val unsubscribeFooterText: String = "If you prefer not to receive future emails, simply reply with UNSUBSCRIBE.",
    val profileCompleted: Boolean = false,
    val phoneNumber: String = "",
    val country: String = "",
    val city: String = "",
    val businessRole: String = "",
    val website: String = "",
    val avatarType: String = "",
    val avatarValue: String = "",
    val avatarUpdatedAtMs: Long = 0L,
    val verificationGateEnforced: Boolean = false,
    val emailVerified: Boolean = false,
    val emailVerifiedAtMs: Long = 0L,
    val emailVerificationPending: Boolean = false,
    val phoneVerified: Boolean = false,
    val phoneVerifiedNumber: String = "",
    val phoneVerifiedAtMs: Long = 0L,
    val phoneVerificationPending: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GmailAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val googleAccountId: String = "",
    val photoUrl: String = "",
    val encryptedAccessToken: String = "",
    val encryptedRefreshToken: String = "",
    val tokenExpiryEpochMs: Long = 0L,
    val status: String = GmailAccountStatus.CONNECTED.name,
    val defaultAccount: Boolean = false,
    val hasModifyScope: Boolean = false,
    val dailySentCount: Long = 0L,
    val dailyLimit: Long = 200L,
    val totalSentCount: Long = 0L,
    val lastError: String? = null,
    val lastVerifiedAt: Timestamp? = null,
    val lastUsedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val accountStatus: GmailAccountStatus
        get() = GmailAccountStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class ContactList(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val contactCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Contact(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val company: String = "",
    val role: String = "",
    val listId: String = "",
    val listName: String = "",
    val tags: List<String> = emptyList(),
    val status: String = ContactStatus.ACTIVE.name,
    val source: String = ContactSource.MANUAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val contactStatus: ContactStatus
        get() = ContactStatus.fromRaw(status)

    val fullName: String
        get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { email }

    val canReceiveEmail: Boolean
        get() = contactStatus == ContactStatus.ACTIVE
}

@Keep
@IgnoreExtraProperties
data class Campaign(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val subject: String = "",
    val bodyTemplate: String = "",
    val listId: String = "",
    val listName: String = "",
    val senderAccountId: String = "",
    val senderEmail: String = "",
    val senderAccountIds: List<String> = emptyList(),
    val senderEmails: List<String> = emptyList(),
    val status: String = CampaignStatus.DRAFT.name,
    val intervalSeconds: Long = 15L,
    val scheduledAtEpochMs: Long = 0L,
    val totalRecipients: Long = 0L,
    val processedCount: Long = 0L,
    val submittedCount: Long = 0L,
    val failedCount: Long = 0L,
    val suppressedSkippedCount: Long = 0L,
    val lastSentContactId: String = "",
    val lastError: String? = null,
    val startedAt: Timestamp? = null,
    val completedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val campaignStatus: CampaignStatus
        get() = CampaignStatus.fromRaw(status)

    val progressFraction: Float
        get() = if (totalRecipients <= 0L) 0f else (processedCount.toFloat() / totalRecipients.toFloat()).coerceIn(0f, 1f)

    val remainingCount: Long
        get() = (totalRecipients - processedCount).coerceAtLeast(0L)

    fun resolvedSenderAccountIds(): List<String> =
        senderAccountIds.filter { it.isNotBlank() }.ifEmpty {
            listOfNotNull(senderAccountId.takeIf { it.isNotBlank() })
        }

    fun resolvedSenderEmails(): List<String> =
        senderEmails.filter { it.isNotBlank() }.ifEmpty {
            listOfNotNull(senderEmail.takeIf { it.isNotBlank() })
        }

    fun senderSummary(): String {
        val emails = resolvedSenderEmails()
        return when {
            emails.isEmpty() -> "Unassigned"
            emails.size == 1 -> emails.first()
            else -> "${emails.first()} +${emails.size - 1}"
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CampaignLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val campaignId: String = "",
    val contactId: String = "",
    val recipientEmail: String = "",
    val senderEmail: String = "",
    val status: String = CampaignLogStatus.SUBMITTED.name,
    val gmailMessageId: String? = null,
    val errorMessage: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val logStatus: CampaignLogStatus
        get() = CampaignLogStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class AppNotification(
    @DocumentId val id: String = "",
    val userId: String = "",
    val type: String = NotificationType.ACCOUNT_ACTIVITY.name,
    val title: String = "",
    val message: String = "",
    val campaignId: String? = null,
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val notificationType: NotificationType
        get() = NotificationType.fromRaw(type)
}

@Keep
@IgnoreExtraProperties
data class PremiumEntitlement(
    @DocumentId val id: String = "",
    val userId: String = "",
    val tier: String = "FREE",
    val active: Boolean = false,
    val redeemedCodeHash: String = "",
    val expiresAtEpochMs: Long? = null,
    @ServerTimestamp val redeemedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isCurrentlyActive(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!active || tier.equals("FREE", ignoreCase = true)) return false
        val exp = expiresAtEpochMs
        return exp == null || exp <= 0L || nowMs <= exp
    }
}

