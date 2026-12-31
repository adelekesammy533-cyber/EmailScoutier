package com.example

import com.example.data.model.CampaignLog
import com.example.data.model.Contact
import com.example.data.remote.GmailApiClient
import com.example.data.remote.InboxThreadItem
import com.example.scraper.BulkEmailScraper
import com.example.scraper.DomainScrapeRow
import com.example.scraper.DomainScrapeStatus
import com.example.worker.AgentOperatorEngine
import com.example.worker.AgentSessionMemory
import com.example.worker.OperatorAccountOption
import com.example.worker.RedeemCodeManager
import com.example.worker.RedeemValidationResult
import com.example.worker.StorePersonalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V22FeaturesTest {

    @Test
    fun `mergeAndDedupeSentItems merges local campaign logs dedupes and filters by account and query`() {
        val gmailSent = listOf(
            InboxThreadItem(
                threadId = "t1",
                latestMessageId = "gmail_1",
                rfcMessageId = "",
                sender = "Me",
                senderEmail = "me@gmail.com",
                subject = "Quick idea for Alpha",
                snippet = "Hello Alpha",
                timestampMs = 2000L,
                isUnread = false,
                messageCount = 1,
                isInInbox = false,
                recipientEmail = "owner@alpha.com",
                isSent = true
            )
        )
        val logs = listOf(
            // Duplicate by gmailMessageId
            CampaignLog(
                id = "l1",
                campaignId = "c1",
                recipientEmail = "owner@alpha.com",
                senderEmail = "me@gmail.com",
                gmailMessageId = "gmail_1"
            ),
            // Duplicate by recipient|subject
            CampaignLog(
                id = "l2",
                campaignId = "c1",
                recipientEmail = "owner@alpha.com",
                senderEmail = "me@gmail.com",
                gmailMessageId = "different_id"
            ),
            // Unique local-only sent log for me@gmail.com
            CampaignLog(
                id = "l3",
                campaignId = "c2",
                recipientEmail = "hi@bravo.shop",
                senderEmail = "me@gmail.com",
                gmailMessageId = "gmail_3"
            ),
            // Belongs to another account -> must be excluded
            CampaignLog(
                id = "l4",
                campaignId = "c2",
                recipientEmail = "other@charlie.io",
                senderEmail = "other@gmail.com",
                gmailMessageId = "gmail_4"
            )
        )

        val merged = GmailApiClient.mergeAndDedupeSentItems(
            gmailThreads = gmailSent,
            campaignLogs = logs,
            campaignNamesById = mapOf("c1" to "Alpha Camp", "c2" to "Bravo Camp"),
            campaignSubjectsById = mapOf("c1" to "Quick idea for Alpha", "c2" to "Growth note for Bravo"),
            accountEmail = "me@gmail.com"
        )

        assertEquals(2, merged.size)
        assertTrue(merged.any { it.latestMessageId == "gmail_1" && !it.isFromCampaignLog })
        assertTrue(merged.any { it.latestMessageId == "gmail_3" && it.isFromCampaignLog && it.campaignName == "Bravo Camp" })

        val filtered = GmailApiClient.mergeAndDedupeSentItems(
            gmailThreads = gmailSent,
            campaignLogs = logs,
            campaignNamesById = mapOf("c1" to "Alpha Camp", "c2" to "Bravo Camp"),
            campaignSubjectsById = mapOf("c1" to "Quick idea for Alpha", "c2" to "Growth note for Bravo"),
            accountEmail = "me@gmail.com",
            searchFilter = "bravo"
        )
        assertEquals(2, filtered.size) // keeps gmailSent passed in by API query + matching bravo log
        assertTrue(filtered.any { it.recipientEmail == "hi@bravo.shop" })
        assertFalse(filtered.any { it.recipientEmail == "other@charlie.io" })
    }

    @Test
    fun `detectStoreIssues identifies SEO trust and load errors`() {
        val seoIssues = BulkEmailScraper.detectStoreIssues(
            homeHtml = "<html><head><title>Hi</title></head><body><p>Welcome</p></body></html>",
            status = DomainScrapeStatus.FOUND,
            emailsFound = 1,
            pagesChecked = listOf("https://store.example/")
        )
        assertTrue(seoIssues.any { it.contains("title", ignoreCase = true) })
        assertTrue(seoIssues.any { it.contains("meta description", ignoreCase = true) })
        assertTrue(seoIssues.any { it.contains("H1", ignoreCase = true) })
        assertTrue(seoIssues.any { it.contains("policy", ignoreCase = true) })
        assertTrue(seoIssues.any { it.contains("FAQ", ignoreCase = true) })

        val robotsIssues = BulkEmailScraper.detectStoreIssues(
            homeHtml = "",
            status = DomainScrapeStatus.BLOCKED_ROBOTS,
            emailsFound = 0,
            pagesChecked = emptyList()
        )
        assertEquals(1, robotsIssues.size)
        assertTrue(robotsIssues.first().contains("robots.txt", ignoreCase = true))

        val errorIssues = BulkEmailScraper.detectStoreIssues(
            homeHtml = "",
            status = DomainScrapeStatus.ERROR,
            emailsFound = 0,
            pagesChecked = emptyList(),
            errorMessage = "HTTP 503 Service Unavailable"
        )
        assertEquals(listOf("HTTP 503 Service Unavailable"), errorIssues)

        val noEmailIssues = BulkEmailScraper.detectStoreIssues(
            homeHtml = "<html><head><title>A Great Online Shop</title><meta name=\"description\" content=\"Best goods\"></head><body><h1>Shop</h1><a href=\"/faq\">FAQ</a><a href=\"/return-policy\">Returns</a></body></html>",
            status = DomainScrapeStatus.NO_EMAILS,
            emailsFound = 0,
            pagesChecked = listOf("https://shop.example/", "https://shop.example/faq", "https://shop.example/return-policy")
        )
        assertEquals(1, noEmailIssues.size)
        assertTrue(noEmailIssues.first().contains("contact email", ignoreCase = true))
    }

    @Test
    fun `StorePersonalizer produces unique personalized outreach per store from detectedIssues`() {
        val rowA = DomainScrapeRow(
            input = "alpha-shop.com",
            domain = "alpha-shop.com",
            status = DomainScrapeStatus.FOUND,
            emails = listOf("hello@alpha-shop.com"),
            detectedIssues = listOf("Missing meta description on homepage", "No primary H1 heading detected on homepage")
        )
        val rowB = DomainScrapeRow(
            input = "bravo-goods.com",
            domain = "bravo-goods.com",
            status = DomainScrapeStatus.FOUND,
            emails = listOf("hello@bravo-goods.com"),
            detectedIssues = listOf("Return/refund policy link not prominent on homepage", "No clear FAQ/help section linked from homepage")
        )

        val contactA = Contact(email = "hello@alpha-shop.com", company = "alpha-shop.com")
        val contactB = Contact(email = "hello@bravo-goods.com", company = "bravo-goods.com")

        val fieldsA = StorePersonalizer.buildFields(contactA, listOf(rowA, rowB))
        val fieldsB = StorePersonalizer.buildFields(contactB, listOf(rowA, rowB))

        assertNotEquals(fieldsA.storeIssue, fieldsB.storeIssue)
        assertNotEquals(fieldsA.growthBlocker, fieldsB.growthBlocker)
        assertTrue(fieldsA.storeIssue.contains("meta description", ignoreCase = true))
        assertTrue(fieldsB.storeIssue.contains("policy", ignoreCase = true))

        val renderedA = StorePersonalizer.renderTemplate(StorePersonalizer.DEFAULT_BODY_TEMPLATE, contactA, listOf(rowA, rowB))
        val renderedB = StorePersonalizer.renderTemplate(StorePersonalizer.DEFAULT_BODY_TEMPLATE, contactB, listOf(rowA, rowB))
        assertFalse(renderedA.contains("{{"))
        assertFalse(renderedB.contains("{{"))
        assertNotEquals(renderedA, renderedB)
    }

    @Test
    fun `AgentOperatorEngine replies conversationally remembers domain and supports followups`() {
        val accounts = listOf(
            OperatorAccountOption(id = "a1", email = "sender@gmail.com", dailySent = 10L, dailyLimit = 200L)
        )
        val rows = listOf(
            DomainScrapeRow(
                input = "alpha.shop",
                domain = "alpha.shop",
                status = DomainScrapeStatus.FOUND,
                emails = listOf("owner@alpha.shop"),
                detectedIssues = listOf("Missing meta description on homepage")
            ),
            DomainScrapeRow(
                input = "beta.shop",
                domain = "beta.shop",
                status = DomainScrapeStatus.FOUND,
                emails = listOf("team@beta.shop"),
                detectedIssues = listOf("Return/refund policy link not prominent on homepage")
            )
        )

        // Arbitrary conversational prompt should NOT hit a dead-end "Not sure what to run"
        val freeText = AgentOperatorEngine.handleCommand(
            rawInput = "Hey, can you brainstorm why boutique owners ignore cold emails on Mondays?",
            activeScoutDraft = null,
            activeScoutStage = null,
            connectedAccounts = accounts,
            scrapeRows = rows,
            memory = AgentSessionMemory()
        )
        assertFalse(freeText.title.contains("Not sure", ignoreCase = true))
        assertTrue(freeText.message.isNotBlank())

        // Domain mention is remembered in session memory
        val mention = AgentOperatorEngine.handleCommand(
            rawInput = "Look at alpha.shop for me",
            activeScoutDraft = null,
            activeScoutStage = null,
            connectedAccounts = accounts,
            scrapeRows = rows,
            memory = freeText.nextMemory ?: AgentSessionMemory()
        )
        assertEquals("alpha.shop", mention.nextMemory?.lastDomain)

        // Follow-up compare request across scanned stores
        val compare = AgentOperatorEngine.handleCommand(
            rawInput = "compare my scanned stores",
            activeScoutDraft = null,
            activeScoutStage = null,
            connectedAccounts = accounts,
            scrapeRows = rows,
            memory = mention.nextMemory ?: AgentSessionMemory()
        )
        assertTrue(compare.message.contains("alpha.shop", ignoreCase = true))
        assertTrue(compare.message.contains("beta.shop", ignoreCase = true))
    }

    @Test
    fun `RedeemCodeManager hashes consistently and enforces active expiry maxUses and duplicate checks`() {
        val hash1 = RedeemCodeManager.hashCode("  pro-2026-abc ")
        val hash2 = RedeemCodeManager.hashCode("PRO-2026-ABC")
        assertEquals(64, hash1.length)
        assertEquals(hash1, hash2)
        assertTrue(hash1.matches(Regex("^[a-f0-9]{64}$")))

        assertFalse(RedeemCodeManager.isValidInputFormat("ab"))
        assertFalse(RedeemCodeManager.isValidInputFormat("bad code with spaces"))
        assertTrue(RedeemCodeManager.isValidInputFormat("VIP-2026_TEAM"))

        val now = 1_000_000L
        assertEquals(
            RedeemValidationResult.VALID,
            RedeemCodeManager.validateCodeState(
                exists = true,
                active = true,
                usedCount = 2,
                maxUses = 10,
                expiresAtEpochMs = now + 5000L,
                alreadyRedeemed = false,
                nowMs = now
            )
        )
        assertEquals(
            RedeemValidationResult.NOT_FOUND,
            RedeemCodeManager.validateCodeState(false, true, 0, 10, null, false, now)
        )
        assertEquals(
            RedeemValidationResult.INACTIVE,
            RedeemCodeManager.validateCodeState(true, false, 0, 10, null, false, now)
        )
        assertEquals(
            RedeemValidationResult.EXPIRED,
            RedeemCodeManager.validateCodeState(true, true, 0, 10, now - 1L, false, now)
        )
        assertEquals(
            RedeemValidationResult.MAX_USES_REACHED,
            RedeemCodeManager.validateCodeState(true, true, 10, 10, null, false, now)
        )
        assertEquals(
            RedeemValidationResult.ALREADY_REDEEMED,
            RedeemCodeManager.validateCodeState(true, true, 1, 10, null, true, now)
        )
    }
}
