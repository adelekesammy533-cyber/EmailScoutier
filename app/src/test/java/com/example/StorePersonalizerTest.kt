package com.example

import com.example.data.model.Contact
import com.example.scraper.DomainScrapeRow
import com.example.scraper.DomainScrapeStatus
import com.example.worker.StorePersonalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorePersonalizerTest {

    @Test
    fun `buildFields uses matching scrape row error status and domain store name`() {
        val contact = Contact(
            id = "c1",
            email = "owner@north-star-goods.com",
            firstName = "Maya",
            company = ""
        )
        val rows = listOf(
            DomainScrapeRow(
                input = "https://www.north-star-goods.com",
                domain = "north-star-goods.com",
                status = DomainScrapeStatus.ERROR,
                errorMessage = "HTTP 503 Service Unavailable"
            )
        )

        val fields = StorePersonalizer.buildFields(contact, rows)
        assertEquals("North Star Goods", fields.storeName)
        assertEquals("north-star-goods.com", fields.website)
        assertEquals("HTTP 503 Service Unavailable", fields.errorSeen)
        assertTrue(fields.storeIssue.contains("page-load", ignoreCase = true))
        assertTrue(fields.growthBlocker.isNotBlank())
        assertTrue(fields.opportunity.isNotBlank())
    }

    @Test
    fun `buildFields handles robots blocked and no-emails scrape rows`() {
        val contact = Contact(id = "c2", email = "hello@example-shop.org", company = "Example Shop")

        val robotsFields = StorePersonalizer.buildFields(
            contact,
            listOf(DomainScrapeRow(input = "example-shop.org", domain = "example-shop.org", status = DomainScrapeStatus.BLOCKED_ROBOTS))
        )
        assertTrue(robotsFields.errorSeen.contains("robots.txt", ignoreCase = true))

        val noEmailFields = StorePersonalizer.buildFields(
            contact,
            listOf(DomainScrapeRow(input = "example-shop.org", domain = "example-shop.org", status = DomainScrapeStatus.NO_EMAILS))
        )
        assertTrue(noEmailFields.storeIssue.contains("contact", ignoreCase = true))
    }

    @Test
    fun `buildFields prefers prefixed tag overrides over inferred values`() {
        val contact = Contact(
            id = "c3",
            email = "team@acme-store.io",
            company = "Acme Store",
            tags = listOf(
                "issue:slow mobile checkout",
                "error:404 on shipping guide",
                "blocker:high cart abandonment",
                "opportunity:one-page checkout"
            )
        )

        val fields = StorePersonalizer.buildFields(contact)
        assertEquals("slow mobile checkout", fields.storeIssue)
        assertEquals("404 on shipping guide", fields.errorSeen)
        assertEquals("high cart abandonment", fields.growthBlocker)
        assertEquals("one-page checkout", fields.opportunity)
    }

    @Test
    fun `buildFields falls back gracefully when store data is missing`() {
        val contact = Contact(
            id = "c4",
            email = "randomperson@gmail.com",
            firstName = "",
            company = ""
        )

        val fields = StorePersonalizer.buildFields(contact)
        assertEquals("your store", fields.storeName)
        assertEquals("your website", fields.website)
        assertTrue(fields.storeIssue.isNotBlank())
        assertTrue(fields.errorSeen.isNotBlank())
        assertTrue(fields.growthBlocker.isNotBlank())
        assertTrue(fields.opportunity.isNotBlank())
    }

    @Test
    fun `renderTemplate resolves all store tokens and strips unknown placeholders`() {
        val contact = Contact(
            id = "c5",
            email = "hi@sunset-apparel.co",
            firstName = "Sam",
            company = "Sunset Apparel",
            tags = listOf("shopify")
        )
        val template =
            "Hi {{firstName}}, for {{store_name}} ({{website}}): {{store_issue}} | {{error_seen}} | {{growth_blocker}} | {{opportunity}} {{unknown_field}} {{other}}"

        val rendered = StorePersonalizer.renderTemplate(template, contact)
        assertTrue(rendered.contains("Hi Sam,"))
        assertTrue(rendered.contains("Sunset Apparel"))
        assertTrue(rendered.contains("sunset-apparel.co"))
        assertTrue(rendered.contains("Shopify", ignoreCase = true))
        assertFalse("No raw {{ must remain", rendered.contains("{{"))
        assertFalse("No raw }} must remain", rendered.contains("}}"))
    }

    @Test
    fun `appendCta always appends once and composeFullPreviewBody keeps unsubscribe footer at bottom`() {
        val contact = Contact(id = "c6", email = "sales@brightgear.co", firstName = "Leo", company = "BrightGear")
        val cta = "Reply YES for a quick audit"

        val once = StorePersonalizer.appendCta("Hello Leo", cta)
        assertEquals("Hello Leo\n\n$cta", once)

        val twice = StorePersonalizer.appendCta(once, cta)
        assertEquals(once, twice)

        val defaultCta = StorePersonalizer.appendCta("Hello Leo", "   ")
        assertTrue(defaultCta.endsWith(StorePersonalizer.DEFAULT_CTA_TEXT))

        val full = StorePersonalizer.composeFullPreviewBody(
            bodyTemplate = "Hi {{firstName}} at {{store_name}}",
            ctaText = cta,
            contact = contact,
            unsubscribeFooterEnabled = true,
            unsubscribeFooterText = "Reply STOP to unsubscribe."
        )
        val bodyIdx = full.indexOf("Hi Leo at BrightGear")
        val ctaIdx = full.indexOf(cta)
        val footerIdx = full.indexOf("Reply STOP to unsubscribe.")
        assertTrue(bodyIdx in 0 until ctaIdx)
        assertTrue(ctaIdx < footerIdx)
        assertFalse(full.contains("{{"))
    }
}
