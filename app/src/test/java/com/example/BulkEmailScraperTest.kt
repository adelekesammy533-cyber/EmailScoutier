package com.example

import com.example.scraper.BulkEmailScraper
import com.example.scraper.DomainScrapeRow
import com.example.scraper.DomainScrapeStatus
import com.example.scraper.FetchOutcome
import com.example.scraper.HttpFetcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class BulkEmailScraperTest {

    @Test
    fun `parseInputLines splits trims deduplicates and respects batch cap`() {
        val raw = """
            acme.io
            https://startup.dev/contact,
            ACME.IO
            ; beta.org/
        """.trimIndent()
        val parsed = BulkEmailScraper.parseInputLines(raw)
        assertEquals(listOf("acme.io", "https://startup.dev/contact", "beta.org"), parsed)

        val oversized = (1..250).joinToString("\n") { "site$it.org" }
        assertEquals(BulkEmailScraper.MAX_BATCH_DOMAINS, BulkEmailScraper.parseInputLines(oversized).size)
    }

    @Test
    fun `normalizeUrl adds https and rejects unsafe schemes or credentials`() {
        val ok = BulkEmailScraper.normalizeUrl("company.io/team").getOrThrow()
        assertEquals("https://company.io/team", ok.url)
        assertEquals("company.io", ok.host)

        assertTrue(BulkEmailScraper.normalizeUrl("file:///etc/passwd").isFailure)
        assertTrue(BulkEmailScraper.normalizeUrl("javascript:alert(1)").isFailure)
        assertTrue(BulkEmailScraper.normalizeUrl("https://user:pass@company.io").isFailure)
    }

    @Test
    fun `SSRF guard blocks loopback private link-local metadata and ULA addresses`() {
        listOf(
            "127.0.0.1",
            "10.0.0.5",
            "172.16.0.1",
            "192.168.1.10",
            "169.254.169.254",
            "100.64.0.1",
            "0.0.0.0",
            "::1",
            "fc00::1"
        ).forEach { ip ->
            assertFalse("Expected $ip to be blocked", BulkEmailScraper.isPublicAddress(InetAddress.getByName(ip)))
        }
        assertTrue(BulkEmailScraper.isPublicAddress(InetAddress.getByName("93.184.216.34")))
        assertTrue(BulkEmailScraper.isPublicHost("localhost") { emptyList() }.isFailure)
        assertTrue(BulkEmailScraper.isPublicHost("printer.local") { emptyList() }.isFailure)
    }

    @Test
    fun `parseRobotsTxt honors Disallow and longer Allow rules`() {
        val policy = BulkEmailScraper.parseRobotsTxt(
            """
            User-agent: *
            Disallow: /private
            Disallow: /contact
            Allow: /contact-us
            """.trimIndent()
        )
        assertTrue(policy.isAllowed("/"))
        assertFalse(policy.isAllowed("/private/data"))
        assertFalse(policy.isAllowed("/contact"))
        assertTrue(policy.isAllowed("/contact-us"))
    }

    @Test
    fun `extractEmails parses mailto and entities while filtering junk and scripts`() {
        val html = """
            <html>
              <head><script>var secret = "hidden@company.io";</script></head>
              <body>
                <img src="logo@2x.png" />
                <a href="mailto:Sales%40Company.io?subject=Hello">Email Sales</a>
                <p>Support: help&#64;company&#46;io or partner@otherorg.org</p>
                <p>Ignore placeholder: test@example.com</p>
              </body>
            </html>
        """.trimIndent()

        val emails = BulkEmailScraper.extractEmails(html, preferredDomain = "www.company.io")
        assertEquals(listOf("help@company.io", "sales@company.io", "partner@otherorg.org"), emails)
    }

    @Test
    fun `scrapeRow returns distinct per-domain outcomes for found empty robots and error`() = runTest {
        val fetcher = object : HttpFetcher {
            override suspend fun fetchText(url: String): FetchOutcome = when (url) {
                "https://alpha.io/robots.txt" -> FetchOutcome.Ok(url, "text/plain", "User-agent: *\nAllow: /")
                "https://alpha.io/" -> FetchOutcome.Ok(url, "text/html", "<p>hello@alpha.io</p>")
                "https://alpha.io/contact" -> FetchOutcome.Ok(url, "text/html", "<a href='mailto:team@alpha.io'>Team</a>")
                "https://empty.org/robots.txt" -> FetchOutcome.HttpError(404, "Not Found")
                "https://empty.org/" -> FetchOutcome.Ok(url, "text/html", "<p>No emails published here.</p>")
                "https://blocked.net/robots.txt" -> FetchOutcome.Ok(url, "text/plain", "User-agent: *\nDisallow: /")
                "https://down.co/robots.txt" -> FetchOutcome.HttpError(404, "Not Found")
                else -> FetchOutcome.HttpError(500, "Server error")
            }
        }

        val found = BulkEmailScraper.scrapeRow(DomainScrapeRow(input = "alpha.io"), checkContactPages = true, fetcher = fetcher)
        assertEquals(DomainScrapeStatus.FOUND, found.status)
        assertEquals(listOf("hello@alpha.io", "team@alpha.io"), found.emails)
        assertEquals(found.emails.toSet(), found.selectedEmails)

        val empty = BulkEmailScraper.scrapeRow(DomainScrapeRow(input = "empty.org"), checkContactPages = false, fetcher = fetcher)
        assertEquals(DomainScrapeStatus.NO_EMAILS, empty.status)
        assertTrue(empty.emails.isEmpty())

        val blocked = BulkEmailScraper.scrapeRow(DomainScrapeRow(input = "blocked.net"), checkContactPages = true, fetcher = fetcher)
        assertEquals(DomainScrapeStatus.BLOCKED_ROBOTS, blocked.status)

        val failed = BulkEmailScraper.scrapeRow(DomainScrapeRow(input = "down.co"), checkContactPages = false, fetcher = fetcher)
        assertEquals(DomainScrapeStatus.ERROR, failed.status)
        assertTrue(failed.errorMessage.orEmpty().contains("500"))
    }

    @Test
    fun `buildCsvExport formats rows cleanly and neutralizes formula cells`() {
        val csv = BulkEmailScraper.buildCsvExport(
            listOf(
                DomainScrapeRow(
                    input = "alpha.io",
                    normalizedUrl = "https://alpha.io/",
                    domain = "alpha.io",
                    status = DomainScrapeStatus.FOUND,
                    emails = listOf("a@alpha.io", "b@alpha.io"),
                    pagesChecked = listOf("https://alpha.io/"),
                    errorMessage = "=SUM(A1:A2)"
                )
            )
        )
        assertTrue(csv.contains("\"alpha.io\",\"https://alpha.io/\",\"Found\",\"a@alpha.io; b@alpha.io\",\"1\",\"'=SUM(A1:A2)\""))
    }
}
