package com.example.worker

import com.example.data.model.Campaign
import com.example.data.model.CampaignLog
import com.example.data.model.Contact
import java.util.Locale
import kotlin.math.abs

data class CampaignTemplate(
    val id: String,
    val label: String,
    val subject: String,
    val body: String,
    val cta: String
)

enum class SpamRiskLevel(val label: String) {
    LOW("Low Risk"),
    MEDIUM("Medium Risk"),
    HIGH("High Risk")
}

data class SpamRiskReport(
    val level: SpamRiskLevel,
    val score: Int,
    val hints: List<String>
)

object CampaignProTools {
    val CAMPAIGN_TEMPLATES = listOf(
        CampaignTemplate(
            id = "store_audit",
            label = "Store Audit",
            subject = "Quick idea for {{store_name}}",
            body = "Hi {{firstName}},\n\n" +
                "I took a quick look at {{store_name}} and noticed {{store_issue}} — specifically {{error_seen}}.\n\n" +
                "That kind of gap often leads to {{growth_blocker}}. Fixing it creates a clear opportunity in {{opportunity}}.\n\n" +
                "Best regards,",
            cta = StorePersonalizer.DEFAULT_CTA_TEXT
        ),
        CampaignTemplate(
            id = "technical_fix",
            label = "Tech Error Fix",
            subject = "Spotted an issue on {{website}}",
            body = "Hi {{firstName}},\n\n" +
                "While checking {{store_name}}, I noticed {{error_seen}}.\n\n" +
                "When shoppers hit friction like that, it can quietly cause {{growth_blocker}}. I put together a short list of practical steps focused on {{opportunity}}.\n\n" +
                "Cheers,",
            cta = "Reply YES and I will send the exact page and fix checklist."
        ),
        CampaignTemplate(
            id = "conversion_lift",
            label = "Conversion Lift",
            subject = "Boosting checkout flow on {{store_name}}",
            body = "Hi {{firstName}},\n\n" +
                "I work with online stores to remove {{store_issue}} without rebuilding the whole site.\n\n" +
                "For {{store_name}}, there looks to be a straightforward win in {{opportunity}}.\n\n" +
                "Warm regards,",
            cta = "Reply with a good time or YES and I'll share a 2-minute breakdown."
        ),
        CampaignTemplate(
            id = "short_followup",
            label = "Short Follow-Up",
            subject = "Following up on {{store_name}}",
            body = "Hi {{firstName}},\n\n" +
                "Just bumping my previous note in case it got buried.\n\n" +
                "I still think addressing {{store_issue}} could help reduce {{growth_blocker}} for {{store_name}}.\n\n" +
                "Best,",
            cta = "Reply YES if you'd like me to send over the notes, or NO to skip."
        )
    )

    private val SPAM_TRIGGER_PHRASES = listOf(
        "free money", "100% free", "act now", "urgent", "buy now", "click here",
        "guaranteed", "winner", "limited time", "risk-free", "no obligation",
        "make money", "earn cash", "wire transfer", "crypto", "double your",
        "exclusive deal", "order now", "dear friend", "congratulations"
    )

    private val URL_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

    fun analyzeSpamRisk(
        subject: String,
        body: String,
        hasUnsubscribeFooter: Boolean
    ): SpamRiskReport {
        val hints = mutableListOf<String>()
        var score = 0

        val cleanSubject = subject.trim()
        val cleanBody = body.trim()
        val combinedLower = "$cleanSubject $cleanBody".lowercase(Locale.ROOT)

        if (cleanSubject.length > 75) {
            score += 1
            hints.add("Subject is over 75 characters — shorter subjects tend to get better open rates.")
        }

        val subjectLetters = cleanSubject.filter { it.isLetter() }
        if (subjectLetters.length >= 6) {
            val capsRatio = subjectLetters.count { it.isUpperCase() }.toDouble() / subjectLetters.length
            if (capsRatio > 0.5) {
                score += 2
                hints.add("Avoid excessive ALL CAPS in the subject line.")
            }
        }

        val exclamationCount = cleanSubject.count { it == '!' } + cleanBody.count { it == '!' }
        if (exclamationCount >= 3) {
            score += 1
            hints.add("Reduce exclamation marks (found $exclamationCount) to look less promotional.")
        }

        val matchedTriggers = SPAM_TRIGGER_PHRASES.filter { combinedLower.contains(it) }
        if (matchedTriggers.isNotEmpty()) {
            score += matchedTriggers.size.coerceAtMost(3)
            hints.add("Avoid spam-trigger phrases: ${matchedTriggers.take(3).joinToString(", ")}.")
        }

        val linkCount = URL_REGEX.findAll(cleanBody).count()
        if (linkCount > 2) {
            score += 2
            hints.add("Too many links ($linkCount). Keep outreach emails to 0–1 link for higher deliverability.")
        }

        if (!hasUnsubscribeFooter) {
            score += 2
            hints.add("Enable the unsubscribe footer in Settings to stay compliant and reduce spam reports.")
        }

        val level = when {
            score >= 4 -> SpamRiskLevel.HIGH
            score >= 2 -> SpamRiskLevel.MEDIUM
            else -> SpamRiskLevel.LOW
        }
        if (hints.isEmpty()) {
            hints.add("Looks clean and conversational — low spam risk.")
        }
        return SpamRiskReport(level = level, score = score, hints = hints)
    }

    fun pickAbSubject(subjectA: String, subjectB: String?, recipientKey: String): String {
        val cleanA = subjectA.trim()
        val cleanB = subjectB?.trim().orEmpty()
        if (cleanB.isBlank()) return cleanA
        val bucket = abs(recipientKey.lowercase(Locale.ROOT).hashCode()) % 2
        return if (bucket == 0) cleanA else cleanB
    }

    fun buildCampaignResultsCsv(campaign: Campaign, logs: List<CampaignLog>): String {
        val sb = StringBuilder()
        sb.appendLine("Campaign,Recipient,Sender,Status,Gmail Message ID,Error")
        logs.forEach { log ->
            sb.append(csvCell(campaign.name)).append(',')
            sb.append(csvCell(log.recipientEmail)).append(',')
            sb.append(csvCell(log.senderEmail)).append(',')
            sb.append(csvCell(log.logStatus.label)).append(',')
            sb.append(csvCell(log.gmailMessageId.orEmpty())).append(',')
            sb.appendLine(csvCell(log.errorMessage.orEmpty()))
        }
        return sb.toString()
    }

    fun buildContactsCsv(contacts: List<Contact>): String {
        val sb = StringBuilder()
        sb.appendLine("Email,First Name,Last Name,Company,Role,List,Status,Tags")
        contacts.forEach { c ->
            sb.append(csvCell(c.email)).append(',')
            sb.append(csvCell(c.firstName)).append(',')
            sb.append(csvCell(c.lastName)).append(',')
            sb.append(csvCell(c.company)).append(',')
            sb.append(csvCell(c.role)).append(',')
            sb.append(csvCell(c.listName)).append(',')
            sb.append(csvCell(c.contactStatus.label)).append(',')
            sb.appendLine(csvCell(c.tags.joinToString("; ")))
        }
        return sb.toString()
    }

    private fun csvCell(raw: String): String {
        val neutralized = if (raw.isNotEmpty() && raw[0] in listOf('=', '+', '-', '@', '\t', '\r')) {
            "'$raw"
        } else {
            raw
        }
        return "\"${neutralized.replace("\"", "\"\"")}\""
    }
}
