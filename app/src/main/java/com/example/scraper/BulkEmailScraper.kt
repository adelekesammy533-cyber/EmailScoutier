package com.example.scraper

import kotlinx.coroutines.Dispatchers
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
    val pagesChecked: List<String> = emptyList(),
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
    val allowPaths: List<String> = emptyList()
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

object BulkEmailScraper {
    const val MAX_BATCH_DOMAINS = 200
    private const val MAX_RESPONSE_BYTES = 1_048_576 // 1 MB safety cap per page
    private const val MAX_REDIRECTS = 3
    private const val USER_AGENT = "EmailScoutierContactFinder/2.0"

    private val SECONDARY_CONTACT_PATHS = listOf("/contact", "/contact-us", "/about")

    private val EMAIL_REGEX = Pattern.compile(
        "[a-zA-Z0-9._%+\\-]{1,64}@[a-zA-Z0-9](?:[a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])?(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])?)*\\.[a-zA-Z]{2,24}"
    )

    private val MAILTO_REGEX = Pattern.compile(
        "mailto:([^\"'\\s<>?#]+)",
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

    fun parseInputLines(rawText: String): List<String> {
        if (rawText.isBlank()) return emptyList()
        val seen = LinkedHashSet<String>()
        rawText.split(Regex("[\\r\\n,;\\s]+"))
            .map { it.trim().trimEnd('/') }
            .filter { it.isNotBlank() }
            .forEach { token ->
                if (seen.size < MAX_BATCH_DOMAINS) {
                    val key = token.lowercase(Locale.ROOT)
                    if (seen.none { it.lowercase(Locale.ROOT) == key }) {
                        seen.add(token)
                    }
                }
            }
        return seen.toList()
    }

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
            }
        }
        return RobotsPolicy(disallowPaths = disallow, allowPaths = allow)
    }

    fun extractEmails(html: String, preferredDomain: String = ""): List<String> {
        if (html.isBlank()) return emptyList()
        val found = LinkedHashSet<String>()

        // 1. Parse mailto: links before stripping tags
        val mailtoMatcher = MAILTO_REGEX.matcher(html)
        while (mailtoMatcher.find()) {
            val raw = mailtoMatcher.group(1).orEmpty()
            val decoded = try {
                URLDecoder.decode(raw, StandardCharsets.UTF_8.name())
            } catch (_: Exception) {
                raw
            }
            normalizeAndFilterEmail(decoded)?.let { found.add(it) }
        }

        // 2. Strip script/style blocks and tags, decode common HTML entities, and scan text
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

        // Check robots.txt politely before fetching HTML pages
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

        val urlsToVisit = LinkedHashSet<String>()
        if (robotsPolicy.isAllowed(target.path)) {
            urlsToVisit.add(target.url)
        }
        if (checkContactPages) {
            SECONDARY_CONTACT_PATHS.forEach { path ->
                if (robotsPolicy.isAllowed(path)) {
                    urlsToVisit.add("$origin$path")
                }
            }
        }

        if (urlsToVisit.isEmpty()) {
            return row.copy(
                normalizedUrl = target.url,
                domain = target.host,
                status = DomainScrapeStatus.BLOCKED_ROBOTS,
                errorMessage = "Disallowed by robots.txt",
                durationMs = System.currentTimeMillis() - startMs
            )
        }

        val foundEmails = LinkedHashSet<String>()
        val pagesChecked = mutableListOf<String>()
        var lastError: String? = null
        var anyPageSucceeded = false

        for (pageUrl in urlsToVisit) {
            when (val res = fetcher.fetchText(pageUrl)) {
                is FetchOutcome.Ok -> {
                    anyPageSucceeded = true
                    pagesChecked.add(pageUrl)
                    foundEmails.addAll(extractEmails(res.body, preferredDomain = target.host))
                }
                is FetchOutcome.Blocked -> {
                    lastError = res.reason
                    if (pageUrl == target.url) break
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

        val orderedEmails = foundEmails.sortedWith(
            compareByDescending<String> {
                val baseDomain = target.host.removePrefix("www.")
                val emailDomain = it.substringAfter('@')
                emailDomain == baseDomain || emailDomain.endsWith(".$baseDomain")
            }.thenBy { it }
        )

        val status = when {
            orderedEmails.isNotEmpty() -> DomainScrapeStatus.FOUND
            anyPageSucceeded -> DomainScrapeStatus.NO_EMAILS
            else -> DomainScrapeStatus.ERROR
        }

        return row.copy(
            normalizedUrl = target.url,
            domain = target.host,
            status = status,
            emails = orderedEmails,
            pagesChecked = pagesChecked,
            errorMessage = if (status == DomainScrapeStatus.ERROR) (lastError ?: "Unable to fetch page") else null,
            durationMs = System.currentTimeMillis() - startMs,
            selectedEmails = orderedEmails.toSet()
        )
    }

    fun buildCsvExport(rows: List<DomainScrapeRow>): String {
        val sb = StringBuilder()
        sb.appendLine("Domain,Input URL,Status,Emails Found,Pages Checked,Error")
        rows.forEach { row ->
            sb.append(csvCell(row.domain.ifBlank { row.input })).append(',')
            sb.append(csvCell(row.normalizedUrl.ifBlank { row.input })).append(',')
            sb.append(csvCell(row.status.label)).append(',')
            sb.append(csvCell(row.emails.joinToString("; "))).append(',')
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
                    .header("Accept", "text/html,application/xhtml+xml,text/plain;q=0.8")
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
                            contentType.contains("application/xhtml")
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
                        e.localizedMessage ?: "Connection failed"
                    )
                }
            }
            FetchOutcome.HttpError(310, "Too many redirects")
        }
    }
}
