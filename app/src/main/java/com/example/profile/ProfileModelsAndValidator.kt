package com.example.profile

import com.example.data.model.UserSettings
import java.util.Locale

enum class AvatarType(val key: String) {
    PHOTO("PHOTO"),
    PRESET("PRESET"),
    INITIALS("INITIALS");

    companion object {
        fun fromRaw(raw: String?): AvatarType? {
            val clean = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()
            return entries.firstOrNull { it.key == clean }
        }
    }
}

enum class PresetAvatarStyle {
    PORTRAIT_1,
    PORTRAIT_2,
    PORTRAIT_3,
    ICON_ROCKET,
    ICON_GROWTH,
    ICON_MAIL,
    ICON_SPARK,
    ICON_CREATIVE,
    ICON_SHIELD
}

data class PresetAvatarOption(
    val id: String,
    val label: String,
    val style: PresetAvatarStyle,
    val startColorHex: Long,
    val endColorHex: Long
)

data class InitialsAvatarOption(
    val id: String,
    val label: String,
    val startColorHex: Long,
    val endColorHex: Long
)

object AvatarCatalog {

    const val MAX_PHOTO_DATA_URI_LENGTH = 75_000

    val PRESET_AVATARS: List<PresetAvatarOption> = listOf(
        PresetAvatarOption("portrait_1", "Founder", PresetAvatarStyle.PORTRAIT_1, 0xFF0F766E, 0xFF1E3A8A),
        PresetAvatarOption("portrait_2", "Builder", PresetAvatarStyle.PORTRAIT_2, 0xFF2563EB, 0xFF334155),
        PresetAvatarOption("portrait_3", "Director", PresetAvatarStyle.PORTRAIT_3, 0xFF7C3AED, 0xFF0D9488),
        PresetAvatarOption("icon_rocket", "Launch", PresetAvatarStyle.ICON_ROCKET, 0xFF2563EB, 0xFF4F46E5),
        PresetAvatarOption("icon_growth", "Growth", PresetAvatarStyle.ICON_GROWTH, 0xFF059669, 0xFF0284C7),
        PresetAvatarOption("icon_mail", "Outreach", PresetAvatarStyle.ICON_MAIL, 0xFF0EA5E9, 0xFF6366F1),
        PresetAvatarOption("icon_spark", "Strategist", PresetAvatarStyle.ICON_SPARK, 0xFF7C3AED, 0xFFEC4899),
        PresetAvatarOption("icon_creative", "Creative", PresetAvatarStyle.ICON_CREATIVE, 0xFFD97706, 0xFFDC2626),
        PresetAvatarOption("icon_shield", "Executive", PresetAvatarStyle.ICON_SHIELD, 0xFF0F172A, 0xFF3B82F6)
    )

    val INITIALS_GRADIENTS: List<InitialsAvatarOption> = listOf(
        InitialsAvatarOption("initials_cobalt", "Cobalt", 0xFF2563EB, 0xFF4F46E5),
        InitialsAvatarOption("initials_emerald", "Emerald", 0xFF059669, 0xFF0D9488),
        InitialsAvatarOption("initials_violet", "Violet", 0xFF7C3AED, 0xFFDB2777),
        InitialsAvatarOption("initials_amber", "Sunset", 0xFFD97706, 0xFFEA580C),
        InitialsAvatarOption("initials_ocean", "Ocean", 0xFF0284C7, 0xFF1D4ED8),
        PresetAvatarHelper.slateGradient()
    )

    val VALID_PRESET_IDS: Set<String> = PRESET_AVATARS.map { it.id }.toSet()
    val VALID_INITIALS_IDS: Set<String> = INITIALS_GRADIENTS.map { it.id }.toSet()

    fun findPreset(id: String?): PresetAvatarOption? {
        if (id.isNullOrBlank()) return null
        return PRESET_AVATARS.firstOrNull { it.id == id.trim() }
    }

    fun findInitials(id: String?): InitialsAvatarOption? {
        if (id.isNullOrBlank()) return null
        return INITIALS_GRADIENTS.firstOrNull { it.id == id.trim() }
    }

    fun computeInitials(fullName: String, fallbackEmail: String = ""): String {
        val parts = fullName.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        val chars = when {
            parts.size >= 2 -> "${parts.first().first()}${parts.last().first()}"
            parts.size == 1 -> parts.first().take(2)
            fallbackEmail.isNotBlank() -> fallbackEmail.substringBefore('@').take(2)
            else -> "ES"
        }
        return chars.uppercase(Locale.ROOT)
    }

    fun isValidAvatarSelection(typeRaw: String?, value: String?): Boolean {
        val type = AvatarType.fromRaw(typeRaw) ?: return false
        val clean = value?.trim().orEmpty()
        if (clean.isBlank()) return false
        return when (type) {
            AvatarType.PRESET -> clean in VALID_PRESET_IDS
            AvatarType.INITIALS -> clean in VALID_INITIALS_IDS
            AvatarType.PHOTO -> (clean.startsWith("data:image/") && clean.length <= MAX_PHOTO_DATA_URI_LENGTH) ||
                clean.startsWith("https://") ||
                clean.startsWith("http://") ||
                clean.startsWith("content://")
        }
    }
}

private object PresetAvatarHelper {
    fun slateGradient() = InitialsAvatarOption("initials_midnight", "Midnight", 0xFF0F172A, 0xFF3B82F6)
}

data class UserProfileForm(
    val fullName: String = "",
    val phoneNumber: String = "",
    val country: String = "",
    val city: String = "",
    val businessRole: String = "",
    val website: String = "",
    val avatarType: String = "",
    val avatarValue: String = ""
)

data class ProfileValidationErrors(
    val avatarError: String? = null,
    val fullNameError: String? = null,
    val phoneError: String? = null,
    val countryError: String? = null,
    val cityError: String? = null,
    val businessRoleError: String? = null,
    val websiteError: String? = null
) {
    val isValid: Boolean
        get() = avatarError == null &&
            fullNameError == null &&
            phoneError == null &&
            countryError == null &&
            cityError == null &&
            businessRoleError == null &&
            websiteError == null

    val summaryMessage: String?
        get() = listOfNotNull(
            avatarError,
            fullNameError,
            phoneError,
            countryError,
            cityError,
            businessRoleError,
            websiteError
        ).firstOrNull()
}

object ProfileValidator {

    val POPULAR_COUNTRIES: List<String> = listOf(
        "United States", "United Kingdom", "Canada", "Nigeria", "Ghana", "South Africa",
        "Kenya", "Germany", "France", "Netherlands", "Spain", "Italy", "India",
        "Pakistan", "Bangladesh", "Philippines", "Singapore", "Australia", "New Zealand",
        "UAE", "Saudi Arabia", "Brazil", "Mexico", "Ireland", "Sweden", "Poland"
    )

    val ROLE_SUGGESTIONS: List<String> = listOf(
        "Founder / CEO",
        "Agency Owner",
        "Sales / Outreach",
        "Marketing Director",
        "E-commerce Specialist",
        "Freelancer / Consultant"
    )

    private val PHONE_ALLOWED_CHARS_REGEX = Regex("^[+0-9()\\-\\s.]+$")
    private val WEBSITE_REGEX = Regex(
        "^(https?://)?([a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,}(/.*)?$"
    )

    fun validate(form: UserProfileForm): ProfileValidationErrors {
        val fullName = form.fullName.trim()
        val phone = form.phoneNumber.trim()
        val country = form.country.trim()
        val city = form.city.trim()
        val role = form.businessRole.trim()
        val website = form.website.trim()

        val avatarErr = if (!AvatarCatalog.isValidAvatarSelection(form.avatarType, form.avatarValue)) {
            "Choose a built-in avatar, initials style, or upload your own picture."
        } else null

        val nameErr = when {
            fullName.isBlank() -> "Full name is required."
            fullName.length < 2 -> "Enter your full name (at least 2 characters)."
            fullName.length > 100 -> "Full name must be 100 characters or fewer."
            else -> null
        }

        val digitCount = phone.count { it.isDigit() }
        val phoneErr = when {
            phone.isBlank() -> "Phone number is required."
            !PHONE_ALLOWED_CHARS_REGEX.matches(phone) -> "Enter a valid phone number (digits, +, spaces, or dashes)."
            digitCount !in 7..15 -> "Phone number must contain between 7 and 15 digits."
            else -> null
        }

        val countryErr = when {
            country.isBlank() -> "Country is required."
            country.length < 2 -> "Enter a valid country name."
            country.length > 80 -> "Country must be 80 characters or fewer."
            else -> null
        }

        val cityErr = when {
            city.isBlank() -> "City is required."
            city.length < 2 -> "Enter a valid city name."
            city.length > 80 -> "City must be 80 characters or fewer."
            else -> null
        }

        val roleErr = when {
            role.isBlank() -> "Business or role is required."
            role.length < 2 -> "Enter your business name or role (at least 2 characters)."
            role.length > 120 -> "Business/role must be 120 characters or fewer."
            else -> null
        }

        val websiteErr = when {
            website.isBlank() -> null
            website.length > 240 -> "Website URL must be 240 characters or fewer."
            website.contains(' ') -> "Website URL cannot contain spaces."
            !WEBSITE_REGEX.matches(website) -> "Enter a valid website (e.g., https://yourstore.com)."
            else -> null
        }

        return ProfileValidationErrors(
            avatarError = avatarErr,
            fullNameError = nameErr,
            phoneError = phoneErr,
            countryError = countryErr,
            cityError = cityErr,
            businessRoleError = roleErr,
            websiteError = websiteErr
        )
    }

    fun isProfileComplete(settings: UserSettings?): Boolean {
        if (settings == null || !settings.profileCompleted) return false
        val form = formFromSettings(settings)
        return validate(form).isValid
    }

    fun formFromSettings(settings: UserSettings?, fallbackDisplayName: String = ""): UserProfileForm {
        val rawName = settings?.displayName?.trim().orEmpty()
        val resolvedName = if (rawName.equals("Workspace User", ignoreCase = true) || rawName.isBlank()) {
            fallbackDisplayName.takeUnless { it.equals("Workspace User", ignoreCase = true) }.orEmpty()
        } else {
            rawName
        }
        return UserProfileForm(
            fullName = resolvedName,
            phoneNumber = settings?.phoneNumber.orEmpty(),
            country = settings?.country.orEmpty(),
            city = settings?.city.orEmpty(),
            businessRole = settings?.businessRole.orEmpty(),
            website = settings?.website.orEmpty(),
            avatarType = settings?.avatarType.orEmpty(),
            avatarValue = settings?.avatarValue.orEmpty()
        )
    }

    fun normalizeWebsite(raw: String): String {
        val clean = raw.trim()
        if (clean.isBlank()) return ""
        return if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            clean
        } else {
            "https://$clean"
        }
    }
}
