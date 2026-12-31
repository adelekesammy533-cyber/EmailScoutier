package com.example.worker

import com.example.data.model.Contact
import com.example.scraper.DomainScrapeRow
import java.util.Locale

enum class AssistantQuickAction(
    val label: String,
    val samplePrompt: String
) {
    WRITE_COLD_EMAIL(
        label = "Write cold email",
        samplePrompt = "Write a cold email for mystore.com"
    ),
    ANALYZE_STORE(
        label = "Analyze store",
        samplePrompt = "Analyze store issues and growth blockers for mystore.com"
    ),
    IMPROVE_MESSAGE(
        label = "Improve message",
        samplePrompt = "Improve this email: URGENT!! BUY NOW free money deal click here https://a.com https://b.com https://c.com"
    ),
    REPLY_TO_CLIENT(
        label = "Reply to client",
        samplePrompt = "Reply to a client who asked: Can you send more details and pricing?"
    ),
    GENERATE_FOLLOW_UP(
        label = "Generate follow-up",
        samplePrompt = "Generate a polite follow-up for mystore.com"
    )
}

data class AssistantReply(
    val title: String,
    val body: String,
    val suggestedCta: String? = null
)

object OutreachAssistantEngine {
    private val DOMAIN_REGEX = Regex(
        """(?:https?://)?(?:www\.)?([a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+)""",
        RegexOption.IGNORE_CASE
    )

    fun respond(
        userPrompt: String,
        quickAction: AssistantQuickAction? = null,
        scrapeRows: List<DomainScrapeRow> = emptyList(),
        contacts: List<Contact> = emptyList(),
        hasUnsubscribeFooter: Boolean = true
    ): AssistantReply {
        val trimmed = userPrompt.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val detectedAction = quickAction ?: detectAction(lower)

        return when (detectedAction) {
            AssistantQuickAction.WRITE_COLD_EMAIL -> buildColdEmail(trimmed, scrapeRows, contacts)
            AssistantQuickAction.ANALYZE_STORE -> buildStoreAnalysis(trimmed, scrapeRows, contacts)
            AssistantQuickAction.IMPROVE_MESSAGE -> buildMessageImprovement(trimmed, hasUnsubscribeFooter)
            AssistantQuickAction.REPLY_TO_CLIENT -> buildClientReply(lower)
            AssistantQuickAction.GENERATE_FOLLOW_UP -> buildFollowUp(trimmed, scrapeRows, contacts)
            null -> {
                if (lower.contains("cta") || lower.contains("call to action")) {
                    buildCtaIdeas()
                } else {
                    buildGeneralGuidance(trimmed, scrapeRows, contacts)
                }
            }
        }
    }

    private fun detectAction(lower: String): AssistantQuickAction? = when {
        lower.contains("follow up") || lower.contains("follow-up") || lower.contains("bump") ->
            AssistantQuickAction.GENERATE_FOLLOW_UP
        lower.contains("improve") || lower.contains("rewrite") || lower.contains("spam") || lower.contains("check my email") ->
            AssistantQuickAction.IMPROVE_MESSAGE
        lower.contains("reply") || lower.contains("objection") || lower.contains("client asked") || lower.contains("pricing") ->
            AssistantQuickAction.REPLY_TO_CLIENT
        lower.contains("analyze") || lower.contains("audit") || lower.contains("blocker") || lower.contains("issue") ->
            AssistantQuickAction.ANALYZE_STORE
        lower.contains("cold email") || lower.contains("outreach") || lower.contains("write") || lower.contains("draft") ->
            AssistantQuickAction.WRITE_COLD_EMAIL
        else -> null
    }

    private fun resolveTargetFields(
        prompt: String,
        scrapeRows: List<DomainScrapeRow>,
        contacts: List<Contact>
    ): StorePersonalizationFields {
        val matchedDomain = DOMAIN_REGEX.find(prompt)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
        val matchingContact = when {
            !matchedDomain.isNullOrBlank() -> contacts.firstOrNull {
                it.email.lowercase(Locale.ROOT).contains(matchedDomain) ||
                    it.company.lowercase(Locale.ROOT).contains(matchedDomain.substringBefore('.'))
            } ?: Contact(
                email = "team@$matchedDomain",
                company = matchedDomain.substringBefore('.').replace('-', ' ')
                    .replaceFirstChar { it.titlecase(Locale.ROOT) }
            )
            contacts.isNotEmpty() -> contacts.first()
            else -> Contact(email = "hello@yourstore.com", company = "your store")
        }
        return StorePersonalizer.buildFields(matchingContact, scrapeRows)
    }

    private fun buildColdEmail(
        prompt: String,
        scrapeRows: List<DomainScrapeRow>,
        contacts: List<Contact>
    ): AssistantReply {
        val fields = resolveTargetFields(prompt, scrapeRows, contacts)
        val subject = "Quick idea for ${fields.storeName}"
        val cta = StorePersonalizer.DEFAULT_CTA_TEXT
        val text = buildString {
            appendLine("Subject: $subject")
            appendLine("Subject B (A/B test): Spotted an opportunity on ${fields.website}")
            appendLine()
            appendLine("Hi there,")
            appendLine()
            appendLine("I took a quick look at ${fields.storeName} (${fields.website}) and noticed ${fields.storeIssue} — specifically ${fields.errorSeen}.")
            appendLine()
            appendLine("That kind of gap often leads to ${fields.growthBlocker}. The good news is there is a straightforward win in ${fields.opportunity}.")
            appendLine()
            appendLine("Best regards,")
            appendLine()
            append(cta)
        }
        return AssistantReply(
            title = "Cold Email Draft (${fields.storeName})",
            body = text,
            suggestedCta = cta
        )
    }

    private fun buildStoreAnalysis(
        prompt: String,
        scrapeRows: List<DomainScrapeRow>,
        contacts: List<Contact>
    ): AssistantReply {
        val fields = resolveTargetFields(prompt, scrapeRows, contacts)
        val matchedRow = scrapeRows.firstOrNull {
            val d = it.domain.ifBlank { it.input }.lowercase(Locale.ROOT)
            d == fields.website.lowercase(Locale.ROOT)
        }
        val sourceSummary = if (matchedRow != null) {
            "Scanned status: ${matchedRow.status.name} · ${matchedRow.emails.size} email(s) found."
        } else {
            "No live scan row matched ${fields.website} yet — showing a structured outreach angle based on available details."
        }
        val body = buildString {
            appendLine("Store: ${fields.storeName} (${fields.website})")
            appendLine(sourceSummary)
            appendLine()
            appendLine("• Issue affecting store: ${fields.storeIssue}")
            appendLine("• Specific error/gap seen: ${fields.errorSeen}")
            appendLine("• Growth blocker: ${fields.growthBlocker}")
            appendLine("• Opportunity: ${fields.opportunity}")
            appendLine()
            appendLine("Recommended angle: Lead with the specific observation above, keep the email under 100 words, and end with one low-friction question.")
        }.trim()
        return AssistantReply(
            title = "Store Analysis (${fields.storeName})",
            body = body,
            suggestedCta = "Reply YES and I will send the exact 3-step breakdown for ${fields.storeName}."
        )
    }

    private fun buildMessageImprovement(
        prompt: String,
        hasUnsubscribeFooter: Boolean
    ): AssistantReply {
        val candidate = prompt
            .substringAfter(":", prompt)
            .trim()
            .ifBlank { prompt }
        val lines = candidate.lines().map { it.trim() }.filter { it.isNotBlank() }
        val subjectGuess = lines.firstOrNull()?.take(90).orEmpty()
        val report = CampaignProTools.analyzeSpamRisk(
            subject = subjectGuess,
            body = candidate,
            hasUnsubscribeFooter = hasUnsubscribeFooter
        )

        val cleaned = candidate
            .replace(Regex("!{2,}"), ".")
            .replace(Regex("(?i)\\b(urgent|act now|buy now|free money|100% free|click here|guaranteed)\\b"), "")
            .replace(Regex("[ \\t]{2,}"), " ")
            .trim()

        val body = buildString {
            appendLine("Spam-risk check: ${report.level.label} (score ${report.score})")
            report.hints.forEach { hint ->
                appendLine("• $hint")
            }
            appendLine()
            appendLine("Cleaner version:")
            appendLine("Hi {{firstName}},")
            appendLine()
            if (cleaned.isNotBlank() && !cleaned.equals(prompt, ignoreCase = true)) {
                appendLine(cleaned)
            } else {
                appendLine("I noticed {{store_issue}} on {{store_name}} and wanted to share a quick idea focused on {{opportunity}}.")
            }
            appendLine()
            append(StorePersonalizer.DEFAULT_CTA_TEXT)
        }
        return AssistantReply(
            title = "Message Review & Rewrite",
            body = body,
            suggestedCta = StorePersonalizer.DEFAULT_CTA_TEXT
        )
    }

    private fun buildClientReply(lowerPrompt: String): AssistantReply {
        val replyBody = when {
            lowerPrompt.contains("price") || lowerPrompt.contains("cost") || lowerPrompt.contains("pricing") ->
                "Hi there,\n\nThanks for getting back to me! Pricing depends on the scope of fixes needed for your store, so I usually start by sharing a quick 3-point summary first so you know what is actually worth doing.\n\nWould you like me to send that breakdown over or jump on a brief 10-minute call this week?"
            lowerPrompt.contains("not interested") || lowerPrompt.contains("no thanks") || lowerPrompt.contains("unsubscribe") || lowerPrompt.contains("stop") ->
                "Hi there,\n\nUnderstood — thanks for letting me know. I have noted your preference and will not send any further follow-ups.\n\nWishing you the best with your store!"
            lowerPrompt.contains("busy") || lowerPrompt.contains("later") || lowerPrompt.contains("next month") ->
                "Hi there,\n\nNo problem at all — I know things get busy. Would it be okay if I check back in next month with a fresh note?\n\nEither way, feel free to reply anytime if you want the short checklist sooner."
            else ->
                "Hi there,\n\nThanks for replying! I put together a short breakdown covering the specific issue I spotted, why it may slow down conversions, and the simplest fix to test first.\n\nShould I send the summary right here in email, or would you prefer a quick 10-minute walkthrough?"
        }
        return AssistantReply(
            title = "Suggested Client Reply",
            body = replyBody,
            suggestedCta = "Reply with a good day/time or YES for the summary."
        )
    }

    private fun buildFollowUp(
        prompt: String,
        scrapeRows: List<DomainScrapeRow>,
        contacts: List<Contact>
    ): AssistantReply {
        val fields = resolveTargetFields(prompt, scrapeRows, contacts)
        val cta = "Reply YES if you'd like me to send over the notes, or NO to skip."
        val body = buildString {
            appendLine("Subject: Following up on ${fields.storeName}")
            appendLine()
            appendLine("Hi there,")
            appendLine()
            appendLine("Just bumping my previous note in case it got buried this week.")
            appendLine()
            appendLine("I still think fixing ${fields.storeIssue} could help reduce ${fields.growthBlocker} for ${fields.storeName}.")
            appendLine()
            appendLine("Best,")
            appendLine()
            append(cta)
        }
        return AssistantReply(
            title = "Follow-Up Draft (${fields.storeName})",
            body = body,
            suggestedCta = cta
        )
    }

    private fun buildCtaIdeas(): AssistantReply {
        val body = buildString {
            appendLine("Low-friction CTAs that work well for cold outreach:")
            appendLine("1. Reply YES and I will send you the full breakdown / book a free call.")
            appendLine("2. Open to a 2-minute summary of the exact issue I noticed?")
            appendLine("3. Reply with 'SEND' and I'll share the checklist — no call required.")
            appendLine("4. Would a quick walkthrough this week be useful, or should I just email the notes?")
        }.trim()
        return AssistantReply(
            title = "CTA Suggestions",
            body = body,
            suggestedCta = StorePersonalizer.DEFAULT_CTA_TEXT
        )
    }

    private fun buildGeneralGuidance(
        prompt: String,
        scrapeRows: List<DomainScrapeRow>,
        contacts: List<Contact>
    ): AssistantReply {
        val hasDomain = DOMAIN_REGEX.containsMatchIn(prompt)
        if (hasDomain) {
            return buildColdEmail(prompt, scrapeRows, contacts)
        }
        val body = buildString {
            appendLine("I can help you right now using built-in outreach templates & rules (local mode):")
            appendLine("• Cold email: \"Write a cold email for example.com\"")
            appendLine("• Store audit: \"Analyze store example.com\"")
            appendLine("• Spam check & rewrite: \"Improve message: <paste draft>\"")
            appendLine("• Client reply: \"Reply to a client who asked about pricing\"")
            appendLine("• Follow-up: \"Generate a follow-up for example.com\"")
            appendLine("• CTA ideas: \"Give me CTA ideas\"")
        }.trim()
        return AssistantReply(
            title = "Local Outreach Assistant",
            body = body,
            suggestedCta = StorePersonalizer.DEFAULT_CTA_TEXT
        )
    }
}
