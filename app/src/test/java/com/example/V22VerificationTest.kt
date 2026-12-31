package com.example

import com.example.auth.VerificationGate
import com.example.auth.VerificationGateStep
import com.example.auth.VerificationSupport
import com.example.data.model.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V22VerificationTest {

    private fun completeSettings(
        phoneNumber: String = "+15552345678",
        country: String = "United States",
        profileCompleted: Boolean = true,
        verificationGateEnforced: Boolean = true,
        emailVerified: Boolean = false,
        phoneVerified: Boolean = false,
        phoneVerifiedNumber: String = ""
    ): UserSettings = UserSettings(
        displayName = "Alex Morgan",
        email = "alex@example.com",
        profileCompleted = profileCompleted,
        phoneNumber = phoneNumber,
        country = country,
        city = "Austin",
        businessRole = "Founder",
        website = "https://example.com",
        avatarType = "PRESET",
        avatarValue = "portrait_1",
        verificationGateEnforced = verificationGateEnforced,
        emailVerified = emailVerified,
        phoneVerified = phoneVerified,
        phoneVerifiedNumber = phoneVerifiedNumber
    )

    // --- Phone normalization & E.164 validation ---

    @Test
    fun combineToE164_handlesUsUkNigeriaAndAlreadyE164() {
        assertEquals("+15552345678", VerificationSupport.combineToE164("+1", "(555) 234-5678"))
        assertEquals("+447700900123", VerificationSupport.combineToE164("+44", "07700 900123"))
        assertEquals("+2348031234567", VerificationSupport.combineToE164("+234", "0803 123 4567"))
        assertEquals("+447700900123", VerificationSupport.combineToE164("+1", "+44 7700 900123"))
        assertEquals("", VerificationSupport.combineToE164("", "08031234567"))
        assertEquals("", VerificationSupport.combineToE164("+1", "   "))
    }

    @Test
    fun combineToE164_keepsLeadingZeroForDialCodeOne() {
        assertEquals("+10555234567", VerificationSupport.combineToE164("+1", "0555234567"))
    }

    @Test
    fun validatePhoneWithDialCode_andIsValidE164() {
        assertNull(VerificationSupport.validatePhoneWithDialCode("+1", "5552345678"))
        assertNull(VerificationSupport.validatePhoneWithDialCode("+234", "0803 123 4567"))
        assertNotNull(VerificationSupport.validatePhoneWithDialCode("+1", ""))
        assertNotNull(VerificationSupport.validatePhoneWithDialCode("+1", "123"))
        assertTrue(VerificationSupport.isValidE164("+2348031234567"))
        assertFalse(VerificationSupport.isValidE164("2348031234567"))
        assertFalse(VerificationSupport.isValidE164("+01234567"))
        assertFalse(VerificationSupport.isValidE164("+12345"))
    }

    @Test
    fun splitE164_matchesLongestPrefixAndRespectsCanadaVsUs() {
        val (ng, ngLocal) = VerificationSupport.splitE164("+2348031234567", "United States")
        assertEquals("NG", ng.isoCode)
        assertEquals("8031234567", ngLocal)

        val (gb, gbLocal) = VerificationSupport.splitE164("+447700900123")
        assertEquals("GB", gb.isoCode)
        assertEquals("7700900123", gbLocal)

        val (ca, caLocal) = VerificationSupport.splitE164("+14165550199", "Canada")
        assertEquals("CA", ca.isoCode)
        assertEquals("4165550199", caLocal)

        val (us, usLocal) = VerificationSupport.splitE164("+14165550199", "United States")
        assertEquals("US", us.isoCode)
        assertEquals("4165550199", usLocal)

        val (fallback, localOnly) = VerificationSupport.splitE164("0803 123 4567", "Nigeria")
        assertEquals("NG", fallback.isoCode)
        assertEquals("0803 123 4567", localOnly)
    }

    // --- OTP & email action code parsing ---

    @Test
    fun sanitizeOtpInput_handlesTypingCappingAndSmsPaste() {
        assertEquals("", VerificationSupport.sanitizeOtpInput(""))
        assertEquals("123", VerificationSupport.sanitizeOtpInput("12a3"))
        assertEquals("123456", VerificationSupport.sanitizeOtpInput("123456789"))
        assertEquals("123456", VerificationSupport.sanitizeOtpInput("123-456"))
        assertEquals(
            "482913",
            VerificationSupport.sanitizeOtpInput("Your EmailScoutier verification code is 482913. Do not share.")
        )
    }

    @Test
    fun extractEmailActionCode_extractsOobCodeFromRawOrUrl() {
        assertEquals("ABC_123-xyz", VerificationSupport.extractEmailActionCode("ABC_123-xyz"))
        assertEquals(
            "CODE+1/2=",
            VerificationSupport.extractEmailActionCode(
                "https://example.firebaseapp.com/__/auth/action?mode=verifyEmail&oobCode=CODE%2B1%2F2%3D&apiKey=test"
            )
        )
        assertEquals("", VerificationSupport.extractEmailActionCode("   "))
        assertEquals("", VerificationSupport.extractEmailActionCode("https://example.com/no-code-here"))
        assertEquals("", VerificationSupport.extractEmailActionCode("not a valid code"))
    }

    // --- Error detection & plain-English mapping ---

    @Test
    fun isPhoneConfigMissingError_detectsSetupAndShaIssues() {
        assertTrue(VerificationSupport.isPhoneConfigMissingError("ERROR_OPERATION_NOT_ALLOWED"))
        assertTrue(VerificationSupport.isPhoneConfigMissingError("ERROR_APP_NOT_AUTHORIZED"))
        assertTrue(VerificationSupport.isPhoneConfigMissingError("ERROR_INVALID_APP_CREDENTIAL"))
        assertTrue(VerificationSupport.isPhoneConfigMissingError("ERROR_MISSING_CLIENT_IDENTIFIER"))
        assertTrue(VerificationSupport.isPhoneConfigMissingError("ERROR_BILLING_NOT_ENABLED"))
        assertTrue(VerificationSupport.isPhoneConfigMissingError(null, "Missing client identifier / SHA-1"))
        assertFalse(VerificationSupport.isPhoneConfigMissingError("ERROR_INVALID_VERIFICATION_CODE"))
        assertFalse(VerificationSupport.isPhoneConfigMissingError("ERROR_NETWORK_REQUEST_FAILED"))
    }

    @Test
    fun friendlyVerificationErrorForCode_mapsAllCommonCodes() {
        assertTrue(
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_INVALID_VERIFICATION_CODE")
                .contains("incorrect", ignoreCase = true)
        )
        assertTrue(
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_SESSION_EXPIRED")
                .contains("expired", ignoreCase = true)
        )
        assertTrue(
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_EXPIRED_ACTION_CODE")
                .contains("expired", ignoreCase = true)
        )
        assertTrue(
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_INVALID_ACTION_CODE")
                .contains("invalid", ignoreCase = true)
        )
        assertTrue(
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_INVALID_PHONE_NUMBER")
                .contains("phone number", ignoreCase = true)
        )
        assertTrue(
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_TOO_MANY_REQUESTS")
                .contains("Too many", ignoreCase = true)
        )
        assertTrue(
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_QUOTA_EXCEEDED")
                .contains("quota", ignoreCase = true)
        )
        assertTrue(
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_CREDENTIAL_ALREADY_IN_USE")
                .contains("already linked", ignoreCase = true)
        )
        assertTrue(
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_PROVIDER_ALREADY_LINKED")
                .contains("already linked", ignoreCase = true)
        )
        assertTrue(
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_NETWORK_REQUEST_FAILED")
                .contains("internet", ignoreCase = true)
        )
        assertEquals(
            VerificationSupport.PHONE_SETUP_ADMIN_MESSAGE,
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_OPERATION_NOT_ALLOWED")
        )
        assertTrue(
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_BILLING_NOT_ENABLED")
                .contains("Admin setup required", ignoreCase = true)
        )
    }

    @Test
    fun formatCooldown_andMaskingHelpers() {
        assertEquals("Resend in 45s", VerificationSupport.formatCooldown(45))
        assertEquals("Resend in 0s", VerificationSupport.formatCooldown(-3))
        assertEquals("al***@example.com", VerificationSupport.maskEmail("alex@example.com"))
        assertEquals("a@example.com", VerificationSupport.maskEmail("a@example.com"))
        assertEquals("+234••••567", VerificationSupport.maskPhone("+2348031234567"))
        assertEquals("+1234", VerificationSupport.maskPhone("+1234"))
    }

    // --- VerificationGate.evaluate ---

    @Test
    fun gate_grandfathersLegacyCompletedAccount() {
        val legacy = completeSettings(
            profileCompleted = true,
            verificationGateEnforced = false,
            emailVerified = false,
            phoneVerified = false
        )
        val decision = VerificationGate.evaluate(
            settings = legacy,
            authEmailVerified = false,
            authPhoneNumber = null
        )
        assertEquals(VerificationGateStep.READY, decision.step)
        assertTrue(decision.canEnterApp)
        assertTrue(decision.isLegacyGrandfathered)
    }

    @Test
    fun gate_enforcesStepsForIncompleteLegacyAccount() {
        val incompleteLegacy = completeSettings(
            profileCompleted = false,
            verificationGateEnforced = false
        )
        val unverified = VerificationGate.evaluate(
            settings = incompleteLegacy,
            authEmailVerified = false,
            authPhoneNumber = null
        )
        assertEquals(VerificationGateStep.EMAIL_VERIFICATION, unverified.step)
        assertFalse(unverified.isLegacyGrandfathered)

        val emailDone = VerificationGate.evaluate(
            settings = incompleteLegacy,
            authEmailVerified = true,
            authPhoneNumber = null
        )
        assertEquals(VerificationGateStep.PROFILE_COMPLETION, emailDone.step)
    }

    @Test
    fun gate_ordersEmailThenProfileThenPhoneThenReady() {
        val newIncomplete = UserSettings(
            displayName = "New User",
            email = "new@example.com",
            profileCompleted = false,
            verificationGateEnforced = true
        )
        assertEquals(
            VerificationGateStep.EMAIL_VERIFICATION,
            VerificationGate.evaluate(newIncomplete, authEmailVerified = false, authPhoneNumber = null).step
        )
        assertEquals(
            VerificationGateStep.PROFILE_COMPLETION,
            VerificationGate.evaluate(newIncomplete, authEmailVerified = true, authPhoneNumber = null).step
        )

        val newComplete = completeSettings(
            verificationGateEnforced = true,
            phoneNumber = "+2348031234567",
            country = "Nigeria",
            phoneVerified = false
        )
        assertEquals(
            VerificationGateStep.PHONE_VERIFICATION,
            VerificationGate.evaluate(newComplete, authEmailVerified = true, authPhoneNumber = null).step
        )

        val readyByAuthPhone = VerificationGate.evaluate(
            settings = newComplete,
            authEmailVerified = true,
            authPhoneNumber = "+2348031234567"
        )
        assertEquals(VerificationGateStep.READY, readyByAuthPhone.step)
        assertTrue(readyByAuthPhone.phoneVerified)
    }

    @Test
    fun gate_allowsStoredMatchingPhone_andBlocksChangedPhone() {
        val matchingStored = completeSettings(
            phoneNumber = "+44 7700 900123",
            country = "United Kingdom",
            verificationGateEnforced = true,
            phoneVerified = true,
            phoneVerifiedNumber = "+447700900123"
        )
        val ok = VerificationGate.evaluate(matchingStored, authEmailVerified = true, authPhoneNumber = null)
        assertEquals(VerificationGateStep.READY, ok.step)
        assertTrue(ok.phoneVerified)

        val changedPhone = matchingStored.copy(phoneNumber = "+447700900999")
        val blocked = VerificationGate.evaluate(changedPhone, authEmailVerified = true, authPhoneNumber = null)
        assertEquals(VerificationGateStep.PHONE_VERIFICATION, blocked.step)
        assertFalse(blocked.phoneVerified)
    }

    @Test
    fun gate_neverTreatsBlankStoredPhoneAsVerified() {
        val blankPhones = completeSettings(
            phoneNumber = "",
            profileCompleted = true,
            verificationGateEnforced = true,
            phoneVerified = true,
            phoneVerifiedNumber = ""
        )
        val decision = VerificationGate.evaluate(blankPhones, authEmailVerified = true, authPhoneNumber = null)
        assertFalse(decision.phoneVerified)
        assertFalse(decision.canEnterApp)
    }
}
