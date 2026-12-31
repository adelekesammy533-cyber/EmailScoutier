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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Campaign
import com.example.data.model.CampaignLog
import com.example.data.model.CampaignStatus
import com.example.data.model.Contact
import com.example.data.model.ContactList
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus
import com.example.data.model.UiState
import com.example.scraper.DomainScrapeRow
import com.example.ui.components.CampaignStatusBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.GmailStatusBadge
import com.example.ui.components.LoadingStateBox
import com.example.ui.components.LogStatusBadge
import com.example.ui.components.SaaSCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.formatEpochShort
import com.example.ui.components.formatTimestampShort
import com.example.ui.theme.MonoFontFamily

import android.content.Intent
import androidx.compose.material.icons.outlined.Download
import androidx.compose.ui.platform.LocalContext
import com.example.worker.CampaignProTools

@Composable
fun CampaignsScreen(
    campaignsState: UiState<List<Campaign>>,
    contactLists: List<ContactList>,
    contacts: List<Contact>,
    gmailAccounts: List<GmailAccount>,
    selectedCampaignId: String?,
    selectedCampaignLogsState: UiState<List<CampaignLog>>,
    scrapeRows: List<DomainScrapeRow>,
    campaignCtas: Map<String, String>,
    campaignSubjectBs: Map<String, String> = emptyMap(),
    defaultIntervalSec: Long,
    unsubscribeFooterEnabled: Boolean,
    unsubscribeFooterText: String,
    onSelectCampaign: (String?) -> Unit,
    onSaveCampaign: (Campaign, Boolean, Boolean, String, String) -> Unit,
    onStartOrResume: (Campaign) -> Unit,
    onPause: (Campaign) -> Unit,
    onStop: (Campaign) -> Unit,
    onDuplicate: (Campaign) -> Unit,
    onDelete: (String) -> Unit,
    externalCreateRequest: Boolean,
    onConsumeExternalCreateRequest: () -> Unit,
    splitBatchMap: Map<String, Pair<String, String>> = emptyMap(),
    onOpenSplitSend: () -> Unit = {},
    onRetryFailed: (Campaign) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var filterStatus by remember { mutableStateOf<CampaignStatus?>(null) }
    var groupBySender by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var editingCampaign by remember { mutableStateOf<Campaign?>(null) }
    var isEditorOpen by remember { mutableStateOf(false) }

    if (externalCreateRequest) {
        editingCampaign = null
        isEditorOpen = true
        onConsumeExternalCreateRequest()
    }

    val campaigns = (campaignsState as? UiState.Success)?.data.orEmpty()
    val detailCampaign = selectedCampaignId?.let { id -> campaigns.firstOrNull { it.id == id } }
    val accountById = remember(gmailAccounts) { gmailAccounts.associateBy { it.id } }
    val accountByEmail = remember(gmailAccounts) {
        gmailAccounts.associateBy { it.email.trim().lowercase() }
    }

    val filteredCampaigns = remember(campaigns, filterStatus, searchQuery) {
        val q = searchQuery.trim().lowercase()
        campaigns.filter { camp ->
            val statusMatches = filterStatus == null || camp.campaignStatus == filterStatus
            val queryMatches = q.isEmpty() ||
                camp.name.lowercase().contains(q) ||
                camp.subject.lowercase().contains(q) ||
                camp.senderSummary().lowercase().contains(q) ||
                camp.listName.lowercase().contains(q)
            statusMatches && queryMatches
        }
    }

    val groupedBySender = remember(filteredCampaigns, accountById, accountByEmail) {
        filteredCampaigns.groupBy { camp ->
            val keyEmail = camp.senderEmail.ifBlank { camp.resolvedSenderEmails().firstOrNull().orEmpty() }
                .trim().lowercase()
            val keyId = camp.senderAccountId.ifBlank { camp.resolvedSenderAccountIds().firstOrNull().orEmpty() }
            keyId.ifBlank { keyEmail.ifBlank { "__unassigned__" } }
        }.entries.map { (groupKey, groupList) ->
            val first = groupList.first()
            val resolvedId = first.senderAccountId.ifBlank { first.resolvedSenderAccountIds().firstOrNull().orEmpty() }
            val resolvedEmail = first.senderEmail.ifBlank { first.resolvedSenderEmails().firstOrNull().orEmpty() }
            val matchedAcct = accountById[resolvedId]
                ?: resolvedEmail.takeIf { it.isNotBlank() }?.let { accountByEmail[it.trim().lowercase()] }
            SenderCampaignGroup(
                groupKey = groupKey,
                senderEmail = matchedAcct?.email ?: resolvedEmail.ifBlank { "Unassigned Sender" },
                senderAccount = matchedAcct,
                campaigns = groupList
            )
        }.sortedBy { it.senderEmail.lowercase() }
    }

    if (detailCampaign != null) {
        BackHandler { onSelectCampaign(null) }
        val detailSenderAcct = accountById[detailCampaign.senderAccountId]
            ?: detailCampaign.senderEmail.takeIf { it.isNotBlank() }?.let { accountByEmail[it.trim().lowercase()] }
        CampaignDetailView(
            campaign = detailCampaign,
            senderAccount = detailSenderAcct,
            logsState = selectedCampaignLogsState,
            onBack = { onSelectCampaign(null) },
            onStartOrResume = { onStartOrResume(detailCampaign) },
            onPause = { onPause(detailCampaign) },
            onStop = { onStop(detailCampaign) },
            onDuplicate = { onDuplicate(detailCampaign) },
            onRetryFailed = { onRetryFailed(detailCampaign) },
            onEdit = {
                editingCampaign = detailCampaign
                isEditorOpen = true
            },
            modifier = modifier
        )
    } else {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            floatingActionButton = {
                FloatingActionButton(
                    onClick = {
                        editingCampaign = null
                        isEditorOpen = true
                    },
                    modifier = Modifier.testTag("campaigns_fab_create")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Create campaign")
                }
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SectionHeader(
                        title = "Campaigns",
                        subtitle = "Each campaign sends strictly from its assigned Gmail account",
                        action = {
                            OutlinedButton(
                                onClick = onOpenSplitSend,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("campaigns_open_split_send_btn")
                            ) {
                                Text("Split Send")
                            }
                        }
                    )
                }

                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search campaigns or Gmail sender...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search campaigns") },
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
                            .testTag("campaigns_search_input")
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = groupBySender,
                            onClick = { groupBySender = !groupBySender },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (groupBySender) Icons.Outlined.AlternateEmail else Icons.Outlined.ViewAgenda,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(if (groupBySender) "Grouped by Gmail" else "Flat List") },
                            modifier = Modifier.testTag("campaign_group_by_sender_chip")
                        )
                        FilterChip(
                            selected = filterStatus == null,
                            onClick = { filterStatus = null },
                            label = { Text("All (${campaigns.size})") },
                            modifier = Modifier.testTag("campaign_filter_all")
                        )
                        CampaignStatus.entries.forEach { st ->
                            val count = campaigns.count { it.campaignStatus == st }
                            if (count > 0 || st in listOf(CampaignStatus.DRAFT, CampaignStatus.RUNNING, CampaignStatus.PAUSED, CampaignStatus.COMPLETED)) {
                                FilterChip(
                                    selected = filterStatus == st,
                                    onClick = { filterStatus = if (filterStatus == st) null else st },
                                    label = { Text("${st.label} ($count)") },
                                    modifier = Modifier.testTag("campaign_filter_${st.name}")
                                )
                            }
                        }
                    }
                }

                when (campaignsState) {
                    is UiState.Loading -> item { LoadingStateBox("Loading campaigns...") }
                    is UiState.Error -> item { ErrorBannerCard(campaignsState.message) }
                    is UiState.Success -> {
                        val splitBatchGroups = filteredCampaigns
                            .filter { splitBatchMap.containsKey(it.id) }
                            .groupBy { splitBatchMap[it.id]?.first.orEmpty() }
                            .filter { it.key.isNotBlank() }
                        if (splitBatchGroups.isNotEmpty()) {
                            splitBatchGroups.forEach { (batchId, batchCampaigns) ->
                                item(key = "split_batch_$batchId") {
                                    val batchLabel = splitBatchMap[batchCampaigns.first().id]?.second
                                        ?.ifBlank { "Split Send Batch" }
                                        ?: "Split Send Batch"
                                    val totalAssigned = batchCampaigns.sumOf { it.totalRecipients }
                                    val totalSent = batchCampaigns.sumOf { it.submittedCount }
                                    val totalFailed = batchCampaigns.sumOf { it.failedCount }
                                    val totalSkipped = batchCampaigns.sumOf { it.suppressedSkippedCount }
                                    SaaSCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("split_batch_card_$batchId")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = batchLabel,
                                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = "${batchCampaigns.size} senders · $totalSent/$totalAssigned sent · $totalFailed failed · $totalSkipped skipped",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            batchCampaigns.forEach { bc ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable { onSelectCampaign(bc.id) }
                                                        .padding(vertical = 4.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = bc.senderSummary(),
                                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${bc.submittedCount}/${bc.totalRecipients} sent · ${bc.failedCount} failed · ${bc.suppressedSkippedCount} skipped",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        CampaignStatusBadge(status = bc.campaignStatus)
                                                        if (bc.failedCount > 0L && !bc.campaignStatus.isActiveExecution) {
                                                            OutlinedButton(
                                                                onClick = { onRetryFailed(bc) },
                                                                modifier = Modifier
                                                                    .height(48.dp)
                                                                    .testTag("split_retry_failed_${bc.id}")
                                                            ) {
                                                                Icon(
                                                                    Icons.Outlined.Refresh,
                                                                    contentDescription = "Retry failed for ${bc.senderSummary()}",
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                                Spacer(modifier = Modifier.width(4.dp))
                                                                Text("Retry")
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (filteredCampaigns.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    title = if (filterStatus == null && searchQuery.isBlank()) "No campaigns yet" else "No matching campaigns",
                                    description = "Create a campaign and select one connected Gmail account as its dedicated sender.",
                                    icon = Icons.Outlined.Campaign,
                                    actionLabel = "Create Campaign",
                                    onAction = {
                                        editingCampaign = null
                                        isEditorOpen = true
                                    },
                                    actionTag = "campaigns_empty_create_btn"
                                )
                            }
                        } else if (groupBySender) {
                            groupedBySender.forEach { group ->
                                item(key = "sender_header_${group.groupKey}") {
                                    SenderGroupHeaderCard(group = group)
                                }
                                items(group.campaigns, key = { it.id }) { camp ->
                                    val senderAcct = accountById[camp.senderAccountId]
                                        ?: camp.senderEmail.takeIf { it.isNotBlank() }?.let { accountByEmail[it.trim().lowercase()] }
                                    CampaignCard(
                                        campaign = camp,
                                        senderAccount = senderAcct,
                                        onClick = { onSelectCampaign(camp.id) },
                                        onStartOrResume = { onStartOrResume(camp) },
                                        onPause = { onPause(camp) },
                                        onStop = { onStop(camp) },
                                        onEdit = {
                                            editingCampaign = camp
                                            isEditorOpen = true
                                        },
                                        onDuplicate = { onDuplicate(camp) },
                                        onDelete = { onDelete(camp.id) }
                                    )
                                }
                            }
                        } else {
                            items(filteredCampaigns, key = { it.id }) { camp ->
                                val senderAcct = accountById[camp.senderAccountId]
                                    ?: camp.senderEmail.takeIf { it.isNotBlank() }?.let { accountByEmail[it.trim().lowercase()] }
                                CampaignCard(
                                    campaign = camp,
                                    senderAccount = senderAcct,
                                    onClick = { onSelectCampaign(camp.id) },
                                    onStartOrResume = { onStartOrResume(camp) },
                                    onPause = { onPause(camp) },
                                    onStop = { onStop(camp) },
                                    onEdit = {
                                        editingCampaign = camp
                                        isEditorOpen = true
                                    },
                                    onDuplicate = { onDuplicate(camp) },
                                    onDelete = { onDelete(camp.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isEditorOpen) {
        CampaignEditorDialog(
            initialCampaign = editingCampaign,
            initialCtaText = editingCampaign?.id?.let { campaignCtas[it] },
            initialSubjectB = editingCampaign?.id?.let { campaignSubjectBs[it] },
            contactLists = contactLists,
            contacts = contacts,
            gmailAccounts = gmailAccounts,
            scrapeRows = scrapeRows,
            defaultIntervalSec = defaultIntervalSec,
            unsubscribeFooterEnabled = unsubscribeFooterEnabled,
            unsubscribeFooterText = unsubscribeFooterText,
            onDismiss = { isEditorOpen = false },
            onSave = { camp, isNew, launch, cta, subjectB ->
                onSaveCampaign(camp, isNew, launch, cta, subjectB)
                isEditorOpen = false
            }
        )
    }
}

private data class SenderCampaignGroup(
    val groupKey: String,
    val senderEmail: String,
    val senderAccount: GmailAccount?,
    val campaigns: List<Campaign>
)

@Composable
private fun SenderGroupHeaderCard(group: SenderCampaignGroup) {
    val totalSubmitted = group.campaigns.sumOf { it.submittedCount }
    val totalFailed = group.campaigns.sumOf { it.failedCount }
    val runningCount = group.campaigns.count { it.campaignStatus.isActiveExecution }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sender_group_${group.groupKey}")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AlternateEmail,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = group.senderEmail,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                GmailStatusBadge(
                    status = group.senderAccount?.accountStatus ?: GmailAccountStatus.DISCONNECTED
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = buildString {
                    append("${group.campaigns.size} campaign")
                    if (group.campaigns.size != 1) append("s")
                    if (runningCount > 0) append(" ($runningCount active)")
                    append(" · $totalSubmitted sent · $totalFailed failed")
                    group.senderAccount?.let { acct ->
                        val rem = (acct.dailyLimit - acct.dailySentCount).coerceAtLeast(0L)
                        append(" · $rem/${acct.dailyLimit} daily left")
                    }
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun CampaignCard(
    campaign: Campaign,
    senderAccount: GmailAccount?,
    onClick: () -> Unit,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val st = campaign.campaignStatus
    SaaSCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("campaign_card_${campaign.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = campaign.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = campaign.subject,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                CampaignStatusBadge(status = st)
            }

            Spacer(modifier = Modifier.height(10.dp))

            val senderWarning = when {
                campaign.senderSummary() == "Unassigned" -> " (No sender selected)"
                senderAccount == null -> " (Disconnected)"
                senderAccount.accountStatus != GmailAccountStatus.CONNECTED -> " (${senderAccount.accountStatus.label})"
                else -> ""
            }
            Text(
                text = "Sender: ${campaign.senderSummary()}$senderWarning · List: ${campaign.listName} · ${campaign.intervalSeconds}s",
                style = MaterialTheme.typography.bodySmall,
                color = if (senderWarning.isNotBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { campaign.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${campaign.submittedCount} sent · ${campaign.failedCount} failed · ${campaign.remainingCount} left",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (st == CampaignStatus.SCHEDULED) "Sched ${formatEpochShort(campaign.scheduledAtEpochMs)}" else formatTimestampShort(campaign.updatedAt ?: campaign.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!campaign.lastError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                ErrorBannerCard(message = campaign.lastError)
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (st) {
                    CampaignStatus.DRAFT, CampaignStatus.PAUSED, CampaignStatus.FAILED -> {
                        Button(
                            onClick = onStartOrResume,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("campaign_start_${campaign.id}")
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (st == CampaignStatus.PAUSED) "Resume" else "Start")
                        }
                    }
                    CampaignStatus.RUNNING, CampaignStatus.QUEUED, CampaignStatus.SCHEDULED -> {
                        FilledTonalButton(
                            onClick = onPause,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("campaign_pause_${campaign.id}")
                        ) {
                            Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pause")
                        }
                        OutlinedButton(
                            onClick = onStop,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("campaign_stop_${campaign.id}")
                        ) {
                            Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Stop")
                        }
                    }
                    CampaignStatus.COMPLETED, CampaignStatus.CANCELLED -> Unit
                }

                Spacer(modifier = Modifier.weight(1f))

                if (!st.isTerminal && st != CampaignStatus.RUNNING && st != CampaignStatus.QUEUED) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("campaign_edit_${campaign.id}")
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit campaign")
                    }
                }
                IconButton(
                    onClick = onDuplicate,
                    modifier = Modifier.testTag("campaign_duplicate_${campaign.id}")
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Duplicate campaign")
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("campaign_delete_${campaign.id}")
                ) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete campaign",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun CampaignDetailView(
    campaign: Campaign,
    senderAccount: GmailAccount?,
    logsState: UiState<List<CampaignLog>>,
    onBack: () -> Unit,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onDuplicate: () -> Unit,
    onRetryFailed: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val perAccountStats = remember(campaign, logsState) {
        val logs = (logsState as? UiState.Success)?.data.orEmpty()
        val allSenders = (campaign.resolvedSenderEmails() + logs.map { it.senderEmail })
            .filter { it.isNotBlank() }
            .distinct()
        allSenders.map { email ->
            val acctLogs = logs.filter { it.senderEmail.equals(email, ignoreCase = true) }
            Triple(
                email,
                acctLogs.count { it.logStatus == com.example.data.model.CampaignLogStatus.SUBMITTED },
                acctLogs.count { it.logStatus == com.example.data.model.CampaignLogStatus.FAILED }
            )
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("campaign_detail_back")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to campaigns")
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = campaign.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Sender: ${campaign.senderSummary()} · List: ${campaign.listName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CampaignStatusBadge(status = campaign.campaignStatus)
                    GmailStatusBadge(status = senderAccount?.accountStatus ?: GmailAccountStatus.DISCONNECTED)
                }
            }
        }

        item {
            SaaSCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        DetailStat("Processed", "${campaign.processedCount}/${campaign.totalRecipients}")
                        DetailStat("Submitted", campaign.submittedCount.toString())
                        DetailStat("Failed", campaign.failedCount.toString())
                        DetailStat("Skipped", campaign.suppressedSkippedCount.toString())
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { campaign.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp),
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Started: ${formatTimestampShort(campaign.startedAt)} · Completed: ${if (campaign.completedAt != null) formatTimestampShort(campaign.completedAt) else "—"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!campaign.lastError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        ErrorBannerCard(message = campaign.lastError)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        if (campaign.campaignStatus in listOf(CampaignStatus.DRAFT, CampaignStatus.PAUSED, CampaignStatus.FAILED)) {
                            Button(onClick = onStartOrResume, modifier = Modifier.height(48.dp)) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (campaign.campaignStatus == CampaignStatus.PAUSED) "Resume" else "Start Now")
                            }
                        }
                        if (campaign.campaignStatus.isActiveExecution) {
                            FilledTonalButton(onClick = onPause, modifier = Modifier.height(48.dp)) {
                                Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pause")
                            }
                            OutlinedButton(onClick = onStop, modifier = Modifier.height(48.dp)) {
                                Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Stop")
                            }
                        }
                        if (!campaign.campaignStatus.isTerminal && !campaign.campaignStatus.isActiveExecution) {
                            OutlinedButton(onClick = onEdit, modifier = Modifier.height(48.dp)) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Edit")
                            }
                        }
                        if (campaign.failedCount > 0L && !campaign.campaignStatus.isActiveExecution) {
                            FilledTonalButton(
                                onClick = onRetryFailed,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("campaign_retry_failed_btn")
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry Failed (${campaign.failedCount})")
                            }
                        }
                        OutlinedButton(onClick = onDuplicate, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Duplicate")
                        }
                        val loadedLogs = (logsState as? UiState.Success)?.data.orEmpty()
                        if (loadedLogs.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    val csv = CampaignProTools.buildCampaignResultsCsv(campaign, loadedLogs)
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/csv"
                                        putExtra(Intent.EXTRA_SUBJECT, "Campaign Results - ${campaign.name}")
                                        putExtra(Intent.EXTRA_TEXT, csv)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(share, "Export campaign results CSV"))
                                    }.onFailure {
                                        android.widget.Toast.makeText(
                                            context,
                                            "No app available to share campaign results CSV.",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("campaign_export_csv_btn")
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export CSV")
                            }
                        }
                    }
                }
            }
        }

        if (perAccountStats.isNotEmpty()) {
            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Sending Stats by Gmail Account",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        perAccountStats.forEach { (email, sent, failed) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = email,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "$sent sent · $failed failed",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "Delivery Audit Log",
                subtitle = "Verified Gmail API responses and compliance skips"
            )
        }

        when (logsState) {
            is UiState.Loading -> item { LoadingStateBox("Loading execution logs...") }
            is UiState.Error -> item { ErrorBannerCard(logsState.message) }
            is UiState.Success -> {
                if (logsState.data.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No delivery logs yet",
                            description = "Logs appear in real time as emails are submitted via the Gmail API."
                        )
                    }
                } else {
                    items(logsState.data, key = { it.id }) { log ->
                        SaaSCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = log.recipientEmail,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    LogStatusBadge(status = log.logStatus)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                val detailText = when {
                                    !log.gmailMessageId.isNullOrBlank() -> "Gmail ID: ${log.gmailMessageId}"
                                    !log.errorMessage.isNullOrBlank() -> log.errorMessage
                                    else -> "Processed"
                                }
                                Text(
                                    text = "From: ${log.senderEmail.ifBlank { "—" }} · $detailText · ${formatTimestampShort(log.createdAt)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
