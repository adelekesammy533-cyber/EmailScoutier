package com.example.auth

import com.example.data.model.UserSettings
import com.example.profile.ProfileValidator
import java.util.Locale

/**
 * Pure Kotlin country dial-code metadata used in phone entry and verification.
 */
data class CountryDialCode(
    val isoCode: String,
    val countryName: String,
    val dialCode: String,
    val flag: String
) {
    val label: String get() = "$flag $dialCode"
    val fullLabel: String get() = "$flag $countryName ($dialCode)"
}

/**
 * Outcome of evaluating all compulsory onboarding & verification gates.
 */
enum class VerificationGateStep {
    EMAIL_VERIFICATION,
    PROFILE_COMPLETION,
    PHONE_VERIFICATION,
    READY
}

/**
 * Detailed decision returned by [VerificationGate.evaluate].
 */
data class VerificationGateDecision(
    val step: VerificationGateStep,
    val emailVerified: Boolean,
    val profileComplete: Boolean,
    val phoneVerified: Boolean,
    val isLegacyGrandfathered: Boolean,
    val emailVerificationPending: Boolean = false,
    val phoneVerificationPending: Boolean = false
) {
    val canEnterApp: Boolean get() = step == VerificationGateStep.READY
    val hasPendingVerification: Boolean
        get() = !isLegacyGrandfathered && (
            (emailVerificationPending && !emailVerified) ||
                (phoneVerificationPending && !phoneVerified)
            )
}

/**
 * Pure Kotlin validation, E.164 normalization, OTP input sanitization,
 * action-code extraction, and plain-English error mapping.
 *
 * Security invariant: Never logs, persists, or hardcodes OTP codes or bypass codes.
 */
object VerificationSupport {

    const val RESEND_COOLDOWN_SECONDS = 60
    const val OTP_LENGTH = 6

    const val PHONE_SETUP_ADMIN_MESSAGE =
        "Phone verification isn't enabled or configured in Firebase yet. " +
            "Admin setup required: open Firebase Console → Authentication → Sign-in method → enable Phone, " +
            "then add this app's SHA-1 and SHA-256 fingerprints under Project Settings → Your apps (Android), " +
            "download the updated google-services.json, and rebuild."

    val COUNTRY_DIAL_CODES: List<CountryDialCode> = listOf(
        CountryDialCode("US", "United States", "+1", "🇺🇸"),
        CountryDialCode("CA", "Canada", "+1", "🇨🇦"),
        CountryDialCode("GB", "United Kingdom", "+44", "🇬🇧"),
        CountryDialCode("NG", "Nigeria", "+234", "🇳🇬"),
        CountryDialCode("GH", "Ghana", "+233", "🇬🇭"),
        CountryDialCode("ZA", "South Africa", "+27", "🇿🇦"),
        CountryDialCode("KE", "Kenya", "+254", "🇰🇪"),
        CountryDialCode("DE", "Germany", "+49", "🇩🇪"),
        CountryDialCode("FR", "France", "+33", "🇫🇷"),
        CountryDialCode("NL", "Netherlands", "+31", "🇳🇱"),
        CountryDialCode("ES", "Spain", "+34", "🇪🇸"),
        CountryDialCode("IT", "Italy", "+39", "🇮🇹"),
        CountryDialCode("IN", "India", "+91", "🇮🇳"),
        CountryDialCode("PK", "Pakistan", "+92", "🇵🇰"),
        CountryDialCode("BD", "Bangladesh", "+880", "🇧🇩"),
        CountryDialCode("PH", "Philippines", "+63", "🇵🇭"),
        CountryDialCode("SG", "Singapore", "+65", "🇸🇬"),
        CountryDialCode("AU", "Australia", "+61", "🇦🇺"),
        CountryDialCode("NZ", "New Zealand", "+64", "🇳🇿"),
        CountryDialCode("AE", "UAE", "+971", "🇦🇪"),
        CountryDialCode("SA", "Saudi Arabia", "+966", "🇸🇦"),
        CountryDialCode("BR", "Brazil", "+55", "🇧🇷"),
        CountryDialCode("MX", "Mexico", "+52", "🇲🇽"),
        CountryDialCode("IE", "Ireland", "+353", "🇮🇪"),
        CountryDialCode("SE", "Sweden", "+46", "🇸🇪"),
        CountryDialCode("PL", "Poland", "+48", "🇵🇱")
    )

    private val E164_REGEX = Regex("^\\+[1-9][0-9]{6,14}$")
    private val SIX_DIGIT_RUN_REGEX = Regex("(?<!\\d)(\\d{6})(?!\\d)")
    private val OOB_CODE_QUERY_REGEX = Regex("[?&]oobCode=([^&#\\s]+)", RegexOption.IGNORE_CASE)

    fun defaultCountryForName(countryName: String?): CountryDialCode {
        val clean = countryName?.trim().orEmpty()
        if (clean.isNotBlank()) {
            COUNTRY_DIAL_CODES.firstOrNull { it.countryName.equals(clean, ignoreCase = true) }?.let { return it }
            COUNTRY_DIAL_CODES.firstOrNull { it.countryName.contains(clean, ignoreCase = true) }?.let { return it }
        }
        return COUNTRY_DIAL_CODES.first()
    }

    /**
     * Combines a dial code (e.g. "+234") and a local phone number (e.g. "0803 123 4567")
     * into a normalized E.164 string (e.g. "+2348031234567").
     * If [localNumber] already starts with '+', it is normalized directly.
     */
    fun combineToE164(dialCode: String, localNumber: String): String {
        val trimmedLocal = localNumber.trim()
        if (trimmedLocal.startsWith("+")) {
            val digits = trimmedLocal.filter { it.isDigit() }
            return if (digits.isEmpty()) "" else "+$digits"
        }
        val cleanDialDigits = dialCode.filter { it.isDigit() }
        val localDigits = trimmedLocal.filter { it.isDigit() }.let { raw ->
            // Strip a single trunk prefix '0' common in UK/Nigeria/EU local formats
            if (raw.startsWith("0") && raw.length > 7 && cleanDialDigits != "1") raw.drop(1) else raw
        }
        if (cleanDialDigits.isEmpty() || localDigits.isEmpty()) return ""
        return "+$cleanDialDigits$localDigits"
    }

    fun isValidE164(e164: String): Boolean = E164_REGEX.matches(e164.trim())

    fun validatePhoneWithDialCode(dialCode: String, localNumber: String): String? {
        val cleanLocal = localNumber.trim()
        if (cleanLocal.isBlank()) return "Enter your phone number."
        val e164 = combineToE164(dialCode, cleanLocal)
        if (!isValidE164(e164)) {
            return "Enter a valid phone number with country code (7 to 15 digits total)."
        }
        return null
    }

    /**
     * Splits a stored phone string (e.g., "+2348031234567") into matching [CountryDialCode]
     * and the remaining local digits.
     */
    fun splitE164(fullPhone: String?, fallbackCountryName: String? = null): Pair<CountryDialCode, String> {
        val fallback = defaultCountryForName(fallbackCountryName)
        val raw = fullPhone?.trim().orEmpty()
        if (raw.isBlank()) return fallback to ""
        if (!raw.startsWith("+")) {
            return fallback to raw.filter { it.isDigit() || it == ' ' || it == '-' }
        }
        val digits = raw.filter { it.isDigit() }
        // Longest dial code wins so "+234" matches before "+2"
        val match = COUNTRY_DIAL_CODES
            .sortedByDescending { it.dialCode.length }
            .firstOrNull { country ->
                val d = country.dialCode.removePrefix("+")
                digits.startsWith(d) && (
                    d != "1" || fallback.isoCode == "CA" && country.isoCode == "CA" ||
                        fallback.isoCode != "CA" && country.isoCode == "US"
                    )
            }
            ?: COUNTRY_DIAL_CODES
                .sortedByDescending { it.dialCode.length }
                .firstOrNull { digits.startsWith(it.dialCode.removePrefix("+")) }
        return if (match != null) {
            val remainder = digits.removePrefix(match.dialCode.removePrefix("+"))
            match to remainder
        } else {
            fallback to raw
        }
    }

    /**
     * Sanitizes typed or pasted OTP input into at most [OTP_LENGTH] digits.
     * Supports pasting full SMS snippets containing a 6-digit code.
     */
    fun sanitizeOtpInput(raw: String): String {
        if (raw.isEmpty()) return ""
        val trimmed = raw.trim()
        // If user pasted an SMS sentence, extract the 6-digit run directly
        if (trimmed.length > OTP_LENGTH && trimmed.any { !it.isDigit() }) {
            SIX_DIGIT_RUN_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return trimmed.filter { it.isDigit() }.take(OTP_LENGTH)
    }

    /**
     * Extracts a Firebase email verification action code (`oobCode`) from either a pasted
     * code string or a full verification URL.
     */
    fun extractEmailActionCode(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return ""
        val match = OOB_CODE_QUERY_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
        if (!match.isNullOrBlank()) {
            return match.replace("%2B", "+")
                .replace("%2F", "/")
                .replace("%3D", "=")
                .trim()
        }
        if (trimmed.contains("://") || trimmed.contains(' ')) return ""
        return trimmed
    }

    fun isPhoneConfigMissingError(errorCode: String?, rawMessage: String? = null): Boolean {
        val code = errorCode?.uppercase(Locale.ROOT).orEmpty()
        val msg = rawMessage?.lowercase(Locale.ROOT).orEmpty()
        return code in setOf(
            "ERROR_OPERATION_NOT_ALLOWED",
            "ERROR_APP_NOT_AUTHORIZED",
            "ERROR_INVALID_APP_CREDENTIAL",
            "ERROR_MISSING_CLIENT_IDENTIFIER",
            "ERROR_CAPTCHA_CHECK_FAILED",
            "ERROR_BILLING_NOT_ENABLED"
        ) ||
            "not enabled" in msg ||
            "operation_not_allowed" in msg ||
            "app_not_authorized" in msg ||
            "missing client identifier" in msg ||
            "sha-1" in msg ||
            "sha-256" in msg ||
            "play integrity" in msg ||
            "recaptcha" in msg && "missing" in msg ||
            "invalid app credential" in msg
    }

    fun friendlyVerificationErrorForCode(
        errorCode: String?,
        fallbackMessage: String? = null
    ): String {
        val code = errorCode?.uppercase(Locale.ROOT).orEmpty()
        val msgLower = fallbackMessage?.lowercase(Locale.ROOT).orEmpty()
        return when (code) {
            "ERROR_INVALID_VERIFICATION_CODE" ->
                "That 6-digit code is incorrect. Please check the SMS and try again."
            "ERROR_SESSION_EXPIRED" ->
                "That verification code has expired. Tap Resend code to request a new SMS."
            "ERROR_EXPIRED_ACTION_CODE" ->
                "That verification link or code has expired. Tap Resend email to get a fresh one."
            "ERROR_INVALID_ACTION_CODE" ->
                "That verification link or code is invalid or was already used. Tap Check again if you already clicked the email link, or resend a new email."
            "ERROR_INVALID_PHONE_NUMBER" ->
                "That phone number looks invalid. Check the country code and digits (for example, +1 555 234 5678)."
            "ERROR_MISSING_PHONE_NUMBER" ->
                "Enter a phone number including country code before requesting a code."
            "ERROR_TOO_MANY_REQUESTS" ->
                "Too many verification attempts. Please wait a few minutes before trying again."
            "ERROR_QUOTA_EXCEEDED" ->
                "SMS verification quota has been reached for today. Please try again later or ask the admin to review Firebase SMS quota."
            "ERROR_CREDENTIAL_ALREADY_IN_USE" ->
                "This phone number is already linked to another EmailScoutier account. Use a different phone number."
            "ERROR_PROVIDER_ALREADY_LINKED" ->
                "A phone number is already linked to this account. Use Change number to update it."
            "ERROR_REQUIRES_RECENT_LOGIN" ->
                "For your security, please sign out and sign back in before verifying or changing your phone number."
            "ERROR_USER_DISABLED" ->
                "This account has been disabled. Please contact support."
            "ERROR_NETWORK_REQUEST_FAILED" ->
                "No internet connection. Please check your network and try again."
            "ERROR_BILLING_NOT_ENABLED" ->
                "SMS verification isn't enabled for this Firebase project's billing plan or region. Admin setup required: check Firebase Console → Authentication → Settings → SMS region policy and billing plan."
            "ERROR_OPERATION_NOT_ALLOWED",
            "ERROR_APP_NOT_AUTHORIZED",
            "ERROR_INVALID_APP_CREDENTIAL",
            "ERROR_MISSING_CLIENT_IDENTIFIER",
            "ERROR_CAPTCHA_CHECK_FAILED" -> PHONE_SETUP_ADMIN_MESSAGE
            else -> when {
                isPhoneConfigMissingError(code, fallbackMessage) -> PHONE_SETUP_ADMIN_MESSAGE
                "expired" in msgLower ->
                    "That verification code or link has expired. Please request a new one."
                "quota" in msgLower ->
                    "Verification quota exceeded. Please try again later."
                "too many" in msgLower || "blocked all requests" in msgLower ->
                    "Too many verification attempts. Please wait a few minutes before trying again."
                "network" in msgLower || "unable to resolve host" in msgLower || "timed out" in msgLower ->
                    "No internet connection. Please check your network and try again."
                "billing" in msgLower || "sms unable to be sent" in msgLower || "region" in msgLower ->
                    "SMS cannot be sent to this region or the Firebase project plan does not allow SMS. Admin setup required: check Firebase Console → Authentication → Settings → SMS region policy."
                "invalid" in msgLower && "code" in msgLower ->
                    "That verification code is invalid. Please double-check and try again."
                "already" in msgLower && "in use" in msgLower ->
                    "This phone number is already linked to another account."
                else -> com.example.util.AppErrorMapper.mapVerificationError(
                    errorCode = errorCode,
                    rawMessage = fallbackMessage
                )
            }
        }
    }

    fun formatCooldown(secondsRemaining: Int): String {
        val s = secondsRemaining.coerceAtLeast(0)
        return "Resend in ${s}s"
    }

    fun maskEmail(email: String): String {
        val clean = email.trim()
        val at = clean.indexOf('@')
        if (at <= 1) return clean
        val local = clean.substring(0, at)
        val domain = clean.substring(at)
        val visible = local.take(2)
        return "$visible***$domain"
    }

    fun maskPhone(e164: String): String {
        val clean = e164.trim()
        if (clean.length <= 6) return clean
        return "${clean.take(4)}••••${clean.takeLast(3)}"
    }
}

/**
 * Pure gating decision engine shared by MainActivity and unit tests.
 */
object VerificationGate {

    /**
     * Evaluates whether a signed-in user may enter the main workspace.
     *
     * Legacy account policy:
     * Accounts that ALREADY completed their profile (`profileCompleted == true`) before the
     * verification gate was introduced (`verificationGateEnforced == false`) are gracefully
     * grandfathered so existing users are never suddenly locked out. They can still verify
     * email/phone anytime from Settings → Profile.
     *
     * All new accounts (and any account whose profile is still incomplete) have
     * `verificationGateEnforced == true` and must pass:
     *   1. Email verification (`authEmailVerified == true`)
     *   2. Compulsory profile completion (`ProfileValidator.isProfileComplete(settings)`)
     *   3. Phone verification (Firebase Auth linked phone matching saved number, OR
     *      persisted `phoneVerified == true` matching the normalized saved phone number).
     */
    fun evaluate(
        settings: UserSettings?,
        authEmailVerified: Boolean,
        authPhoneNumber: String?,
        emailVerificationPending: Boolean = false,
        phoneVerificationPending: Boolean = false
    ): VerificationGateDecision {
        val profileComplete = ProfileValidator.isProfileComplete(settings)
        val isLegacyGrandfathered = settings != null &&
            settings.profileCompleted &&
            !settings.verificationGateEnforced &&
            profileComplete

        val savedE164 = VerificationSupport.combineToE164("", settings?.phoneNumber.orEmpty())
            .ifBlank {
                val (dial, local) = VerificationSupport.splitE164(
                    settings?.phoneNumber,
                    settings?.country
                )
                VerificationSupport.combineToE164(dial.dialCode, local)
            }
        val authPhoneE164 = VerificationSupport.combineToE164("", authPhoneNumber.orEmpty())
        val verifiedStoredE164 = VerificationSupport.combineToE164("", settings?.phoneVerifiedNumber.orEmpty())

        val phoneMatchesAuth = authPhoneE164.isNotBlank() &&
            VerificationSupport.isValidE164(authPhoneE164) &&
            (savedE164.isBlank() || authPhoneE164 == savedE164)

        val phoneMatchesStored = settings?.phoneVerified == true &&
            verifiedStoredE164.isNotBlank() &&
            (savedE164.isBlank() || verifiedStoredE164 == savedE164)

        val phoneVerified = phoneMatchesAuth || phoneMatchesStored
        val emailVerified = authEmailVerified

        val effectiveEmailPending = !emailVerified &&
            (emailVerificationPending || settings?.emailVerificationPending == true)
        val effectivePhonePending = !phoneVerified &&
            (phoneVerificationPending || settings?.phoneVerificationPending == true)

        val step = when {
            isLegacyGrandfathered -> VerificationGateStep.READY
            !emailVerified && !effectiveEmailPending -> VerificationGateStep.EMAIL_VERIFICATION
            !profileComplete -> VerificationGateStep.PROFILE_COMPLETION
            !phoneVerified && !effectivePhonePending -> VerificationGateStep.PHONE_VERIFICATION
            else -> VerificationGateStep.READY
        }

        return VerificationGateDecision(
            step = step,
            emailVerified = emailVerified,
            profileComplete = profileComplete,
            phoneVerified = phoneVerified,
            isLegacyGrandfathered = isLegacyGrandfathered,
            emailVerificationPending = effectiveEmailPending,
            phoneVerificationPending = effectivePhonePending
        )
    }
}
