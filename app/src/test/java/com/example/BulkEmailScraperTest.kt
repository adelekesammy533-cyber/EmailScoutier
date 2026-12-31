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
    fun `parseInputLines splits trims deduplicates unlimited domains and tracks duplicates`() {
        val raw = """
            acme.io
            https://startup.dev/contact,
            ACME.IO
            ; beta.org/
        """.trimIndent()
        val parsed = BulkEmailScraper.parseInputLines(raw)
        assertEquals(listOf("acme.io", "https://startup.dev/contact", "beta.org"), parsed)

        val statsSmall = BulkEmailScraper.parseInputWithStats(raw)
        assertEquals(3, statsSmall.domains.size)
        assertEquals(1, statsSmall.duplicateCount)

        val largeBatch = (1..500).joinToString("\n") { "site$it.org" } + "\nsite1.org\nSITE250.ORG\nsite500.org/"
        val statsLarge = BulkEmailScraper.parseInputWithStats(largeBatch)
        assertEquals(500, statsLarge.domains.size)
        assertEquals(3, statsLarge.duplicateCount)
        assertEquals(500, BulkEmailScraper.parseInputLines(largeBatch).size)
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
                    emails = listOf("a@alpha.io", "owner@gmail.com"),
                    emailSources = mapOf(
                        "a@alpha.io" to "https://alpha.io/contact",
                        "owner@gmail.com" to "https://alpha.io/policies/privacy-policy"
                    ),
                    pagesChecked = listOf("https://alpha.io/", "https://alpha.io/contact"),
                    errorMessage = "=SUM(A1:A2)"
                )
            )
        )
        assertTrue(csv.contains("Email Sources"))
        assertTrue(
            csv.contains(
                "\"alpha.io\",\"https://alpha.io/\",\"Found\",\"a@alpha.io; owner@gmail.com\",\"a@alpha.io (/contact); owner@gmail.com (/policies/privacy-policy)\",\"2\",\"'=SUM(A1:A2)\""
            )
        )
    }

    @Test
    fun `deep crawl discovers header footer sitemap and policy pages with Gmail and source tracking`() = runTest {
        val fetcher = object : HttpFetcher {
            override suspend fun fetchText(url: String): FetchOutcome = when (url) {
                "https://shop.io/robots.txt" -> FetchOutcome.Ok(
                    url,
                    "text/plain",
                    """
                    User-agent: *
                    Allow: /
                    Disallow: /private-policy
                    Sitemap: https://shop.io/sitemap_pages.xml
                    """.trimIndent()
                )
                "https://shop.io/" -> FetchOutcome.Ok(
                    url,
                    "text/html",
                    """
                    <html>
                      <head>
                        <script type="application/ld+json">{"@type":"Organization","email":"schema@shop.io"}</script>
                      </head>
                      <body>
                        <header><a href="/pages/contact">Contact</a></header>
                        <nav><a href="/login">Login</a><a href="/account">Account</a></nav>
                        <footer>
                          <a href="/policies/shipping-policy">Shipping</a>
                          <a href="/private-policy">Private</a>
                          <a href="https://external.example/contact">External</a>
                        </footer>
                      </body>
                    </html>
                    """.trimIndent()
                )
                "https://shop.io/sitemap_pages.xml" -> FetchOutcome.Ok(
                    url,
                    "application/xml",
                    """
                    <urlset>
                      <url><loc>https://shop.io/faq</loc></url>
                      <url><loc>https://shop.io/checkout</loc></url>
                      <url><loc>https://shop.io/sitemap_products.xml</loc></url>
                    </urlset>
                    """.trimIndent()
                )
                "https://shop.io/pages/contact" -> FetchOutcome.Ok(
                    url,
                    "text/html",
                    "<a href='mailto:founder@gmail.com,support@shop.io'>Reach us</a>"
                )
                "https://shop.io/policies/shipping-policy" -> FetchOutcome.Ok(
                    url,
                    "text/html",
                    "<div data-email='shipping@shop.io'>Shipping help</div>"
                )
                "https://shop.io/faq" -> FetchOutcome.Ok(
                    url,
                    "text/html",
                    "<p>Questions? Email help.desk@gmail.com</p>"
                )
                "https://shop.io/private-policy" -> FetchOutcome.Ok(
                    url,
                    "text/html",
                    "<p>blocked@shop.io</p>"
                )
                else -> FetchOutcome.HttpError(404, "Not Found")
            }
        }

        val result = BulkEmailScraper.scrapeRow(
            DomainScrapeRow(input = "shop.io"),
            checkContactPages = true,
            fetcher = fetcher
        )
        assertEquals(DomainScrapeStatus.FOUND, result.status)
        assertTrue(result.emails.contains("schema@shop.io"))
        assertTrue(result.emails.contains("support@shop.io"))
        assertTrue(result.emails.contains("shipping@shop.io"))
        assertTrue(result.emails.contains("founder@gmail.com"))
        assertTrue(result.emails.contains("help.desk@gmail.com"))
        assertFalse("robots-disallowed page must not be crawled", result.emails.contains("blocked@shop.io"))
        assertFalse("login page must be skipped", result.pagesChecked.any { it.contains("/login") })
        assertFalse("account page must be skipped", result.pagesChecked.any { it.contains("/account") })
        assertFalse("checkout page must be skipped", result.pagesChecked.any { it.contains("/checkout") })

        assertEquals("https://shop.io/", result.emailSources["schema@shop.io"])
        assertEquals("https://shop.io/pages/contact", result.emailSources["founder@gmail.com"])
        assertEquals("https://shop.io/policies/shipping-policy", result.emailSources["shipping@shop.io"])
        assertEquals("https://shop.io/faq", result.emailSources["help.desk@gmail.com"])
    }
}
