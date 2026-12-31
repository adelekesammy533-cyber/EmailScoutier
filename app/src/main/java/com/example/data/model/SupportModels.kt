package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FaqEntry(
    val question: String = "",
    val answer: String = ""
)

@Keep
@IgnoreExtraProperties
data class AssistantConfig(
    @DocumentId val id: String = "assistant",
    val assistantName: String = "EmailScoutier Customer Assistant",
    val greeting: String = "Hi! Browse quick answers below, send a message to our support team, or submit an account/redeem request.",
    val supportEmail: String = "support@emailscoutier.app",
    val supportHours: String = "Mon–Fri · 9:00 AM – 6:00 PM UTC",
    val enabled: Boolean = true,
    val faqs: List<FaqEntry> = DEFAULT_FAQS,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        val DEFAULT_FAQS: List<FaqEntry> = listOf(
            FaqEntry(
                question = "How do I enable Archive and Mark Read/Unread in Gmail Inbox?",
                answer = "Open Gmail Accounts and tap 'Reconnect & Grant Modify Scope' on any connected Gmail account to grant gmail.modify alongside gmail.readonly and gmail.send."
            ),
            FaqEntry(
                question = "How do Redeem Codes unlock Premium?",
                answer = "Go to Settings → Premium & Redeem Code. Entered codes are hashed with SHA-256 and verified atomically in Firestore against expiry, max uses, and one redemption per account."
            ),
            FaqEntry(
                question = "How does Split Send avoid double-sending across Gmail accounts?",
                answer = "Each Gmail sender gets its own disjoint slice of stores and runs its own CampaignLog. Disconnecting a sender pauses only its slice while other senders finish cleanly."
            ),
            FaqEntry(
                question = "What does Clear / Reset data in Settings remove?",
                answer = "It clears local contacts/campaign views, scraper results, activity/history, and app cache on this device while keeping you signed in and your cloud Firestore data untouched."
            )
        )

        val DEFAULT: AssistantConfig = AssistantConfig(
            id = "assistant",
            assistantName = "EmailScoutier Customer Assistant",
            greeting = "Hi! Browse quick answers below, send a message to our support team, or submit an account/redeem request.",
            supportEmail = "support@emailscoutier.app",
            supportHours = "Mon–Fri · 9:00 AM – 6:00 PM UTC",
            enabled = true,
            faqs = DEFAULT_FAQS
        )
    }
}

enum class SupportMessageCategory(val label: String) {
    GENERAL("General"),
    GMAIL_SYNC("Gmail & Inbox"),
    REDEEM_PREMIUM("Redeem & Premium"),
    TECHNICAL("Technical Issue");

    companion object {
        fun fromRaw(raw: String): SupportMessageCategory =
            entries.firstOrNull { it.name == raw } ?: GENERAL
    }
}

enum class SupportMessageStatus(val label: String) {
    OPEN("Open"),
    IN_PROGRESS("In Progress"),
    REPLIED("Replied"),
    RESOLVED("Resolved");

    companion object {
        fun fromRaw(raw: String): SupportMessageStatus =
            entries.firstOrNull { it.name == raw } ?: OPEN
    }
}

@Keep
@IgnoreExtraProperties
data class SupportMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val category: String = SupportMessageCategory.GENERAL.name,
    val subject: String = "",
    val message: String = "",
    val status: String = SupportMessageStatus.OPEN.name,
    val adminReply: String = "",
    val repliedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val messageCategory: SupportMessageCategory
        get() = SupportMessageCategory.fromRaw(category)

    val messageStatus: SupportMessageStatus
        get() = SupportMessageStatus.fromRaw(status)
}

enum class AdminRequestType(val label: String) {
    PREMIUM_HELP("Premium / Redeem Help"),
    ACCOUNT_HELP("Account & Verification"),
    FEATURE_REQUEST("Feature Request"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String): AdminRequestType =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class AdminRequestStatus(val label: String) {
    PENDING("Pending"),
    IN_REVIEW("In Review"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    COMPLETED("Completed");

    companion object {
        fun fromRaw(raw: String): AdminRequestStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class AdminRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val requestType: String = AdminRequestType.PREMIUM_HELP.name,
    val title: String = "",
    val details: String = "",
    val status: String = AdminRequestStatus.PENDING.name,
    val adminNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val typeEnum: AdminRequestType
        get() = AdminRequestType.fromRaw(requestType)

    val statusEnum: AdminRequestStatus
        get() = AdminRequestStatus.fromRaw(status)
}

object SupportValidation {
    const val MIN_SUBJECT_LEN = 3
    const val MAX_SUBJECT_LEN = 120
    const val MIN_MESSAGE_LEN = 10
    const val MAX_MESSAGE_LEN = 2000
    const val MIN_TITLE_LEN = 3
    const val MAX_TITLE_LEN = 120
    const val MIN_DETAILS_LEN = 10
    const val MAX_DETAILS_LEN = 2000

    fun validateSupportMessage(subject: String, message: String): String? {
        val cleanSubj = subject.trim()
        val cleanMsg = message.trim()
        if (cleanSubj.length < MIN_SUBJECT_LEN) {
            return "Subject must be at least $MIN_SUBJECT_LEN characters."
        }
        if (cleanSubj.length > MAX_SUBJECT_LEN) {
            return "Subject must be under $MAX_SUBJECT_LEN characters."
        }
        if (cleanMsg.length < MIN_MESSAGE_LEN) {
            return "Please describe your question in at least $MIN_MESSAGE_LEN characters."
        }
        if (cleanMsg.length > MAX_MESSAGE_LEN) {
            return "Message must be under $MAX_MESSAGE_LEN characters."
        }
        return null
    }

    fun validateAdminRequest(title: String, details: String): String? {
        val cleanTitle = title.trim()
        val cleanDetails = details.trim()
        if (cleanTitle.length < MIN_TITLE_LEN) {
            return "Request title must be at least $MIN_TITLE_LEN characters."
        }
        if (cleanTitle.length > MAX_TITLE_LEN) {
            return "Request title must be under $MAX_TITLE_LEN characters."
        }
        if (cleanDetails.length < MIN_DETAILS_LEN) {
            return "Please provide at least $MIN_DETAILS_LEN characters of details for your request."
        }
        if (cleanDetails.length > MAX_DETAILS_LEN) {
            return "Request details must be under $MAX_DETAILS_LEN characters."
        }
        return null
    }

    fun resolveEffectiveConfig(remote: AssistantConfig?): AssistantConfig {
        if (remote == null) return AssistantConfig.DEFAULT
        return remote.copy(
            assistantName = remote.assistantName.trim().ifBlank { AssistantConfig.DEFAULT.assistantName },
            greeting = remote.greeting.trim().ifBlank { AssistantConfig.DEFAULT.greeting },
            supportEmail = remote.supportEmail.trim().ifBlank { AssistantConfig.DEFAULT.supportEmail },
            supportHours = remote.supportHours.trim().ifBlank { AssistantConfig.DEFAULT.supportHours },
            faqs = remote.faqs.filter { it.question.isNotBlank() && it.answer.isNotBlank() }
                .ifEmpty { AssistantConfig.DEFAULT_FAQS }
        )
    }
}
