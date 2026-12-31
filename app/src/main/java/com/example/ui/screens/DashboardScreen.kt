package com.example.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.local.HistoryClearState
import com.example.data.model.Campaign
import com.example.data.model.CampaignStatus
import com.example.data.model.Contact
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus
import com.example.data.model.UiState
import com.example.ui.components.CampaignPerformanceBarChart
import com.example.ui.components.CampaignStatusBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.LoadingStateBox
import com.example.ui.components.MetricKpiCard
import com.example.ui.components.SaaSCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.formatTimestampShort
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.MonoFontFamily

@Composable
fun DashboardScreen(
    contactsState: UiState<List<Contact>>,
    campaignsState: UiState<List<Campaign>>,
    gmailAccountsState: UiState<List<GmailAccount>>,
    historyClearState: HistoryClearState,
    recentScrapeDomainsCount: Int,
    recentScrapeEmailsCount: Int,
    syncedInboxUnreadCount: Int? = null,
    syncedReplyThreadsCount: Int? = null,
    onCreateCampaign: () -> Unit,
    onOpenImportCsv: () -> Unit,
    onOpenGmailAccounts: () -> Unit,
    onOpenInbox: () -> Unit = {},
    onOpenAssistant: () -> Unit = {},
    onOpenCampaignDetail: (String) -> Unit,
    onViewAllCampaigns: () -> Unit,
    onClearRecentAnalysis: () -> Unit,
    onClearActivity: () -> Unit,
    onClearWorkspaceOverviewJobs: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val contacts = (contactsState as? UiState.Success)?.data
    val campaigns = (campaignsState as? UiState.Success)?.data
    val accounts = (gmailAccountsState as? UiState.Success)?.data

    var showClearAnalysisDialog by remember { mutableStateOf(false) }
    var showClearActivityDialog by remember { mutableStateOf(false) }
    var showClearOverviewJobsDialog by remember { mutableStateOf(false) }

    val analysisCampaigns = remember(campaigns, historyClearState.recentAnalysisClearedAtMs) {
        val list = campaigns.orEmpty()
        if (historyClearState.recentAnalysisClearedAtMs <= 0L) list
        else list.filter { camp ->
            val tsMs = (camp.updatedAt ?: camp.createdAt)?.toDate()?.time ?: 0L
            tsMs > historyClearState.recentAnalysisClearedAtMs
        }
    }

    val recentActivityCampaigns = remember(
        campaigns,
        historyClearState.activityClearedAtMs,
        historyClearState.overviewJobsClearedAtMs
    ) {
        val list = campaigns.orEmpty()
        val filtered = list.filter { camp ->
            val tsMs = (camp.updatedAt ?: camp.createdAt)?.toDate()?.time
            val visibleAfterActivityClear = if (historyClearState.activityClearedAtMs <= 0L) true
            else (tsMs ?: 0L) > historyClearState.activityClearedAtMs
            val visibleInOverview = historyClearState.isVisibleInWorkspaceOverview(tsMs)
            visibleAfterActivityClear && visibleInOverview
        }
        filtered.take(5)
    }

    val hasAnalysisHistory = analysisCampaigns.isNotEmpty() || recentScrapeDomainsCount > 0

    val isLoading = contacts == null && campaigns == null && accounts == null &&
        (contactsState is UiState.Loading || campaignsState is UiState.Loading)

    val firstError = listOf(contactsState, campaignsState, gmailAccountsState)
        .filterIsInstance<UiState.Error>()
        .firstOrNull()?.message

    val totalContacts = contacts?.size ?: 0
    val activeContacts = contacts?.count { it.canReceiveEmail } ?: 0
    val totalCampaigns = campaigns?.size ?: 0
    val activeCampaigns = campaigns?.count { it.campaignStatus.isActiveExecution } ?: 0
    val completedCampaigns = campaigns?.count { it.campaignStatus == CampaignStatus.COMPLETED } ?: 0
    val submittedEmails = campaigns?.sumOf { it.submittedCount } ?: 0L
    val failedEmails = campaigns?.sumOf { it.failedCount } ?: 0L
    val connectedGmail = accounts?.count { it.accountStatus == GmailAccountStatus.CONNECTED } ?: 0
    val totalGmail = accounts?.size ?: 0

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SectionHeader(
                title = "Workspace Overview",
                subtitle = "Live telemetry synchronized from Firestore & Gmail API",
                action = {
                    if (recentActivityCampaigns.isNotEmpty()) {
                        TextButton(
                            onClick = { showClearOverviewJobsDialog = true },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("dashboard_clear_overview_jobs_btn")
                        ) {
                            Text("Clear", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            )
        }

        if (!firstError.isNullOrBlank()) {
            item { ErrorBannerCard(message = firstError) }
        }

        if (isLoading) {
            item { LoadingStateBox() }
        } else {
            // Quick actions row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onCreateCampaign,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("dashboard_new_campaign_btn")
                    ) {
                        Icon(Icons.Outlined.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Campaign", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = onOpenImportCsv,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("dashboard_import_csv_btn")
                    ) {
                        Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import CSV", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenInbox,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("dashboard_open_inbox_btn")
                    ) {
                        Icon(Icons.Outlined.Inbox, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        val label = if (syncedInboxUnreadCount != null && syncedInboxUnreadCount > 0) {
                            "Inbox ($syncedInboxUnreadCount)"
                        } else {
                            "Gmail Inbox"
                        }
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onOpenAssistant,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("dashboard_open_assistant_btn")
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("AI Assistant", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // KPI grid (2 columns per row)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricKpiCard(
                            label = "Total Contacts",
                            value = totalContacts.toString(),
                            subtitle = "$activeContacts active prospects",
                            icon = Icons.Outlined.Contacts,
                            accentColor = CobaltPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        MetricKpiCard(
                            label = "Campaigns",
                            value = totalCampaigns.toString(),
                            subtitle = "$activeCampaigns active · $completedCampaigns done",
                            icon = Icons.Outlined.Campaign,
                            accentColor = IndigoSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricKpiCard(
                            label = "Emails Submitted",
                            value = submittedEmails.toString(),
                            subtitle = "Confirmed by Gmail API",
                            icon = Icons.Outlined.MarkEmailRead,
                            accentColor = EmeraldSuccess,
                            modifier = Modifier.weight(1f)
                        )
                        MetricKpiCard(
                            label = "Failed Attempts",
                            value = failedEmails.toString(),
                            subtitle = "$connectedGmail/$totalGmail Gmail connected",
                            icon = if (failedEmails > 0L) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircleOutline,
                            accentColor = if (failedEmails > 0L) CrimsonError else AmberWarning,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val repliesText = syncedReplyThreadsCount?.toString() ?: "—"
                        val repliesSubtitle = if (syncedReplyThreadsCount == null) {
                            "Sync Gmail Inbox to measure"
                        } else {
                            "${syncedInboxUnreadCount ?: 0} unread in inbox"
                        }
                        MetricKpiCard(
                            label = "Replies (Inbox)",
                            value = repliesText,
                            subtitle = repliesSubtitle,
                            icon = Icons.Outlined.Inbox,
                            accentColor = CobaltPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        val replyRateValue = if (syncedReplyThreadsCount != null && submittedEmails > 0L) {
                            val pct = (syncedReplyThreadsCount.toDouble() / submittedEmails.toDouble()) * 100.0
                            String.format(java.util.Locale.US, "%.1f%%", pct.coerceAtMost(100.0))
                        } else {
                            "—"
                        }
                        val replyRateSubtitle = when {
                            syncedReplyThreadsCount == null -> "Open Gmail Inbox to sync"
                            submittedEmails == 0L -> "No sent emails yet"
                            else -> "Replies ÷ submitted emails"
                        }
                        MetricKpiCard(
                            label = "Reply Rate",
                            value = replyRateValue,
                            subtitle = replyRateSubtitle,
                            icon = Icons.Outlined.MarkEmailRead,
                            accentColor = EmeraldSuccess,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (connectedGmail == 0) {
                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MailOutline,
                                    contentDescription = "Connect Gmail",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Connect a Gmail Sender",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Authorize Google OAuth to send live outreach.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = onOpenGmailAccounts,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("dashboard_connect_gmail_btn")
                            ) {
                                Text("Connect")
                            }
                        }
                    }
                }
            }

            // Recent Analysis Section
            item {
                SectionHeader(
                    title = "Recent Analysis",
                    subtitle = if (recentScrapeDomainsCount > 0) {
                        "$recentScrapeDomainsCount domain(s) scanned · $recentScrapeEmailsCount email(s) found"
                    } else {
                        "Campaign performance & domain scan insights"
                    },
                    action = {
                        if (hasAnalysisHistory) {
                            TextButton(
                                onClick = { showClearAnalysisDialog = true },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("dashboard_clear_analysis_btn")
                            ) {
                                Text("Clear", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                )
            }

            if (hasAnalysisHistory) {
                item {
                    CampaignPerformanceBarChart(campaigns = analysisCampaigns)
                }
            } else {
                item {
                    EmptyStateCard(
                        title = "No recent analysis",
                        description = "Run a campaign or scan domains in the Bulk Email Scraper to view fresh analysis here.",
                        icon = Icons.Outlined.Campaign
                    )
                }
            }

            // Recent Campaign Activity Header
            item {
                SectionHeader(
                    title = "Recent Campaign Activity",
                    action = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (recentActivityCampaigns.isNotEmpty()) {
                                TextButton(
                                    onClick = { showClearActivityDialog = true },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("dashboard_clear_activity_btn")
                                ) {
                                    Text("Clear", color = MaterialTheme.colorScheme.error)
                                }
                            }
                            if (!campaigns.isNullOrEmpty()) {
                                OutlinedButton(
                                    onClick = onViewAllCampaigns,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("dashboard_view_all_campaigns_btn")
                                ) {
                                    Text("View All")
                                }
                            }
                        }
                    }
                )
            }

            val recent = recentActivityCampaigns
            if (recent.isEmpty()) {
                val clearedOverviewOnly = !campaigns.isNullOrEmpty() && historyClearState.overviewJobsClearedAtMs > 0L
                val clearedByUser = !campaigns.isNullOrEmpty() &&
                    (historyClearState.activityClearedAtMs > 0L || clearedOverviewOnly)
                item {
                    EmptyStateCard(
                        title = when {
                            clearedOverviewOnly -> "Workspace Overview jobs cleared"
                            clearedByUser -> "Recent activity cleared"
                            else -> "No campaigns created yet"
                        },
                        description = when {
                            clearedOverviewOnly ->
                                "Only the jobs shown in Workspace Overview were removed. Your total activity/history, KPI stats, contacts, campaigns, and Gmail accounts remain intact."
                            clearedByUser ->
                                "Your contacts, campaigns, and Gmail accounts are still safe. New campaign updates will appear here."
                            else ->
                                "Create your first outreach campaign or import a CSV prospect list to begin sending."
                        },
                        icon = Icons.Outlined.PlayArrow,
                        actionLabel = if (clearedByUser) "View All Campaigns" else "Create First Campaign",
                        onAction = if (clearedByUser) onViewAllCampaigns else onCreateCampaign,
                        actionTag = "dashboard_empty_create_campaign_btn"
                    )
                }
            } else {
                items(recent, key = { it.id }) { camp ->
                    SaaSCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenCampaignDetail(camp.id) }
                            .testTag("dashboard_campaign_card_${camp.id}")
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = camp.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${camp.listName} · ${camp.senderSummary()}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                CampaignStatusBadge(status = camp.campaignStatus)
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { camp.progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${camp.submittedCount} sent · ${camp.failedCount} failed · ${camp.processedCount}/${camp.totalRecipients} total",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatTimestampShort(camp.updatedAt ?: camp.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearAnalysisDialog) {
        AlertDialog(
            onDismissRequest = { showClearAnalysisDialog = false },
            title = { Text("Clear Recent Analysis?") },
            text = {
                Text("This clears only the Recent Analysis history shown on the dashboard and recent domain scan results. Your contacts, campaigns, and Gmail accounts will not be deleted.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearAnalysisDialog = false
                        onClearRecentAnalysis()
                    },
                    modifier = Modifier.testTag("confirm_clear_analysis_btn")
                ) {
                    Text("Clear Analysis")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAnalysisDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showClearActivityDialog) {
        AlertDialog(
            onDismissRequest = { showClearActivityDialog = false },
            title = { Text("Clear Recent Activity?") },
            text = {
                Text("This clears only your recent activity history from the dashboard. Your contacts, campaigns, and Gmail accounts will not be deleted.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearActivityDialog = false
                        onClearActivity()
                    },
                    modifier = Modifier.testTag("confirm_clear_activity_btn")
                ) {
                    Text("Clear Activity")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearActivityDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showClearOverviewJobsDialog) {
        AlertDialog(
            onDismissRequest = { showClearOverviewJobsDialog = false },
            title = { Text("Clear Workspace Overview jobs?") },
            text = {
                Text("This clears only the jobs shown in Workspace Overview. It will NOT clear total activity/history, KPI stats, contacts, campaigns, Analytics, or Gmail accounts.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearOverviewJobsDialog = false
                        onClearWorkspaceOverviewJobs()
                    },
                    modifier = Modifier.testTag("confirm_clear_overview_jobs_btn")
                ) {
                    Text("Clear Jobs")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearOverviewJobsDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
