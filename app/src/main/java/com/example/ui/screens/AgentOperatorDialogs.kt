package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.BotAuditRecord
import com.example.data.model.Contact
import com.example.data.model.ContactList
import com.example.scraper.DomainScrapeRow
import com.example.ui.components.formatEpochShort
import com.example.worker.OperatorAccountOption
import com.example.worker.ScoutCampaignPlan
import com.example.worker.StorePersonalizer

@Composable
internal fun AgentMessagePreviewDialog(
    plan: ScoutCampaignPlan,
    contacts: List<Contact>,
    scrapeRows: List<DomainScrapeRow>,
    unsubscribeFooterEnabled: Boolean,
    unsubscribeFooterText: String,
    onDismiss: () -> Unit
) {
    val sampleContact = remember(contacts, plan.listId) {
        val scoped = if (plan.listId == "ALL_ACTIVE" || plan.listId.isBlank()) {
            contacts
        } else {
            contacts.filter { it.listId == plan.listId }
        }
        scoped.firstOrNull() ?: Contact(email = "owner@example-store.com", company = "Example Store")
    }
    val renderedSubject = remember(plan.subject, sampleContact, scrapeRows) {
        StorePersonalizer.renderTemplate(plan.subject, sampleContact, scrapeRows)
    }
    val renderedBody = remember(plan.bodyTemplate, plan.ctaText, sampleContact, scrapeRows, unsubscribeFooterEnabled, unsubscribeFooterText) {
        StorePersonalizer.composeFullPreviewBody(
            bodyTemplate = plan.bodyTemplate,
            ctaText = plan.ctaText,
            contact = sampleContact,
            scrapeRows = scrapeRows,
            unsubscribeFooterEnabled = unsubscribeFooterEnabled,
            unsubscribeFooterText = unsubscribeFooterText
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Preview Personalized Message") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Sample recipient: ${sampleContact.email}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider()
                Text(
                    text = "Subject: $renderedSubject",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = renderedBody,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("agent_preview_close_btn")
            ) {
                Text("Done")
            }
        }
    )
}

@Composable
internal fun AgentChooseAccountsDialog(
    connectedAccounts: List<OperatorAccountOption>,
    initiallySelectedIds: List<String>,
    onDismiss: () -> Unit,
    onApply: (List<OperatorAccountOption>) -> Unit
) {
    val selectedIds = remember(initiallySelectedIds) {
        mutableStateListOf<String>().apply { addAll(initiallySelectedIds) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose Gmail Accounts") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (connectedAccounts.isEmpty()) {
                    Text("No connected Gmail accounts found. Connect one in Gmail Accounts first.")
                } else {
                    connectedAccounts.forEach { acct ->
                        val checked = acct.id in selectedIds
                        val remaining = (acct.dailyLimit - acct.dailySent).coerceAtLeast(0L)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedIds.remove(acct.id) else selectedIds.add(acct.id)
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    if (isChecked && !checked) selectedIds.add(acct.id)
                                    else if (!isChecked) selectedIds.remove(acct.id)
                                }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(acct.email, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "$remaining left of ${acct.dailyLimit} daily limit",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = connectedAccounts.filter { it.id in selectedIds }
                    onApply(chosen)
                },
                enabled = selectedIds.isNotEmpty(),
                modifier = Modifier.testTag("agent_apply_accounts_btn")
            ) {
                Text("Use Selected (${selectedIds.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun AgentEditPlanDialog(
    plan: ScoutCampaignPlan,
    contactLists: List<ContactList>,
    onDismiss: () -> Unit,
    onSave: (ScoutCampaignPlan) -> Unit
) {
    var totalText by remember(plan) { mutableStateOf(plan.totalTarget.toString()) }
    var perAcctText by remember(plan) { mutableStateOf(plan.perAccountLimit.coerceAtLeast(1).toString()) }
    var subject by remember(plan) { mutableStateOf(plan.subject) }
    var body by remember(plan) { mutableStateOf(plan.bodyTemplate) }
    var cta by remember(plan) { mutableStateOf(plan.ctaText) }
    var launchNow by remember(plan) { mutableStateOf(plan.launchImmediately) }
    var selectedListId by remember(plan) { mutableStateOf(plan.listId) }
    var selectedListName by remember(plan) { mutableStateOf(plan.listName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Outreach Plan") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = totalText,
                        onValueChange = { totalText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Total") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = perAcctText,
                        onValueChange = { perAcctText = it.filter(Char::isDigit).take(4) },
                        label = { Text("Per account") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (contactLists.isNotEmpty()) {
                    Text("Audience list", style = MaterialTheme.typography.labelMedium)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = {
                                selectedListId = "ALL_ACTIVE"
                                selectedListName = "All Active Contacts"
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text(if (selectedListId == "ALL_ACTIVE") "✓ All Active Contacts" else "All Active Contacts")
                        }
                        contactLists.take(4).forEach { list ->
                            OutlinedButton(
                                onClick = {
                                    selectedListId = list.id
                                    selectedListName = list.name
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text(if (selectedListId == list.id) "✓ ${list.name}" else list.name)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Message body") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cta,
                    onValueChange = { cta = it },
                    label = { Text("Call to action (CTA)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Queue to send after Confirm", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = if (launchNow) "Will start sending (or schedule)" else "Saves safely as Draft",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = launchNow, onCheckedChange = { launchNow = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val total = totalText.toIntOrNull()?.coerceIn(1, 50_000) ?: plan.totalTarget
                    val perAcct = perAcctText.toIntOrNull()?.coerceIn(1, 10_000) ?: plan.perAccountLimit.coerceAtLeast(1)
                    onSave(
                        plan.copy(
                            totalTarget = total,
                            perAccountLimit = perAcct,
                            listId = selectedListId,
                            listName = selectedListName,
                            subject = subject.trim().ifBlank { plan.subject },
                            bodyTemplate = body.trim().ifBlank { plan.bodyTemplate },
                            ctaText = cta.trim().ifBlank { StorePersonalizer.DEFAULT_CTA_TEXT },
                            launchImmediately = launchNow
                        )
                    )
                },
                modifier = Modifier.testTag("agent_edit_plan_save_btn")
            ) {
                Text("Update Plan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun AgentAuditLogDialog(
    records: List<BotAuditRecord>,
    onClearAuditLog: () -> Unit,
    onDismiss: () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bot Action Audit Log") },
        text = {
            if (records.isEmpty()) {
                Text("No bot actions recorded yet.")
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(records, key = { "${it.timestampMs}_${it.action}_${it.status}" }) { rec ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = rec.action,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = rec.status,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (rec.summary.isNotBlank()) {
                                    Text(
                                        text = rec.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = formatEpochShort(rec.timestampMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = {
            if (records.isNotEmpty()) {
                TextButton(
                    onClick = { confirmClear = true },
                    modifier = Modifier.testTag("agent_audit_clear_btn")
                ) {
                    Text("Clear Log", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    )

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear Bot Audit Log?") },
            text = { Text("This clears only the recorded bot action history.") },
            confirmButton = {
                Button(onClick = {
                    confirmClear = false
                    onClearAuditLog()
                }) {
                    Text("Clear Log")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}
