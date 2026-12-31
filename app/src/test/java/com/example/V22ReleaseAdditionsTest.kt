package com.example

import com.example.ai.AiStreamResult
import com.example.ai.AiTextBackend
import com.example.ai.ChatHistoryTurn
import com.example.ai.GeminiAiService
import com.example.data.model.AssistantConfig
import com.example.data.model.Contact
import com.example.data.model.SupportValidation
import com.example.data.remote.GmailScopeSupport
import com.example.scraper.DomainScrapeRow
import com.example.scraper.DomainScrapeStatus
import com.example.worker.AgentSessionMemory
import com.example.worker.OperatorAccountOption
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class V22ReleaseAdditionsTest {

    // --- A) Gmail modify scope tests ---

    @Test
    fun gmailScopeSupport_requestsReadSendAndModifyScopes() {
        assertTrue(GmailScopeSupport.REQUESTED_SCOPES.contains(GmailScopeSupport.SCOPE_GMAIL_READONLY))
        assertTrue(GmailScopeSupport.REQUESTED_SCOPES.contains(GmailScopeSupport.SCOPE_GMAIL_SEND))
        assertTrue(GmailScopeSupport.REQUESTED_SCOPES.contains(GmailScopeSupport.SCOPE_GMAIL_MODIFY))
        assertTrue(GmailScopeSupport.IN_APP_SCOPE_EXPLANATION.contains("gmail.modify"))
    }

    @Test
    fun gmailScopeSupport_detectsModifyScopeAndUpgradeNeed() {
        val readSendOnly = listOf(
            GmailScopeSupport.SCOPE_GMAIL_READONLY,
            GmailScopeSupport.SCOPE_GMAIL_SEND
        )
        assertFalse(GmailScopeSupport.hasModifyScope(readSendOnly))
        assertTrue(GmailScopeSupport.hasCoreReadAndSendScopes(readSendOnly))
        assertTrue(GmailScopeSupport.needsModifyScopeUpgrade(isConnected = true, hasModifyScope = false))
        assertFalse(GmailScopeSupport.needsModifyScopeUpgrade(isConnected = false, hasModifyScope = false))

        val withModify = readSendOnly + GmailScopeSupport.SCOPE_GMAIL_MODIFY
        assertTrue(GmailScopeSupport.hasModifyScope(withModify))
        assertFalse(GmailScopeSupport.needsModifyScopeUpgrade(isConnected = true, hasModifyScope = true))
        assertTrue(GmailScopeSupport.hasModifyScope(listOf("https://mail.google.com/")))
    }

    @Test
    fun gmailScopeSupport_formatsInsufficientScopeAndDeclineErrorsPlainly() {
        assertTrue(GmailScopeSupport.isInsufficientScopeError(403, "Request had insufficient authentication scopes."))
        assertFalse(GmailScopeSupport.isInsufficientScopeError(500, "insufficient scope"))

        val declinedMsg = GmailScopeSupport.formatOAuthFailureMessage("User declined permission")
        assertTrue(declinedMsg.contains("declined", ignoreCase = true))

        val accessDeniedMsg = GmailScopeSupport.formatOAuthFailureMessage("Error 403 access_denied")
        assertTrue(accessDeniedMsg.contains("OAuth consent screen", ignoreCase = true))
        assertTrue(accessDeniedMsg.contains("gmail.modify"))
    }

    // --- B) Gemini AI Service + Local Fallback tests ---

    @Test
    fun geminiAiService_usesGeminiWhenAvailableAndPreservesSessionMemory() = runBlocking {
        val streamedChunks = mutableListOf<String>()
        val fakeBackend = object : AiTextBackend {
            override suspend fun streamText(
                systemInstructionText: String,
                userPrompt: String,
                maxOutputTokens: Int,
                onPartialText: ((String) -> Unit)?
            ): AiStreamResult {
                onPartialText?.invoke("Hello ")
                onPartialText?.invoke("Hello — alpha.shop can fix its missing meta description.")
                return AiStreamResult(
                    text = "Hello — alpha.shop can fix its missing meta description.",
                    modelName = "gemini-4-hydrogen"
                )
            }
        }
        val service = GeminiAiService(backend = fakeBackend, aiEnabled = true)

        val outcome = service.handleChatTurn(
            rawInput = "What should I say to alpha.shop about their issue?",
            activeScoutDraft = null,
            activeScoutStage = null,
            connectedAccounts = listOf(OperatorAccountOption("a1", "me@gmail.com", 0L, 200L)),
            scrapeRows = listOf(
                DomainScrapeRow(
                    input = "alpha.shop",
                    domain = "alpha.shop",
                    status = DomainScrapeStatus.FOUND,
                    emails = listOf("hi@alpha.shop"),
                    detectedIssues = listOf("Missing meta description on homepage")
                )
            ),
            memory = AgentSessionMemory(),
            recentHistory = listOf(ChatHistoryTurn(isUser = true, text = "Analyze alpha.shop")),
            onPartialGeminiText = { streamedChunks.add(it) }
        )

        assertTrue(outcome.usedGemini)
        assertEquals("gemini-4-hydrogen", outcome.modelUsed)
        assertNull(outcome.fallbackReason)
        assertTrue(outcome.turnResult.message.contains("alpha.shop"))
        assertEquals("alpha.shop", outcome.turnResult.nextMemory?.lastDomain)
        assertTrue(streamedChunks.isNotEmpty())
    }

    @Test
    fun geminiAiService_keepsOperatorCommandsDeterministicWithoutCallingGemini() = runBlocking {
        var backendCalled = false
        val fakeBackend = object : AiTextBackend {
            override suspend fun streamText(
                systemInstructionText: String,
                userPrompt: String,
                maxOutputTokens: Int,
                onPartialText: ((String) -> Unit)?
            ): AiStreamResult {
                backendCalled = true
                return AiStreamResult("should not run", "gemini-4-hydrogen")
            }
        }
        val service = GeminiAiService(backend = fakeBackend, aiEnabled = true)

        val outcome = service.handleChatTurn(
            rawInput = "clear notifications",
            activeScoutDraft = null,
            activeScoutStage = null,
            connectedAccounts = emptyList()
        )

        assertFalse(backendCalled)
        assertFalse(outcome.usedGemini)
        assertNotNull(outcome.turnResult.pendingAction)
    }

    @Test
    fun geminiAiService_fallsBackSeamlesslyOnErrorQuotaOrDisabled() = runBlocking {
        val failingBackend = object : AiTextBackend {
            override suspend fun streamText(
                systemInstructionText: String,
                userPrompt: String,
                maxOutputTokens: Int,
                onPartialText: ((String) -> Unit)?
            ): AiStreamResult {
                throw IOException("403 App Check token invalid")
            }
        }
        val service = GeminiAiService(backend = failingBackend, aiEnabled = true)
        val rows = listOf(
            DomainScrapeRow(
                input = "shopone.com",
                domain = "shopone.com",
                status = DomainScrapeStatus.FOUND,
                emails = listOf("owner@shopone.com"),
                detectedIssues = listOf("Missing meta description on homepage")
            ),
            DomainScrapeRow(
                input = "shoptwo.com",
                domain = "shoptwo.com",
                status = DomainScrapeStatus.FOUND,
                emails = listOf("team@shoptwo.com"),
                detectedIssues = listOf("Return/refund policy link not prominent on homepage")
            )
        )

        val chatOutcome = service.handleChatTurn(
            rawInput = "Give me outreach tips for shopone.com",
            activeScoutDraft = null,
            activeScoutStage = null,
            connectedAccounts = listOf(OperatorAccountOption("a1", "me@gmail.com", 0L, 200L)),
            scrapeRows = rows
        )
        assertFalse(chatOutcome.usedGemini)
        assertEquals("Local Fallback", chatOutcome.modelUsed)
        assertNotNull(chatOutcome.fallbackReason)
        assertTrue(chatOutcome.turnResult.message.isNotBlank())

        val email1 = service.personalizeStoreMessage(
            contact = Contact(email = "owner@shopone.com", company = "shopone.com"),
            scrapeRows = rows,
            baseSubject = "Quick note for {{store_name}}",
            baseBodyTemplate = "Hi {{store_name}}, noticed {{store_issue}}.",
            ctaText = "Want a quick 2-minute breakdown?"
        )
        val email2 = service.personalizeStoreMessage(
            contact = Contact(email = "team@shoptwo.com", company = "shoptwo.com"),
            scrapeRows = rows,
            baseSubject = "Quick note for {{store_name}}",
            baseBodyTemplate = "Hi {{store_name}}, noticed {{store_issue}}.",
            ctaText = "Want a quick 2-minute breakdown?"
        )

        assertFalse(email1.usedGemini)
        assertFalse(email2.usedGemini)
        assertNotNull(email1.fallbackReason)
        assertNotEquals(email1.body, email2.body)
        assertFalse(email1.body.contains("{{"))
        assertFalse(email2.body.contains("{{"))
    }

    // --- D) Customer Assistant & Validation tests ---

    @Test
    fun supportValidation_enforcesBoundsMatchingFirestoreRules() {
        assertNotNull(SupportValidation.validateSupportMessage("Hi", "Short msg body here"))
        assertNotNull(SupportValidation.validateSupportMessage("Valid Subject", "Too short"))
        assertNull(SupportValidation.validateSupportMessage("Gmail Archive Help", "Need help granting gmail.modify scope."))

        assertNotNull(SupportValidation.validateAdminRequest("ab", "Valid details with enough characters"))
        assertNotNull(SupportValidation.validateAdminRequest("Valid Title", "123456789"))
        assertNull(SupportValidation.validateAdminRequest("Team Redeem Code", "Please share a 5-seat code for our senders."))
    }

    @Test
    fun assistantConfig_resolvesDefaultsWhenRemoteFieldsBlank() {
        assertTrue(AssistantConfig.DEFAULT.enabled)
        assertTrue(AssistantConfig.DEFAULT.faqs.size >= 4)

        val resolved = SupportValidation.resolveEffectiveConfig(
            AssistantConfig(
                assistantName = "  ",
                greeting = "",
                supportEmail = "",
                supportHours = "",
                enabled = true,
                faqs = emptyList()
            )
        )
        assertEquals(AssistantConfig.DEFAULT.assistantName, resolved.assistantName)
        assertEquals(AssistantConfig.DEFAULT.supportEmail, resolved.supportEmail)
        assertEquals(AssistantConfig.DEFAULT.faqs, resolved.faqs)
    }
}
