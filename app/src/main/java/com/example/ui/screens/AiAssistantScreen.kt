package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.ai.ChatHistoryTurn
import com.example.ai.GeminiAiService
import com.example.data.local.BotAuditRecord
import com.example.ui.theme.LocalIsDarkTheme
import com.example.data.model.Contact
import com.example.data.model.ContactList
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus
import com.example.scraper.DomainScrapeRow
import com.example.ui.components.HelpHintBanner
import com.example.ui.components.SectionHeader
import com.example.worker.AgentOperatorEngine
import com.example.worker.OperatorAccountOption
import com.example.worker.OperatorChoice
import com.example.worker.OperatorClearTarget
import com.example.worker.OperatorExportType
import com.example.worker.OperatorScreenTarget
import com.example.worker.PendingOperatorAction
import com.example.worker.ScoutCampaignPlan
import com.example.worker.ScoutDraftStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

data class AgentOperatorCallbacks(
    val onNavigate: (OperatorScreenTarget) -> Unit,
    val onExecuteScoutPlan: (ScoutCampaignPlan) -> Unit,
    val onStartScraper: (domainsText: String, autoStart: Boolean) -> Unit,
    val onClearHistory: (OperatorClearTarget) -> Unit,
    val onExportData: (OperatorExportType) -> Unit,
    val onOpenUpdateUrl: (String) -> Unit,
    val onRecordAudit: (action: String, summary: String, status: String) -> Unit,
    val onClearAuditLog: () -> Unit
)

private data class ChatMessageItem(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val title: String = "",
    val text: String,
    val badge: String? = null,
    val suggestedCta: String? = null,
    val pendingAction: PendingOperatorAction? = null,
    val showAccountSelector: Boolean = false,
    val showQuotaChoices: Boolean = false,
    val showPlanActions: Boolean = false,
    val quickChoices: List<OperatorChoice> = emptyList(),
    val actionResolved: Boolean = false
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAssistantScreen(
    scrapeRows: List<DomainScrapeRow>,
    contacts: List<Contact>,
    contactLists: List<ContactList>,
    gmailAccounts: List<GmailAccount>,
    hasUnsubscribeFooter: Boolean,
    unsubscribeFooterText: String,
    syncedInboxUnreadCount: Int?,
    syncedReplyThreadsCount: Int?,
    auditLog: List<BotAuditRecord>,
    operatorCallbacks: AgentOperatorCallbacks,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val isDarkTheme = LocalIsDarkTheme.current

    val connectedAccounts = remember(gmailAccounts) {
        gmailAccounts
            .filter { it.accountStatus == GmailAccountStatus.CONNECTED }
            .map {
                OperatorAccountOption(
                    id = it.id,
                    email = it.email,
                    dailySent = it.dailySentCount,
                    dailyLimit = it.dailyLimit
                )
            }
    }

    val geminiService = remember { GeminiAiService() }

    val messages = remember {
        mutableStateListOf(
            ChatMessageItem(
                isUser = false,
                title = "Outreach Operator & AI Assistant",
                text = "Ask me any outreach question, paste a draft, or run confirmed app commands.\n\nTry \"scout 1000\", \"scrape example.com\", \"check replies\", \"import contacts\", \"clear activity\", or ask about any scanned store.",
                badge = "Gemini + Local",
                quickChoices = listOf(
                    OperatorChoice("Scout 1000", "scout 1000"),
                    OperatorChoice("Check replies", "check replies"),
                    OperatorChoice("Start scraper", "open scraper"),
                    OperatorChoice("Import contacts", "import contacts"),
                    OperatorChoice("Export contacts", "export contacts"),
                    OperatorChoice("Clear activity", "clear activity")
                )
            )
        )
    }

    var inputText by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }
    var thinkingLabel by remember { mutableStateOf("Thinking...") }
    var aiStatusNote by remember {
        mutableStateOf("Gemini AI (Firebase AI Logic) active with automatic Local Engine fallback. App actions always ask confirmation before sending, clearing, or exporting.")
    }
    var showClearDialog by remember { mutableStateOf(false) }
    var showAuditDialog by remember { mutableStateOf(false) }

    val responseCache = remember { mutableMapOf<String, com.example.ai.ChatAiOutcome>() }
    var sessionMemory by remember { mutableStateOf(com.example.worker.AgentSessionMemory()) }

    var activeScoutDraft by remember { mutableStateOf<ScoutCampaignPlan?>(null) }
    var activeScoutStage by remember { mutableStateOf<ScoutDraftStage?>(null) }
    var pickedAccountIds by remember { mutableStateOf(setOf<String>()) }
    var pickedQuota by remember { mutableStateOf(0) }

    var previewPlan by remember { mutableStateOf<ScoutCampaignPlan?>(null) }
    var editPlan by remember { mutableStateOf<ScoutCampaignPlan?>(null) }
    var showChooseAccountsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(messages.size, isThinking) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    val markActionResolved: (String) -> Unit = { msgId ->
        val idx = messages.indexOfFirst { it.id == msgId }
        if (idx >= 0) {
            messages[idx] = messages[idx].copy(actionResolved = true)
        }
    }

    val showPlanConfirmationBubble: (ScoutCampaignPlan) -> Unit = { draft ->
        val confirmation = AgentOperatorEngine.buildPlanConfirmation(draft, connectedAccounts)
        activeScoutDraft = confirmation.nextScoutDraft
        activeScoutStage = confirmation.nextScoutStage
        messages.add(
            ChatMessageItem(
                isUser = false,
                title = confirmation.title,
                text = confirmation.message,
                pendingAction = confirmation.pendingAction,
                showPlanActions = confirmation.showPlanActions
            )
        )
        confirmation.auditAction?.let { operatorCallbacks.onRecordAudit(it, draft.listName, "Planned") }
    }

    val sendPrompt: (String) -> Unit = { rawText ->
        val prompt = rawText.trim()
        if (prompt.isNotBlank() && !isThinking) {
            inputText = ""
            val historySnapshot = messages.takeLast(8).map { ChatHistoryTurn(it.isUser, it.text) }
            messages.add(ChatMessageItem(isUser = true, text = prompt))
            isThinking = true
            thinkingLabel = "Thinking..."
            scope.launch {
                val msgId = UUID.randomUUID().toString()
                var addedStreamingBubble = false
                try {
                    val canCache = activeScoutDraft == null &&
                        !prompt.lowercase(Locale.ROOT).startsWith("scout") &&
                        !prompt.lowercase(Locale.ROOT).contains("check repl")
                    val cacheKey = "${prompt.lowercase(Locale.ROOT)}|${sessionMemory.lastDomain.orEmpty()}"
                    val cachedOutcome = if (canCache) responseCache[cacheKey] else null

                    val outcome = if (cachedOutcome != null) {
                        thinkingLabel = "Instant cached reply..."
                        cachedOutcome
                    } else {
                        thinkingLabel = "Generating reply..."
                        geminiService.handleChatTurn(
                            rawInput = prompt,
                            activeScoutDraft = activeScoutDraft,
                            activeScoutStage = activeScoutStage,
                            connectedAccounts = connectedAccounts,
                            defaultListId = "ALL_ACTIVE",
                            defaultListName = "All Active Contacts",
                            syncedUnreadCount = syncedInboxUnreadCount,
                            syncedRepliesCount = syncedReplyThreadsCount,
                            scrapeRows = scrapeRows,
                            contacts = contacts,
                            memory = sessionMemory,
                            recentHistory = historySnapshot,
                            onPartialGeminiText = { partial ->
                                scope.launch(Dispatchers.Main.immediate) {
                                    if (!addedStreamingBubble) {
                                        addedStreamingBubble = true
                                        messages.add(
                                            ChatMessageItem(
                                                id = msgId,
                                                isUser = false,
                                                title = "Gemini AI Assistant",
                                                text = partial,
                                                badge = "Gemini"
                                            )
                                        )
                                    } else {
                                        val idx = messages.indexOfFirst { it.id == msgId }
                                        if (idx >= 0) {
                                            messages[idx] = messages[idx].copy(text = partial)
                                        }
                                    }
                                }
                            }
                        ).also { computed ->
                            if (canCache &&
                                !computed.usedGemini &&
                                computed.turnResult.pendingAction == null &&
                                computed.turnResult.navigateImmediately == null &&
                                computed.turnResult.nextMemory?.lastDraftText == null
                            ) {
                                if (responseCache.size >= 40) {
                                    responseCache.remove(responseCache.keys.first())
                                }
                                responseCache[cacheKey] = computed
                            }
                        }
                    }

                    if (outcome.fallbackReason != null) {
                        aiStatusNote = outcome.fallbackReason
                    } else if (outcome.usedGemini) {
                        aiStatusNote = "Connected to Firebase AI Logic (${outcome.modelUsed}). Confirmed operator actions stay on-device."
                    }

                    val result = outcome.turnResult
                    result.nextMemory?.let { sessionMemory = it }
                    activeScoutDraft = result.nextScoutDraft
                    activeScoutStage = result.nextScoutStage
                    if (result.nextScoutDraft != null && result.nextScoutStage == ScoutDraftStage.AWAITING_ACCOUNTS_AND_QUOTA) {
                        pickedAccountIds = result.nextScoutDraft.selectedAccountIds.toSet()
                        pickedQuota = result.nextScoutDraft.perAccountLimit
                    }

                    val fullText = result.message
                    val modeBadge = when {
                        cachedOutcome != null -> "${outcome.modelUsed} · cached"
                        outcome.fallbackReason != null -> "Local Fallback"
                        else -> outcome.modelUsed
                    }

                    if (addedStreamingBubble) {
                        val finalIdx = messages.indexOfFirst { it.id == msgId }
                        if (finalIdx >= 0) {
                            messages[finalIdx] = messages[finalIdx].copy(
                                title = result.title,
                                text = fullText,
                                badge = modeBadge,
                                suggestedCta = result.suggestedCta,
                                pendingAction = result.pendingAction,
                                showAccountSelector = result.showAccountSelector,
                                showQuotaChoices = result.showQuotaChoices,
                                showPlanActions = result.showPlanActions,
                                quickChoices = result.quickChoices
                            )
                        }
                    } else {
                        val shouldStreamLocally = fullText.length > 48 &&
                            result.pendingAction == null &&
                            result.navigateImmediately == null
                        if (shouldStreamLocally) {
                            messages.add(
                                ChatMessageItem(
                                    id = msgId,
                                    isUser = false,
                                    title = result.title,
                                    text = "",
                                    badge = modeBadge,
                                    suggestedCta = result.suggestedCta
                                )
                            )
                            val chunkSize = (fullText.length / 12).coerceIn(14, 42)
                            var shown = 0
                            while (shown < fullText.length) {
                                shown = (shown + chunkSize).coerceAtMost(fullText.length)
                                val idx = messages.indexOfFirst { it.id == msgId }
                                if (idx >= 0) {
                                    messages[idx] = messages[idx].copy(text = fullText.substring(0, shown))
                                }
                                delay(16L)
                            }
                            val finalIdx = messages.indexOfFirst { it.id == msgId }
                            if (finalIdx >= 0) {
                                messages[finalIdx] = messages[finalIdx].copy(
                                    showAccountSelector = result.showAccountSelector,
                                    showQuotaChoices = result.showQuotaChoices,
                                    showPlanActions = result.showPlanActions,
                                    quickChoices = result.quickChoices
                                )
                            }
                        } else {
                            messages.add(
                                ChatMessageItem(
                                    id = msgId,
                                    isUser = false,
                                    title = result.title,
                                    text = fullText,
                                    badge = modeBadge,
                                    suggestedCta = result.suggestedCta,
                                    pendingAction = result.pendingAction,
                                    showAccountSelector = result.showAccountSelector,
                                    showQuotaChoices = result.showQuotaChoices,
                                    showPlanActions = result.showPlanActions,
                                    quickChoices = result.quickChoices
                                )
                            )
                        }
                    }

                    result.auditAction?.let {
                        val status = if (result.pendingAction != null) "Planned" else if (result.navigateImmediately != null) "Executed" else "Info"
                        operatorCallbacks.onRecordAudit(it, prompt.take(120), status)
                    }
                    result.navigateImmediately?.let { target ->
                        operatorCallbacks.onNavigate(target)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val fallback = withContext(Dispatchers.Default) {
                        AgentOperatorEngine.handleCommand(
                            rawInput = prompt,
                            activeScoutDraft = activeScoutDraft,
                            activeScoutStage = activeScoutStage,
                            connectedAccounts = connectedAccounts,
                            scrapeRows = scrapeRows,
                            contacts = contacts,
                            memory = sessionMemory
                        )
                    }
                    fallback.nextMemory?.let { sessionMemory = it }
                    aiStatusNote = GeminiAiService.humanizeFailureReason(e)
                    messages.add(
                        ChatMessageItem(
                            isUser = false,
                            title = fallback.title,
                            text = fallback.message,
                            badge = "Local Fallback",
                            quickChoices = fallback.quickChoices
                        )
                    )
                } finally {
                    isThinking = false
                }
            }
        }
    }

    val executePendingAction: (ChatMessageItem, PendingOperatorAction) -> Unit = { msg, action ->
        markActionResolved(msg.id)
        when (action) {
            is PendingOperatorAction.ScoutPlan -> {
                operatorCallbacks.onExecuteScoutPlan(action.plan)
                operatorCallbacks.onRecordAudit(
                    "Created outreach plan",
                    "${action.plan.effectiveTotal} cap · ${action.plan.selectedAccountEmails.size} Gmail acct(s)",
                    "Executed"
                )
                activeScoutDraft = null
                activeScoutStage = null
                val modeWord = if (action.plan.launchImmediately) "queued" else "saved as draft"
                messages.add(
                    ChatMessageItem(
                        isUser = false,
                        title = "Plan Executed",
                        text = "Created ${action.plan.selectedAccountEmails.size} single-sender campaign(s) ($modeWord) for ${action.plan.listName}."
                    )
                )
            }
            is PendingOperatorAction.StartScraper -> {
                operatorCallbacks.onStartScraper(action.domainsText, action.autoStart)
                operatorCallbacks.onRecordAudit("Started Bulk Scraper", action.domainsText.take(120), "Executed")
                messages.add(ChatMessageItem(isUser = false, title = "Scraper Started", text = "Opened Bulk Email Scraper and began scanning."))
            }
            is PendingOperatorAction.ClearHistory -> {
                operatorCallbacks.onClearHistory(action.target)
                operatorCallbacks.onRecordAudit("Cleared ${action.target.label}", "Confirmed by user", "Executed")
                messages.add(ChatMessageItem(isUser = false, title = "Cleared", text = "${action.target.label} cleared. Contacts, campaigns, and Gmail accounts are untouched."))
            }
            is PendingOperatorAction.ExportData -> {
                operatorCallbacks.onExportData(action.exportType)
                operatorCallbacks.onRecordAudit("Exported ${action.exportType.label}", "Share sheet opened", "Executed")
                messages.add(ChatMessageItem(isUser = false, title = "Export Ready", text = "Opened share sheet for ${action.exportType.label}."))
            }
            is PendingOperatorAction.OpenUpdatePage -> {
                operatorCallbacks.onOpenUpdateUrl(action.url)
                operatorCallbacks.onRecordAudit("Opened Update Page", action.url, "Executed")
            }
            is PendingOperatorAction.OpenScreen -> {
                operatorCallbacks.onNavigate(action.screen)
                operatorCallbacks.onRecordAudit("Opened ${action.screen.label}", "Confirmed by user", "Executed")
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionHeader(
                title = "AI App Operator",
                subtitle = "Command & confirm actions across EmailScoutier",
                action = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showAuditDialog = true },
                            modifier = Modifier.testTag("assistant_audit_log_btn")
                        ) {
                            Icon(Icons.Outlined.History, contentDescription = "View bot audit log")
                        }
                        if (messages.size > 1) {
                            IconButton(
                                onClick = { showClearDialog = true },
                                modifier = Modifier.testTag("assistant_clear_chat_btn")
                            ) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = "Clear chat history",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            )
            HelpHintBanner(text = aiStatusNote)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val shortcuts = listOf(
                    OperatorChoice("Scout 1000", "scout 1000"),
                    OperatorChoice("Check replies", "check replies"),
                    OperatorChoice("Write cold email", "Write a cold email for mystore.com"),
                    OperatorChoice("Analyze store", "Analyze store issues for mystore.com"),
                    OperatorChoice("Improve message", "Improve this email: URGENT!! BUY NOW deal click here"),
                    OperatorChoice("Generate follow-up", "Generate a polite follow-up for mystore.com"),
                    OperatorChoice("Clear activity", "clear activity"),
                    OperatorChoice("Update app", "update app")
                )
                shortcuts.forEach { shortcut ->
                    AssistChip(
                        onClick = { sendPrompt(shortcut.commandText) },
                        label = { Text(shortcut.label) },
                        leadingIcon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("assistant_quick_${shortcut.label.lowercase().replace(' ', '_')}")
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = 16.dp,
                            topEnd = 16.dp,
                            bottomStart = if (msg.isUser) 16.dp else 4.dp,
                            bottomEnd = if (msg.isUser) 4.dp else 16.dp
                        ),
                        color = if (msg.isUser) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (msg.isUser) {
                                MaterialTheme.colorScheme.primary.copy(alpha = if (isDarkTheme) 0.42f else 0.28f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        tonalElevation = 0.dp,
                        modifier = Modifier.widthIn(max = 560.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!msg.isUser && msg.title.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = msg.title,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        msg.badge?.takeIf { it.isNotBlank() }?.let { badgeLabel ->
                                            Text(
                                                text = badgeLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(msg.text))
                                            onNotify("Copied response to clipboard")
                                        },
                                        modifier = Modifier.testTag("assistant_copy_btn_${msg.id}")
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy response", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (msg.isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )

                            // Inline quota & Gmail account picker for "scout 1000" flow
                            if (!msg.isUser && !msg.actionResolved && msg.showQuotaChoices && activeScoutDraft != null) {
                                Text("Per Gmail account:", style = MaterialTheme.typography.labelMedium)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(50, 100, 200, 500).forEach { q ->
                                        FilterChip(
                                            selected = pickedQuota == q,
                                            onClick = { pickedQuota = q },
                                            label = { Text("$q / acct") },
                                            modifier = Modifier.height(48.dp)
                                        )
                                    }
                                }
                            }
                            if (!msg.isUser && !msg.actionResolved && msg.showAccountSelector && connectedAccounts.isNotEmpty() && activeScoutDraft != null) {
                                Text("Select Gmail accounts:", style = MaterialTheme.typography.labelMedium)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    connectedAccounts.forEach { acct ->
                                        val isPicked = acct.id in pickedAccountIds
                                        FilterChip(
                                            selected = isPicked,
                                            onClick = {
                                                pickedAccountIds = if (isPicked) pickedAccountIds - acct.id else pickedAccountIds + acct.id
                                            },
                                            label = { Text(acct.email.substringBefore('@')) },
                                            modifier = Modifier.height(48.dp)
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            markActionResolved(msg.id)
                                            val chosen = connectedAccounts.filter { it.id in pickedAccountIds }
                                            val base = activeScoutDraft ?: return@Button
                                            val next = base.copy(
                                                perAccountLimit = pickedQuota.coerceAtLeast(1),
                                                selectedAccountIds = chosen.map { it.id },
                                                selectedAccountEmails = chosen.map { it.email }
                                            )
                                            showPlanConfirmationBubble(next)
                                        },
                                        enabled = pickedQuota > 0 && pickedAccountIds.isNotEmpty(),
                                        modifier = Modifier.height(48.dp).testTag("agent_build_plan_btn")
                                    ) {
                                        Text("Review Plan")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            markActionResolved(msg.id)
                                            activeScoutDraft = null
                                            activeScoutStage = null
                                            operatorCallbacks.onRecordAudit("Cancelled scout plan", "User tapped Cancel", "Cancelled")
                                            messages.add(ChatMessageItem(isUser = false, title = "Cancelled", text = "Outreach plan cancelled."))
                                        },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text("Cancel")
                                    }
                                }
                            }

                            // Action confirmation buttons for PendingOperatorAction
                            if (!msg.isUser && !msg.actionResolved && msg.pendingAction != null) {
                                val action = msg.pendingAction
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { executePendingAction(msg, action) },
                                        modifier = Modifier.height(48.dp).testTag("agent_confirm_action_btn")
                                    ) {
                                        Text("Confirm")
                                    }
                                    if (action is PendingOperatorAction.ScoutPlan && msg.showPlanActions) {
                                        OutlinedButton(
                                            onClick = { previewPlan = action.plan },
                                            modifier = Modifier.height(48.dp).testTag("agent_preview_msg_btn")
                                        ) {
                                            Text("Preview message")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                activeScoutDraft = action.plan
                                                showChooseAccountsDialog = true
                                            },
                                            modifier = Modifier.height(48.dp).testTag("agent_choose_acct_btn")
                                        ) {
                                            Text("Choose account")
                                        }
                                        OutlinedButton(
                                            onClick = { editPlan = action.plan },
                                            modifier = Modifier.height(48.dp).testTag("agent_edit_plan_btn")
                                        ) {
                                            Text("Edit")
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            markActionResolved(msg.id)
                                            if (action is PendingOperatorAction.ScoutPlan) {
                                                activeScoutDraft = null
                                                activeScoutStage = null
                                            }
                                            operatorCallbacks.onRecordAudit("Cancelled action", msg.title, "Cancelled")
                                            messages.add(ChatMessageItem(isUser = false, title = "Cancelled", text = "Cancelled — no changes were made."))
                                        },
                                        modifier = Modifier.height(48.dp).testTag("agent_cancel_action_btn")
                                    ) {
                                        Text("Cancel")
                                    }
                                }
                            }

                            // Clarifying option chips
                            if (!msg.isUser && msg.quickChoices.isNotEmpty() && !msg.actionResolved) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    msg.quickChoices.forEach { choice ->
                                        AssistChip(
                                            onClick = { sendPrompt(choice.commandText) },
                                            label = { Text(choice.label) },
                                            modifier = Modifier.height(48.dp)
                                        )
                                    }
                                }
                            }

                            if (!msg.isUser && !msg.suggestedCta.isNullOrBlank()) {
                                TextButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(msg.suggestedCta))
                                        onNotify("Copied CTA to clipboard")
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copy CTA")
                                }
                            }
                        }
                    }
                }
            }

            item {
                AnimatedVisibility(visible = isThinking, enter = fadeIn(), exit = fadeOut()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = thinkingLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Surface(
            tonalElevation = 0.dp,
            color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDarkTheme) 0.82f else 0.92f),
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDarkTheme) 0.38f else 0.65f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Command: scout 1000, scrape site.com, check replies...") },
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (inputText.isNotBlank() && !isThinking) {
                                sendPrompt(inputText)
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("assistant_prompt_input")
                )
                Button(
                    onClick = { sendPrompt(inputText) },
                    enabled = inputText.isNotBlank() && !isThinking,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("assistant_send_btn")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send command")
                }
            }
        }
    }

    previewPlan?.let { plan ->
        AgentMessagePreviewDialog(
            plan = plan,
            contacts = contacts,
            scrapeRows = scrapeRows,
            unsubscribeFooterEnabled = hasUnsubscribeFooter,
            unsubscribeFooterText = unsubscribeFooterText,
            onDismiss = { previewPlan = null }
        )
    }

    if (showChooseAccountsDialog && activeScoutDraft != null) {
        AgentChooseAccountsDialog(
            connectedAccounts = connectedAccounts,
            initiallySelectedIds = activeScoutDraft?.selectedAccountIds.orEmpty(),
            onDismiss = { showChooseAccountsDialog = false },
            onApply = { chosen ->
                showChooseAccountsDialog = false
                val base = activeScoutDraft ?: return@AgentChooseAccountsDialog
                val updated = base.copy(
                    selectedAccountIds = chosen.map { it.id },
                    selectedAccountEmails = chosen.map { it.email }
                )
                showPlanConfirmationBubble(updated)
            }
        )
    }

    editPlan?.let { plan ->
        AgentEditPlanDialog(
            plan = plan,
            contactLists = contactLists,
            onDismiss = { editPlan = null },
            onSave = { updated ->
                editPlan = null
                showPlanConfirmationBubble(updated)
            }
        )
    }

    if (showAuditDialog) {
        AgentAuditLogDialog(
            records = auditLog,
            onClearAuditLog = {
                operatorCallbacks.onClearAuditLog()
                onNotify("Bot audit log cleared")
            },
            onDismiss = { showAuditDialog = false }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Chat History?") },
            text = { Text("This clears only the assistant conversation in this screen. Audit log, campaigns, contacts, and Gmail accounts are not deleted.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        activeScoutDraft = null
                        activeScoutStage = null
                        messages.clear()
                        messages.add(
                            ChatMessageItem(
                                isUser = false,
                                title = "Outreach Operator & AI Assistant",
                                text = "Chat cleared. Type any question or command like \"scout 1000\" or tap a shortcut above.",
                                badge = "Gemini + Local"
                            )
                        )
                    },
                    modifier = Modifier.testTag("confirm_clear_assistant_btn")
                ) {
                    Text("Clear Chat")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            }
        )
    }
}
