package com.example.worker

import java.security.MessageDigest
import java.util.Locale

enum class RedeemValidationResult {
    VALID,
    NOT_FOUND,
    INACTIVE,
    EXPIRED,
    MAX_USES_REACHED,
    ALREADY_REDEEMED;

    val isSuccess: Boolean
        get() = this == VALID
}

sealed interface RedeemCodeOutcome {
    data class Success(
        val tier: String,
        val expiresAtEpochMs: Long?
    ) : RedeemCodeOutcome

    data class Failure(
        val reason: RedeemValidationResult?,
        val message: String
    ) : RedeemCodeOutcome
}

/**
 * Pure Kotlin helper for normalizing, hashing (SHA-256), and validating redeem codes.
 * No master code or secret is embedded in the client; codes are created as hashed
 * documents inside Firestore's `redeemCodes/{sha256Hex}` collection.
 */
object RedeemCodeManager {
    private const val MIN_CODE_LENGTH = 6
    private const val MAX_CODE_LENGTH = 64
    private val ALLOWED_CHARS = Regex("^[A-Z0-9\\-_]+$")

    fun normalizeCode(raw: String): String =
        raw.trim().uppercase(Locale.ROOT)

    fun isValidInputFormat(raw: String): Boolean {
        val normalized = normalizeCode(raw)
        return normalized.length in MIN_CODE_LENGTH..MAX_CODE_LENGTH &&
            ALLOWED_CHARS.matches(normalized)
    }

    fun hashCode(raw: String): String {
        val normalized = normalizeCode(raw)
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(normalized.toByteArray(Charsets.UTF_8))
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                val hex = (b.toInt() and 0xFF).toString(16)
                if (hex.length == 1) append('0')
                append(hex)
            }
        }
    }

    fun validateCodeState(
        exists: Boolean,
        active: Boolean,
        usedCount: Long,
        maxUses: Long,
        expiresAtEpochMs: Long?,
        alreadyRedeemed: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): RedeemValidationResult {
        if (!exists) return RedeemValidationResult.NOT_FOUND
        if (alreadyRedeemed) return RedeemValidationResult.ALREADY_REDEEMED
        if (!active) return RedeemValidationResult.INACTIVE
        if (expiresAtEpochMs != null && expiresAtEpochMs > 0L && nowMs > expiresAtEpochMs) {
            return RedeemValidationResult.EXPIRED
        }
        if (maxUses <= 0L || usedCount >= maxUses) {
            return RedeemValidationResult.MAX_USES_REACHED
        }
        return RedeemValidationResult.VALID
    }

    fun messageFor(result: RedeemValidationResult): String = when (result) {
        RedeemValidationResult.VALID -> "Premium unlocked!"
        RedeemValidationResult.NOT_FOUND -> "Code not found. Check spelling and try again."
        RedeemValidationResult.INACTIVE -> "This redeem code is inactive."
        RedeemValidationResult.EXPIRED -> "This redeem code has expired."
        RedeemValidationResult.MAX_USES_REACHED -> "This redeem code has reached its maximum number of uses."
        RedeemValidationResult.ALREADY_REDEEMED -> "You have already redeemed this code on your account."
    }
}
