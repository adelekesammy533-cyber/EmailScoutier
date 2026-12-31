package com.example.worker

import com.example.data.model.Contact
import com.example.scraper.DomainScrapeRow
import com.example.scraper.DomainScrapeStatus
import java.util.Locale

data class StorePersonalizationFields(
    val storeName: String,
    val website: String,
    val storeIssue: String,
    val errorSeen: String,
    val growthBlocker: String,
    val opportunity: String
)

object StorePersonalizer {
    const val DEFAULT_CTA_TEXT = "Reply YES and I will send you the full breakdown / book a free call"

    const val DEFAULT_BODY_TEMPLATE =
        "Hi {{firstName}},\n\n" +
            "I took a quick look at {{store_name}} and noticed {{store_issue}} — specifically {{error_seen}}.\n\n" +
            "That kind of gap often leads to {{growth_blocker}}. The good news is there is a clear opportunity in {{opportunity}}.\n\n" +
            "Best regards,"

    val AVAILABLE_TOKENS = listOf(
        "{{store_name}}",
        "{{store_issue}}",
        "{{error_seen}}",
        "{{growth_blocker}}",
        "{{opportunity}}",
        "{{website}}",
        "{{firstName}}",
        "{{lastName}}",
        "{{company}}",
        "{{role}}",
        "{{email}}"
    )

    private val GENERIC_EMAIL_DOMAINS = setOf(
        "gmail.com", "googlemail.com", "yahoo.com", "outlook.com", "hotmail.com",
        "live.com", "icloud.com", "me.com", "aol.com", "proton.me", "protonmail.com",
        "mail.com", "zoho.com", "yandex.com"
    )

    private val UNRESOLVED_PLACEHOLDER_REGEX = Regex("\\{\\{\\s*[^{}]+?\\s*\\}\\}")
    private val MULTI_SPACE_REGEX = Regex("[ \\t]{2,}")

    fun buildFields(
        contact: Contact,
        scrapeRows: List<DomainScrapeRow> = emptyList()
    ): StorePersonalizationFields {
        val domain = extractDomain(contact)
        val matchingRow = domain.takeIf { it.isNotBlank() }?.let { targetDomain ->
            scrapeRows.firstOrNull { row ->
                val rowDomain = row.domain.ifBlank { row.input }
                    .lowercase(Locale.ROOT)
                    .removePrefix("https://")
                    .removePrefix("http://")
                    .removePrefix("www.")
                    .substringBefore('/')
                rowDomain == targetDomain
            }
        }

        val storeName = resolveStoreName(contact, domain)
        val website = if (domain.isNotBlank()) domain else "your website"
        val tagsLower = contact.tags.map { it.trim() }

        val customIssue = extractPrefixedTag(tagsLower, "issue:")
        val customError = extractPrefixedTag(tagsLower, "error:")
        val customBlocker = extractPrefixedTag(tagsLower, "blocker:")
        val customOpportunity = extractPrefixedTag(tagsLower, "opportunity:")

        val lowerTagSet = tagsLower.map { it.lowercase(Locale.ROOT) }.toSet()

        val inferredIssue: String
        val inferredError: String
        val inferredBlocker: String
        val inferredOpportunity: String

        when {
            !matchingRow?.detectedIssues.isNullOrEmpty() && matchingRow?.status == DomainScrapeStatus.FOUND -> {
                val primary = matchingRow.detectedIssues.first()
                val secondary = matchingRow.detectedIssues.getOrNull(1)
                inferredIssue = primary.lowercase(Locale.ROOT)
                inferredError = secondary ?: primary
                inferredBlocker = when {
                    primary.contains("meta", ignoreCase = true) || primary.contains("title", ignoreCase = true) || primary.contains("H1", ignoreCase = true) ->
                        "lower organic search clicks and missed high-intent shoppers"
                    primary.contains("policy", ignoreCase = true) || primary.contains("FAQ", ignoreCase = true) ->
                        "hesitation at checkout when buyers look for shipping or return clarity"
                    else ->
                        "friction on key store pages that reduces conversions"
                }
                inferredOpportunity = when {
                    primary.contains("meta", ignoreCase = true) || primary.contains("title", ignoreCase = true) || primary.contains("H1", ignoreCase = true) ->
                        "sharpening your homepage SEO headings and snippet to attract more qualified traffic"
                    primary.contains("policy", ignoreCase = true) || primary.contains("FAQ", ignoreCase = true) ->
                        "making trust, return policy, and FAQ answers easier to find before checkout"
                    else ->
                        "fixing these specific gaps to turn more visits into confirmed orders"
                }
            }
            matchingRow?.status == DomainScrapeStatus.ERROR -> {
                val err = matchingRow.errorMessage?.trim()?.take(100)?.ifBlank { "a page-load error" }
                    ?: "a page-load error"
                inferredIssue = "a site accessibility or page-load issue"
                inferredError = err
                inferredBlocker = "visitors running into errors before reaching your team or checking out"
                inferredOpportunity = "fixing the error so more visitors convert smoothly into customers"
            }
            matchingRow?.status == DomainScrapeStatus.BLOCKED_ROBOTS -> {
                inferredIssue = "crawl restrictions on key public pages"
                inferredError = "robots.txt blocking access to core store pages"
                inferredBlocker = "reduced visibility that can slow down organic discovery"
                inferredOpportunity = "making key store and contact pages easier for shoppers and partners to find"
            }
            matchingRow?.status == DomainScrapeStatus.NO_EMAILS -> {
                inferredIssue = "missing publicly visible contact info on key pages"
                inferredError = "no direct contact email found on your main or contact pages"
                inferredBlocker = "high-intent visitors struggling to reach your store quickly"
                inferredOpportunity = "improving contact visibility and follow-up paths to capture more leads"
            }
            "site-error" in lowerTagSet -> {
                inferredIssue = "a site accessibility or page-load issue"
                inferredError = "a technical error spotted during a recent website check"
                inferredBlocker = "visitors running into errors before completing their visit"
                inferredOpportunity = "resolving the issue to protect buyer trust and lift conversions"
            }
            "robots-blocked" in lowerTagSet -> {
                inferredIssue = "crawl restrictions on key store pages"
                inferredError = "crawler access limits on public pages"
                inferredBlocker = "reduced visibility for shoppers searching for your store"
                inferredOpportunity = "opening up key pages to improve reach and inbound traffic"
            }
            "no-contact-email" in lowerTagSet -> {
                inferredIssue = "missing visible contact details on key pages"
                inferredError = "no public contact email found on your main or contact pages"
                inferredBlocker = "interested buyers not having a fast way to reach you"
                inferredOpportunity = "adding clearer contact and conversion paths to turn visits into orders"
            }
            "shopify" in lowerTagSet -> {
                inferredIssue = "storefront conversion and follow-up gaps"
                inferredError = "friction points across product, trust, or contact pages"
                inferredBlocker = "potential shoppers dropping off before completing checkout"
                inferredOpportunity = "streamlining your Shopify funnel to turn more existing traffic into sales"
            }
            "woocommerce" in lowerTagSet -> {
                inferredIssue = "storefront speed and checkout friction"
                inferredError = "usability gaps that can slow down buying decisions"
                inferredBlocker = "cart drop-offs and missed repeat-order revenue"
                inferredOpportunity = "tightening your WooCommerce experience to increase completed orders"
            }
            matchingRow?.status == DomainScrapeStatus.FOUND -> {
                inferredIssue = "missed conversion and follow-up opportunities on your store pages"
                inferredError = "friction points that can quietly lower visitor-to-customer conversion"
                inferredBlocker = "leaving high-intent visitors without a clear next step"
                inferredOpportunity = "tightening your storefront flow and follow-up to convert more existing traffic"
            }
            else -> {
                inferredIssue = "conversion and customer-flow friction"
                inferredError = "small technical or UX gaps that can hurt buyer trust"
                inferredBlocker = "potential customers dropping off before converting"
                inferredOpportunity = "optimizing key store pages and follow-up flows to win more repeat sales"
            }
        }

        return StorePersonalizationFields(
            storeName = storeName,
            website = website,
            storeIssue = customIssue?.ifBlank { null } ?: inferredIssue,
            errorSeen = customError?.ifBlank { null } ?: inferredError,
            growthBlocker = customBlocker?.ifBlank { null } ?: inferredBlocker,
            opportunity = customOpportunity?.ifBlank { null } ?: inferredOpportunity
        )
    }

    fun renderTemplate(
        template: String,
        contact: Contact,
        scrapeRows: List<DomainScrapeRow> = emptyList()
    ): String {
        if (template.isBlank()) return ""
        val fields = buildFields(contact, scrapeRows)
        val firstName = contact.firstName.trim().ifBlank { "there" }
        val lastName = contact.lastName.trim()
        val fullName = listOf(contact.firstName, contact.lastName)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { firstName }
        val company = contact.company.trim().ifBlank { fields.storeName }
        val role = contact.role.trim().ifBlank { "team" }

        val replacements = linkedMapOf(
            "store_name" to fields.storeName,
            "storename" to fields.storeName,
            "store_issue" to fields.storeIssue,
            "storeissue" to fields.storeIssue,
            "error_seen" to fields.errorSeen,
            "errorseen" to fields.errorSeen,
            "growth_blocker" to fields.growthBlocker,
            "growthblocker" to fields.growthBlocker,
            "opportunity" to fields.opportunity,
            "website" to fields.website,
            "domain" to fields.website,
            "firstname" to firstName,
            "first_name" to firstName,
            "lastname" to lastName,
            "last_name" to lastName,
            "fullname" to fullName,
            "full_name" to fullName,
            "company" to company,
            "role" to role,
            "email" to contact.email.trim()
        )

        val resolved = UNRESOLVED_PLACEHOLDER_REGEX.replace(template) { match ->
            val rawKey = match.value
                .removePrefix("{{")
                .removeSuffix("}}")
                .trim()
                .lowercase(Locale.ROOT)
                .replace(" ", "_")
            replacements[rawKey] ?: ""
        }

        // Clean accidental double spaces caused by blank optional tokens while preserving line breaks
        return resolved.lines()
            .joinToString("\n") { line ->
                line.replace(MULTI_SPACE_REGEX, " ").trimEnd()
            }
            .trim()
    }

    fun appendCta(bodyText: String, ctaText: String): String {
        val cleanBody = bodyText.trim()
        val effectiveCta = ctaText.trim().ifBlank { DEFAULT_CTA_TEXT }
        if (cleanBody.isBlank()) return effectiveCta
        val normalizedBody = cleanBody.lowercase(Locale.ROOT)
        val normalizedCta = effectiveCta.lowercase(Locale.ROOT)
        return if (normalizedBody.endsWith(normalizedCta)) {
            cleanBody
        } else {
            "$cleanBody\n\n$effectiveCta"
        }
    }

    fun composeFullPreviewBody(
        bodyTemplate: String,
        ctaText: String,
        contact: Contact,
        scrapeRows: List<DomainScrapeRow> = emptyList(),
        unsubscribeFooterEnabled: Boolean = false,
        unsubscribeFooterText: String = ""
    ): String {
        val renderedBody = renderTemplate(bodyTemplate, contact, scrapeRows)
        val renderedCta = renderTemplate(ctaText.trim().ifBlank { DEFAULT_CTA_TEXT }, contact, scrapeRows)
        val withCta = appendCta(renderedBody, renderedCta)
        return if (unsubscribeFooterEnabled && unsubscribeFooterText.isNotBlank()) {
            "$withCta\n\n---\n${unsubscribeFooterText.trim()}"
        } else {
            withCta
        }
    }

    fun extractDomain(contact: Contact): String {
        val companyRaw = contact.company.trim().lowercase(Locale.ROOT)
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .substringBefore('/')
            .trimEnd('.')
        if (companyRaw.contains('.') && !companyRaw.contains(' ')) {
            return companyRaw
        }
        val emailDomain = contact.email.trim().lowercase(Locale.ROOT)
            .substringAfter('@', "")
            .removePrefix("www.")
            .trimEnd('.')
        return if (emailDomain.contains('.') && emailDomain !in GENERIC_EMAIL_DOMAINS) {
            emailDomain
        } else {
            ""
        }
    }

    private fun resolveStoreName(contact: Contact, domain: String): String {
        val rawCompany = contact.company.trim()
        if (rawCompany.isNotBlank()) {
            val looksLikeDomain = rawCompany.contains('.') && !rawCompany.contains(' ')
            return if (looksLikeDomain) prettifyDomain(rawCompany) else rawCompany
        }
        if (domain.isNotBlank()) {
            return prettifyDomain(domain)
        }
        return "your store"
    }

    private fun prettifyDomain(raw: String): String {
        val host = raw.lowercase(Locale.ROOT)
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .substringBefore('/')
        val base = host.substringBefore('.')
        return base.split('-', '_')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
                }
            }
            .ifBlank { host }
    }

    private fun extractPrefixedTag(tags: List<String>, prefix: String): String? {
        val match = tags.firstOrNull { it.lowercase(Locale.ROOT).startsWith(prefix) } ?: return null
        return match.substringAfter(':').trim().takeIf { it.isNotBlank() }
    }
}
