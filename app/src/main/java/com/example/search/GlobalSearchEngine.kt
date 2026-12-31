package com.example.search

import com.example.data.model.Campaign
import com.example.data.model.Contact
import com.example.data.model.GmailAccount
import com.example.data.remote.InboxThreadItem

enum class GlobalSearchCategory(val label: String) {
    ALL("All"),
    FEATURES("Features"),
    CONTACTS("Contacts"),
    CAMPAIGNS("Campaigns"),
    GMAIL_ACCOUNTS("Gmail Accounts"),
    INBOX("Inbox Messages"),
    SETTINGS("Settings"),
    HELP("Help Topics")
}

sealed interface GlobalSearchTarget {
    data class OpenContact(val contactId: String, val query: String) : GlobalSearchTarget
    data class OpenCampaign(val campaignId: String) : GlobalSearchTarget
    data class OpenGmailAccount(val accountId: String, val email: String) : GlobalSearchTarget
    data class OpenInboxThread(val thread: InboxThreadItem) : GlobalSearchTarget
    data class OpenSettings(val sectionTitle: String) : GlobalSearchTarget
    data class OpenFeature(val featureKey: String) : GlobalSearchTarget
    data class OpenHelpTopic(val topic: HelpTopic) : GlobalSearchTarget
}

data class HelpTopic(
    val id: String,
    val title: String,
    val summary: String,
    val body: String,
    val keywords: List<String> = emptyList()
)

data class GlobalSearchResult(
    val id: String,
    val category: GlobalSearchCategory,
    val title: String,
    val subtitle: String,
    val badge: String = "",
    val target: GlobalSearchTarget,
    val score: Int = 0
)

object GlobalSearchEngine {

    val FEATURE_ENTRIES: List<Triple<String, String, List<String>>> = listOf(
        Triple("DASHBOARD", "Dashboard", listOf("home", "overview", "metrics", "kpi", "reply rate", "activity", "recent analysis")),
        Triple("CAMPAIGNS", "Campaigns", listOf("outreach", "email campaigns", "schedule", "templates", "ab test", "send")),
        Triple("SPLIT_SEND", "Split Send Across Gmail", listOf("split", "distribute", "multi sender", "sender1", "sender2", "remainder", "rest", "batch")),
        Triple("CONTACTS", "Contacts & Lists", listOf("leads", "emails", "stores", "tags", "lists", "unsubscribe", "opt out")),
        Triple("IMPORT_CSV", "Import CSV", listOf("upload", "spreadsheet", "csv", "bulk import", "mapping")),
        Triple("EMAIL_SCRAPER", "Bulk Email Scraper", listOf("scrape", "crawler", "domains", "urls", "extract", "store issues", "sitemap")),
        Triple("GMAIL_ACCOUNTS", "Gmail Accounts", listOf("oauth", "connect gmail", "sender", "quota", "daily limit", "verify", "reconnect")),
        Triple("GMAIL_INBOX", "Gmail Inbox", listOf("inbox", "sent", "drafts", "all mail", "replies", "threads", "read", "reply")),
        Triple("AI_ASSISTANT", "AI App Operator", listOf("chatbot", "ai", "assistant", "scout 1000", "cold email", "analyze store", "audit log")),
        Triple("ANALYTICS", "Analytics", listOf("charts", "stats", "performance", "sent", "failed", "reports")),
        Triple("NOTIFICATIONS", "Notifications", listOf("alerts", "activity", "history", "clear activity")),
        Triple("CUSTOMER_SUPPORT", "Customer Assistant & Support", listOf("support", "help", "faq", "admin request", "ticket", "contact support", "assistant")),
        Triple("SETTINGS", "Settings", listOf("preferences", "theme", "dark mode", "light mode", "redeem code", "reset", "backup"))
    )

    val SETTING_ENTRIES: List<Triple<String, String, List<String>>> = listOf(
        Triple("Appearance", "Switch between System, Dark Obsidian, and Light mode", listOf("theme", "dark", "light", "glass", "appearance", "mode")),
        Triple("Premium & Redeem Code", "Enter an access code to unlock premium features", listOf("redeem", "code", "pro", "premium", "license", "unlock")),
        Triple("Account & Sending Limits", "Display name, daily send quota, and delay interval", listOf("quota", "limit", "daily", "delay", "interval", "display name")),
        Triple("Compliance Unsubscribe Footer", "Auto-append opt-out instructions to campaign emails", listOf("unsubscribe", "opt out", "footer", "compliance", "spam")),
        Triple("Notification Preferences", "Campaign start, complete, error, and OAuth alerts", listOf("notifications", "alerts", "toggle", "email error")),
        Triple("Clear / Reset Local Data", "Clear local contacts, campaigns, history & cache safely", listOf("clear", "reset", "cache", "wipe", "local data", "keep logged in")),
        Triple("Updates & Backup", "Check v2.2 download page or export JSON settings backup", listOf("update", "download", "backup", "export", "version", "json")),
        Triple("About & Legal", "App overview, Privacy Policy, and Terms of Service", listOf("privacy", "terms", "legal", "about", "policy")),
        Triple("Sign Out", "Log out of your EmailScoutier account", listOf("logout", "sign out", "exit", "switch account"))
    )

    val HELP_TOPICS: List<HelpTopic> = listOf(
        HelpTopic(
            id = "help_auth",
            title = "Email/Password & Google Sign-In",
            summary = "How to sign up, log in, stay signed in, or reset your password",
            body = "You can create an account or sign in using Email & Password without needing Google Sign-In, or tap Continue with Google. Forgot password sends a Firebase reset link directly to your inbox (check spam if not visible within a minute). Your session persists automatically until you tap Sign Out.",
            keywords = listOf("login", "signup", "password", "forgot", "reset", "google", "account", "auth")
        ),
        HelpTopic(
            id = "help_split_send",
            title = "Split Sending Across Multiple Gmail Senders",
            summary = "Divide e.g. 100 stores cleanly across sender1, sender2, and sender3",
            body = "After scraping stores or selecting a Contact List, tap Split Send. Enter exact counts per connected Gmail sender and optionally mark one sender to take the Rest/Remainder. EmailScoutier validates that the total matches the active store count and that no sender exceeds its daily quota. Every store receives its own personalized message, opted-out contacts are automatically excluded, each sender tracks successes/failures independently with Retry Failed, and disconnecting mid-campaign pauses only that sender without double-sending.",
            keywords = listOf("split", "remainder", "rest", "senders", "quota", "retry", "double send", "campaign")
        ),
        HelpTopic(
            id = "help_scraper",
            title = "Unlimited Bulk Email Scraper",
            summary = "Crawl unlimited domains in chunks to find emails and store issues",
            body = "Paste any number of domains or URLs (one per line). EmailScoutier removes duplicates, scans safely in background chunks with pause/resume/cancel, crawls homepage, contact, about, footer, header, policies, FAQ, and sitemap pages, extracts mailto links and public emails including Gmail addresses, and detects store issues for personalized outreach.",
            keywords = listOf("scrape", "bulk", "crawl", "emails", "sitemap", "mailto", "chunks", "pause")
        ),
        HelpTopic(
            id = "help_personalization",
            title = "Per-Store Personalization & CTAs",
            summary = "Using {{store_name}}, {{store_issue}}, {{error_seen}}, {{growth_blocker}}, {{opportunity}}",
            body = "Insert personalization tokens in your campaign subject or body. Each recipient gets content generated from their store/contact data with smart fallbacks so raw {{placeholders}} are never sent. Your editable Call to Action and compliance unsubscribe footer are always appended at the end.",
            keywords = listOf("personalize", "tokens", "store_issue", "error_seen", "growth_blocker", "opportunity", "cta", "template")
        ),
        HelpTopic(
            id = "help_gmail_inbox",
            title = "Gmail Inbox, Sent Tab & Scopes",
            summary = "Reading Inbox, Sent, Drafts, All mail and replying in threads",
            body = "Switch between connected Gmail accounts and browse Inbox, Sent, Drafts, and All tabs. The Sent tab merges live Gmail in:sent messages with your local campaign sent log (deduped). Reading, searching, and replying use gmail.readonly and gmail.send; Mark Read/Unread and Archive require the extra gmail.modify scope if not granted.",
            keywords = listOf("gmail", "inbox", "sent", "drafts", "reply", "archive", "scope", "oauth")
        ),
        HelpTopic(
            id = "help_redeem",
            title = "Redeem Codes & Premium Unlock",
            summary = "How hashed access codes unlock premium features",
            body = "Go to Settings → Premium & Redeem Code and enter your code. Codes are hashed client-side with SHA-256 and verified atomically in Firestore for active status, expiry date, max uses, and single redemption per account.",
            keywords = listOf("redeem", "code", "premium", "pro", "sha256", "firestore", "unlock")
        ),
        HelpTopic(
            id = "help_clear_data",
            title = "Clear / Reset Local Data Safely",
            summary = "What local reset removes vs. what stays safe in the cloud",
            body = "Settings → Clear / Reset data clears local contacts/campaigns views, scraper results, CSV wizard state, activity/history, bot audit log, and app cache on this device. You stay logged in, your theme/remember-me preferences remain intact, and your cloud/Firestore account data is never deleted.",
            keywords = listOf("clear", "reset", "cache", "delete", "history", "recent analysis", "activity")
        )
    )

    fun search(
        query: String,
        contacts: List<Contact>,
        campaigns: List<Campaign>,
        gmailAccounts: List<GmailAccount>,
        inboxThreads: List<InboxThreadItem>,
        maxPerCategory: Int = 8
    ): List<GlobalSearchResult> {
        val raw = query.trim().lowercase()
        if (raw.isBlank()) {
            return defaultQuickResults(contacts, campaigns, gmailAccounts)
        }
        val tokens = raw.split(Regex("\\s+")).filter { it.isNotBlank() }
        val results = mutableListOf<GlobalSearchResult>()

        // 1. Features / Screens
        FEATURE_ENTRIES.mapNotNull { (key, title, keywords) ->
            val hay = "$title ${keywords.joinToString(" ")}".lowercase()
            val score = matchScore(tokens, raw, title.lowercase(), hay, baseBoost = 35)
            if (score > 0) {
                GlobalSearchResult(
                    id = "feature_$key",
                    category = GlobalSearchCategory.FEATURES,
                    title = title,
                    subtitle = "Open screen",
                    badge = "Screen",
                    target = GlobalSearchTarget.OpenFeature(key),
                    score = score
                )
            } else null
        }.sortedByDescending { it.score }.take(maxPerCategory).let(results::addAll)

        // 2. Contacts
        contacts.mapNotNull { c ->
            val title = c.fullName
            val subtitle = buildString {
                append(c.email)
                if (c.company.isNotBlank()) append(" · ${c.company}")
                if (c.listName.isNotBlank()) append(" · ${c.listName}")
            }
            val hay = "${c.email} ${c.firstName} ${c.lastName} ${c.company} ${c.role} ${c.listName} ${c.tags.joinToString(" ")} ${c.status}".lowercase()
            val score = matchScore(tokens, raw, c.email.lowercase(), hay, baseBoost = 25)
            if (score > 0) {
                GlobalSearchResult(
                    id = "contact_${c.id.ifBlank { c.email }}",
                    category = GlobalSearchCategory.CONTACTS,
                    title = title,
                    subtitle = subtitle,
                    badge = c.contactStatus.label,
                    target = GlobalSearchTarget.OpenContact(c.id, c.email),
                    score = score
                )
            } else null
        }.sortedByDescending { it.score }.take(maxPerCategory).let(results::addAll)

        // 3. Campaigns
        campaigns.mapNotNull { camp ->
            val hay = "${camp.name} ${camp.subject} ${camp.senderEmail} ${camp.senderSummary()} ${camp.listName} ${camp.status}".lowercase()
            val score = matchScore(tokens, raw, camp.name.lowercase(), hay, baseBoost = 28)
            if (score > 0) {
                GlobalSearchResult(
                    id = "campaign_${camp.id}",
                    category = GlobalSearchCategory.CAMPAIGNS,
                    title = camp.name,
                    subtitle = "${camp.senderSummary()} · ${camp.processedCount}/${camp.totalRecipients} · ${camp.subject}",
                    badge = camp.campaignStatus.label,
                    target = GlobalSearchTarget.OpenCampaign(camp.id),
                    score = score
                )
            } else null
        }.sortedByDescending { it.score }.take(maxPerCategory).let(results::addAll)

        // 4. Connected Gmail Accounts
        gmailAccounts.mapNotNull { acct ->
            val remaining = (acct.dailyLimit - acct.dailySentCount).coerceAtLeast(0L)
            val hay = "${acct.email} ${acct.displayName} ${acct.status} gmail sender account".lowercase()
            val score = matchScore(tokens, raw, acct.email.lowercase(), hay, baseBoost = 24)
            if (score > 0) {
                GlobalSearchResult(
                    id = "gmail_${acct.id}",
                    category = GlobalSearchCategory.GMAIL_ACCOUNTS,
                    title = acct.email,
                    subtitle = "${acct.displayName.ifBlank { "Gmail Sender" }} · $remaining/${acct.dailyLimit} quota left",
                    badge = acct.accountStatus.label,
                    target = GlobalSearchTarget.OpenGmailAccount(acct.id, acct.email),
                    score = score
                )
            } else null
        }.sortedByDescending { it.score }.take(maxPerCategory).let(results::addAll)

        // 5. Inbox Messages / Threads
        inboxThreads.mapNotNull { thread ->
            val hay = "${thread.sender} ${thread.senderEmail} ${thread.recipientEmail} ${thread.subject} ${thread.snippet} ${thread.campaignName}".lowercase()
            val score = matchScore(tokens, raw, thread.subject.lowercase(), hay, baseBoost = 20)
            if (score > 0) {
                val badge = when {
                    thread.isUnread -> "Unread"
                    thread.isFromCampaignLog -> "Campaign"
                    thread.isSent -> "Sent"
                    thread.isDraft -> "Draft"
                    else -> "Inbox"
                }
                GlobalSearchResult(
                    id = "inbox_${thread.threadId}_${thread.latestMessageId}",
                    category = GlobalSearchCategory.INBOX,
                    title = thread.subject,
                    subtitle = "${thread.sender} · ${thread.snippet.take(80)}",
                    badge = badge,
                    target = GlobalSearchTarget.OpenInboxThread(thread),
                    score = score
                )
            } else null
        }.sortedByDescending { it.score }.take(maxPerCategory).let(results::addAll)

        // 6. Settings
        SETTING_ENTRIES.mapNotNull { (title, desc, keywords) ->
            val hay = "$title $desc ${keywords.joinToString(" ")}".lowercase()
            val score = matchScore(tokens, raw, title.lowercase(), hay, baseBoost = 22)
            if (score > 0) {
                GlobalSearchResult(
                    id = "setting_${title.lowercase().replace(Regex("[^a-z0-9]+"), "_")}",
                    category = GlobalSearchCategory.SETTINGS,
                    title = title,
                    subtitle = desc,
                    badge = "Setting",
                    target = GlobalSearchTarget.OpenSettings(title),
                    score = score
                )
            } else null
        }.sortedByDescending { it.score }.take(maxPerCategory).let(results::addAll)

        // 7. Help Topics
        HELP_TOPICS.mapNotNull { topic ->
            val hay = "${topic.title} ${topic.summary} ${topic.body} ${topic.keywords.joinToString(" ")}".lowercase()
            val score = matchScore(tokens, raw, topic.title.lowercase(), hay, baseBoost = 18)
            if (score > 0) {
                GlobalSearchResult(
                    id = topic.id,
                    category = GlobalSearchCategory.HELP,
                    title = topic.title,
                    subtitle = topic.summary,
                    badge = "Help",
                    target = GlobalSearchTarget.OpenHelpTopic(topic),
                    score = score
                )
            } else null
        }.sortedByDescending { it.score }.take(maxPerCategory).let(results::addAll)

        return results.sortedByDescending { it.score }
    }

    private fun defaultQuickResults(
        contacts: List<Contact>,
        campaigns: List<Campaign>,
        gmailAccounts: List<GmailAccount>
    ): List<GlobalSearchResult> = buildList {
        add(
            GlobalSearchResult(
                id = "quick_split_send",
                category = GlobalSearchCategory.FEATURES,
                title = "Split Send Across Gmail",
                subtitle = "Distribute stores across ${gmailAccounts.size} Gmail sender(s)",
                badge = "Action",
                target = GlobalSearchTarget.OpenFeature("SPLIT_SEND")
            )
        )
        add(
            GlobalSearchResult(
                id = "quick_scraper",
                category = GlobalSearchCategory.FEATURES,
                title = "Bulk Email Scraper",
                subtitle = "Crawl unlimited domains & detect store issues",
                badge = "Screen",
                target = GlobalSearchTarget.OpenFeature("EMAIL_SCRAPER")
            )
        )
        add(
            GlobalSearchResult(
                id = "quick_inbox",
                category = GlobalSearchCategory.FEATURES,
                title = "Gmail Inbox & Sent",
                subtitle = "Search Inbox, Sent, Drafts, and reply in threads",
                badge = "Screen",
                target = GlobalSearchTarget.OpenFeature("GMAIL_INBOX")
            )
        )
        campaigns.firstOrNull()?.let { camp ->
            add(
                GlobalSearchResult(
                    id = "quick_camp_${camp.id}",
                    category = GlobalSearchCategory.CAMPAIGNS,
                    title = camp.name,
                    subtitle = "${camp.senderSummary()} · ${camp.processedCount}/${camp.totalRecipients}",
                    badge = camp.campaignStatus.label,
                    target = GlobalSearchTarget.OpenCampaign(camp.id)
                )
            )
        }
        contacts.firstOrNull()?.let { c ->
            add(
                GlobalSearchResult(
                    id = "quick_contact_${c.id.ifBlank { c.email }}",
                    category = GlobalSearchCategory.CONTACTS,
                    title = c.fullName,
                    subtitle = c.email,
                    badge = c.contactStatus.label,
                    target = GlobalSearchTarget.OpenContact(c.id, c.email)
                )
            )
        }
        HELP_TOPICS.take(2).forEach { topic ->
            add(
                GlobalSearchResult(
                    id = "quick_${topic.id}",
                    category = GlobalSearchCategory.HELP,
                    title = topic.title,
                    subtitle = topic.summary,
                    badge = "Help",
                    target = GlobalSearchTarget.OpenHelpTopic(topic)
                )
            )
        }
    }

    private fun matchScore(
        tokens: List<String>,
        fullQuery: String,
        titleLower: String,
        haystack: String,
        baseBoost: Int
    ): Int {
        if (!tokens.all { haystack.contains(it) }) return 0
        var score = baseBoost
        if (titleLower == fullQuery) score += 80
        else if (titleLower.startsWith(fullQuery)) score += 50
        else if (titleLower.contains(fullQuery)) score += 30
        tokens.forEach { t ->
            if (titleLower.contains(t)) score += 8
        }
        return score
    }
}
