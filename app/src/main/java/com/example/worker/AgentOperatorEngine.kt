package com.example.worker

import java.util.Locale

enum class OperatorScreenTarget(val label: String) {
    DASHBOARD("Dashboard"),
    CAMPAIGNS("Campaigns"),
    CONTACTS("Contacts"),
    IMPORT_CSV("Import CSV"),
    EMAIL_SCRAPER("Email Scraper"),
    GMAIL_ACCOUNTS("Gmail Accounts"),
    GMAIL_INBOX("Gmail Inbox"),
    ANALYTICS("Analytics"),
    NOTIFICATIONS("Notifications"),
    SETTINGS("Settings")
}

enum class OperatorExportType(val label: String) {
    CONTACTS_CSV("Contacts CSV"),
    SCRAPER_CSV("Scraper Results CSV"),
    SETTINGS_BACKUP("Workspace Backup JSON")
}

enum class OperatorClearTarget(val label: String) {
    RECENT_ANALYSIS("Recent Analysis"),
    ACTIVITY("Recent Activity"),
    NOTIFICATIONS("Notifications")
}

data class ScoutCampaignPlan(
    val totalTarget: Int,
    val perAccountLimit: Int,
    val selectedAccountIds: List<String>,
    val selectedAccountEmails: List<String>,
    val listId: String = "ALL_ACTIVE",
    val listName: String = "All Active Contacts",
    val subject: String = "Quick idea for {{store_name}}",
    val bodyTemplate: String = StorePersonalizer.DEFAULT_BODY_TEMPLATE,
    val ctaText: String = StorePersonalizer.DEFAULT_CTA_TEXT,
    val scheduledAtEpochMs: Long = 0L,
    val launchImmediately: Boolean = false
) {
    val plannedCapacity: Int
        get() = (perAccountLimit * selectedAccountIds.size).coerceAtLeast(0)

    val effectiveTotal: Int
        get() = if (plannedCapacity > 0) minOf(totalTarget, plannedCapacity) else totalTarget
}

sealed interface PendingOperatorAction {
    data class ScoutPlan(val plan: ScoutCampaignPlan) : PendingOperatorAction
    data class StartScraper(val domainsText: String, val autoStart: Boolean) : PendingOperatorAction
    data class ClearHistory(val target: OperatorClearTarget) : PendingOperatorAction
    data class ExportData(val exportType: OperatorExportType) : PendingOperatorAction
    data class OpenUpdatePage(val url: String) : PendingOperatorAction
    data class OpenScreen(val screen: OperatorScreenTarget) : PendingOperatorAction
}

enum class ScoutDraftStage {
    AWAITING_ACCOUNTS_AND_QUOTA,
    AWAITING_CONFIRMATION
}

data class OperatorAccountOption(
    val id: String,
    val email: String,
    val dailySent: Long,
    val dailyLimit: Long
)

data class OperatorChoice(
    val label: String,
    val commandText: String
)

data class AgentSessionMemory(
    val lastDomain: String? = null,
    val lastTopic: String? = null,
    val lastDraftText: String? = null,
    val turnCount: Int = 0
)

data class OperatorTurnResult(
    val title: String,
    val message: String,
    val pendingAction: PendingOperatorAction? = null,
    val navigateImmediately: OperatorScreenTarget? = null,
    val showAccountSelector: Boolean = false,
    val showQuotaChoices: Boolean = false,
    val showPlanActions: Boolean = false,
    val quickChoices: List<OperatorChoice> = emptyList(),
    val suggestedCta: String? = null,
    val nextScoutDraft: ScoutCampaignPlan? = null,
    val nextScoutStage: ScoutDraftStage? = null,
    val nextMemory: AgentSessionMemory? = null,
    val auditAction: String? = null
)

object AgentOperatorEngine {
    const val UPDATE_DOWNLOAD_URL = "https://emailscoutier.web.app/download"

    private val NUMBER_REGEX = Regex("""\b(\d{1,5})\b""")
    private val DOMAIN_REGEX = Regex(
        """(?:https?://)?(?:www\.)?([a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+)""",
        RegexOption.IGNORE_CASE
    )
    private val HOURS_REGEX = Regex("""in\s+(\d{1,3})\s*(?:h|hr|hrs|hour|hours)""", RegexOption.IGNORE_CASE)
    private val MINUTES_REGEX = Regex("""in\s+(\d{1,3})\s*(?:m|min|mins|minute|minutes)""", RegexOption.IGNORE_CASE)

    fun handleCommand(
        rawInput: String,
        activeScoutDraft: ScoutCampaignPlan?,
        activeScoutStage: ScoutDraftStage?,
        connectedAccounts: List<OperatorAccountOption>,
        defaultListId: String = "ALL_ACTIVE",
        defaultListName: String = "All Active Contacts",
        syncedUnreadCount: Int? = null,
        syncedRepliesCount: Int? = null,
        scrapeRows: List<com.example.scraper.DomainScrapeRow> = emptyList(),
        contacts: List<com.example.data.model.Contact> = emptyList(),
        memory: AgentSessionMemory = AgentSessionMemory(),
        nowMs: Long = System.currentTimeMillis()
    ): OperatorTurnResult {
        val trimmed = rawInput.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val mentionedDomain = DOMAIN_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
        val updatedMemory = memory.copy(
            lastDomain = mentionedDomain ?: memory.lastDomain,
            turnCount = memory.turnCount + 1
        )

        // 1. Continue active Scout / campaign setup flow if user is answering the bot's question
        if (activeScoutDraft != null && activeScoutStage == ScoutDraftStage.AWAITING_ACCOUNTS_AND_QUOTA) {
            if (isCancelWord(lower)) {
                return OperatorTurnResult(
                    title = "Plan Cancelled",
                    message = "Cancelled your outreach plan. No emails were queued or sent.",
                    nextScoutDraft = null,
                    nextScoutStage = null,
                    auditAction = "Cancelled scout plan"
                )
            }
            return handleScoutQuotaAndAccountsAnswer(
                trimmed = trimmed,
                lower = lower,
                draft = activeScoutDraft,
                connectedAccounts = connectedAccounts,
                nowMs = nowMs
            )
        }

        // 2. Check explicit Cancel
        if (isCancelWord(lower) && activeScoutDraft != null) {
            return OperatorTurnResult(
                title = "Plan Cancelled",
                message = "Cancelled the pending plan. Nothing was sent or modified.",
                auditAction = "Cancelled plan"
            )
        }

        // 3. Scout / send / bulk campaign intent (e.g. "scout 1000", "send 500", "create campaign")
        if (isScoutOrCampaignIntent(lower)) {
            val total = extractRequestedCount(lower) ?: 100
            val matchedAccounts = matchAccountsInText(lower, connectedAccounts)
            val scheduledAt = parseScheduleTime(lower, nowMs)
            val perAccountExplicit = parsePerAccountQuota(lower)

            val baseDraft = ScoutCampaignPlan(
                totalTarget = total,
                perAccountLimit = perAccountExplicit ?: 0,
                selectedAccountIds = matchedAccounts.map { it.id },
                selectedAccountEmails = matchedAccounts.map { it.email },
                listId = defaultListId,
                listName = defaultListName,
                scheduledAtEpochMs = scheduledAt,
                launchImmediately = false
            )

            if (connectedAccounts.isEmpty()) {
                return OperatorTurnResult(
                    title = "Connect a Gmail Account First",
                    message = "To plan outreach for $total contacts, you need at least one connected Gmail sender account. Open Gmail Accounts to connect one?",
                    pendingAction = PendingOperatorAction.OpenScreen(OperatorScreenTarget.GMAIL_ACCOUNTS),
                    quickChoices = listOf(
                        OperatorChoice("Open Gmail Accounts", "open gmail accounts"),
                        OperatorChoice("Cancel", "cancel")
                    ),
                    auditAction = "Prompted Gmail connection"
                )
            }

            return if (perAccountExplicit != null && matchedAccounts.isNotEmpty()) {
                buildPlanConfirmation(
                    draft = baseDraft,
                    connectedAccounts = connectedAccounts
                )
            } else {
                val acctLines = connectedAccounts.joinToString("\n") { acct ->
                    val remaining = (acct.dailyLimit - acct.dailySent).coerceAtLeast(0L)
                    "• ${acct.email} ($remaining left today)"
                }
                OperatorTurnResult(
                    title = "Plan Outreach ($total Target)",
                    message = "How many per Gmail account, and which Gmail accounts should I use?\n\n" +
                        "Connected senders:\n$acctLines\n\n" +
                        "Tap chips below or reply like \"200 each using all accounts\".",
                    showAccountSelector = true,
                    showQuotaChoices = true,
                    nextScoutDraft = baseDraft,
                    nextScoutStage = ScoutDraftStage.AWAITING_ACCOUNTS_AND_QUOTA,
                    auditAction = "Started scout plan ($total)"
                )
            }
        }

        // 4. Clear history / destructive actions (ALWAYS confirm)
        if (lower.contains("clear")) {
            val target = when {
                lower.contains("analysis") -> OperatorClearTarget.RECENT_ANALYSIS
                lower.contains("notif") -> OperatorClearTarget.NOTIFICATIONS
                lower.contains("activity") -> OperatorClearTarget.ACTIVITY
                else -> null
            }
            if (target != null) {
                return OperatorTurnResult(
                    title = "Confirm Clear: ${target.label}",
                    message = "Are you sure you want to clear ${target.label}? Your contacts, campaigns, and Gmail accounts will NOT be deleted.",
                    pendingAction = PendingOperatorAction.ClearHistory(target),
                    auditAction = "Requested clear ${target.label}"
                )
            }
            return OperatorTurnResult(
                title = "Which history should I clear?",
                message = "Nothing has been cleared yet. Pick one option to review before confirming:",
                quickChoices = listOf(
                    OperatorChoice("Clear Activity", "clear activity"),
                    OperatorChoice("Clear Analysis", "clear analysis"),
                    OperatorChoice("Clear Notifications", "clear notifications")
                )
            )
        }

        // 5. Export commands (ALWAYS confirm before share sheet)
        if (lower.contains("export") || lower.contains("backup")) {
            val exportType = when {
                lower.contains("backup") || lower.contains("setting") -> OperatorExportType.SETTINGS_BACKUP
                lower.contains("scrap") -> OperatorExportType.SCRAPER_CSV
                lower.contains("contact") -> OperatorExportType.CONTACTS_CSV
                else -> null
            }
            if (exportType != null) {
                return OperatorTurnResult(
                    title = "Confirm Export: ${exportType.label}",
                    message = "Ready to generate and open the share sheet for ${exportType.label}. Confirm to continue?",
                    pendingAction = PendingOperatorAction.ExportData(exportType),
                    auditAction = "Requested export ${exportType.label}"
                )
            }
            return OperatorTurnResult(
                title = "What would you like to export?",
                message = "Choose an export format:",
                quickChoices = listOf(
                    OperatorChoice("Contacts CSV", "export contacts"),
                    OperatorChoice("Scraper CSV", "export scraper"),
                    OperatorChoice("Settings Backup", "export backup")
                )
            )
        }

        // 6. Check replies / inbox
        if (lower.contains("check repl") || lower.contains("any repl") || lower.contains("inbox") || lower.contains("unread")) {
            val statsText = if (syncedRepliesCount != null) {
                "Last synced stats: $syncedRepliesCount thread(s), ${syncedUnreadCount ?: 0} unread."
            } else {
                "Replies haven't been synced yet in this session."
            }
            return OperatorTurnResult(
                title = "Gmail Replies & Inbox",
                message = "$statsText Opening your Gmail Inbox lets you refresh live messages and reply in thread.",
                pendingAction = PendingOperatorAction.OpenScreen(OperatorScreenTarget.GMAIL_INBOX),
                quickChoices = listOf(
                    OperatorChoice("Open Gmail Inbox", "open inbox"),
                    OperatorChoice("Reply to client", "Reply to a client who asked: Can you send more details?")
                ),
                auditAction = "Checked replies status"
            )
        }

        // 7. Update app
        if (lower.contains("update app") || lower.contains("check update") || lower.contains("new version") || lower.contains("download")) {
            return OperatorTurnResult(
                title = "Check for EmailScoutier Updates",
                message = "Open the official EmailScoutier download page ($UPDATE_DOWNLOAD_URL) in your browser?",
                pendingAction = PendingOperatorAction.OpenUpdatePage(UPDATE_DOWNLOAD_URL),
                auditAction = "Requested update check"
            )
        }

        // 8. Scraper commands
        if (lower.contains("scrap") || (lower.contains("find email") && DOMAIN_REGEX.containsMatchIn(trimmed))) {
            val domains = DOMAIN_REGEX.findAll(trimmed)
                .map { it.groupValues[1].lowercase(Locale.ROOT) }
                .distinct()
                .toList()
            return if (domains.isNotEmpty()) {
                val domainsText = domains.joinToString("\n")
                OperatorTurnResult(
                    title = "Confirm Bulk Scraper Start",
                    message = "Ready to load ${domains.size} domain(s) into the Bulk Email Scraper and start crawling all public pages:\n\n$domainsText\n\nConfirm to start scanning?",
                    pendingAction = PendingOperatorAction.StartScraper(domainsText = domainsText, autoStart = true),
                    auditAction = "Planned scraper (${domains.size} domains)"
                )
            } else {
                OperatorTurnResult(
                    title = "Bulk Email Scraper",
                    message = "Paste domains/URLs directly here (e.g. \"scrape store1.com, store2.com\") or open the scraper screen.",
                    pendingAction = PendingOperatorAction.OpenScreen(OperatorScreenTarget.EMAIL_SCRAPER),
                    quickChoices = listOf(
                        OperatorChoice("Open Scraper", "open scraper"),
                        OperatorChoice("Import Contacts", "import contacts")
                    ),
                    auditAction = "Prompted scraper screen"
                )
            }
        }

        // 9. Import contacts
        if (lower.contains("import")) {
            return if (lower.contains("csv")) {
                OperatorTurnResult(
                    title = "Open CSV Import",
                    message = "Opening the CSV Contact Import wizard.",
                    navigateImmediately = OperatorScreenTarget.IMPORT_CSV,
                    auditAction = "Opened Import CSV"
                )
            } else {
                OperatorTurnResult(
                    title = "Import Contacts",
                    message = "Where would you like to import contacts from?",
                    quickChoices = listOf(
                        OperatorChoice("Import CSV File", "open import csv"),
                        OperatorChoice("From Email Scraper", "open scraper")
                    )
                )
            }
        }

        // 10. Schedule command
        if (lower.contains("schedule")) {
            val scheduledAt = parseScheduleTime(lower, nowMs)
            val total = extractRequestedCount(lower) ?: 100
            val matchedAccounts = matchAccountsInText(lower, connectedAccounts)
            if (scheduledAt > nowMs && connectedAccounts.isNotEmpty()) {
                val draft = ScoutCampaignPlan(
                    totalTarget = total,
                    perAccountLimit = parsePerAccountQuota(lower) ?: 0,
                    selectedAccountIds = matchedAccounts.map { it.id },
                    selectedAccountEmails = matchedAccounts.map { it.email },
                    listId = defaultListId,
                    listName = defaultListName,
                    scheduledAtEpochMs = scheduledAt
                )
                return if (draft.perAccountLimit > 0 && draft.selectedAccountIds.isNotEmpty()) {
                    buildPlanConfirmation(draft, connectedAccounts)
                } else {
                    OperatorTurnResult(
                        title = "Schedule Campaign ($total Target)",
                        message = "Got your schedule window. How many per Gmail account, and which Gmail accounts should I use?",
                        showAccountSelector = true,
                        showQuotaChoices = true,
                        nextScoutDraft = draft,
                        nextScoutStage = ScoutDraftStage.AWAITING_ACCOUNTS_AND_QUOTA,
                        auditAction = "Started scheduled campaign plan"
                    )
                }
            }
            return OperatorTurnResult(
                title = "Open Campaigns to Schedule",
                message = "Open Campaigns to pick a date/time, or tell me e.g. \"scout 200 in 2 hours\".",
                navigateImmediately = OperatorScreenTarget.CAMPAIGNS,
                auditAction = "Opened Campaigns for scheduling"
            )
        }

        // 11. Screen navigation commands
        val navTarget = detectNavigationTarget(lower)
        if (navTarget != null) {
            return OperatorTurnResult(
                title = "Opening ${navTarget.label}",
                message = "Navigated to ${navTarget.label}.",
                navigateImmediately = navTarget,
                auditAction = "Opened ${navTarget.label}"
            )
        }

        // 12. Conversational responses, memory follow-ups, and writing assistance for ANY user text
        val effectivePrompt = if (mentionedDomain == null && !memory.lastDomain.isNullOrBlank() &&
            (lower.contains("that store") || lower.contains("this store") || lower.contains("it") || lower.contains("them") || lower.contains("same domain"))
        ) {
            "$trimmed (${memory.lastDomain})"
        } else {
            trimmed
        }

        if (lower.startsWith("hi") || lower.startsWith("hello") || lower.startsWith("hey") || lower.contains("good morning") || lower.contains("good afternoon") || lower.contains("good evening")) {
            val storeHint = if (scrapeRows.isNotEmpty()) {
                " I see ${scrapeRows.size} scanned store(s) ready — want me to compare their issues or draft tailored emails?"
            } else {
                " What would you like to work on — scouting leads, analyzing a store, drafting outreach, or checking replies?"
            }
            return OperatorTurnResult(
                title = "Hey there!",
                message = "Glad to help!$storeHint",
                quickChoices = listOf(
                    OperatorChoice("Scout 1000", "scout 1000"),
                    OperatorChoice("Check replies", "check replies"),
                    OperatorChoice("Open Scraper", "open scraper")
                ),
                nextMemory = updatedMemory.copy(lastTopic = "greeting")
            )
        }

        if (lower.contains("thank") || lower == "ok" || lower == "okay" || lower == "cool" || lower == "nice" || lower == "got it") {
            return OperatorTurnResult(
                title = "Anytime!",
                message = "Let me know whenever you want to tweak a message, inspect a store, or queue your next campaign.",
                nextMemory = updatedMemory
            )
        }

        if ((lower.contains("shorter") || lower.contains("brief") || lower.contains("concise")) && !memory.lastDraftText.isNullOrBlank()) {
            val domainLabel = updatedMemory.lastDomain ?: "your store"
            val shortDraft = "Hi there,\n\nI spotted a quick conversion fix on $domainLabel that could lift orders without a redesign.\n\nOpen to a 2-minute breakdown?\n\n${StorePersonalizer.DEFAULT_CTA_TEXT}"
            return OperatorTurnResult(
                title = "Shorter Version",
                message = shortDraft,
                suggestedCta = StorePersonalizer.DEFAULT_CTA_TEXT,
                nextMemory = updatedMemory.copy(lastDraftText = shortDraft, lastTopic = "short_draft"),
                auditAction = "Shortened draft"
            )
        }

        if (lower.contains("compare") && scrapeRows.size >= 2) {
            val lines = scrapeRows.take(5).joinToString("\n\n") { row ->
                val contact = com.example.data.model.Contact(email = row.emails.firstOrNull() ?: "info@${row.domain}", company = row.domain)
                val fields = StorePersonalizer.buildFields(contact, scrapeRows)
                "• ${fields.storeName} (${row.domain}): ${fields.storeIssue}. Opportunity: ${fields.opportunity}."
            }
            return OperatorTurnResult(
                title = "Unique Store Breakdown",
                message = "Each scanned store has its own outreach angle:\n\n$lines",
                nextMemory = updatedMemory.copy(lastTopic = "store_compare")
            )
        }

        if (lower == "help" || lower == "menu" || lower == "what can you do") {
            return OperatorTurnResult(
                title = "How I can help",
                message = "Talk to me normally about strategy, copywriting, or store issues — or run app commands like \"scout 1000\", \"scrape store.com\", \"check replies\", \"clear activity\", \"export contacts\", or \"update app\".",
                quickChoices = listOf(
                    OperatorChoice("Scout 1000", "scout 1000"),
                    OperatorChoice("Check replies", "check replies"),
                    OperatorChoice("Start scraper", "open scraper"),
                    OperatorChoice("Import contacts", "import contacts"),
                    OperatorChoice("Export contacts", "export contacts"),
                    OperatorChoice("Clear activity", "clear activity")
                ),
                nextMemory = updatedMemory.copy(lastTopic = "help")
            )
        }

        val assistantReply = OutreachAssistantEngine.respond(
            userPrompt = effectivePrompt,
            scrapeRows = scrapeRows,
            contacts = contacts,
            hasUnsubscribeFooter = true
        )
        val isGenericFallback = assistantReply.title == "Local Outreach Assistant"
        if (!isGenericFallback) {
            return OperatorTurnResult(
                title = assistantReply.title,
                message = assistantReply.body,
                suggestedCta = assistantReply.suggestedCta,
                nextMemory = updatedMemory.copy(
                    lastDraftText = assistantReply.body,
                    lastTopic = assistantReply.title
                ),
                auditAction = "Generated: ${assistantReply.title}"
            )
        }

        // True conversational response for any other text using session context
        val contextLine = if (!updatedMemory.lastDomain.isNullOrBlank()) {
            "I'm keeping **${updatedMemory.lastDomain}** in context from our chat."
        } else {
            "I'm listening — tell me a store domain, paste an email draft, or ask me to open any screen."
        }
        val conversationalReply = when {
            lower.contains("spam") || lower.contains("deliverability") || lower.contains("inbox rate") ->
                "To keep strong Gmail deliverability: send under your daily warm limit per account, personalize each store's exact issue rather than repeating templates, avoid spam-trigger words/multiple links, and keep the unsubscribe footer turned on."
            lower.contains("who are you") || lower.contains("what are you") ->
                "I'm your EmailScoutier operator assistant running locally on-device. I chat through outreach ideas, remember our session context, personalize per store from real crawl signals, and operate app actions safely with your confirmation."
            lower.contains("subject") ->
                "Short 3–6 word subject lines that reference the store name usually outperform hype. For example: \"Quick note for ${updatedMemory.lastDomain ?: "your store"}\" or \"Small fix on ${updatedMemory.lastDomain ?: "your homepage"}\"."
            else ->
                "Got it — \"$trimmed\". $contextLine If you'd like, I can turn that into a cold email, analyze a specific store's issues, make your last draft shorter, or run an app action for you."
        }
        return OperatorTurnResult(
            title = "Assistant",
            message = conversationalReply,
            quickChoices = listOf(
                OperatorChoice("Write cold email", "Write a cold email for ${updatedMemory.lastDomain ?: "mystore.com"}"),
                OperatorChoice("Scout 1000", "scout 1000"),
                OperatorChoice("Check Replies", "check replies")
            ),
            nextMemory = updatedMemory.copy(lastTopic = "conversation")
        )
    }

    fun buildPlanConfirmation(
        draft: ScoutCampaignPlan,
        connectedAccounts: List<OperatorAccountOption>
    ): OperatorTurnResult {
        val accountsUsed = connectedAccounts.filter { it.id in draft.selectedAccountIds }
        val finalIds = accountsUsed.map { it.id }
        val finalEmails = accountsUsed.map { it.email }
        val resolvedPerAcct = draft.perAccountLimit.coerceAtLeast(1)
        val updated = draft.copy(
            perAccountLimit = resolvedPerAcct,
            selectedAccountIds = finalIds,
            selectedAccountEmails = finalEmails
        )

        val capacity = updated.plannedCapacity
        val note = when {
            finalIds.size > 1 ->
                "Single-sender safety: confirming creates ${finalIds.size} separate single-sender draft campaigns (1 per Gmail account) capped at $resolvedPerAcct each."
            capacity < updated.totalTarget ->
                "Note: 1 account × $resolvedPerAcct = $capacity (< ${updated.totalTarget}). Tap Edit or Choose account to add more."
            else ->
                "Single-sender campaign will be saved safely as DRAFT until you launch it, or choose Launch in Edit."
        }
        val scheduleLine = if (updated.scheduledAtEpochMs > 0L) {
            "Schedule: ${java.text.SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(java.util.Date(updated.scheduledAtEpochMs))}"
        } else {
            "Schedule: Save as Draft (manual launch)"
        }
        val summary = buildString {
            appendLine("Total target: ${updated.totalTarget} (planned capacity: $capacity)")
            appendLine("Per Gmail account: $resolvedPerAcct")
            appendLine("Accounts (${finalEmails.size}): ${finalEmails.joinToString(", ")}")
            appendLine("Audience: ${updated.listName}")
            appendLine(scheduleLine)
            appendLine("Subject: ${updated.subject}")
            appendLine("CTA: ${updated.ctaText}")
            appendLine()
            append(note)
        }
        return OperatorTurnResult(
            title = "Confirm Outreach Plan",
            message = summary,
            pendingAction = PendingOperatorAction.ScoutPlan(updated),
            showPlanActions = true,
            nextScoutDraft = updated,
            nextScoutStage = ScoutDraftStage.AWAITING_CONFIRMATION,
            auditAction = "Planned outreach (${updated.totalTarget} total, ${finalEmails.size} accts)"
        )
    }

    private fun handleScoutQuotaAndAccountsAnswer(
        trimmed: String,
        lower: String,
        draft: ScoutCampaignPlan,
        connectedAccounts: List<OperatorAccountOption>,
        nowMs: Long
    ): OperatorTurnResult {
        val perAcct = parsePerAccountQuota(lower) ?: extractRequestedCount(lower) ?: draft.perAccountLimit
        val matchedAccounts = when {
            lower.contains("all account") || lower.contains("all gmail") || lower == "all" -> connectedAccounts
            else -> matchAccountsInText(lower, connectedAccounts)
        }
        val nextIds = if (matchedAccounts.isNotEmpty()) matchedAccounts.map { it.id } else draft.selectedAccountIds
        val nextEmails = if (matchedAccounts.isNotEmpty()) matchedAccounts.map { it.email } else draft.selectedAccountEmails
        val nextScheduled = parseScheduleTime(lower, nowMs).takeIf { it > 0L } ?: draft.scheduledAtEpochMs

        val updated = draft.copy(
            perAccountLimit = perAcct.coerceAtLeast(0),
            selectedAccountIds = nextIds,
            selectedAccountEmails = nextEmails,
            scheduledAtEpochMs = nextScheduled
        )

        if (updated.perAccountLimit <= 0 || updated.selectedAccountIds.isEmpty()) {
            val missing = buildList {
                if (updated.perAccountLimit <= 0) add("how many per Gmail account")
                if (updated.selectedAccountIds.isEmpty()) add("which Gmail account(s) to use")
            }.joinToString(" and ")
            return OperatorTurnResult(
                title = "Almost ready",
                message = "Please specify $missing so I can show the plan summary before confirming.",
                showAccountSelector = true,
                showQuotaChoices = true,
                nextScoutDraft = updated,
                nextScoutStage = ScoutDraftStage.AWAITING_ACCOUNTS_AND_QUOTA
            )
        }
        return buildPlanConfirmation(updated, connectedAccounts)
    }

    private fun detectNavigationTarget(lower: String): OperatorScreenTarget? {
        val isNavVerb = lower.startsWith("open ") || lower.startsWith("go to ") || lower.startsWith("show ") ||
            lower in setOf("dashboard", "campaigns", "contacts", "scraper", "gmail", "inbox", "analytics", "notifications", "settings")
        if (!isNavVerb) return null
        return when {
            lower.contains("dashboard") || lower.contains("home") -> OperatorScreenTarget.DASHBOARD
            lower.contains("campaign") -> OperatorScreenTarget.CAMPAIGNS
            lower.contains("import") || lower.contains("csv") -> OperatorScreenTarget.IMPORT_CSV
            lower.contains("scrap") -> OperatorScreenTarget.EMAIL_SCRAPER
            lower.contains("contact") -> OperatorScreenTarget.CONTACTS
            lower.contains("inbox") || lower.contains("repl") -> OperatorScreenTarget.GMAIL_INBOX
            lower.contains("gmail") || lower.contains("account") -> OperatorScreenTarget.GMAIL_ACCOUNTS
            lower.contains("analytic") || lower.contains("report") || lower.contains("stat") -> OperatorScreenTarget.ANALYTICS
            lower.contains("notif") -> OperatorScreenTarget.NOTIFICATIONS
            lower.contains("setting") || lower.contains("theme") -> OperatorScreenTarget.SETTINGS
            else -> null
        }
    }

    private fun isScoutOrCampaignIntent(lower: String): Boolean {
        return lower.startsWith("scout") ||
            lower.contains("create campaign") ||
            lower.contains("new campaign") ||
            lower.contains("start campaign") ||
            Regex("""\b(send|email|reach|message)\s+\d{1,5}\b""").containsMatchIn(lower)
    }

    private fun isCancelWord(lower: String): Boolean =
        lower == "cancel" || lower == "stop" || lower == "nevermind" || lower == "abort"

    private fun extractRequestedCount(lower: String): Int? =
        NUMBER_REGEX.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 50_000)

    private fun parsePerAccountQuota(lower: String): Int? {
        val pattern = Regex("""(\d{1,4})\s*(?:each|per|/|a\s*day|daily)""")
        return pattern.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 10_000)
    }

    private fun matchAccountsInText(
        lower: String,
        connectedAccounts: List<OperatorAccountOption>
    ): List<OperatorAccountOption> {
        return connectedAccounts.filter { acct ->
            val emailLower = acct.email.lowercase(Locale.ROOT)
            val prefix = emailLower.substringBefore('@')
            lower.contains(emailLower) || (prefix.length >= 4 && lower.contains(prefix))
        }
    }

    private fun parseScheduleTime(lower: String, nowMs: Long): Long {
        HOURS_REGEX.find(lower)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { hrs ->
            return nowMs + hrs.coerceIn(1, 168) * 3_600_000L
        }
        MINUTES_REGEX.find(lower)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { mins ->
            return nowMs + mins.coerceIn(5, 1440) * 60_000L
        }
        if (lower.contains("tomorrow")) {
            return nowMs + 24L * 3_600_000L
        }
        return 0L
    }
}
