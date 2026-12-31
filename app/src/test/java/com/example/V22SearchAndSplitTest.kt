package com.example

import com.example.data.model.Campaign
import com.example.data.model.CampaignStatus
import com.example.data.model.Contact
import com.example.data.model.ContactStatus
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus
import com.example.data.remote.InboxThreadItem
import com.example.search.GlobalSearchCategory
import com.example.search.GlobalSearchEngine
import com.example.search.GlobalSearchTarget
import com.example.worker.SenderSplitInput
import com.example.worker.SplitSendPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V22SearchAndSplitTest {

    private fun sampleContacts(count: Int = 100): List<Contact> = (1..count).map { i ->
        Contact(
            id = "c_$i",
            email = "owner$i@store$i.com",
            firstName = "Owner$i",
            lastName = "Shop",
            company = "store$i.com",
            tags = listOf("issue:Missing meta description")
        )
    }

    private fun sampleAccount(
        id: String,
        email: String,
        status: GmailAccountStatus = GmailAccountStatus.CONNECTED,
        dailyLimit: Long = 100L,
        dailySentCount: Long = 0L
    ) = GmailAccount(
        id = id,
        email = email,
        status = status.name,
        dailyLimit = dailyLimit,
        dailySentCount = dailySentCount
    )

    // --- Global Homepage Search Tests ---

    @Test
    fun globalSearch_indexesAllSevenCategoriesAndReturnsExactTargets() {
        val contacts = listOf(
            Contact(id = "c1", email = "alpha@roastery.com", firstName = "Maya", company = "Roastery Atlas")
        )
        val campaigns = listOf(
            Campaign(
                id = "camp1",
                name = "Atlas Coffee Outreach",
                subject = "Quick atlas checkout tip",
                senderEmail = "sender1@gmail.com",
                status = CampaignStatus.RUNNING.name
            )
        )
        val gmailAccounts = listOf(
            sampleAccount(id = "g1", email = "atlas.sales@gmail.com")
        )
        val inboxThreads = listOf(
            InboxThreadItem(
                threadId = "t1",
                latestMessageId = "m1",
                rfcMessageId = "<m1@roastery.com>",
                sender = "Roastery Buyer",
                senderEmail = "buyer@roastery.com",
                subject = "Re: Atlas store audit",
                snippet = "Thanks, send the breakdown!",
                timestampMs = 1_700_000_000_000L,
                isUnread = true,
                messageCount = 2,
                isInInbox = true,
                recipientEmail = "atlas.sales@gmail.com"
            )
        )

        val contactHits = GlobalSearchEngine.search("Roastery", contacts, campaigns, gmailAccounts, inboxThreads)
        assertTrue(contactHits.any { it.category == GlobalSearchCategory.CONTACTS && it.target is GlobalSearchTarget.OpenContact })
        val contactTarget = contactHits.first { it.target is GlobalSearchTarget.OpenContact }.target as GlobalSearchTarget.OpenContact
        assertEquals("c1", contactTarget.contactId)

        val campaignHits = GlobalSearchEngine.search("Atlas Outreach", contacts, campaigns, gmailAccounts, inboxThreads)
        assertTrue(campaignHits.any { it.category == GlobalSearchCategory.CAMPAIGNS && (it.target as? GlobalSearchTarget.OpenCampaign)?.campaignId == "camp1" })

        val gmailHits = GlobalSearchEngine.search("atlas.sales@gmail.com", contacts, campaigns, gmailAccounts, inboxThreads)
        assertTrue(gmailHits.any { it.category == GlobalSearchCategory.GMAIL_ACCOUNTS && (it.target as? GlobalSearchTarget.OpenGmailAccount)?.accountId == "g1" })

        val inboxHits = GlobalSearchEngine.search("breakdown", contacts, campaigns, gmailAccounts, inboxThreads)
        assertTrue(inboxHits.any { it.category == GlobalSearchCategory.INBOX && (it.target as? GlobalSearchTarget.OpenInboxThread)?.thread?.threadId == "t1" })

        val settingsHits = GlobalSearchEngine.search("redeem code", contacts, campaigns, gmailAccounts, inboxThreads)
        assertTrue(settingsHits.any { it.category == GlobalSearchCategory.SETTINGS && it.target is GlobalSearchTarget.OpenSettings })

        val featureHits = GlobalSearchEngine.search("split send", contacts, campaigns, gmailAccounts, inboxThreads)
        assertTrue(featureHits.any { it.category == GlobalSearchCategory.FEATURES && (it.target as? GlobalSearchTarget.OpenFeature)?.featureKey == "SPLIT_SEND" })

        val helpHits = GlobalSearchEngine.search("remainder", contacts, campaigns, gmailAccounts, inboxThreads)
        assertTrue(helpHits.any { it.category == GlobalSearchCategory.HELP && it.target is GlobalSearchTarget.OpenHelpTopic })
    }

    @Test
    fun globalSearch_blankQueryReturnsQuickShortcutsAndUnmatchedReturnsEmpty() {
        val quick = GlobalSearchEngine.search("   ", emptyList(), emptyList(), emptyList(), emptyList())
        assertTrue(quick.isNotEmpty())
        assertTrue(quick.any { it.category == GlobalSearchCategory.FEATURES })

        val unmatched = GlobalSearchEngine.search("zzzzzz_no_match_99999", sampleContacts(3), emptyList(), emptyList(), emptyList())
        assertTrue(unmatched.isEmpty())
    }

    @Test
    fun globalSearch_multiTokenCaseInsensitiveMatching() {
        val contacts = listOf(
            Contact(id = "c9", email = "hello@nordicbikes.co", firstName = "Jonas", lastName = "Lind", company = "Nordic Bikes")
        )
        val hits = GlobalSearchEngine.search("JONAS NORDIC", contacts, emptyList(), emptyList(), emptyList())
        assertTrue(hits.any { (it.target as? GlobalSearchTarget.OpenContact)?.contactId == "c9" })
    }

    // --- Split Send Planner Tests ---

    @Test
    fun splitPlanner_exact25And30AndRemainder45_partitions100StoresWithoutOverlap() {
        val stores = sampleContacts(100)
        val s1 = sampleAccount("a1", "sender1@gmail.com", dailyLimit = 100L)
        val s2 = sampleAccount("a2", "sender2@gmail.com", dailyLimit = 100L)
        val s3 = sampleAccount("a3", "sender3@gmail.com", dailyLimit = 100L)

        val result = SplitSendPlanner.validateAndPartition(
            contacts = stores,
            senderInputs = listOf(
                SenderSplitInput(s1, requestedCount = 25),
                SenderSplitInput(s2, requestedCount = 30),
                SenderSplitInput(s3, takeRemainder = true)
            )
        )

        assertTrue("Expected valid split, errors=${result.errors}", result.isValid)
        assertEquals(100, result.totalSendable)
        assertEquals(100, result.totalAssigned)
        assertEquals(0, result.excludedSuppressedCount)
        assertEquals(listOf(25, 30, 45), result.allocations.map { it.assignedCount })

        val allAssignedIds = result.allocations.flatMap { alloc -> alloc.assignedContacts.map { it.id } }
        assertEquals(100, allAssignedIds.size)
        assertEquals(100, allAssignedIds.toSet().size)
        assertEquals(stores.map { it.id }.toSet(), allAssignedIds.toSet())
    }

    @Test
    fun splitPlanner_rejectsMismatchedTotals() {
        val stores = sampleContacts(100)
        val s1 = sampleAccount("a1", "sender1@gmail.com", dailyLimit = 100L)
        val s2 = sampleAccount("a2", "sender2@gmail.com", dailyLimit = 100L)

        val tooFew = SplitSendPlanner.validateAndPartition(
            contacts = stores,
            senderInputs = listOf(
                SenderSplitInput(s1, requestedCount = 40),
                SenderSplitInput(s2, requestedCount = 40)
            )
        )
        assertFalse(tooFew.isValid)
        assertTrue(tooFew.errors.any { it.contains("still unassigned", ignoreCase = true) })

        val tooMany = SplitSendPlanner.validateAndPartition(
            contacts = stores,
            senderInputs = listOf(
                SenderSplitInput(s1, requestedCount = 60),
                SenderSplitInput(s2, requestedCount = 50)
            )
        )
        assertFalse(tooMany.isValid)
        assertTrue(tooMany.errors.any { it.contains("exceeds", ignoreCase = true) })
    }

    @Test
    fun splitPlanner_rejectsNegativeRemainderQuotaOverflowDisconnectedAndMultiRemainder() {
        val stores = sampleContacts(50)
        val s1 = sampleAccount("a1", "sender1@gmail.com", dailyLimit = 20L, dailySentCount = 5L) // 15 left
        val s2 = sampleAccount("a2", "sender2@gmail.com", status = GmailAccountStatus.DISCONNECTED, dailyLimit = 100L)
        val s3 = sampleAccount("a3", "sender3@gmail.com", dailyLimit = 100L)

        val quotaAndDisconnected = SplitSendPlanner.validateAndPartition(
            contacts = stores,
            senderInputs = listOf(
                SenderSplitInput(s1, requestedCount = 20), // exceeds 15 remaining
                SenderSplitInput(s2, requestedCount = 10), // disconnected
                SenderSplitInput(s3, requestedCount = 20)
            )
        )
        assertFalse(quotaAndDisconnected.isValid)
        assertTrue(quotaAndDisconnected.errors.any { it.contains("remaining daily limit", ignoreCase = true) })
        assertTrue(quotaAndDisconnected.errors.any { it.contains("Reconnect", ignoreCase = true) })

        val negativeRemainder = SplitSendPlanner.validateAndPartition(
            contacts = stores,
            senderInputs = listOf(
                SenderSplitInput(s1, requestedCount = 10),
                SenderSplitInput(s3, requestedCount = 45),
                SenderSplitInput(sampleAccount("a4", "sender4@gmail.com"), takeRemainder = true)
            )
        )
        assertFalse(negativeRemainder.isValid)
        assertTrue(negativeRemainder.errors.any { it.contains("exceed", ignoreCase = true) })

        val multiRemainder = SplitSendPlanner.validateAndPartition(
            contacts = stores,
            senderInputs = listOf(
                SenderSplitInput(s1, takeRemainder = true),
                SenderSplitInput(s3, takeRemainder = true)
            )
        )
        assertFalse(multiRemainder.isValid)
        assertTrue(multiRemainder.errors.any { it.contains("only one Gmail sender", ignoreCase = true) })
    }

    @Test
    fun splitPlanner_excludesSuppressedUnsubscribedAndBouncedContacts() {
        val mixed = listOf(
            Contact(id = "ok1", email = "a@store1.com", status = ContactStatus.ACTIVE.name),
            Contact(id = "unsub", email = "b@store2.com", status = ContactStatus.UNSUBSCRIBED.name),
            Contact(id = "supp", email = "c@store3.com", status = ContactStatus.SUPPRESSED.name),
            Contact(id = "bounced", email = "d@store4.com", status = ContactStatus.BOUNCED.name),
            Contact(id = "ok2", email = "e@store5.com", status = ContactStatus.ACTIVE.name)
        )
        val s1 = sampleAccount("a1", "sender1@gmail.com", dailyLimit = 10L)
        val result = SplitSendPlanner.validateAndPartition(
            contacts = mixed,
            senderInputs = listOf(SenderSplitInput(s1, takeRemainder = true))
        )
        assertTrue(result.isValid)
        assertEquals(2, result.totalSendable)
        assertEquals(3, result.excludedSuppressedCount)
        assertEquals(setOf("ok1", "ok2"), result.allocations.first().assignedContacts.map { it.id }.toSet())
    }

    @Test
    fun splitPlanner_evenSplitRespectsQuotasAndEncodeDecodeRoundTrip() {
        val s1 = sampleAccount("a1", "sender1@gmail.com", dailyLimit = 10L, dailySentCount = 0L)
        val s2 = sampleAccount("a2", "sender2@gmail.com", dailyLimit = 100L, dailySentCount = 0L)
        val even = SplitSendPlanner.buildEvenCounts(totalSendable = 50, accounts = listOf(s1, s2))
        assertEquals(10, even["a1"])
        assertEquals(40, even["a2"])

        val encoded = SplitSendPlanner.encodeContactIds(listOf("c_1", "c_2", "c_1", " "))
        assertEquals(setOf("c_1", "c_2"), SplitSendPlanner.decodeContactIds(encoded))
        assertEquals(setOf("c_3", "c_4"), SplitSendPlanner.decodeContactIds("[\"c_3\",\"c_4\"]"))
    }
}
