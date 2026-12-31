package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DashboardHistoryPrefs
import com.example.data.model.Campaign
import com.example.data.model.CampaignLog
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus
import com.example.data.model.UiState
import com.example.data.remote.GmailApiClient
import com.example.data.remote.GmailFolderTab
import com.example.data.remote.GmailOAuthManager
import com.example.data.remote.GmailScopeSupport
import com.example.data.remote.GmailSendOutcome
import com.example.data.remote.InboxActionOutcome
import com.example.data.remote.InboxMessageItem
import com.example.data.remote.InboxThreadItem
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.HelpHintBanner
import com.example.ui.components.LoadingStateBox
import com.example.ui.components.SaaSCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatEpochShort
import com.example.ui.theme.AmberContainerLight
import com.example.ui.theme.AmberOnContainerLight
import com.example.ui.theme.CobaltContainerLight
import com.example.ui.theme.CobaltOnContainerLight
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldOnContainerLight
import com.example.util.AppErrorMapper
import com.example.worker.StorePersonalizer
import kotlinx.coroutines.launch

@Composable
fun GmailInboxScreen(
    accountsState: UiState<List<GmailAccount>>,
    campaigns: List<Campaign> = emptyList(),
    onLoadSentCampaignLogs: suspend () -> List<CampaignLog> = { emptyList() },
    onOpenGmailAccounts: () -> Unit,
    onReconnectGmail: (String) -> Unit = {},
    onRepliesStatsSynced: (unreadCount: Int, replyThreadsCount: Int) -> Unit,
    onNotify: (String) -> Unit,
    initialThreadToOpen: InboxThreadItem? = null,
    onConsumeInitialThread: () -> Unit = {},
    onThreadsLoaded: (List<InboxThreadItem>) -> Unit = {},
    userId: String = "",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val historyPrefs = remember(context) { DashboardHistoryPrefs(context.applicationContext) }
    val connectedAccounts = remember(accountsState) {
        (accountsState as? UiState.Success)?.data
            ?.filter { it.accountStatus == GmailAccountStatus.CONNECTED }
            .orEmpty()
    }

    var selectedAccountId by remember(connectedAccounts) {
        mutableStateOf(
            connectedAccounts.firstOrNull { it.defaultAccount }?.id
                ?: connectedAccounts.firstOrNull()?.id
                ?: ""
        )
    }
    val selectedAccount = remember(connectedAccounts, selectedAccountId) {
        connectedAccounts.firstOrNull { it.id == selectedAccountId }
            ?: connectedAccounts.firstOrNull()
    }

    var activeTab by remember { mutableStateOf(GmailFolderTab.INBOX) }
    var searchQuery by remember { mutableStateOf("") }
    var threads by remember { mutableStateOf<List<InboxThreadItem>>(emptyList()) }
    var isLoadingThreads by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var activeThread by remember { mutableStateOf<InboxThreadItem?>(null) }
    var threadMessages by remember { mutableStateOf<List<InboxMessageItem>>(emptyList()) }
    var isLoadingDetail by remember { mutableStateOf(false) }
    var replyBody by remember { mutableStateOf("") }
    var isSendingReply by remember { mutableStateOf(false) }
    var scopeNotice by remember { mutableStateOf<String?>(null) }
    var suppressNextThreadReset by remember { mutableStateOf(false) }

    val campaignNamesById = remember(campaigns) { campaigns.associate { it.id to it.name } }
    val campaignSubjectsById = remember(campaigns) { campaigns.associate { it.id to it.subject } }

    suspend fun loadThreadsFor(account: GmailAccount, query: String, tab: GmailFolderTab) {
        isLoadingThreads = true
        loadError = null
        scopeNotice = null
        val token = GmailOAuthManager.getFreshTokenSilently(
            context = context,
            expectedEmail = account.email,
            encryptedPersistedToken = account.encryptedAccessToken,
            tokenExpiryEpochMs = account.tokenExpiryEpochMs
        )
        val localLogs = if (tab == GmailFolderTab.SENT || tab == GmailFolderTab.ALL) {
            runCatching { onLoadSentCampaignLogs() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val cachedThreads = if (userId.isNotBlank() && query.isBlank()) {
            historyPrefs.getCachedInboxThreads(userId, account.email, tab.name)
        } else {
            emptyList()
        }
        if (token.isNullOrBlank()) {
            isLoadingThreads = false
            if ((tab == GmailFolderTab.SENT || tab == GmailFolderTab.ALL) && localLogs.isNotEmpty()) {
                val merged = GmailApiClient.mergeAndDedupeSentItems(
                    gmailThreads = cachedThreads,
                    campaignLogs = localLogs,
                    campaignNamesById = campaignNamesById,
                    campaignSubjectsById = campaignSubjectsById,
                    accountEmail = account.email,
                    searchFilter = query
                )
                threads = merged
                onThreadsLoaded(merged)
                loadError = "Showing local and cached sent items — reconnect ${account.email} to sync live Gmail."
            } else if (cachedThreads.isNotEmpty()) {
                threads = cachedThreads
                onThreadsLoaded(cachedThreads)
                loadError = "Showing cached messages offline — reconnect ${account.email} to refresh."
            } else {
                threads = emptyList()
                loadError = "Reconnect ${account.email} in Gmail Accounts to load messages."
            }
            return
        }
        val res = GmailApiClient.fetchInboxThreads(
            accessToken = token,
            query = query,
            maxResults = if (tab == GmailFolderTab.SENT || tab == GmailFolderTab.ALL) 50 else 30,
            folder = tab
        )
        isLoadingThreads = false
        if (res.isSuccess) {
            val gmailLoaded = res.getOrDefault(emptyList())
            val finalItems = if (tab == GmailFolderTab.SENT || tab == GmailFolderTab.ALL) {
                GmailApiClient.mergeAndDedupeSentItems(
                    gmailThreads = gmailLoaded,
                    campaignLogs = localLogs,
                    campaignNamesById = campaignNamesById,
                    campaignSubjectsById = campaignSubjectsById,
                    accountEmail = account.email,
                    searchFilter = query
                )
            } else {
                gmailLoaded
            }
            threads = finalItems
            onThreadsLoaded(finalItems)
            if (query.isBlank() && userId.isNotBlank()) {
                historyPrefs.saveCachedInboxThreads(userId, account.email, tab.name, finalItems)
            }
            if (tab == GmailFolderTab.INBOX) {
                val unread = gmailLoaded.count { it.isUnread }
                val replies = gmailLoaded.count { it.messageCount > 1 }
                onRepliesStatsSynced(unread, replies)
            }
        } else {
            val friendlyErr = AppErrorMapper.mapGmailError(error = res.exceptionOrNull())
            if ((tab == GmailFolderTab.SENT || tab == GmailFolderTab.ALL) && (localLogs.isNotEmpty() || cachedThreads.isNotEmpty())) {
                val merged = GmailApiClient.mergeAndDedupeSentItems(
                    gmailThreads = cachedThreads,
                    campaignLogs = localLogs,
                    campaignNamesById = campaignNamesById,
                    campaignSubjectsById = campaignSubjectsById,
                    accountEmail = account.email,
                    searchFilter = query
                )
                threads = merged
                onThreadsLoaded(merged)
                loadError = "$friendlyErr Showing cached messages."
            } else if (cachedThreads.isNotEmpty()) {
                threads = cachedThreads
                onThreadsLoaded(cachedThreads)
                loadError = "$friendlyErr Showing cached messages."
            } else {
                loadError = friendlyErr
            }
        }
    }

    LaunchedEffect(selectedAccount?.id, activeTab) {
        val acct = selectedAccount ?: return@LaunchedEffect
        if (suppressNextThreadReset) {
            suppressNextThreadReset = false
        } else {
            activeThread = null
        }
        loadThreadsFor(acct, searchQuery, activeTab)
    }

    val openThreadDetail: (InboxThreadItem) -> Unit = { thread ->
        val acct = selectedAccount
        if (acct != null) {
            activeThread = thread
            isLoadingDetail = true
            scopeNotice = null
            replyBody = ""
            threadMessages = emptyList()
            scope.launch {
                val token = GmailOAuthManager.getFreshTokenSilently(
                    context = context,
                    expectedEmail = acct.email,
                    encryptedPersistedToken = acct.encryptedAccessToken,
                    tokenExpiryEpochMs = acct.tokenExpiryEpochMs
                )
                if (thread.isFromCampaignLog) {
                    if (!token.isNullOrBlank() && thread.latestMessageId.isNotBlank()) {
                        val msgRes = GmailApiClient.fetchMessageById(token, thread.latestMessageId)
                        if (msgRes.isSuccess) {
                            threadMessages = listOf(msgRes.getOrThrow())
                            isLoadingDetail = false
                            return@launch
                        }
                    }
                    isLoadingDetail = false
                    threadMessages = listOf(
                        InboxMessageItem(
                            messageId = thread.latestMessageId.ifBlank { thread.threadId },
                            rfcMessageId = "",
                            from = acct.email,
                            to = thread.recipientEmail,
                            subject = thread.subject,
                            bodyText = buildString {
                                appendLine("Campaign: ${thread.campaignName.ifBlank { "EmailScoutier Campaign" }}")
                                appendLine("Recipient: ${thread.recipientEmail}")
                                if (thread.latestMessageId.isNotBlank()) {
                                    appendLine("Gmail Message ID: ${thread.latestMessageId}")
                                }
                                appendLine()
                                append("Submitted via Gmail API from ${acct.email}.")
                            },
                            timestampMs = thread.timestampMs,
                            isUnread = false
                        )
                    )
                    return@launch
                }
                if (token.isNullOrBlank()) {
                    isLoadingDetail = false
                    onNotify("Reconnect ${acct.email} in Gmail Accounts to read this thread.")
                    return@launch
                }
                val res = GmailApiClient.fetchThreadMessages(token, thread.threadId)
                isLoadingDetail = false
                if (res.isSuccess) {
                    threadMessages = res.getOrDefault(emptyList())
                } else {
                    onNotify(AppErrorMapper.mapGmailError(error = res.exceptionOrNull()))
                }
            }
        }
    }

    LaunchedEffect(initialThreadToOpen, connectedAccounts) {
        val target = initialThreadToOpen ?: return@LaunchedEffect
        if (connectedAccounts.isEmpty()) {
            onConsumeInitialThread()
            onNotify("Connect a Gmail account to view this message.")
            return@LaunchedEffect
        }
        val matchingAccount = connectedAccounts.firstOrNull {
            target.senderEmail.isNotBlank() && it.email.equals(target.senderEmail, ignoreCase = true)
        } ?: selectedAccount ?: connectedAccounts.first()
        if (selectedAccountId != matchingAccount.id) {
            suppressNextThreadReset = true
            selectedAccountId = matchingAccount.id
        }
        if (target.isFromCampaignLog && activeTab != GmailFolderTab.SENT) {
            suppressNextThreadReset = true
            activeTab = GmailFolderTab.SENT
        }
        activeThread = target
        openThreadDetail(target)
        onConsumeInitialThread()
    }

    val runModifyAction: (InboxThreadItem, List<String>, List<String>, String) -> Unit =
        { thread, addLabels, removeLabels, successMsg ->
            val acct = selectedAccount
            if (acct != null) {
                if (thread.latestMessageId.isBlank()) {
                    onNotify("This local campaign log entry is not synced to Gmail yet.")
                } else {
                scope.launch {
                    val token = GmailOAuthManager.getFreshTokenSilently(
                        context = context,
                        expectedEmail = acct.email,
                        encryptedPersistedToken = acct.encryptedAccessToken,
                        tokenExpiryEpochMs = acct.tokenExpiryEpochMs
                    )
                    if (token.isNullOrBlank()) {
                        onNotify("Reconnect ${acct.email} first.")
                        return@launch
                    }
                    when (val outcome = GmailApiClient.modifyMessageLabels(token, thread.latestMessageId, addLabels, removeLabels)) {
                        is InboxActionOutcome.Success -> {
                            scopeNotice = null
                            onNotify(successMsg)
                            loadThreadsFor(acct, searchQuery, activeTab)
                        }
                        is InboxActionOutcome.ScopeRequired -> {
                            scopeNotice = outcome.message
                            onNotify(outcome.message)
                        }
                        is InboxActionOutcome.Failed -> onNotify(outcome.message)
                    }
                }
                }
            }
        }

    val detail = activeThread
    if (detail != null && selectedAccount != null) {
        BackHandler { activeThread = null }
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { activeThread = null },
                        modifier = Modifier.testTag("inbox_thread_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to inbox")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = detail.subject,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${selectedAccount.email} · ${detail.messageCount} message(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            val canModifyLabels = !(detail.isFromCampaignLog && detail.latestMessageId.isBlank()) && detail.latestMessageId.isNotBlank()
            if (canModifyLabels) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (detail.isUnread) {
                                    runModifyAction(detail, emptyList(), listOf("UNREAD"), "Marked as read")
                                } else {
                                    runModifyAction(detail, listOf("UNREAD"), emptyList(), "Marked as unread")
                                }
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(
                                if (detail.isUnread) Icons.Outlined.MarkEmailRead else Icons.Outlined.MarkEmailUnread,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (detail.isUnread) "Mark Read" else "Mark Unread")
                        }
                        OutlinedButton(
                            onClick = {
                                runModifyAction(detail, emptyList(), listOf("INBOX"), "Thread archived")
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Archive")
                        }
                    }
                }
            }

            val needsScopeUpgrade = GmailScopeSupport.needsModifyScopeUpgrade(
                isConnected = selectedAccount.accountStatus == GmailAccountStatus.CONNECTED,
                hasModifyScope = selectedAccount.hasModifyScope
            )
            val activeScopeBanner = scopeNotice?.takeIf { it.isNotBlank() }
                ?: if (needsScopeUpgrade && canModifyLabels) GmailScopeSupport.MODIFY_SCOPE_UPGRADE_BANNER else null
            activeScopeBanner?.let { notice ->
                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = notice,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            OutlinedButton(
                                onClick = { onReconnectGmail(selectedAccount.email) },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("inbox_detail_upgrade_scope_btn")
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reconnect & Grant Modify Scope")
                            }
                        }
                    }
                }
            }

            if (isLoadingDetail) {
                item { LoadingStateBox("Loading thread messages...") }
            } else {
                items(
                    items = threadMessages,
                    key = { it.messageId.ifBlank { "${it.timestampMs}_${it.subject}" } }
                ) { msg ->
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = msg.from,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = formatEpochShort(msg.timestampMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (msg.to.isNotBlank()) {
                                Text(
                                    text = "To: ${msg.to}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider()
                            Text(
                                text = msg.bodyText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Reply in Thread",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AssistChip(
                                onClick = {
                                    replyBody = "${replyBody.trimEnd()}\n\n${StorePersonalizer.DEFAULT_CTA_TEXT}".trim()
                                },
                                label = { Text("Insert CTA") }
                            )
                            AssistChip(
                                onClick = {
                                    replyBody = "Thanks for getting back to me! Here is the quick breakdown we discussed."
                                },
                                label = { Text("Thanks + Breakdown") }
                            )
                            AssistChip(
                                onClick = {
                                    replyBody = "Happy to hop on a quick 10-minute call — what day works best for you?"
                                },
                                label = { Text("Book Call") }
                            )
                        }
                        val replyRecipient = if (detail.isSent && detail.recipientEmail.isNotBlank()) {
                            detail.recipientEmail
                        } else {
                            detail.senderEmail
                        }
                        val replyTargetThreadId = detail.threadId.takeUnless {
                            detail.isFromCampaignLog || GmailApiClient.isSyntheticThreadId(it)
                        }
                        OutlinedTextField(
                            value = replyBody,
                            onValueChange = { replyBody = it },
                            label = { Text("Reply to ${replyRecipient.ifBlank { detail.sender }}") },
                            minLines = 3,
                            maxLines = 8,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("inbox_reply_input")
                        )
                        Button(
                            enabled = replyBody.isNotBlank() && !isSendingReply && replyRecipient.isNotBlank(),
                            onClick = {
                                val acct = selectedAccount
                                isSendingReply = true
                                scope.launch {
                                    val token = GmailOAuthManager.getFreshTokenSilently(
                                        context = context,
                                        expectedEmail = acct.email,
                                        encryptedPersistedToken = acct.encryptedAccessToken,
                                        tokenExpiryEpochMs = acct.tokenExpiryEpochMs
                                    )
                                    if (token.isNullOrBlank()) {
                                        isSendingReply = false
                                        onNotify("Reconnect ${acct.email} to send replies.")
                                        return@launch
                                    }
                                    val replySubject = if (detail.subject.startsWith("Re:", ignoreCase = true)) {
                                        detail.subject
                                    } else {
                                        "Re: ${detail.subject}"
                                    }
                                    val outcome = GmailApiClient.sendEmail(
                                        accessToken = token,
                                        fromEmail = acct.email,
                                        fromName = acct.displayName,
                                        toEmail = replyRecipient,
                                        subject = replySubject,
                                        bodyText = replyBody.trim(),
                                        threadId = replyTargetThreadId,
                                        inReplyTo = detail.rfcMessageId.ifBlank { null }
                                    )
                                    isSendingReply = false
                                    when (outcome) {
                                        is GmailSendOutcome.Sent -> {
                                            replyBody = ""
                                            onNotify("Reply sent from ${acct.email}")
                                            openThreadDetail(detail)
                                        }
                                        is GmailSendOutcome.AuthError -> onNotify(outcome.message)
                                        is GmailSendOutcome.RateLimited -> onNotify(outcome.message)
                                        is GmailSendOutcome.Error -> onNotify(outcome.message)
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("inbox_send_reply_btn")
                        ) {
                            if (isSendingReply) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Send Reply")
                        }
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            val unreadTotal = threads.count { it.isUnread }
            SectionHeader(
                title = "Gmail Inbox",
                subtitle = if (selectedAccount != null) {
                    "${threads.size} threads · $unreadTotal unread"
                } else {
                    "Read, search, and reply across connected accounts"
                },
                action = {
                    if (selectedAccount != null) {
                        IconButton(
                            onClick = { scope.launch { loadThreadsFor(selectedAccount, searchQuery, activeTab) } },
                            modifier = Modifier.testTag("inbox_refresh_btn")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Refresh messages")
                        }
                    }
                }
            )
        }

        if (connectedAccounts.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No connected Gmail accounts",
                    description = "Connect at least one Gmail account to read threads, check unread messages, and reply inside EmailScoutier.",
                    icon = Icons.Outlined.Inbox,
                    actionLabel = "Connect Gmail",
                    onAction = onOpenGmailAccounts
                )
            }
        } else {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    connectedAccounts.forEach { acct ->
                        FilterChip(
                            selected = acct.id == selectedAccount?.id,
                            onClick = { selectedAccountId = acct.id },
                            label = { Text(acct.email) },
                            modifier = Modifier.testTag("inbox_account_chip_${acct.id}")
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GmailFolderTab.entries.forEach { tab ->
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = { Text(tab.label) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("inbox_tab_${tab.name.lowercase()}")
                        )
                    }
                }
            }

            item {
                val hint = if (activeTab == GmailFolderTab.SENT) {
                    "Sent merges live Gmail in:sent threads with your local campaign sent log (deduped). Tap any item to open the full message."
                } else {
                    "Uses gmail.readonly (read/search), gmail.send (send/reply), and gmail.modify (Archive & Mark Read/Unread)."
                }
                HelpHintBanner(text = hint)
            }

            if (selectedAccount != null && GmailScopeSupport.needsModifyScopeUpgrade(
                    isConnected = selectedAccount.accountStatus == GmailAccountStatus.CONNECTED,
                    hasModifyScope = selectedAccount.hasModifyScope
                )
            ) {
                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${selectedAccount.email}: ${GmailScopeSupport.MODIFY_SCOPE_UPGRADE_BANNER}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            OutlinedButton(
                                onClick = { onReconnectGmail(selectedAccount.email) },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("inbox_list_upgrade_scope_btn")
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reconnect & Grant Modify Scope")
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search Gmail (e.g., from:shop, YES)...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search inbox") },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("inbox_search_input")
                    )
                    Button(
                        onClick = {
                            selectedAccount?.let { acct ->
                                scope.launch { loadThreadsFor(acct, searchQuery, activeTab) }
                            }
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Go")
                    }
                }
            }

            loadError?.takeIf { it.isNotBlank() }?.let { err ->
                item { ErrorBannerCard(err) }
            }

            scopeNotice?.takeIf { it.isNotBlank() }?.let { notice ->
                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = notice,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (selectedAccount != null) {
                                OutlinedButton(
                                    onClick = { onReconnectGmail(selectedAccount.email) },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Reconnect & Grant Modify Scope")
                                }
                            }
                        }
                    }
                }
            }

            if (isLoadingThreads) {
                item { LoadingStateBox("Syncing Gmail threads...") }
            } else if (threads.isEmpty() && loadError.isNullOrBlank()) {
                item {
                    EmptyStateCard(
                        title = "No messages found",
                        description = if (searchQuery.isBlank()) "Your inbox is empty for this account." else "Try a broader Gmail search query.",
                        icon = Icons.Outlined.Inbox
                    )
                }
            } else {
                items(
                    items = threads,
                    key = { "${it.threadId}_${it.latestMessageId}" }
                ) { thread ->
                    SaaSCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { openThreadDetail(thread) }
                            .testTag("inbox_thread_${thread.threadId}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = thread.sender,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (thread.isUnread) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                when {
                                    thread.isUnread -> StatusPill(
                                        text = "Unread",
                                        containerColor = CobaltContainerLight,
                                        contentColor = CobaltOnContainerLight
                                    )
                                    thread.isFromCampaignLog -> StatusPill(
                                        text = "Campaign",
                                        containerColor = EmeraldContainerLight,
                                        contentColor = EmeraldOnContainerLight
                                    )
                                    thread.isDraft -> StatusPill(
                                        text = "Draft",
                                        containerColor = AmberContainerLight,
                                        contentColor = AmberOnContainerLight
                                    )
                                    thread.isSent && activeTab == GmailFolderTab.ALL -> StatusPill(
                                        text = "Sent",
                                        containerColor = EmeraldContainerLight,
                                        contentColor = EmeraldOnContainerLight
                                    )
                                    else -> Text(
                                        text = formatEpochShort(thread.timestampMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = thread.subject,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (thread.isUnread) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = thread.snippet,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
