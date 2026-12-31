package com.example.worker

import com.example.data.model.Contact
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus

data class SenderSplitInput(
    val account: GmailAccount,
    val requestedCount: Int = 0,
    val takeRemainder: Boolean = false
)

data class ResolvedSenderAllocation(
    val account: GmailAccount,
    val assignedCount: Int,
    val remainingQuotaToday: Int,
    val assignedContacts: List<Contact>
)

data class SplitValidationResult(
    val isValid: Boolean,
    val totalSendable: Int,
    val excludedSuppressedCount: Int,
    val totalAssigned: Int,
    val allocations: List<ResolvedSenderAllocation>,
    val errors: List<String>
)

data class SplitBatchMeta(
    val batchId: String,
    val batchLabel: String,
    val totalStores: Int,
    val excludedSuppressed: Int
)

/**
 * Computes and strictly validates splitting sendable contacts/stores across multiple
 * connected Gmail senders without exceeding daily quotas, without double-sending,
 * and while excluding opted-out / suppressed / bounced recipients.
 */
object SplitSendPlanner {

    fun remainingQuota(account: GmailAccount, workspaceDailyQuota: Long = 5000L): Int {
        val effectiveLimit = minOf(account.dailyLimit, workspaceDailyQuota).coerceAtLeast(0L)
        return (effectiveLimit - account.dailySentCount).coerceAtLeast(0L).toInt()
    }

    fun buildEvenCounts(
        totalSendable: Int,
        accounts: List<GmailAccount>,
        workspaceDailyQuota: Long = 5000L
    ): Map<String, Int> {
        if (totalSendable <= 0 || accounts.isEmpty()) return emptyMap()
        val remaining = totalSendable
        val result = linkedMapOf<String, Int>()
        val caps = accounts.associate { it.id to remainingQuota(it, workspaceDailyQuota) }
        var left = remaining
        val activeIds = accounts.filter { (caps[it.id] ?: 0) > 0 }.map { it.id }.toMutableList()
        accounts.forEach { result[it.id] = 0 }

        while (left > 0 && activeIds.isNotEmpty()) {
            val share = (left / activeIds.size).coerceAtLeast(1)
            val nextRound = mutableListOf<String>()
            var progressed = false
            for (id in activeIds) {
                if (left <= 0) break
                val cur = result[id] ?: 0
                val cap = caps[id] ?: 0
                val add = minOf(share, cap - cur, left)
                if (add > 0) {
                    result[id] = cur + add
                    left -= add
                    progressed = true
                }
                if ((result[id] ?: 0) < cap) {
                    nextRound.add(id)
                }
            }
            if (!progressed) break
            activeIds.clear()
            activeIds.addAll(nextRound)
        }
        return result
    }

    fun validateAndPartition(
        contacts: List<Contact>,
        senderInputs: List<SenderSplitInput>,
        workspaceDailyQuota: Long = 5000L
    ): SplitValidationResult {
        val uniqueContacts = contacts.distinctBy {
            it.id.ifBlank { it.email.trim().lowercase() }
        }
        val sendable = uniqueContacts.filter { it.canReceiveEmail }
        val excludedSuppressed = uniqueContacts.size - sendable.size
        val errors = mutableListOf<String>()

        if (sendable.isEmpty()) {
            errors.add("No active sendable stores remain after excluding opted-out/suppressed contacts.")
        }

        val remainderHolders = senderInputs.filter { it.takeRemainder }
        if (remainderHolders.size > 1) {
            errors.add("Select only one Gmail sender to receive the remainder.")
        }

        val fixedTotal = senderInputs
            .filter { !it.takeRemainder }
            .sumOf { it.requestedCount.coerceAtLeast(0) }

        val resolvedCounts = mutableListOf<Pair<SenderSplitInput, Int>>()
        var totalAssigned = 0

        senderInputs.forEach { input ->
            val count = if (input.takeRemainder) {
                (sendable.size - fixedTotal)
            } else {
                input.requestedCount
            }
            if (count < 0) {
                errors.add("${input.account.email}: fixed sender counts exceed the ${sendable.size} selected store(s).")
            }
            val safeCount = count.coerceAtLeast(0)
            if (safeCount > 0 && input.account.accountStatus != GmailAccountStatus.CONNECTED) {
                errors.add("${input.account.email} is ${input.account.accountStatus.label}. Reconnect it before assigning stores.")
            }
            val quotaLeft = remainingQuota(input.account, workspaceDailyQuota)
            if (safeCount > quotaLeft) {
                errors.add("${input.account.email} is assigned $safeCount, exceeding its remaining daily limit of $quotaLeft.")
            }
            resolvedCounts.add(input to safeCount)
            totalAssigned += safeCount
        }

        if (totalAssigned != sendable.size) {
            val diff = sendable.size - totalAssigned
            if (diff > 0) {
                errors.add("Assign all ${sendable.size} store(s): $diff store(s) are still unassigned.")
            } else {
                errors.add("Assigned total ($totalAssigned) exceeds the ${sendable.size} store(s) by ${-diff}.")
            }
        }

        // Partition deterministically with zero overlap
        var cursor = 0
        val allocations = resolvedCounts.map { (input, count) ->
            val end = (cursor + count).coerceAtMost(sendable.size)
            val slice = if (cursor < end) sendable.subList(cursor, end) else emptyList()
            cursor = end
            ResolvedSenderAllocation(
                account = input.account,
                assignedCount = count,
                remainingQuotaToday = remainingQuota(input.account, workspaceDailyQuota),
                assignedContacts = slice
            )
        }

        return SplitValidationResult(
            isValid = errors.isEmpty() && sendable.isNotEmpty() && totalAssigned == sendable.size,
            totalSendable = sendable.size,
            excludedSuppressedCount = excludedSuppressed,
            totalAssigned = totalAssigned,
            allocations = allocations,
            errors = errors
        )
    }

    fun encodeContactIds(ids: List<String>): String {
        return ids
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(separator = "\n")
    }

    fun decodeContactIds(raw: String): Set<String> {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return emptySet()
        // Support JSON array strings as well as newline-delimited strings
        val source = if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            trimmed.removePrefix("[").removeSuffix("]")
                .split(',')
                .map { it.trim().removeSurrounding("\"") }
        } else {
            trimmed.split('\n').map { it.trim() }
        }
        return source.filter { it.isNotBlank() }.toSet()
    }
}
