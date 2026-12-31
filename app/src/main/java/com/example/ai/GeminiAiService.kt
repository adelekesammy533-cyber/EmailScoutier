package com.example.ai

import android.util.Log
import com.example.data.model.Contact
import com.example.scraper.DomainScrapeRow
import com.example.worker.AgentOperatorEngine
import com.example.worker.AgentSessionMemory
import com.example.worker.OperatorAccountOption
import com.example.worker.OperatorTurnResult
import com.example.worker.ScoutCampaignPlan
import com.example.worker.ScoutDraftStage
import com.example.worker.StorePersonalizer
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.util.Locale

data class ChatHistoryTurn(
    val isUser: Boolean,
    val text: String
)

data class ChatAiOutcome(
    val turnResult: OperatorTurnResult,
    val usedGemini: Boolean,
    val modelUsed: String,
    val fallbackReason: String? = null
)

data class PersonalizedStoreEmailOutcome(
    val subject: String,
    val body: String,
    val usedGemini: Boolean,
    val modelUsed: String,
    val fallbackReason: String? = null
)

interface AiTextBackend {
    suspend fun streamText(
        systemInstructionText: String,
        userPrompt: String,
        maxOutputTokens: Int = 1024,
        onPartialText: ((String) -> Unit)? = null
    ): AiStreamResult
}

data class AiStreamResult(
    val text: String,
    val modelName: String
)

class FirebaseAiTextBackend : AiTextBackend {
    companion object {
        private const val TAG = "FirebaseAiBackend"
        const val PRIMARY_MODEL = "gemini-4-hydrogen"
        const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )

        fun isTransientAiFailure(e: Exception): Boolean {
            if (e is RequestTimeoutException || e is QuotaExceededException) {
                return true
            }
            if (e is ServerException) {
                val message = e.message.orEmpty().lowercase(Locale.ROOT)
                if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                    return false
                }
                return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                    TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
            }
            return false
        }
    }

    private fun buildModel(
        modelName: String,
        thinkingLevel: ThinkingLevel,
        systemInstructionText: String,
        maxOutputTokens: Int
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            this.maxOutputTokens = maxOutputTokens
            thinkingConfig = thinkingConfig {
                this.thinkingLevel = thinkingLevel
            }
        },
        systemInstruction = content {
            text(systemInstructionText)
        }
    )

    override suspend fun streamText(
        systemInstructionText: String,
        userPrompt: String,
        maxOutputTokens: Int,
        onPartialText: ((String) -> Unit)?
    ): AiStreamResult {
        val primary by lazy {
            buildModel(PRIMARY_MODEL, ThinkingLevel.LOW, systemInstructionText, maxOutputTokens)
        }
        val fallback by lazy {
            buildModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemInstructionText, maxOutputTokens)
        }

        suspend fun runStream(model: GenerativeModel, timeoutMs: Long): String = withTimeout(timeoutMs) {
            val sb = StringBuilder()
            model.generateContentStream(userPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    sb.append(delta)
                    onPartialText?.invoke(sb.toString())
                }
            }
            sb.toString().trim()
        }

        return try {
            val text = runStream(primary, PRIMARY_TIMEOUT_MS)
            AiStreamResult(text = text, modelName = PRIMARY_MODEL)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to $FALLBACK_MODEL", e)
            val text = runStream(fallback, FALLBACK_TIMEOUT_MS)
            AiStreamResult(text = text, modelName = FALLBACK_MODEL)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model transient failure; failing over to $FALLBACK_MODEL", e)
            val text = runStream(fallback, FALLBACK_TIMEOUT_MS)
            AiStreamResult(text = text, modelName = FALLBACK_MODEL)
        }
    }
}

class GeminiAiService(
    private val backend: AiTextBackend = FirebaseAiTextBackend(),
    private val aiEnabled: Boolean = true
) {
    companion object {
        private const val TAG = "GeminiAiService"
        private val DOMAIN_REGEX = Regex(
            """(?:https?://)?(?:www\.)?([a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+)""",
            RegexOption.IGNORE_CASE
        )

        private fun safeLogE(msg: String, tr: Throwable) {
            runCatching { Log.e(TAG, msg, tr) }
        }

        fun humanizeFailureReason(e: Throwable): String {
            val raw = e.message.orEmpty().lowercase(Locale.ROOT)
            return when {
                "app check" in raw || "403" in raw || "permission" in raw ->
                    "Firebase AI Logic / App Check not enabled in Firebase Console yet; replied with Local Engine."
                "quota" in raw || "429" in raw || "resource_exhausted" in raw ->
                    "Gemini quota limit reached; switched to Local Engine."
                "timeout" in raw || "unavailable" in raw || "network" in raw || "unknownhost" in raw ->
                    "Gemini unreachable/offline; replied with Local Engine."
                else -> "Gemini unavailable right now; replied seamlessly with Local Engine."
            }
        }
    }

    suspend fun handleChatTurn(
        rawInput: String,
        activeScoutDraft: ScoutCampaignPlan?,
        activeScoutStage: ScoutDraftStage?,
        connectedAccounts: List<OperatorAccountOption>,
        defaultListId: String = "ALL_ACTIVE",
        defaultListName: String = "All Active Contacts",
        syncedUnreadCount: Int? = null,
        syncedRepliesCount: Int? = null,
        scrapeRows: List<DomainScrapeRow> = emptyList(),
        contacts: List<Contact> = emptyList(),
        memory: AgentSessionMemory = AgentSessionMemory(),
        recentHistory: List<ChatHistoryTurn> = emptyList(),
        onPartialGeminiText: ((String) -> Unit)? = null
    ): ChatAiOutcome {
        val localResult = AgentOperatorEngine.handleCommand(
            rawInput = rawInput,
            activeScoutDraft = activeScoutDraft,
            activeScoutStage = activeScoutStage,
            connectedAccounts = connectedAccounts,
            defaultListId = defaultListId,
            defaultListName = defaultListName,
            syncedUnreadCount = syncedUnreadCount,
            syncedRepliesCount = syncedRepliesCount,
            scrapeRows = scrapeRows,
            contacts = contacts,
            memory = memory
        )

        // Preserve deterministic operator confirmation / navigation / active Scout flow directly.
        if (!shouldEnhanceWithGemini(rawInput, activeScoutDraft, localResult)) {
            return ChatAiOutcome(
                turnResult = localResult,
                usedGemini = false,
                modelUsed = "Local Operator"
            )
        }

        if (!aiEnabled) {
            return ChatAiOutcome(
                turnResult = localResult,
                usedGemini = false,
                modelUsed = "Local Fallback",
                fallbackReason = "Gemini disabled; replied with Local Engine."
            )
        }

        val trimmed = rawInput.trim()
        val mentionedDomain = DOMAIN_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
        val effectiveDomain = mentionedDomain ?: memory.lastDomain
        val nextMemory = (localResult.nextMemory ?: memory).copy(
            lastDomain = effectiveDomain,
            turnCount = memory.turnCount + 1
        )

        val systemPrompt = buildChatSystemPrompt(
            connectedAccounts = connectedAccounts,
            contactsCount = contacts.size,
            scrapeRows = scrapeRows,
            contacts = contacts,
            focusDomain = effectiveDomain,
            memory = memory
        )
        val userPrompt = buildChatUserPrompt(
            rawInput = trimmed,
            recentHistory = recentHistory,
            memory = memory
        )

        return try {
            val aiResult = backend.streamText(
                systemInstructionText = systemPrompt,
                userPrompt = userPrompt,
                maxOutputTokens = 1024,
                onPartialText = onPartialGeminiText
            )
            val generated = aiResult.text.trim()
            if (generated.isBlank()) {
                ChatAiOutcome(
                    turnResult = localResult,
                    usedGemini = false,
                    modelUsed = "Local Fallback",
                    fallbackReason = "Gemini returned empty text; replied with Local Engine."
                )
            } else {
                val updatedMem = nextMemory.copy(
                    lastDraftText = if (generated.contains("Subject:", ignoreCase = true) || generated.contains("Hi ", ignoreCase = true)) {
                        generated
                    } else {
                        nextMemory.lastDraftText
                    },
                    lastTopic = "gemini_chat"
                )
                ChatAiOutcome(
                    turnResult = localResult.copy(
                        title = "Gemini AI Assistant",
                        message = generated,
                        nextMemory = updatedMem,
                        auditAction = "Gemini chat reply"
                    ),
                    usedGemini = true,
                    modelUsed = aiResult.modelName
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogE("Gemini chat inference failed; falling back to local conversational engine", e)
            ChatAiOutcome(
                turnResult = localResult,
                usedGemini = false,
                modelUsed = "Local Fallback",
                fallbackReason = humanizeFailureReason(e)
            )
        }
    }

    suspend fun personalizeStoreMessage(
        contact: Contact,
        scrapeRows: List<DomainScrapeRow>,
        baseSubject: String,
        baseBodyTemplate: String,
        ctaText: String,
        unsubscribeFooterEnabled: Boolean = false,
        unsubscribeFooterText: String = ""
    ): PersonalizedStoreEmailOutcome {
        val fallbackSubject = StorePersonalizer.renderTemplate(
            baseSubject.ifBlank { "Quick idea for {{store_name}}" },
            contact,
            scrapeRows
        )
        val fallbackBody = StorePersonalizer.composeFullPreviewBody(
            bodyTemplate = baseBodyTemplate.ifBlank { StorePersonalizer.DEFAULT_BODY_TEMPLATE },
            ctaText = ctaText,
            contact = contact,
            scrapeRows = scrapeRows,
            unsubscribeFooterEnabled = unsubscribeFooterEnabled,
            unsubscribeFooterText = unsubscribeFooterText
        )

        if (!aiEnabled) {
            return PersonalizedStoreEmailOutcome(
                subject = fallbackSubject,
                body = fallbackBody,
                usedGemini = false,
                modelUsed = "Local Personalizer",
                fallbackReason = "Gemini disabled; personalized locally using store diagnostics."
            )
        }

        val fields = StorePersonalizer.buildFields(contact, scrapeRows)
        val systemPrompt = """
            You write short, respectful, high-converting cold outreach emails for e-commerce store owners.
            Never use spam-trigger hype (urgent, act now, free money, guaranteed) or raw {{placeholders}}.
            Every store MUST get a unique angle tied directly to its specific issue and error.
            Respond strictly in this two-part format:
            SUBJECT: <concise 3-7 word subject mentioning store name or domain>
            BODY:
            <personalized body under 115 words>
        """.trimIndent()

        val userPrompt = buildString {
            appendLine("Store name: ${fields.storeName}")
            appendLine("Website/Domain: ${fields.website}")
            appendLine("Recipient name: ${contact.firstName.ifBlank { "Store Team" }} (${contact.email})")
            appendLine("Specific store issue: ${fields.storeIssue}")
            appendLine("Specific error/gap observed: ${fields.errorSeen}")
            appendLine("Growth blocker caused: ${fields.growthBlocker}")
            appendLine("Actionable opportunity: ${fields.opportunity}")
            appendLine("Tags: ${contact.tags.joinToString(", ").ifBlank { "none" }}")
            appendLine("Preferred CTA to end with: ${ctaText.ifBlank { StorePersonalizer.DEFAULT_CTA_TEXT }}")
        }

        return try {
            val res = backend.streamText(
                systemInstructionText = systemPrompt,
                userPrompt = userPrompt,
                maxOutputTokens = 768
            )
            val parsed = parsePersonalizedResponse(res.text, fallbackSubject, fallbackBody)
            val resolvedCta = StorePersonalizer.renderTemplate(
                ctaText.ifBlank { StorePersonalizer.DEFAULT_CTA_TEXT },
                contact,
                scrapeRows
            )
            val withCta = StorePersonalizer.appendCta(parsed.second, resolvedCta)
            val finalBody = if (unsubscribeFooterEnabled && unsubscribeFooterText.isNotBlank()) {
                "$withCta\n\n---\n${unsubscribeFooterText.trim()}"
            } else {
                withCta
            }
            PersonalizedStoreEmailOutcome(
                subject = parsed.first,
                body = finalBody,
                usedGemini = true,
                modelUsed = res.modelName
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogE("Gemini personalization failed; using local StorePersonalizer", e)
            PersonalizedStoreEmailOutcome(
                subject = fallbackSubject,
                body = fallbackBody,
                usedGemini = false,
                modelUsed = "Local Fallback",
                fallbackReason = humanizeFailureReason(e)
            )
        }
    }

    private fun shouldEnhanceWithGemini(
        rawInput: String,
        activeScoutDraft: ScoutCampaignPlan?,
        localResult: OperatorTurnResult
    ): Boolean {
        if (activeScoutDraft != null) return false
        if (localResult.pendingAction != null || localResult.navigateImmediately != null) return false
        if (localResult.showAccountSelector || localResult.showQuotaChoices || localResult.showPlanActions) return false
        val lower = rawInput.trim().lowercase(Locale.ROOT)
        if (lower in setOf("help", "menu", "what can you do", "ok", "okay", "thanks", "thank you")) {
            return false
        }
        return true
    }

    private fun buildChatSystemPrompt(
        connectedAccounts: List<OperatorAccountOption>,
        contactsCount: Int,
        scrapeRows: List<DomainScrapeRow>,
        contacts: List<Contact>,
        focusDomain: String?,
        memory: AgentSessionMemory
    ): String = buildString {
        appendLine("You are the EmailScoutier AI Assistant inside an Android outreach app.")
        appendLine("Be conversational, helpful, concise, and practical. Keep all context from the session.")
        appendLine("Note: You do not execute sending, clearing, or deleting yourself — app operator commands like \"scout 1000\", \"scrape domain.com\", \"clear activity\", and \"export contacts\" handle those with user confirmation.")
        appendLine("Workspace stats: ${connectedAccounts.size} connected Gmail account(s), $contactsCount contact(s), ${scrapeRows.size} scanned store row(s).")
        if (!focusDomain.isNullOrBlank()) {
            val contact = contacts.firstOrNull {
                it.email.contains(focusDomain, ignoreCase = true) ||
                    it.company.contains(focusDomain.substringBefore('.'), ignoreCase = true)
            } ?: Contact(email = "team@$focusDomain", company = focusDomain)
            val fields = StorePersonalizer.buildFields(contact, scrapeRows)
            appendLine("Active store context ($focusDomain):")
            appendLine("- Store name: ${fields.storeName}")
            appendLine("- Store issue: ${fields.storeIssue}")
            appendLine("- Error seen: ${fields.errorSeen}")
            appendLine("- Growth blocker: ${fields.growthBlocker}")
            appendLine("- Opportunity: ${fields.opportunity}")
        } else if (scrapeRows.isNotEmpty()) {
            appendLine("Recently scanned stores (tailor advice uniquely per store, never generic copy-paste):")
            scrapeRows.take(5).forEach { row ->
                val c = Contact(email = row.emails.firstOrNull() ?: "team@${row.domain}", company = row.domain)
                val f = StorePersonalizer.buildFields(c, scrapeRows)
                appendLine("- ${row.domain}: issue=${f.storeIssue}; error=${f.errorSeen}; opportunity=${f.opportunity}")
            }
        }
        if (!memory.lastDraftText.isNullOrBlank()) {
            appendLine("Previous draft in session:")
            appendLine(memory.lastDraftText.take(600))
        }
    }

    private fun buildChatUserPrompt(
        rawInput: String,
        recentHistory: List<ChatHistoryTurn>,
        memory: AgentSessionMemory
    ): String = buildString {
        if (recentHistory.isNotEmpty()) {
            appendLine("Conversation so far:")
            recentHistory.takeLast(6).forEach { turn ->
                val role = if (turn.isUser) "User" else "Assistant"
                appendLine("$role: ${turn.text.take(400)}")
            }
            appendLine()
        }
        if (!memory.lastDomain.isNullOrBlank()) {
            appendLine("Session domain memory: ${memory.lastDomain}")
        }
        append("Current user message: $rawInput")
    }

    private fun parsePersonalizedResponse(
        raw: String,
        fallbackSubject: String,
        fallbackBody: String
    ): Pair<String, String> {
        val clean = raw.trim()
        if (clean.isBlank()) return fallbackSubject to fallbackBody
        val lines = clean.lines()
        val subjectLine = lines.firstOrNull { it.trim().startsWith("SUBJECT:", ignoreCase = true) }
            ?.substringAfter(":", "")
            ?.trim()
            ?.take(180)
            ?.ifBlank { null }
            ?: fallbackSubject

        val bodyMarkerIndex = lines.indexOfFirst { it.trim().startsWith("BODY:", ignoreCase = true) }
        val extractedBody = if (bodyMarkerIndex >= 0) {
            val afterLabel = lines[bodyMarkerIndex].substringAfter(":", "").trim()
            val rest = lines.drop(bodyMarkerIndex + 1).joinToString("\n").trim()
            listOf(afterLabel, rest).filter { it.isNotBlank() }.joinToString("\n").trim()
        } else {
            lines.filterNot { it.trim().startsWith("SUBJECT:", ignoreCase = true) }
                .joinToString("\n")
                .trim()
        }

        val finalBody = extractedBody.ifBlank { fallbackBody }
        return subjectLine to finalBody
    }
}
