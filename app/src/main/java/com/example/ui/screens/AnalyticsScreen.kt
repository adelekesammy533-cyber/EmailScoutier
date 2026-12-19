package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.example.data.model.Campaign
import com.example.data.model.GmailAccount
import com.example.data.model.UiState
import com.example.ui.components.CampaignPerformanceBarChart
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.GmailStatusBadge
import com.example.ui.components.LoadingStateBox
import com.example.ui.components.MetricKpiCard
import com.example.ui.components.SaaSCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MonoFontFamily

private enum class AnalyticsRange(val label: String, val days: Int?) {
    LAST_7("7 Days", 7),
    LAST_30("30 Days", 30),
    ALL("All Time", null)
}

@Composable
fun AnalyticsScreen(
    campaignsState: UiState<List<Campaign>>,
    gmailAccountsState: UiState<List<GmailAccount>>,
    modifier: Modifier = Modifier
) {
    var range by remember { mutableStateOf(AnalyticsRange.LAST_30) }

    val allCampaigns = (campaignsState as? UiState.Success)?.data.orEmpty()
    val accounts = (gmailAccountsState as? UiState.Success)?.data.orEmpty()

    val filteredCampaigns = remember(allCampaigns, range) {
        val days = range.days ?: return@remember allCampaigns
        val cutoffMs = System.currentTimeMillis() - days * 86_400_000L
        allCampaigns.filter { c ->
            val tsMs = (c.updatedAt ?: c.createdAt)?.toDate()?.time ?: System.currentTimeMillis()
            tsMs >= cutoffMs
        }
    }

    val totalProcessed = filteredCampaigns.sumOf { it.processedCount }
    val totalSubmitted = filteredCampaigns.sumOf { it.submittedCount }
    val totalFailed = filteredCampaigns.sumOf { it.failedCount }
    val totalSuppressed = filteredCampaigns.sumOf { it.suppressedSkippedCount }
    val totalAttempts = totalSubmitted + totalFailed
    val submissionRatePct = if (totalAttempts == 0L) 0 else ((totalSubmitted * 100L) / totalAttempts).toInt()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "Analytics & Reporting",
                subtitle = "Verified Gmail API submission telemetry (no synthetic estimates)"
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnalyticsRange.entries.forEach { r ->
                    FilterChip(
                        selected = range == r,
                        onClick = { range = r },
                        label = { Text(r.label) },
                        modifier = Modifier.testTag("analytics_range_${r.name}")
                    )
                }
            }
        }

        when (campaignsState) {
            is UiState.Loading -> item { LoadingStateBox("Calculating analytics...") }
            is UiState.Error -> item { ErrorBannerCard(campaignsState.message) }
            is UiState.Success -> {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MetricKpiCard(
                                label = "API Submissions",
                                value = totalSubmitted.toString(),
                                subtitle = "$totalAttempts sending attempts",
                                icon = Icons.Outlined.MarkEmailRead,
                                accentColor = EmeraldSuccess,
                                modifier = Modifier.weight(1f)
                            )
                            MetricKpiCard(
                                label = "Submission Rate",
                                value = "$submissionRatePct%",
                                subtitle = "${filteredCampaigns.size} campaigns in range",
                                icon = Icons.Outlined.CheckCircleOutline,
                                accentColor = CobaltPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MetricKpiCard(
                                label = "Failed Attempts",
                                value = totalFailed.toString(),
                                subtitle = "Rejected or errored",
                                icon = Icons.Outlined.ErrorOutline,
                                accentColor = CrimsonError,
                                modifier = Modifier.weight(1f)
                            )
                            MetricKpiCard(
                                label = "Suppressed Skips",
                                value = totalSuppressed.toString(),
                                subtitle = "$totalProcessed total processed",
                                icon = Icons.Outlined.Block,
                                accentColor = AmberWarning,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item {
                    CampaignPerformanceBarChart(campaigns = filteredCampaigns)
                }

                item {
                    SectionHeader(
                        title = "Sender Account Performance",
                        subtitle = "Submission volume by connected Gmail sender"
                    )
                }

                if (accounts.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No sender accounts connected",
                            description = "Connect a Gmail account to track per-account sending volume and daily quota utilization.",
                            icon = Icons.Outlined.Analytics
                        )
                    }
                } else {
                    items(accounts, key = { it.id }) { acct ->
                        val ratio = if (acct.dailyLimit <= 0L) 0f else {
                            (acct.dailySentCount.toFloat() / acct.dailyLimit.toFloat()).coerceIn(0f, 1f)
                        }
                        SaaSCard(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = acct.email,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        modifier = Modifier.weight(1f)
                                    )
                                    GmailStatusBadge(status = acct.accountStatus)
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Today: ${acct.dailySentCount}/${acct.dailyLimit} · Lifetime confirmed: ${acct.totalSentCount}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp),
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
