package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PersonAddAlt1
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.TravelExplore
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ContactList
import com.example.scraper.BulkEmailScraper
import com.example.scraper.DomainScrapeRow
import com.example.scraper.DomainScrapeStatus
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.SaaSCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberContainerLight
import com.example.ui.theme.AmberOnContainerLight
import com.example.ui.theme.CobaltContainerLight
import com.example.ui.theme.CobaltOnContainerLight
import com.example.ui.theme.CrimsonContainerLight
import com.example.ui.theme.CrimsonOnContainerLight
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldOnContainerLight
import com.example.ui.theme.MonoFontFamily
import com.example.ui.viewmodel.BulkScraperUiState

private enum class ScraperFilter(val label: String) {
    ALL("All"),
    FOUND("With Emails"),
    NO_EMAILS("No Emails"),
    ISSUES("Errors / Blocked")
}

@Composable
fun BulkScraperScreen(
    state: BulkScraperUiState,
    contactLists: List<ContactList>,
    onInputChange: (String) -> Unit,
    onToggleContactPages: (Boolean) -> Unit,
    onStartScan: () -> Unit,
    onPauseScan: () -> Unit,
    onResumeScan: () -> Unit,
    onStopScan: () -> Unit,
    onRetryRow: (String) -> Unit,
    onRemoveRow: (String) -> Unit,
    onClearResults: () -> Unit,
    onToggleEmailSelection: (String, String) -> Unit,
    onSelectAllEmails: () -> Unit,
    onImportSelected: (String, String, List<String>) -> Unit,
    onSplitSendScraped: (() -> Unit)? = null,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var activeFilter by remember { mutableStateOf(ScraperFilter.ALL) }
    var showImportDialog by remember { mutableStateOf(false) }

    val parsedBatch by produceState(
        initialValue = BulkEmailScraper.parseInputWithStats(""),
        key1 = state.rawInput
    ) {
        value = withContext(Dispatchers.Default) {
            BulkEmailScraper.parseInputWithStats(state.rawInput)
        }
    }
    val parsedCount = parsedBatch.domains.size
    val parsedDuplicates = parsedBatch.duplicateCount

    val filteredRows = remember(state.rows, activeFilter) {
        when (activeFilter) {
            ScraperFilter.ALL -> state.rows
            ScraperFilter.FOUND -> state.rows.filter { it.status == DomainScrapeStatus.FOUND }
            ScraperFilter.NO_EMAILS -> state.rows.filter { it.status == DomainScrapeStatus.NO_EMAILS }
            ScraperFilter.ISSUES -> state.rows.filter {
                it.status == DomainScrapeStatus.ERROR ||
                    it.status == DomainScrapeStatus.BLOCKED_ROBOTS ||
                    it.status == DomainScrapeStatus.CANCELLED
            }
        }
    }

    val progressFraction = if (state.totalCount > 0) {
        (state.completedCount.toFloat() / state.totalCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "Bulk Email Scraper",
                subtitle = "Scan public domains or URLs and review results per row"
            )
        }

        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Respects robots.txt, blocks internal/private IPs, skips login/paywall pages, and scans public HTML/XML only. Only import or email contacts where you have lawful permission and honor opt-outs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        item {
            SaaSCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = state.rawInput,
                        onValueChange = onInputChange,
                        label = { Text("Domains or URLs (one per line)") },
                        placeholder = { Text("example.org\nhttps://company.io/contact\nstartup.dev") },
                        supportingText = {
                            val dupSuffix = if (parsedDuplicates > 0) " · $parsedDuplicates duplicate(s) removed" else ""
                            Text("$parsedCount unique domain(s) ready$dupSuffix · Unlimited, processed in chunks of ${state.chunkSize}")
                        },
                        minLines = 4,
                        maxLines = 8,
                        enabled = !state.isRunning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scraper_input_field")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Deep crawl all public store pages",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Scans homepage, header/footer links, contact, about, FAQ, shipping/returns, terms, privacy, /policies/*, and sitemap.xml (includes Gmail)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = state.checkContactPages,
                            onCheckedChange = onToggleContactPages,
                            enabled = !state.isRunning,
                            modifier = Modifier.testTag("scraper_contact_pages_switch")
                        )
                    }

                    if (!state.errorMessage.isNullOrBlank()) {
                        ErrorBannerCard(message = state.errorMessage)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when {
                            state.isRunning -> {
                                FilledTonalButton(
                                    onClick = onPauseScan,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("scraper_pause_button")
                                ) {
                                    Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Pause")
                                }
                                OutlinedButton(
                                    onClick = onStopScan,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("scraper_stop_button")
                                ) {
                                    Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cancel")
                                }
                            }
                            state.isPaused && state.pendingCount > 0 -> {
                                Button(
                                    onClick = onResumeScan,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("scraper_resume_button")
                                ) {
                                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Resume (${state.pendingCount})")
                                }
                                OutlinedButton(
                                    onClick = onStopScan,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("scraper_stop_button")
                                ) {
                                    Text("Cancel")
                                }
                            }
                            else -> {
                                Button(
                                    onClick = onStartScan,
                                    enabled = parsedCount > 0,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("scraper_start_button")
                                ) {
                                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Start Scan")
                                }
                            }
                        }

                        if (!state.isRunning && (state.rows.isNotEmpty() || state.rawInput.isNotBlank())) {
                            OutlinedButton(
                                onClick = {
                                    if (state.rows.isNotEmpty()) {
                                        onClearResults()
                                    } else {
                                        onInputChange("")
                                    }
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("scraper_clear_button")
                            ) {
                                Text("Clear")
                            }
                        }
                    }
                }
            }
        }

        if (state.rows.isNotEmpty()) {
            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            ScraperSummaryStat("Total", "${state.totalCount}")
                            ScraperSummaryStat("Processed", "${state.completedCount}")
                            ScraperSummaryStat("Found", "${state.uniqueEmailCount}")
                            ScraperSummaryStat("Issues", "${state.errorOrBlockedCount}")
                        }
                        if (state.totalChunks > 0 || state.duplicatesRemoved > 0) {
                            Text(
                                text = buildString {
                                    if (state.totalChunks > 0) {
                                        val label = if (state.isPaused) "Paused at chunk" else "Chunk"
                                        append("$label ${state.currentChunk}/${state.totalChunks} (${state.chunkSize}/chunk)")
                                    }
                                    if (state.duplicatesRemoved > 0) {
                                        if (isNotEmpty()) append(" · ")
                                        append("${state.duplicatesRemoved} dupes skipped")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (state.isRunning || state.isPaused) {
                            LinearProgressIndicator(
                                progress = { progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )
                        }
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
                    if (state.uniqueEmailCount > 0) {
                        Button(
                            onClick = { showImportDialog = true },
                            enabled = state.selectedEmailCount > 0 && !state.isImporting,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("scraper_import_selected_button")
                        ) {
                            if (state.isImporting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Outlined.PersonAddAlt1, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import (${state.selectedEmailCount})")
                        }

                        if (onSplitSendScraped != null) {
                            OutlinedButton(
                                onClick = onSplitSendScraped,
                                enabled = state.selectedEmailCount > 0 && !state.isImporting,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("scraper_split_send_button")
                            ) {
                                Text("Split Send (${state.selectedEmailCount})")
                            }
                        }

                        OutlinedButton(
                            onClick = onSelectAllEmails,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("scraper_toggle_select_all_button")
                        ) {
                            Text(if (state.selectedEmailCount == state.uniqueEmailCount) "Deselect All" else "Select All")
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val csv = BulkEmailScraper.buildCsvExport(state.rows)
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/csv"
                                putExtra(Intent.EXTRA_SUBJECT, "EmailScoutier Domain Scan Results")
                                putExtra(Intent.EXTRA_TEXT, csv)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(sendIntent, "Export CSV results"))
                            }.onFailure {
                                onNotify("No app available to share CSV results.")
                            }
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("scraper_export_csv_button")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export CSV")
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
                    ScraperFilter.entries.forEach { filter ->
                        val count = when (filter) {
                            ScraperFilter.ALL -> state.rows.size
                            ScraperFilter.FOUND -> state.rows.count { it.status == DomainScrapeStatus.FOUND }
                            ScraperFilter.NO_EMAILS -> state.rows.count { it.status == DomainScrapeStatus.NO_EMAILS }
                            ScraperFilter.ISSUES -> state.rows.count {
                                it.status == DomainScrapeStatus.ERROR ||
                                    it.status == DomainScrapeStatus.BLOCKED_ROBOTS ||
                                    it.status == DomainScrapeStatus.CANCELLED
                            }
                        }
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter },
                            label = { Text("${filter.label} ($count)") },
                            modifier = Modifier.testTag("scraper_filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }

            if (filteredRows.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No rows match this filter",
                        description = "Switch filters to view all scanned domain/URL rows.",
                        icon = Icons.Outlined.TravelExplore
                    )
                }
            } else {
                items(filteredRows, key = { it.id }) { row ->
                    DomainScrapeRowCard(
                        row = row,
                        onToggleEmail = { email -> onToggleEmailSelection(row.id, email) },
                        onCopyRowEmails = {
                            if (row.emails.isNotEmpty()) {
                                clipboard.setText(AnnotatedString(row.emails.joinToString("\n")))
                                onNotify("Copied ${row.emails.size} email(s) from ${row.domain.ifBlank { row.input }}")
                            }
                        },
                        onRetry = { onRetryRow(row.id) },
                        onRemove = { onRemoveRow(row.id) }
                    )
                }
            }
        } else {
            item {
                EmptyStateCard(
                    title = "Ready to scan public domains",
                    description = "Paste one or more domains or URLs above to extract publicly listed contact emails row by row.",
                    icon = Icons.Outlined.TravelExplore
                )
            }
        }
    }

    if (showImportDialog) {
        ImportScrapedEmailsDialog(
            selectedCount = state.selectedEmailCount,
            contactLists = contactLists,
            onDismiss = { showImportDialog = false },
            onConfirm = { listId, listName, tags ->
                onImportSelected(listId, listName, tags)
                showImportDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DomainScrapeRowCard(
    row: DomainScrapeRow,
    onToggleEmail: (String) -> Unit,
    onCopyRowEmails: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit
) {
    SaaSCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scraper_row_${row.domain.ifBlank { row.id }}")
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
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = row.domain.ifBlank { row.input },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = row.normalizedUrl.ifBlank { row.input },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                ScrapeStatusBadge(status = row.status, emailCount = row.emails.size)
            }

            if (row.status == DomainScrapeStatus.RUNNING) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                )
            }

            if (row.emails.isNotEmpty()) {
                val domainLabel = row.domain.ifBlank { row.input }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    row.emails.forEach { email ->
                        val selected = email in row.selectedEmails
                        val sourceLabel = row.emailSources[email]
                            ?.let { BulkEmailScraper.formatSourcePage(it, domainLabel) }
                            .orEmpty()
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            FilterChip(
                                selected = selected,
                                onClick = { onToggleEmail(email) },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "Selected",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                label = {
                                    Text(
                                        text = email,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily)
                                    )
                                }
                            )
                            val validity = BulkEmailScraper.classifyEmail(email)
                            val metaLabel = buildString {
                                append(validity.label)
                                if (sourceLabel.isNotBlank()) {
                                    append(" · from $sourceLabel")
                                }
                            }
                            Text(
                                text = metaLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = when (validity) {
                                    com.example.scraper.EmailValidityLabel.SUSPICIOUS -> MaterialTheme.colorScheme.error
                                    com.example.scraper.EmailValidityLabel.GMAIL_PERSONAL -> MaterialTheme.colorScheme.tertiary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }
                    }
                }
            }

            if (!row.errorMessage.isNullOrBlank()) {
                Text(
                    text = row.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (row.detectedIssues.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Detected Store Issues (${row.detectedIssues.size})",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        row.detectedIssues.take(3).forEach { issue ->
                            StatusPill(
                                text = issue,
                                containerColor = AmberContainerLight,
                                contentColor = AmberOnContainerLight
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val metaText = when (row.status) {
                    DomainScrapeStatus.PENDING -> "Queued"
                    DomainScrapeStatus.RUNNING -> "Scanning public pages..."
                    else -> buildString {
                        append("${row.pagesChecked.size} page")
                        if (row.pagesChecked.size != 1) append("s")
                        append(" checked")
                        if (row.durationMs > 0L) append(" · ${row.durationMs}ms")
                    }
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (row.emails.isNotEmpty()) {
                        IconButton(onClick = onCopyRowEmails) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Copy emails for ${row.domain.ifBlank { row.input }}"
                            )
                        }
                    }
                    if (row.status != DomainScrapeStatus.RUNNING) {
                        IconButton(onClick = onRetry) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Retry ${row.domain.ifBlank { row.input }}"
                            )
                        }
                    }
                    IconButton(onClick = onRemove) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Remove ${row.domain.ifBlank { row.input }}",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrapeStatusBadge(status: DomainScrapeStatus, emailCount: Int) {
    val (bg, fg, label) = when (status) {
        DomainScrapeStatus.FOUND -> Triple(EmeraldContainerLight, EmeraldOnContainerLight, "Found ($emailCount)")
        DomainScrapeStatus.RUNNING -> Triple(CobaltContainerLight, CobaltOnContainerLight, status.label)
        DomainScrapeStatus.NO_EMAILS -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, status.label)
        DomainScrapeStatus.BLOCKED_ROBOTS -> Triple(AmberContainerLight, AmberOnContainerLight, "robots.txt")
        DomainScrapeStatus.ERROR -> Triple(CrimsonContainerLight, CrimsonOnContainerLight, status.label)
        DomainScrapeStatus.CANCELLED -> Triple(AmberContainerLight, AmberOnContainerLight, status.label)
        DomainScrapeStatus.PENDING -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, status.label)
    }
    StatusPill(text = label, containerColor = bg, contentColor = fg)
}

@Composable
private fun ScraperSummaryStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportScrapedEmailsDialog(
    selectedCount: Int,
    contactLists: List<ContactList>,
    onDismiss: () -> Unit,
    onConfirm: (String, String, List<String>) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var selectedListId by remember { mutableStateOf("") }
    var selectedListName by remember { mutableStateOf("Unassigned") }
    var tagsInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import $selectedCount Email(s)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Choose a contact list for the selected email addresses. Existing duplicates in Contacts will be skipped automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { expanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedListName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Target Contact List") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                            .testTag("scraper_import_list_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Unassigned") },
                            onClick = {
                                selectedListId = ""
                                selectedListName = "Unassigned"
                                expanded = false
                            }
                        )
                        contactLists.forEach { list ->
                            DropdownMenuItem(
                                text = { Text(list.name) },
                                onClick = {
                                    selectedListId = list.id
                                    selectedListName = list.name
                                    expanded = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = tagsInput,
                    onValueChange = { tagsInput = it },
                    label = { Text("Optional Tags (comma-separated)") },
                    placeholder = { Text("e.g., shopify, q1-leads") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scraper_import_tags_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val tags = tagsInput.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    onConfirm(selectedListId, selectedListName, tags)
                },
                modifier = Modifier.testTag("scraper_import_confirm_button")
            ) {
                Text("Import Contacts")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
