package com.example

import com.example.data.local.HistoryClearState
import com.example.data.model.UserSettings
import com.example.profile.AvatarCatalog
import com.example.profile.AvatarType
import com.example.profile.ProfileValidator
import com.example.profile.UserProfileForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V22ProfileAndOverviewTest {

    // --- Workspace Overview Clear State Tests ---

    @Test
    fun overviewJobsClear_hidesOnlyOverviewJobsBeforeTimestampAndLeavesOtherHistoryUntouched() {
        val state = HistoryClearState(
            recentAnalysisClearedAtMs = 0L,
            activityClearedAtMs = 0L,
            localResetAtMs = 0L,
            overviewJobsClearedAtMs = 1_000_000L
        )
        // Jobs updated before clear are hidden in Workspace Overview
        assertFalse(state.isVisibleInWorkspaceOverview(999_999L))
        // Jobs updated after clear appear in Workspace Overview
        assertTrue(state.isVisibleInWorkspaceOverview(1_000_001L))
        // Local pending writes (null timestamp) stay visible
        assertTrue(state.isVisibleInWorkspaceOverview(null))
        // Total history/contacts/campaigns (localResetAtMs) remain completely visible
        assertTrue(state.isVisibleAfterLocalReset(500_000L))
        assertEquals(0L, state.activityClearedAtMs)
        assertEquals(0L, state.recentAnalysisClearedAtMs)
    }

    // --- Compulsory Profile Completion Validation & Gating Tests ---

    private fun validForm(
        avatarType: String = AvatarType.PRESET.key,
        avatarValue: String = "portrait_1",
        website: String = ""
    ) = UserProfileForm(
        fullName = "Sam Adeleke",
        phoneNumber = "+234 803 555 1234",
        country = "Nigeria",
        city = "Lagos",
        businessRole = "Founder / CEO",
        website = website,
        avatarType = avatarType,
        avatarValue = avatarValue
    )

    @Test
    fun profileValidation_acceptsValidBuiltInAvatarInitialsAndPhotoWithoutWebsite() {
        assertTrue(ProfileValidator.validate(validForm(AvatarType.PRESET.key, "portrait_1")).isValid)
        assertTrue(ProfileValidator.validate(validForm(AvatarType.PRESET.key, "icon_rocket")).isValid)
        assertTrue(ProfileValidator.validate(validForm(AvatarType.INITIALS.key, "initials_cobalt")).isValid)
        assertTrue(ProfileValidator.validate(validForm(AvatarType.PHOTO.key, "data:image/jpeg;base64,/9j/4AAQ")).isValid)
        assertTrue(ProfileValidator.validate(validForm(website = "emailscoutier.web.app")).isValid)
        assertTrue(ProfileValidator.validate(validForm(website = "https://emailscoutier.web.app")).isValid)
    }

    @Test
    fun profileValidation_blocksMissingAvatarAndEveryRequiredField() {
        val emptyErrors = ProfileValidator.validate(UserProfileForm())
        assertFalse(emptyErrors.isValid)
        assertNotNull(emptyErrors.avatarError)
        assertNotNull(emptyErrors.fullNameError)
        assertNotNull(emptyErrors.phoneError)
        assertNotNull(emptyErrors.countryError)
        assertNotNull(emptyErrors.cityError)
        assertNotNull(emptyErrors.businessRoleError)
        assertNull(emptyErrors.websiteError) // website is optional!
    }

    @Test
    fun profileValidation_rejectsInvalidPhoneWebsiteAndUnknownAvatar() {
        val badPhone = ProfileValidator.validate(validForm().copy(phoneNumber = "12345"))
        assertNotNull(badPhone.phoneError)

        val badPhoneChars = ProfileValidator.validate(validForm().copy(phoneNumber = "abc-555-1234"))
        assertNotNull(badPhoneChars.phoneError)

        val badWebsite = ProfileValidator.validate(validForm(website = "not a url"))
        assertNotNull(badWebsite.websiteError)

        val badPreset = ProfileValidator.validate(validForm(AvatarType.PRESET.key, "nonexistent_avatar"))
        assertNotNull(badPreset.avatarError)

        val badInitials = ProfileValidator.validate(validForm(AvatarType.INITIALS.key, "unknown_gradient"))
        assertNotNull(badInitials.avatarError)

        val oversizedPhoto = "data:image/jpeg;base64," + "A".repeat(AvatarCatalog.MAX_PHOTO_DATA_URI_LENGTH + 10)
        assertFalse(AvatarCatalog.isValidAvatarSelection(AvatarType.PHOTO.key, oversizedPhoto))
    }

    @Test
    fun profileCompletionGate_blocksNullOrIncompleteSettingsAndAllowsCompleteSettings() {
        assertFalse(ProfileValidator.isProfileComplete(null))

        val incompleteFlagFalse = UserSettings(
            displayName = "Sam Adeleke",
            phoneNumber = "+234 803 555 1234",
            country = "Nigeria",
            city = "Lagos",
            businessRole = "Founder",
            avatarType = "PRESET",
            avatarValue = "portrait_1",
            profileCompleted = false
        )
        assertFalse(ProfileValidator.isProfileComplete(incompleteFlagFalse))

        val missingAvatar = incompleteFlagFalse.copy(profileCompleted = true, avatarType = "", avatarValue = "")
        assertFalse(ProfileValidator.isProfileComplete(missingAvatar))

        val missingCity = incompleteFlagFalse.copy(profileCompleted = true, city = "")
        assertFalse(ProfileValidator.isProfileComplete(missingCity))

        val complete = incompleteFlagFalse.copy(profileCompleted = true)
        assertTrue(ProfileValidator.isProfileComplete(complete))
    }

    // --- Avatar Catalog & Initials Generation Tests ---

    @Test
    fun avatarCatalog_hasDiversePresetsGradientsAndCorrectInitials() {
        assertTrue("Expected at least 6 built-in avatars", AvatarCatalog.PRESET_AVATARS.size >= 6)
        assertTrue("Expected at least 4 initials gradients", AvatarCatalog.INITIALS_GRADIENTS.size >= 4)
        assertEquals(AvatarCatalog.PRESET_AVATARS.size, AvatarCatalog.VALID_PRESET_IDS.size)
        assertEquals(AvatarCatalog.INITIALS_GRADIENTS.size, AvatarCatalog.VALID_INITIALS_IDS.size)

        assertEquals("SA", AvatarCatalog.computeInitials("Sam Adeleke"))
        assertEquals("ML", AvatarCatalog.computeInitials("Maya Lin Brooks".replace(" Brooks", "")))
        assertEquals("MB", AvatarCatalog.computeInitials("Maya Lin Brooks"))
        assertEquals("AL", AvatarCatalog.computeInitials("Alice"))
        assertEquals("EX", AvatarCatalog.computeInitials("", "explorer@gmail.com"))
    }
}
