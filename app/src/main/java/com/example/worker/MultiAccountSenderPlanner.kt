package com.example.worker

import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus

/**
 * Enforces strict assigned-sender execution, per-account daily limits, and
 * workspace quotas for a campaign without rotating or substituting accounts
 * to evade Gmail API quotas or restrictions.
 */
class MultiAccountSenderPlanner(
    accounts: List<GmailAccount>,
    workspaceDailyQuota: Long,
    initialCursor: Int = 0,
    private val allowRotation: Boolean = false
) {
    private data class SenderSlot(
        var account: GmailAccount,
        var dailySent: Long,
        val effectiveLimit: Long,
        var available: Boolean
    )

    private val slots: MutableList<SenderSlot> = accounts
        .distinctBy { it.id.ifBlank { it.email.lowercase() } }
        .let { list -> if (allowRotation) list else list.take(1) }
        .map { acct ->
            val limit = minOf(acct.dailyLimit, workspaceDailyQuota).coerceAtLeast(1L)
            SenderSlot(
                account = acct,
                dailySent = acct.dailySentCount,
                effectiveLimit = limit,
                available = acct.accountStatus == GmailAccountStatus.CONNECTED
            )
        }
        .toMutableList()

    private var cursor: Int = if (slots.isEmpty()) 0 else ((initialCursor % slots.size) + slots.size) % slots.size

    fun assignedSender(): GmailAccount? = slots.firstOrNull()?.account

    fun nextAvailableSender(): GmailAccount? {
        if (slots.isEmpty()) return null
        if (!allowRotation) {
            val slot = slots.first()
            return if (
                slot.available &&
                slot.account.accountStatus == GmailAccountStatus.CONNECTED &&
                slot.dailySent < slot.effectiveLimit
            ) {
                slot.account
            } else {
                null
            }
        }
        val count = slots.size
        for (offset in 0 until count) {
            val idx = (cursor + offset) % count
            val slot = slots[idx]
            if (slot.available &&
                slot.account.accountStatus == GmailAccountStatus.CONNECTED &&
                slot.dailySent < slot.effectiveLimit
            ) {
                cursor = (idx + 1) % count
                return slot.account
            }
        }
        return null
    }

    fun recordSent(accountId: String) {
        val slot = slots.firstOrNull { it.account.id == accountId } ?: return
        slot.dailySent += 1L
        slot.account = slot.account.copy(
            dailySentCount = slot.dailySent,
            totalSentCount = slot.account.totalSentCount + 1L
        )
    }

    fun markAccountUnavailable(accountId: String, newStatus: GmailAccountStatus) {
        val slot = slots.firstOrNull { it.account.id == accountId } ?: return
        slot.available = false
        slot.account = slot.account.copy(status = newStatus.name)
    }

    fun markAccountRateLimited(accountId: String) {
        val slot = slots.firstOrNull { it.account.id == accountId } ?: return
        slot.available = false
    }

    fun hasAnyActiveConnectedAccount(): Boolean {
        return slots.any {
            it.available &&
                it.account.accountStatus == GmailAccountStatus.CONNECTED &&
                it.dailySent < it.effectiveLimit
        }
    }

    fun activeSenderSummary(): String {
        val active = slots.filter { it.available && it.account.accountStatus == GmailAccountStatus.CONNECTED }
        return when {
            active.isEmpty() -> "No active sender"
            active.size == 1 -> active.first().account.email
            else -> "${active.size} Gmail accounts (${active.joinToString(", ") { it.account.email }})"
        }
    }

    fun pauseReason(): String {
        if (slots.isEmpty()) return "No Gmail sender account assigned to this campaign."
        val primary = slots.first()
        return when {
            primary.account.accountStatus != GmailAccountStatus.CONNECTED ->
                "Assigned Gmail sender (${primary.account.email}) is ${primary.account.accountStatus.label}. Reconnect to resume."
            primary.dailySent >= primary.effectiveLimit ->
                "Daily sending limit (${primary.effectiveLimit}) reached for ${primary.account.email}."
            !primary.available ->
                "Gmail API rate limit reached for ${primary.account.email}. Campaign paused safely."
            else ->
                "Assigned Gmail sender is unavailable."
        }
    }
}
