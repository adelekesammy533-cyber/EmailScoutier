package com.example.scraper

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

enum class DomainScrapeStatus(val label: String) {
    PENDING("Pending"),
    RUNNING("Scanning"),
    FOUND("Found"),
    NO_EMAILS("No Emails"),
    BLOCKED_ROBOTS("Blocked (robots.txt)"),
    ERROR("Error"),
    CANCELLED("Cancelled")
}

data class DomainScrapeRow(
    val id: String = UUID.randomUUID().toString(),
    val input: String,
    val normalizedUrl: String = "",
    val domain: String = "",
    val status: DomainScrapeStatus = DomainScrapeStatus.PENDING,
    val emails: List<String> = emptyList(),
    val emailSources: Map<String, String> = emptyMap(),
    val pagesChecked: List<String> = emptyList(),
    val detectedIssues: List<String> = emptyList(),
    val errorMessage: String? = null,
    val durationMs: Long = 0L,
    val selectedEmails: Set<String> = emptySet()
)

data class NormalizedTarget(
    val originalInput: String,
    val url: String,
    val scheme: String,
    val host: String,
    val port: Int,
    val path: String
)

data class RobotsPolicy(
    val disallowPaths: List<String> = emptyList(),
    val allowPaths: List<String> = emptyList(),
    val sitemapUrls: List<String> = emptyList()
) {
    fun isAllowed(path: String): Boolean {
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        // Longest matching directive wins (RFC 9309 convention)
        var bestAllowLen = -1
        for (rule in allowPaths) {
            if (rule.isNotEmpty() && cleanPath.startsWith(rule) && rule.length > bestAllowLen) {
                bestAllowLen = rule.length
            }
        }
        var bestDisallowLen = -1
        for (rule in disallowPaths) {
            if (rule.isNotEmpty() && cleanPath.startsWith(rule) && rule.length > bestDisallowLen) {
                bestDisallowLen = rule.length
            }
        }
        return when {
            bestDisallowLen < 0 -> true
            bestAllowLen >= bestDisallowLen -> true
            else -> false
        }
    }
}

interface HttpFetcher {
    suspend fun fetchText(url: String): FetchOutcome
}

sealed interface FetchOutcome {
    data class Ok(val finalUrl: String, val contentType: String, val body: String) : FetchOutcome
    data class HttpError(val code: Int, val message: String) : FetchOutcome
    data class Blocked(val reason: String) : FetchOutcome
    data class NetworkError(val message: String) : FetchOutcome
}

data class ParsedDomainBatch(
    val domains: List<String>,
    val duplicateCount: Int
)

enum class EmailValidityLabel(val label: String) {
    VALID_BUSINESS("Business"),
    GMAIL_PERSONAL("Personal"),
    ROLE_BASED("Role"),
    SUSPICIOUS("Check")
}

object BulkEmailScraper {
    const val DEFAULT_CHUNK_SIZE = 50
    const val MAX_PAGES_PER_DOMAIN = 25
    private const val MAX_SITEMAPS_PER_DOMAIN = 3
    private const val PER_DOMAIN_TIMEOUT_MS = 30_000L
    private const val MAX_RESPONSE_BYTES = 1_048_576 // 1 MB safety cap per page
    private const val MAX_REDIRECTS = 3
    private const val SUBPAGE_PARALLELISM = 3
    private const val USER_AGENT = "EmailScoutierContactFinder/2.2"

    private val ROLE_LOCAL_PREFIXES = setOf(
        "info", "support", "help", "sales", "contact", "hello", "hi", "admin",
        "team", "orders", "billing", "service", "customerservice", "privacy",
        "legal", "press", "media", "wholesale", "hr", "careers", "office", "noreply", "no-reply"
    )

    private val PERSONAL_MAIL_DOMAINS = setOf(
        "gmail.com", "googlemail.com", "yahoo.com", "outlook.com", "hotmail.com",
        "live.com", "icloud.com", "me.com", "aol.com", "proton.me", "protonmail.com"
    )

    fun classifyEmail(email: String): EmailValidityLabel {
        val clean = email.trim().lowercase(Locale.ROOT)
        if (clean.isBlank() || !clean.contains('@')) return EmailValidityLabel.SUSPICIOUS
        val local = clean.substringBefore('@')
        val domain = clean.substringAfter('@')
        if (local.startsWith("noreply") || local.startsWith("no-reply") || local.startsWith("donotreply") || local.length > 48 || !domain.contains('.')) {
            return EmailValidityLabel.SUSPICIOUS
        }
        if (domain in PERSONAL_MAIL_DOMAINS) {
            return EmailValidityLabel.GMAIL_PERSONAL
        }
        if (local in ROLE_LOCAL_PREFIXES) {
            return EmailValidityLabel.ROLE_BASED
        }
        return EmailValidityLabel.VALID_BUSINESS
    }

    private val SECONDARY_CONTACT_PATHS = listOf(
        "/contact",
        "/contact-us",
        "/pages/contact",
        "/pages/contact-us",
        "/policies/contact-information",
        "/about",
        "/about-us",
        "/pages/about",
        "/pages/about-us",
        "/policies",
        "/policies/privacy-policy",
        "/policies/terms-of-service",
        "/policies/refund-policy",
        "/policies/shipping-policy",
        "/support",
        "/customer-service",
        "/help",
        "/faq",
        "/faqs",
        "/pages/faq",
        "/shipping",
        "/shipping-policy",
        "/returns",
        "/return-policy",
        "/refund-policy",
        "/privacy",
        "/privacy-policy",
        "/terms",
        "/terms-of-service",
        "/terms-and-conditions"
    )

    private val RELEVANT_PAGE_KEYWORDS = listOf(
        "contact", "about", "policy", "policies", "shipping", "return", "refund",
        "faq", "terms", "privacy", "legal", "imprint", "support", "help",
        "customer-service", "get-in-touch", "our-story", "story", "team", "wholesale",
        "press", "inquiry", "enquiry"
    )

    private val EXCLUDED_PATH_SEGMENTS = listOf(
        "/login", "/signin", "/sign-in", "/logout", "/signout", "/sign-out",
        "/account", "/my-account", "/cart", "/checkout", "/wp-admin", "/admin",
        "/auth", "/oauth", "/register", "/signup", "/sign-up", "/password",
        "/reset-password", "/paywall", "/members", "/billing", "/orders"
    )

    private val EMAIL_REGEX = Pattern.compile(
        "[a-zA-Z0-9._%+\\-]{1,64}@[a-zA-Z0-9](?:[a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])?(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])?)*\\.[a-zA-Z]{2,24}"
    )

    private val MAILTO_REGEX = Pattern.compile(
        "mailto:([^\"'\\s<>?#]+)",
        Pattern.CASE_INSENSITIVE
    )

    private val HREF_REGEX = Pattern.compile(
        "<a\\b[^>]*\\bhref\\s*=\\s*[\"']([^\"'#][^\"']*)[\"'][^>]*>([\\s\\S]*?)</a>",
        Pattern.CASE_INSENSITIVE
    )

    private val SITEMAP_LOC_REGEX = Pattern.compile(
        "<loc>\\s*([^<\\s]+)\\s*</loc>",
        Pattern.CASE_INSENSITIVE
    )

    private val JSON_LD_SCRIPT_REGEX = Regex(
        "<script[^>]*type\\s*=\\s*[\"']application/ld\\+json[\"'][^>]*>([\\s\\S]*?)</script>",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val JSON_EMAIL_REGEX = Pattern.compile(
        "\"email\"\\s*:\\s*\"([^\"]+)\"",
        Pattern.CASE_INSENSITIVE
    )

    private val DATA_EMAIL_ATTR_REGEX = Pattern.compile(
        "\\bdata-(?:email|mail|contact-email)\\s*=\\s*[\"']([^\"']+)[\"']",
        Pattern.CASE_INSENSITIVE
    )

    private val SCRIPT_STYLE_REGEX = Regex(
        "<(script|style|noscript)[^>]*>[\\s\\S]*?</\\1>",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val HTML_TAG_REGEX = Regex("<[^>]+>")

    private val BLOCKED_EXTENSIONS = setOf(
        "png", "jpg", "jpeg", "gif", "webp", "svg", "ico",
        "css", "js", "mjs", "map", "woff", "woff2", "ttf", "otf",
        "mp4", "mp3", "webm", "avi", "mov", "zip", "pdf", "json", "xml"
    )

    private val IGNORED_EMAIL_DOMAINS = setOf(
        "example.com", "example.org", "example.net",
        "test.com", "domain.com", "yourdomain.com", "email.com",
        "sentry.io", "sentry-next.wixpress.com", "wixpress.com",
        "w3.org", "schema.org", "googleapis.com", "googleusercontent.com",
        "cloudflare.com"
    )

    private val defaultHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    val defaultFetcher: HttpFetcher = OkHttpSafeFetcher(
        client = defaultHttpClient,
        dnsResolver = { host -> InetAddress.getAllByName(host).toList() }
    )

    fun parseInputWithStats(rawText: String): ParsedDomainBatch {
        if (rawText.isBlank()) return ParsedDomainBatch(emptyList(), 0)
        val seenKeys = HashSet<String>()
        val unique = ArrayList<String>()
        var duplicates = 0
        rawText.split(Regex("[\\r\\n,;\\s]+"))
            .forEach { raw ->
                val token = raw.trim().trimEnd('/')
                if (token.isNotEmpty()) {
                    val key = token.lowercase(Locale.ROOT)
                    if (seenKeys.add(key)) {
                        unique.add(token)
                    } else {
                        duplicates++
                    }
                }
            }
        return ParsedDomainBatch(domains = unique, duplicateCount = duplicates)
    }

    fun parseInputLines(rawText: String): List<String> = parseInputWithStats(rawText).domains

    fun normalizeUrl(raw: String): Result<NormalizedTarget> {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Empty domain or URL."))
        }
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        return try {
            val uri = URI(withScheme)
            val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
            if (scheme != "http" && scheme != "https") {
                return Result.failure(IllegalArgumentException("Only http:// and https:// URLs are allowed."))
            }
            if (!uri.rawUserInfo.isNullOrBlank()) {
                return Result.failure(IllegalArgumentException("Embedded credentials in URLs are not allowed."))
            }
            val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
            if (host.isBlank() || (!host.contains('.') && host != "localhost")) {
                return Result.failure(IllegalArgumentException("Invalid domain name: $host"))
            }
            val port = uri.port
            val path = uri.rawPath.orEmpty().ifBlank { "/" }
            val rebuilt = URI(scheme, null, host, port, path, uri.rawQuery, null).toString()
            Result.success(
                NormalizedTarget(
                    originalInput = trimmed,
                    url = rebuilt,
                    scheme = scheme,
                    host = host,
                    port = port,
                    path = path
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid URL format: $trimmed"))
        }
    }

    fun isPublicAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return false
        }
        val bytes = address.address
        if (address is Inet4Address && bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // Block 0.0.0.0/8, 100.64.0.0/10 (CGNAT), 169.254.0.0/16 (cloud metadata), 192.0.0.0/24, 198.18.0.0/15
            if (b0 == 0) return false
            if (b0 == 100 && b1 in 64..127) return false
            if (b0 == 169 && b1 == 254) return false
            if (b0 == 192 && b1 == 0 && (bytes[2].toInt() and 0xFF) == 0) return false
            if (b0 == 198 && (b1 == 18 || b1 == 19)) return false
            if (b0 >= 224) return false
        } else if (address is Inet6Address && bytes.size == 16) {
            val first = bytes[0].toInt() and 0xFF
            // Block IPv6 ULA fc00::/7
            if ((first and 0xFE) == 0xFC) return false
            // Block IPv4-mapped IPv6 addresses unless embedded IPv4 is public
            val isMappedV4 = (0..9).all { bytes[it] == 0.toByte() } &&
                bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
            if (isMappedV4) {
                val v4 = InetAddress.getByAddress(bytes.copyOfRange(12, 16))
                return isPublicAddress(v4)
            }
        }
        return true
    }

    fun isPublicHost(host: String, dnsResolver: (String) -> List<InetAddress>): Result<Unit> {
        val clean = host.trim().lowercase(Locale.ROOT).trimEnd('.')
        if (clean == "localhost" || clean.endsWith(".local") || clean.endsWith(".internal")) {
            return Result.failure(SecurityException("Local or private host blocked: $clean"))
        }
        return try {
            val resolved = dnsResolver(clean)
            if (resolved.isEmpty()) {
                Result.failure(IllegalArgumentException("Could not resolve host: $clean"))
            } else if (resolved.any { !isPublicAddress(it) }) {
                Result.failure(SecurityException("Private, loopback, or restricted IP blocked for $clean"))
            } else {
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("DNS resolution failed for $clean"))
        }
    }

    fun parseRobotsTxt(robotsBody: String): RobotsPolicy {
        val disallow = mutableListOf<String>()
        val allow = mutableListOf<String>()
        val sitemaps = LinkedHashSet<String>()
        var appliesToUs = false
        var sawRuleInGroup = false

        for (rawLine in robotsBody.lineSequence()) {
            val line = rawLine.substringBefore('#').trim()
            if (line.isBlank()) {
                if (sawRuleInGroup) {
                    appliesToUs = false
                    sawRuleInGroup = false
                }
                continue
            }
            val colonIdx = line.indexOf(':')
            if (colonIdx <= 0) continue
            val key = line.substring(0, colonIdx).trim().lowercase(Locale.ROOT)
            val value = line.substring(colonIdx + 1).trim()
            when (key) {
                "user-agent" -> {
                    if (sawRuleInGroup) {
                        appliesToUs = false
                        sawRuleInGroup = false
                    }
                    val agent = value.lowercase(Locale.ROOT)
                    if (agent == "*" || agent.contains("emailscoutier")) {
                        appliesToUs = true
                    }
                }
                "disallow" -> if (appliesToUs) {
                    sawRuleInGroup = true
                    if (value.isNotEmpty()) disallow.add(value)
                }
                "allow" -> if (appliesToUs) {
                    sawRuleInGroup = true
                    if (value.isNotEmpty()) allow.add(value)
                }
                "sitemap" -> {
                    if (value.startsWith("http://", ignoreCase = true) ||
                        value.startsWith("https://", ignoreCase = true)
                    ) {
                        sitemaps.add(value)
                    }
                }
            }
        }
        return RobotsPolicy(
            disallowPaths = disallow,
            allowPaths = allow,
            sitemapUrls = sitemaps.toList()
        )
    }

    fun extractEmails(html: String, preferredDomain: String = ""): List<String> {
        if (html.isBlank()) return emptyList()
        val found = LinkedHashSet<String>()

        // 1. Parse mailto: links (including comma/semicolon-separated addresses) before stripping tags
        val mailtoMatcher = MAILTO_REGEX.matcher(html)
        while (mailtoMatcher.find()) {
            val raw = mailtoMatcher.group(1).orEmpty()
            val decoded = try {
                URLDecoder.decode(raw, StandardCharsets.UTF_8.name())
            } catch (_: Exception) {
                raw
            }
            decoded.split(',', ';').forEach { part ->
                normalizeAndFilterEmail(part)?.let { found.add(it) }
            }
        }

        // 2. Parse structured data JSON-LD "email" fields (common on Shopify/WooCommerce stores)
        JSON_LD_SCRIPT_REGEX.findAll(html).forEach { block ->
            val jsonMatcher = JSON_EMAIL_REGEX.matcher(block.groupValues[1])
            while (jsonMatcher.find()) {
                val raw = jsonMatcher.group(1).orEmpty()
                    .replace("\\u0040", "@", ignoreCase = true)
                    .replace("\\u002e", ".", ignoreCase = true)
                    .removePrefix("mailto:")
                normalizeAndFilterEmail(raw)?.let { found.add(it) }
            }
        }

        // 3. Parse data-email / data-mail / data-contact-email HTML attributes
        val dataEmailMatcher = DATA_EMAIL_ATTR_REGEX.matcher(html)
        while (dataEmailMatcher.find()) {
            val raw = dataEmailMatcher.group(1).orEmpty().removePrefix("mailto:")
            normalizeAndFilterEmail(raw)?.let { found.add(it) }
        }

        // 4. Strip script/style/noscript blocks and HTML tags (keeping header, footer, body, nav text)
        val stripped = html
            .replace(SCRIPT_STYLE_REGEX, " ")
            .replace(HTML_TAG_REGEX, " ")
            .replace("&#64;", "@")
            .replace("&#x40;", "@", ignoreCase = true)
            .replace("&commat;", "@", ignoreCase = true)
            .replace("&#46;", ".")
            .replace("&#x2e;", ".", ignoreCase = true)
            .replace("&period;", ".", ignoreCase = true)
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("\\u0040", "@", ignoreCase = true)
            .replace("\\u002e", ".", ignoreCase = true)

        val matcher = EMAIL_REGEX.matcher(stripped)
        while (matcher.find()) {
            normalizeAndFilterEmail(matcher.group().orEmpty())?.let { found.add(it) }
        }

        val cleanDomain = preferredDomain.trim().lowercase(Locale.ROOT).removePrefix("www.")
        return if (cleanDomain.isBlank()) {
            found.toList()
        } else {
            found.sortedWith(
                compareByDescending<String> {
                    val d = it.substringAfter('@')
                    d == cleanDomain || d.endsWith(".$cleanDomain")
                }.thenBy { it }
            )
        }
    }

    fun extractRelevantLinks(html: String, baseUrl: String, targetHost: String): List<String> {
        if (html.isBlank()) return emptyList()
        val baseUri = try {
            URI(baseUrl)
        } catch (_: Exception) {
            return emptyList()
        }
        val cleanTargetHost = targetHost.trim().lowercase(Locale.ROOT).removePrefix("www.")
        val discovered = LinkedHashSet<String>()
        val matcher = HREF_REGEX.matcher(html)
        while (matcher.find()) {
            val rawHref = matcher.group(1).orEmpty().trim()
            if (rawHref.isBlank() ||
                rawHref.startsWith("mailto:", ignoreCase = true) ||
                rawHref.startsWith("tel:", ignoreCase = true) ||
                rawHref.startsWith("javascript:", ignoreCase = true) ||
                rawHref.startsWith("data:", ignoreCase = true)
            ) {
                continue
            }
            val resolvedUrl = resolveSameDomainPage(baseUri, rawHref, cleanTargetHost) ?: continue
            val anchorText = matcher.group(2).orEmpty()
                .replace(HTML_TAG_REGEX, " ")
                .lowercase(Locale.ROOT)
            val pathLower = try {
                URI(resolvedUrl).rawPath.orEmpty().lowercase(Locale.ROOT)
            } catch (_: Exception) {
                ""
            }
            if (isRelevantStorePath(pathLower) || RELEVANT_PAGE_KEYWORDS.any { anchorText.contains(it) }) {
                discovered.add(resolvedUrl)
            }
        }
        return discovered.toList()
    }

    fun extractSitemapUrls(xmlBody: String, targetHost: String): Pair<List<String>, List<String>> {
        if (xmlBody.isBlank()) return emptyList<String>() to emptyList()
        val cleanTargetHost = targetHost.trim().lowercase(Locale.ROOT).removePrefix("www.")
        val childSitemaps = LinkedHashSet<String>()
        val pageUrls = LinkedHashSet<String>()
        val matcher = SITEMAP_LOC_REGEX.matcher(xmlBody)
        while (matcher.find()) {
            val rawLoc = matcher.group(1).orEmpty().trim()
            val normalized = normalizeUrl(rawLoc).getOrNull() ?: continue
            val locHost = normalized.host.removePrefix("www.")
            if (locHost != cleanTargetHost) continue
            val pathLower = normalized.path.lowercase(Locale.ROOT)
            if (isExcludedPath(pathLower)) continue
            if (pathLower.endsWith(".xml") || pathLower.contains("sitemap")) {
                if (pathLower.contains("product") || pathLower.contains("image") || pathLower.contains("video")) {
                    continue
                }
                childSitemaps.add(normalized.url)
            } else if (!hasBlockedExtension(pathLower) && isRelevantStorePath(pathLower)) {
                pageUrls.add(normalized.url.substringBefore('#'))
            }
        }
        return pageUrls.toList() to childSitemaps.toList()
    }

    fun formatSourcePage(sourceUrl: String, domain: String): String {
        if (sourceUrl.isBlank()) return ""
        return try {
            val uri = URI(sourceUrl)
            val path = uri.rawPath.orEmpty().ifBlank { "/" }
            val host = uri.host?.lowercase(Locale.ROOT).orEmpty().removePrefix("www.")
            val cleanDomain = domain.lowercase(Locale.ROOT).removePrefix("www.")
            if (host.isNotBlank() && cleanDomain.isNotBlank() && host != cleanDomain) {
                "$host$path"
            } else {
                if (path == "/") "/ (home)" else path
            }
        } catch (_: Exception) {
            sourceUrl
        }
    }

    private fun resolveSameDomainPage(baseUri: URI, rawHref: String, cleanTargetHost: String): String? {
        val resolved = try {
            baseUri.resolve(rawHref.replace("&amp;", "&"))
        } catch (_: Exception) {
            return null
        }
        val scheme = resolved.scheme?.lowercase(Locale.ROOT).orEmpty()
        if (scheme != "http" && scheme != "https") return null
        val host = resolved.host?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
        if (host != cleanTargetHost) return null
        val rawPath = resolved.rawPath.orEmpty().ifBlank { "/" }
        val pathLower = rawPath.lowercase(Locale.ROOT)
        if (isExcludedPath(pathLower) || hasBlockedExtension(pathLower)) return null
        val normalizedPath = if (rawPath.length > 1) rawPath.trimEnd('/') else rawPath
        return try {
            URI(scheme, null, resolved.host, resolved.port, normalizedPath, null, null).toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun isRelevantStorePath(pathLower: String): Boolean {
        return RELEVANT_PAGE_KEYWORDS.any { pathLower.contains(it) }
    }

    private fun isExcludedPath(pathLower: String): Boolean {
        return EXCLUDED_PATH_SEGMENTS.any { seg ->
            pathLower == seg || pathLower.startsWith("$seg/") || pathLower.contains("$seg?")
        }
    }

    private fun hasBlockedExtension(pathLower: String): Boolean {
        val ext = pathLower.substringAfterLast('.', "")
        return ext.isNotEmpty() && ext.length <= 5 && ext in BLOCKED_EXTENSIONS
    }

    private fun normalizeAndFilterEmail(raw: String): String? {
        val candidate = raw.trim().trim('.', ',', ';', ':', ')', '(', ']', '[', '<', '>')
            .lowercase(Locale.ROOT)
        if (candidate.length < 5 || candidate.length > 254) return null
        val matcher = EMAIL_REGEX.matcher(candidate)
        if (!matcher.matches()) return null

        val local = candidate.substringBefore('@')
        val domain = candidate.substringAfter('@')
        if (local.startsWith('.') || local.endsWith('.') || local.contains("..")) return null
        if (domain in IGNORED_EMAIL_DOMAINS) return null
        val tld = domain.substringAfterLast('.')
        if (tld in BLOCKED_EXTENSIONS) return null
        if (candidate.contains("@2x") || candidate.contains("@3x")) return null
        return candidate
    }

    suspend fun scrapeRow(
        row: DomainScrapeRow,
        checkContactPages: Boolean = true,
        fetcher: HttpFetcher = defaultFetcher
    ): DomainScrapeRow {
        val startMs = System.currentTimeMillis()
        val deadlineMs = startMs + PER_DOMAIN_TIMEOUT_MS
        val normalizedRes = normalizeUrl(row.input)
        if (normalizedRes.isFailure) {
            return row.copy(
                status = DomainScrapeStatus.ERROR,
                errorMessage = normalizedRes.exceptionOrNull()?.message ?: "Invalid URL",
                durationMs = System.currentTimeMillis() - startMs
            )
        }
        val target = normalizedRes.getOrThrow()
        val origin = buildOrigin(target.scheme, target.host, target.port)
        val cleanTargetHost = target.host.removePrefix("www.")

        // 1. Check robots.txt politely before fetching HTML pages or sitemaps
        val robotsPolicy = when (val robotsOutcome = fetcher.fetchText("$origin/robots.txt")) {
            is FetchOutcome.Ok -> parseRobotsTxt(robotsOutcome.body)
            is FetchOutcome.Blocked -> {
                return row.copy(
                    normalizedUrl = target.url,
                    domain = target.host,
                    status = DomainScrapeStatus.ERROR,
                    errorMessage = robotsOutcome.reason,
                    durationMs = System.currentTimeMillis() - startMs
                )
            }
            else -> RobotsPolicy()
        }

        val queue = ArrayDeque<String>()
        val queuedOrVisited = LinkedHashSet<String>()

        fun enqueueIfAllowed(url: String) {
            val norm = normalizeUrl(url).getOrNull() ?: return
            if (norm.host.removePrefix("www.") != cleanTargetHost) return
            val pathLower = norm.path.lowercase(Locale.ROOT)
            if (isExcludedPath(pathLower) || hasBlockedExtension(pathLower)) return
            if (!robotsPolicy.isAllowed(norm.path)) return
            val canonicalKey = "${norm.scheme}://$cleanTargetHost${norm.path.trimEnd('/').ifBlank { "/" }}"
            if (queuedOrVisited.add(canonicalKey)) {
                queue.addLast(norm.url)
            }
        }

        // Prioritize the target/homepage URL first
        enqueueIfAllowed(target.url)
        if (target.path != "/" && checkContactPages) {
            enqueueIfAllowed("$origin/")
        }

        val emailSources = LinkedHashMap<String, String>()
        val pagesChecked = mutableListOf<String>()
        var lastError: String? = null
        var anyPageSucceeded = false
        var homeHtml = ""
        var sitemapDiscoveryDone = !checkContactPages
        var commonPathsEnqueued = !checkContactPages
        var blockReason: String? = null

        // Crawl loop with strict per-domain page cap, parallel subpage batches, and timeout
        while (pagesChecked.size < MAX_PAGES_PER_DOMAIN && System.currentTimeMillis() < deadlineMs) {
            // Once homepage is attempted, expand with sitemap.xml and common store paths
            if (pagesChecked.size >= 1 && !commonPathsEnqueued) {
                commonPathsEnqueued = true
                SECONDARY_CONTACT_PATHS.forEach { path ->
                    enqueueIfAllowed("$origin$path")
                }
            }
            if (pagesChecked.size >= 1 && !sitemapDiscoveryDone && System.currentTimeMillis() < deadlineMs) {
                sitemapDiscoveryDone = true
                val sitemapsToFetch = ArrayDeque<String>()
                val seenSitemaps = LinkedHashSet<String>()
                (robotsPolicy.sitemapUrls + listOf("$origin/sitemap.xml")).forEach { sm ->
                    val smNorm = normalizeUrl(sm).getOrNull() ?: return@forEach
                    if (smNorm.host.removePrefix("www.") == cleanTargetHost &&
                        robotsPolicy.isAllowed(smNorm.path) &&
                        seenSitemaps.add(smNorm.url)
                    ) {
                        sitemapsToFetch.addLast(smNorm.url)
                    }
                }
                var fetchedSitemaps = 0
                while (sitemapsToFetch.isNotEmpty() &&
                    fetchedSitemaps < MAX_SITEMAPS_PER_DOMAIN &&
                    System.currentTimeMillis() < deadlineMs
                ) {
                    val smUrl = sitemapsToFetch.removeFirst()
                    fetchedSitemaps++
                    when (val smRes = fetcher.fetchText(smUrl)) {
                        is FetchOutcome.Ok -> {
                            val (smPages, nestedSitemaps) = extractSitemapUrls(smRes.body, target.host)
                            smPages.forEach { enqueueIfAllowed(it) }
                            nestedSitemaps.forEach { nested ->
                                val nestedNorm = normalizeUrl(nested).getOrNull() ?: return@forEach
                                if (robotsPolicy.isAllowed(nestedNorm.path) && seenSitemaps.add(nestedNorm.url)) {
                                    sitemapsToFetch.addLast(nestedNorm.url)
                                }
                            }
                        }
                        else -> Unit
                    }
                }
            }

            if (queue.isEmpty()) break
            val remainingSlots = (MAX_PAGES_PER_DOMAIN - pagesChecked.size).coerceAtLeast(1)
            val batchSize = if (pagesChecked.isEmpty()) 1 else minOf(SUBPAGE_PARALLELISM, remainingSlots, queue.size)
            val batchUrls = buildList {
                repeat(batchSize) {
                    if (queue.isNotEmpty()) add(queue.removeFirst())
                }
            }

            val outcomes = coroutineScope {
                batchUrls.map { url ->
                    async { url to fetcher.fetchText(url) }
                }.awaitAll()
            }

            var stopDueToBlock = false
            for ((pageUrl, res) in outcomes) {
                when (res) {
                    is FetchOutcome.Ok -> {
                        anyPageSucceeded = true
                        val recordedUrl = res.finalUrl.ifBlank { pageUrl }
                        if (pagesChecked.isEmpty()) {
                            homeHtml = res.body
                        }
                        if (pagesChecked.size < MAX_PAGES_PER_DOMAIN) {
                            pagesChecked.add(recordedUrl)
                        }
                        val pageEmails = extractEmails(res.body, preferredDomain = target.host)
                        pageEmails.forEach { email ->
                            emailSources.putIfAbsent(email, recordedUrl)
                        }
                        // Discover relevant internal links from header, nav, footer, and page body
                        if (checkContactPages && pagesChecked.size < MAX_PAGES_PER_DOMAIN) {
                            extractRelevantLinks(res.body, recordedUrl, target.host).forEach { link ->
                                enqueueIfAllowed(link)
                            }
                        }
                    }
                    is FetchOutcome.Blocked -> {
                        lastError = res.reason
                        if (pageUrl == target.url) {
                            blockReason = res.reason
                            stopDueToBlock = true
                        }
                    }
                    is FetchOutcome.HttpError -> {
                        if (pageUrl == target.url) {
                            lastError = "HTTP ${res.code}: ${res.message}"
                        }
                    }
                    is FetchOutcome.NetworkError -> {
                        if (pageUrl == target.url) {
                            lastError = res.message
                        }
                    }
                }
            }
            if (stopDueToBlock) break
        }

        if (queuedOrVisited.isEmpty() && blockReason == null && !anyPageSucceeded) {
            return row.copy(
                normalizedUrl = target.url,
                domain = target.host,
                status = DomainScrapeStatus.BLOCKED_ROBOTS,
                detectedIssues = listOf("robots.txt blocks crawling of public store pages"),
                errorMessage = "Disallowed by robots.txt",
                durationMs = System.currentTimeMillis() - startMs
            )
        }

        val orderedEmails = emailSources.keys.sortedWith(
            compareByDescending<String> {
                val emailDomain = it.substringAfter('@')
                emailDomain == cleanTargetHost || emailDomain.endsWith(".$cleanTargetHost")
            }.thenBy { it }
        )
        val orderedSources = linkedMapOf<String, String>()
        orderedEmails.forEach { email ->
            emailSources[email]?.let { orderedSources[email] = it }
        }

        val status = when {
            orderedEmails.isNotEmpty() -> DomainScrapeStatus.FOUND
            anyPageSucceeded -> DomainScrapeStatus.NO_EMAILS
            else -> DomainScrapeStatus.ERROR
        }

        val issues = detectStoreIssues(
            homeHtml = homeHtml,
            status = status,
            emailsFound = orderedEmails.size,
            pagesChecked = pagesChecked,
            errorMessage = lastError
        )

        return row.copy(
            normalizedUrl = target.url,
            domain = target.host,
            status = status,
            emails = orderedEmails,
            emailSources = orderedSources,
            pagesChecked = pagesChecked,
            detectedIssues = issues,
            errorMessage = if (status == DomainScrapeStatus.ERROR) (lastError ?: "Unable to fetch page") else null,
            durationMs = System.currentTimeMillis() - startMs,
            selectedEmails = orderedEmails.toSet()
        )
    }

    fun detectStoreIssues(
        homeHtml: String,
        status: DomainScrapeStatus,
        emailsFound: Int,
        pagesChecked: List<String>,
        errorMessage: String? = null
    ): List<String> {
        val issues = mutableListOf<String>()
        if (status == DomainScrapeStatus.BLOCKED_ROBOTS) {
            issues.add("robots.txt blocks crawling of key store pages")
            return issues
        }
        if (status == DomainScrapeStatus.ERROR) {
            issues.add(errorMessage?.take(90)?.ifBlank { "Homepage failed to load properly" } ?: "Homepage failed to load properly")
            return issues
        }
        if (emailsFound == 0) {
            issues.add("No direct public contact email visible on checked store pages")
        }
        val lower = homeHtml.lowercase(Locale.ROOT)
        if (lower.isNotBlank()) {
            val titleMatch = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(homeHtml)
            val titleText = titleMatch?.groupValues?.getOrNull(1)?.replace(HTML_TAG_REGEX, "")?.trim().orEmpty()
            if (titleText.length < 10) {
                issues.add("Homepage title tag is missing or too short for SEO")
            }
            if (!Regex("""<meta[^>]+name\s*=\s*["']description["']""", RegexOption.IGNORE_CASE).containsMatchIn(homeHtml)) {
                issues.add("Missing meta description on homepage")
            }
            if (!lower.contains("<h1")) {
                issues.add("No primary H1 heading detected on homepage")
            }
            val checkedLower = pagesChecked.joinToString(" ").lowercase(Locale.ROOT)
            val hasPolicy = checkedLower.contains("policy") || checkedLower.contains("refund") || checkedLower.contains("return") || lower.contains("refund") || lower.contains("return policy")
            if (!hasPolicy) {
                issues.add("Return/refund policy link not prominent on homepage")
            }
            val hasFaq = checkedLower.contains("faq") || lower.contains("faq") || lower.contains("frequently asked")
            if (!hasFaq) {
                issues.add("No clear FAQ/help section linked from homepage")
            }
        }
        return issues.distinct().take(5)
    }

    fun buildCsvExport(rows: List<DomainScrapeRow>): String {
        val sb = StringBuilder()
        sb.appendLine("Domain,Input URL,Status,Emails Found,Email Sources,Pages Checked,Error")
        rows.forEach { row ->
            val domainLabel = row.domain.ifBlank { row.input }
            val sourcesJoined = row.emails.joinToString("; ") { email ->
                val src = row.emailSources[email]?.let { formatSourcePage(it, domainLabel) }.orEmpty()
                if (src.isNotBlank()) "$email ($src)" else email
            }
            sb.append(csvCell(domainLabel)).append(',')
            sb.append(csvCell(row.normalizedUrl.ifBlank { row.input })).append(',')
            sb.append(csvCell(row.status.label)).append(',')
            sb.append(csvCell(row.emails.joinToString("; "))).append(',')
            sb.append(csvCell(sourcesJoined)).append(',')
            sb.append(csvCell(row.pagesChecked.size.toString())).append(',')
            sb.appendLine(csvCell(row.errorMessage.orEmpty()))
        }
        return sb.toString()
    }

    private fun csvCell(raw: String): String {
        val neutralized = if (raw.isNotEmpty() && raw[0] in listOf('=', '+', '-', '@', '\t', '\r')) {
            "'$raw"
        } else {
            raw
        }
        val escaped = neutralized.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    private fun buildOrigin(scheme: String, host: String, port: Int): String {
        val defaultPort = (scheme == "http" && port == 80) || (scheme == "https" && port == 443)
        return if (port <= 0 || defaultPort) "$scheme://$host" else "$scheme://$host:$port"
    }

    private class OkHttpSafeFetcher(
        private val client: OkHttpClient,
        private val dnsResolver: (String) -> List<InetAddress>
    ) : HttpFetcher {
        override suspend fun fetchText(url: String): FetchOutcome = withContext(Dispatchers.IO) {
            var currentUrl = url
            var redirects = 0
            while (redirects <= MAX_REDIRECTS) {
                val target = normalizeUrl(currentUrl).getOrElse {
                    return@withContext FetchOutcome.Blocked(it.message ?: "Invalid URL")
                }
                isPublicHost(target.host, dnsResolver).getOrElse {
                    return@withContext FetchOutcome.Blocked(it.message ?: "Restricted host blocked")
                }

                val request = Request.Builder()
                    .url(target.url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml,text/xml,text/plain;q=0.8")
                    .get()
                    .build()

                try {
                    client.newCall(request).execute().use { response ->
                        if (response.code in listOf(301, 302, 303, 307, 308)) {
                            val location = response.header("Location").orEmpty()
                            if (location.isBlank()) {
                                return@withContext FetchOutcome.HttpError(response.code, "Empty redirect location")
                            }
                            currentUrl = URI(target.url).resolve(location).toString()
                            redirects++
                            return@use
                        }
                        if (!response.isSuccessful) {
                            return@withContext FetchOutcome.HttpError(
                                response.code,
                                response.message.ifBlank { "Request failed" }
                            )
                        }
                        val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                        val isTextLike = contentType.isBlank() ||
                            contentType.contains("text/html") ||
                            contentType.contains("text/plain") ||
                            contentType.contains("application/xhtml") ||
                            contentType.contains("application/xml") ||
                            contentType.contains("text/xml")
                        if (!isTextLike) {
                            return@withContext FetchOutcome.HttpError(415, "Non-HTML content skipped ($contentType)")
                        }
                        val bodyBytes = response.body?.byteStream()?.use { stream ->
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var total = 0
                            while (total < MAX_RESPONSE_BYTES) {
                                val read = stream.read(buf, 0, minOf(buf.size, MAX_RESPONSE_BYTES - total))
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                total += read
                            }
                            out.toByteArray()
                        } ?: ByteArray(0)
                        return@withContext FetchOutcome.Ok(
                            finalUrl = target.url,
                            contentType = contentType,
                            body = String(bodyBytes, StandardCharsets.UTF_8)
                        )
                    }
                } catch (e: Exception) {
                    return@withContext FetchOutcome.NetworkError(
                        com.example.util.AppErrorMapper.sanitizeUserMessage(
                            e.localizedMessage,
                            fallback = "Connection failed"
                        )
                    )
                }
            }
            FetchOutcome.HttpError(310, "Too many redirects")
        }
    }
}
