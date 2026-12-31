package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.Campaign
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus
import com.example.data.model.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.GmailStatusBadge
import com.example.ui.components.LoadingStateBox
import com.example.ui.components.SaaSCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatTimestampShort
import com.example.data.remote.GmailScopeSupport
import com.example.ui.theme.AmberContainerLight
import com.example.ui.theme.AmberOnContainerLight
import com.example.ui.theme.CobaltContainerLight
import com.example.ui.theme.CobaltOnContainerLight
import com.example.ui.theme.MonoFontFamily

private enum class GmailFilterTab(val label: String) {
    ALL("All"),
    CONNECTED("Connected"),
    ATTENTION("Needs Attention")
}

@Composable
fun GmailAccountsScreen(
    accountsState: UiState<List<GmailAccount>>,
    campaigns: List<Campaign>,
    isAuthorizing: Boolean,
    isSendingEmail: Boolean,
    emailSendFeedback: String?,
    onConnectAnotherGmail: () -> Unit,
    onReconnectGmail: (String) -> Unit,
    onVerifyAccount: (GmailAccount) -> Unit,
    onSetDefaultAccount: (GmailAccount) -> Unit,
    onUpdateDailyLimit: (GmailAccount, Long) -> Unit,
    onDisconnectAccount: (GmailAccount) -> Unit,
    onDeleteAccount: (GmailAccount) -> Unit,
    onSendTestEmail: (GmailAccount, String, String, String) -> Unit,
    onClearEmailFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showComposerDialog by remember { mutableStateOf(false) }
    var editingLimitAccount by remember { mutableStateOf<GmailAccount?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(GmailFilterTab.ALL) }

    val accounts = (accountsState as? UiState.Success)?.data.orEmpty()
    val connectedAccounts = remember(accounts) {
        accounts.filter { it.accountStatus == GmailAccountStatus.CONNECTED }
    }
    val attentionCount = remember(accounts) {
        accounts.count { it.accountStatus != GmailAccountStatus.CONNECTED }
    }

    val campaignCountByAccountId = remember(campaigns) {
        buildMap<String, Int> {
            campaigns.forEach { camp ->
                val senderId = camp.senderAccountId.ifBlank { camp.resolvedSenderAccountIds().firstOrNull().orEmpty() }
                if (senderId.isNotBlank()) {
                    put(senderId, (get(senderId) ?: 0) + 1)
                }
            }
        }
    }

    val filteredAccounts = remember(accounts, searchQuery, selectedFilter) {
        val q = searchQuery.trim().lowercase()
        accounts.filter { acct ->
            val matchesFilter = when (selectedFilter) {
                GmailFilterTab.ALL -> true
                GmailFilterTab.CONNECTED -> acct.accountStatus == GmailAccountStatus.CONNECTED
                GmailFilterTab.ATTENTION -> acct.accountStatus != GmailAccountStatus.CONNECTED
            }
            val matchesQuery = q.isEmpty() ||
                acct.email.lowercase().contains(q) ||
                acct.displayName.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "Gmail Accounts",
                subtitle = "Manage 50+ independent Gmail sender accounts, quotas, and OAuth status"
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onConnectAnotherGmail,
                    enabled = !isAuthorizing,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("connect_another_gmail_button")
                ) {
                    if (isAuthorizing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isAuthorizing) "Authorizing..." else "Connect Another Gmail",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (connectedAccounts.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = {
                            onClearEmailFeedback()
                            showComposerDialog = true
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("open_send_from_composer_button")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Compose")
                    }
                }
            }
        }

        if (accounts.isNotEmpty()) {
            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AccountSummaryStat("Connected", "${connectedAccounts.size}")
                        AccountSummaryStat("Total Accounts", "${accounts.size}")
                        AccountSummaryStat("Campaigns", "${campaigns.size}")
                        AccountSummaryStat("Emails Sent", "${accounts.sumOf { it.totalSentCount }}")
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search Gmail accounts by email or name...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search Gmail accounts") },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gmail_accounts_search_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedFilter == GmailFilterTab.ALL,
                            onClick = { selectedFilter = GmailFilterTab.ALL },
                            label = { Text("All (${accounts.size})") },
                            modifier = Modifier.testTag("gmail_filter_all")
                        )
                        FilterChip(
                            selected = selectedFilter == GmailFilterTab.CONNECTED,
                            onClick = { selectedFilter = GmailFilterTab.CONNECTED },
                            label = { Text("Connected (${connectedAccounts.size})") },
                            modifier = Modifier.testTag("gmail_filter_connected")
                        )
                        FilterChip(
                            selected = selectedFilter == GmailFilterTab.ATTENTION,
                            onClick = { selectedFilter = GmailFilterTab.ATTENTION },
                            label = { Text("Attention ($attentionCount)") },
                            modifier = Modifier.testTag("gmail_filter_attention")
                        )
                    }
                }
            }
        }

        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = "Multi-account OAuth security",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = GmailScopeSupport.IN_APP_SCOPE_EXPLANATION,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        when (accountsState) {
            is UiState.Loading -> item { LoadingStateBox("Loading Gmail accounts...") }
            is UiState.Error -> item { ErrorBannerCard(accountsState.message) }
            is UiState.Success -> {
                if (accounts.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Gmail accounts connected",
                            description = "Connect 1 or 50+ independent Google Workspace or Gmail accounts to assign dedicated senders to each campaign.",
                            icon = Icons.Outlined.MailOutline,
                            actionLabel = "Connect Another Gmail",
                            onAction = onConnectAnotherGmail,
                            actionTag = "empty_connect_gmail_btn"
                        )
                    }
                } else if (filteredAccounts.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No matching Gmail accounts",
                            description = "Try clearing your search query or switching the status filter."
                        )
                    }
                } else {
                    items(filteredAccounts, key = { it.id }) { acct ->
                        GmailAccountCard(
                            account = acct,
                            assignedCampaignCount = campaignCountByAccountId[acct.id] ?: 0,
                            isBusy = isAuthorizing,
                            onVerify = { onVerifyAccount(acct) },
                            onReconnect = { onReconnectGmail(acct.email) },
                            onSetDefault = { onSetDefaultAccount(acct) },
                            onEditLimit = { editingLimitAccount = acct },
                            onDisconnect = { onDisconnectAccount(acct) },
                            onDelete = { onDeleteAccount(acct) }
                        )
                    }
                }
            }
        }
    }

    if (showComposerDialog && connectedAccounts.isNotEmpty()) {
        SendFromComposerDialog(
            connectedAccounts = connectedAccounts,
            isSending = isSendingEmail,
            feedbackMessage = emailSendFeedback,
            onDismiss = { showComposerDialog = false },
            onSend = onSendTestEmail
        )
    }

    editingLimitAccount?.let { targetAcct ->
        DailyLimitDialog(
            account = targetAcct,
            onDismiss = { editingLimitAccount = null },
            onSave = { newLimit ->
                onUpdateDailyLimit(targetAcct, newLimit)
                editingLimitAccount = null
            }
        )
    }
}

@Composable
private fun AccountSummaryStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GmailAccountCard(
    account: GmailAccount,
    assignedCampaignCount: Int,
    isBusy: Boolean,
    onVerify: () -> Unit,
    onReconnect: () -> Unit,
    onSetDefault: () -> Unit,
    onEditLimit: () -> Unit,
    onDisconnect: () -> Unit,
    onDelete: () -> Unit
) {
    val quotaFraction = if (account.dailyLimit <= 0L) 0f else {
        (account.dailySentCount.toFloat() / account.dailyLimit.toFloat()).coerceIn(0f, 1f)
    }
    val authStatusText = when (account.accountStatus) {
        GmailAccountStatus.CONNECTED -> "Authorized · Verified ${formatTimestampShort(account.lastVerifiedAt ?: account.updatedAt)}"
        GmailAccountStatus.TOKEN_EXPIRED -> "Authorization expired · Reconnect required"
        GmailAccountStatus.ERROR -> "Authorization error · Reconnect required"
        GmailAccountStatus.DISCONNECTED -> "Disconnected · Reconnect to resume sending"
    }

    SaaSCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gmail_account_card_${account.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    GmailAvatar(
                        photoUrl = account.photoUrl,
                        displayName = account.displayName.ifBlank { account.email }
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = account.email,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = account.displayName.ifBlank { account.email },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    GmailStatusBadge(status = account.accountStatus)
                    if (account.defaultAccount) {
                        StatusPill(
                            text = "Default",
                            containerColor = CobaltContainerLight,
                            contentColor = CobaltOnContainerLight,
                            modifier = Modifier.testTag("default_badge_${account.id}")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = authStatusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            val lastSentText = if (account.lastUsedAt != null) {
                formatTimestampShort(account.lastUsedAt)
            } else {
                "No sends yet"
            }
            Text(
                text = "Campaigns assigned: $assignedCampaignCount · Last send: $lastSentText",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (GmailScopeSupport.needsModifyScopeUpgrade(
                    isConnected = account.accountStatus == GmailAccountStatus.CONNECTED,
                    hasModifyScope = account.hasModifyScope
                )
            ) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = AmberContainerLight,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = GmailScopeSupport.MODIFY_SCOPE_UPGRADE_BANNER,
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberOnContainerLight
                        )
                        FilledTonalButton(
                            onClick = onReconnect,
                            enabled = !isBusy,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("upgrade_scope_gmail_${account.id}")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reconnect & Grant Modify Scope")
                        }
                    }
                }
            }

            if (!account.lastError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                ErrorBannerCard(message = account.lastError)
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Emails Sent (${account.totalSentCount} total)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${account.dailySentCount} / ${account.dailyLimit} today",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { quotaFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!account.defaultAccount && account.accountStatus == GmailAccountStatus.CONNECTED) {
                    FilledTonalButton(
                        onClick = onSetDefault,
                        enabled = !isBusy,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("set_default_gmail_${account.id}")
                    ) {
                        Icon(Icons.Outlined.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Set as Default")
                    }
                } else if (account.defaultAccount) {
                    OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Outlined.StarBorder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Default")
                    }
                }

                if (account.accountStatus != GmailAccountStatus.CONNECTED) {
                    Button(
                        onClick = onReconnect,
                        enabled = !isBusy,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("reconnect_gmail_${account.id}")
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reconnect")
                    }
                } else {
                    OutlinedButton(
                        onClick = onVerify,
                        enabled = !isBusy,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("verify_gmail_${account.id}")
                    ) {
                        Icon(Icons.Outlined.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Verify")
                    }
                    OutlinedButton(
                        onClick = onDisconnect,
                        enabled = !isBusy,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("disconnect_gmail_${account.id}")
                    ) {
                        Icon(Icons.Outlined.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Disconnect")
                    }
                }

                IconButton(
                    onClick = onEditLimit,
                    modifier = Modifier.testTag("edit_limit_gmail_${account.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = "Configure daily sending limit"
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_gmail_${account.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Remove Gmail account",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun GmailAvatar(photoUrl: String, displayName: String) {
    val initial = displayName.trim().firstOrNull()?.uppercase() ?: "G"
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        if (photoUrl.isNotBlank()) {
            AsyncImage(
                model = photoUrl,
                contentDescription = "$displayName profile photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SendFromComposerDialog(
    connectedAccounts: List<GmailAccount>,
    isSending: Boolean,
    feedbackMessage: String?,
    onDismiss: () -> Unit,
    onSend: (GmailAccount, String, String, String) -> Unit
) {
    val defaultAcct = connectedAccounts.firstOrNull { it.defaultAccount } ?: connectedAccounts.first()
    var selectedAccount by remember(connectedAccounts) { mutableStateOf(defaultAcct) }
    var dropdownExpanded by remember { mutableStateOf(false) }
    var toEmail by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isSending) onDismiss() },
        title = { Text("Compose Email") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExposedDropdownMenuBox(
                    expanded = dropdownExpanded,
                    onExpandedChange = { dropdownExpanded = it }
                ) {
                    OutlinedTextField(
                        value = buildString {
                            append(selectedAccount.email)
                            if (selectedAccount.defaultAccount) append(" (Default)")
                        },
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Send From") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                            .testTag("composer_send_from_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false }
                    ) {
                        connectedAccounts.forEach { acct ->
                            val remaining = (acct.dailyLimit - acct.dailySentCount).coerceAtLeast(0L)
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = if (acct.defaultAccount) "${acct.email} (Default)" else acct.email,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            text = "$remaining/${acct.dailyLimit} quota remaining today",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                onClick = {
                                    selectedAccount = acct
                                    dropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = toEmail,
                    onValueChange = { toEmail = it },
                    label = { Text("To *") },
                    placeholder = { Text("prospect@company.com") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("composer_to_input")
                )

                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("composer_subject_input")
                )

                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Message *") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("composer_body_input")
                )

                if (!feedbackMessage.isNullOrBlank()) {
                    val isError = !feedbackMessage.startsWith("Sent from ")
                    Surface(
                        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = feedbackMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSend(selectedAccount, toEmail, subject, body) },
                enabled = !isSending,
                modifier = Modifier.testTag("composer_send_button")
            ) {
                if (isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sending...")
                } else {
                    Text("Send")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSending
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun DailyLimitDialog(
    account: GmailAccount,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit
) {
    var limitInput by remember { mutableStateOf(account.dailyLimit.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Daily Sending Limit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Set the daily cap for ${account.email} (1 – 5,000 emails/day). Respects Google Workspace and Gmail quotas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = limitInput,
                    onValueChange = { input -> limitInput = input.filter { it.isDigit() } },
                    label = { Text("Daily Limit") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = limitInput.toLongOrNull()?.coerceIn(1L, 5000L) ?: account.dailyLimit
                    onSave(parsed)
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
