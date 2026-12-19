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
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    onCreateCampaign: () -> Unit,
    onOpenImportCsv: () -> Unit,
    onOpenGmailAccounts: () -> Unit,
    onOpenCampaignDetail: (String) -> Unit,
    onViewAllCampaigns: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contacts = (contactsState as? UiState.Success)?.data
    val campaigns = (campaignsState as? UiState.Success)?.data
    val accounts = (gmailAccountsState as? UiState.Success)?.data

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
                subtitle = "Live telemetry synchronized from Firestore & Gmail API"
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

            // Performance Chart
            item {
                CampaignPerformanceBarChart(campaigns = campaigns.orEmpty())
            }

            // Recent Campaign Activity Header
            item {
                SectionHeader(
                    title = "Recent Campaign Activity",
                    action = {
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
                )
            }

            val recent = campaigns.orEmpty().take(5)
            if (recent.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No campaigns created yet",
                        description = "Create your first outreach campaign or import a CSV prospect list to begin sending.",
                        icon = Icons.Outlined.PlayArrow,
                        actionLabel = "Create First Campaign",
                        onAction = onCreateCampaign,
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
}
