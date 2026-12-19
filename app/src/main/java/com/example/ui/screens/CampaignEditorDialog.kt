package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Campaign
import com.example.data.model.Contact
import com.example.data.model.ContactList
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus
import com.example.ui.components.SaaSCard
import com.example.worker.CampaignExecutionWorker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampaignEditorDialog(
    initialCampaign: Campaign?,
    contactLists: List<ContactList>,
    contacts: List<Contact>,
    gmailAccounts: List<GmailAccount>,
    defaultIntervalSec: Long,
    onDismiss: () -> Unit,
    onSave: (Campaign, Boolean, Boolean) -> Unit
) {
    val isNew = initialCampaign == null
    var name by remember { mutableStateOf(initialCampaign?.name ?: "") }
    var subject by remember { mutableStateOf(initialCampaign?.subject ?: "") }
    var bodyTemplate by remember {
        mutableStateOf(
            initialCampaign?.bodyTemplate
                ?: "Hi {{firstName}},\n\nI noticed your work at {{company}} and wanted to share a quick idea.\n\nBest regards,"
        )
    }

    var selectedListId by remember { mutableStateOf(initialCampaign?.listId?.ifBlank { "ALL_ACTIVE" } ?: "ALL_ACTIVE") }
    var selectedListName by remember { mutableStateOf(initialCampaign?.listName?.ifBlank { "All Active Contacts" } ?: "All Active Contacts") }

    // Only show successfully connected & authorized Gmail accounts as selectable senders
    val connectedAccounts = remember(gmailAccounts) {
        gmailAccounts.filter { it.accountStatus == GmailAccountStatus.CONNECTED }
    }

    val initialSenderId = remember(initialCampaign, connectedAccounts) {
        val existingId = initialCampaign?.senderAccountId?.takeIf { it.isNotBlank() }
            ?: initialCampaign?.resolvedSenderAccountIds()?.firstOrNull().orEmpty()
        if (connectedAccounts.any { it.id == existingId }) {
            existingId
        } else {
            val defaultAcct = connectedAccounts.firstOrNull { it.defaultAccount } ?: connectedAccounts.firstOrNull()
            defaultAcct?.id.orEmpty()
        }
    }
    var selectedSenderId by remember { mutableStateOf(initialSenderId) }
    val selectedSenderAccount = remember(selectedSenderId, connectedAccounts) {
        connectedAccounts.firstOrNull { it.id == selectedSenderId }
    }

    var intervalSeconds by remember { mutableLongStateOf(initialCampaign?.intervalSeconds ?: defaultIntervalSec.coerceIn(5L, 300L)) }
    var scheduleDelayMinutes by remember { mutableLongStateOf(0L) }

    var listDropdownExpanded by remember { mutableStateOf(false) }
    var showSenderPickerDialog by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val sampleContact = remember(selectedListId, contacts) {
        val pool = if (selectedListId == "ALL_ACTIVE") contacts else contacts.filter { it.listId == selectedListId }
        pool.firstOrNull { it.canReceiveEmail } ?: Contact(
            email = "alex.morgan@acme.io",
            firstName = "Alex",
            lastName = "Morgan",
            company = "Acme Corp",
            role = "Head of Growth"
        )
    }

    val recipientCount = remember(selectedListId, contacts) {
        if (selectedListId == "ALL_ACTIVE") contacts.count { it.canReceiveEmail }
        else contacts.count { it.listId == selectedListId && it.canReceiveEmail }
    }

    val tokens = listOf("{{firstName}}", "{{lastName}}", "{{company}}", "{{role}}", "{{email}}")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (isNew) "New Campaign" else "Edit Campaign") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("campaign_editor_close")) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close editor")
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; validationError = null },
                    label = { Text("Campaign Name *") },
                    placeholder = { Text("e.g., Q4 SaaS Founder Outreach") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("campaign_name_input")
                )

                // Contact List Selector
                ExposedDropdownMenuBox(
                    expanded = listDropdownExpanded,
                    onExpandedChange = { listDropdownExpanded = it }
                ) {
                    OutlinedTextField(
                        value = "$selectedListName ($recipientCount active)",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Target Contact List") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = listDropdownExpanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                            .testTag("campaign_list_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = listDropdownExpanded,
                        onDismissRequest = { listDropdownExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("All Active Contacts (${contacts.count { it.canReceiveEmail }})") },
                            onClick = {
                                selectedListId = "ALL_ACTIVE"
                                selectedListName = "All Active Contacts"
                                listDropdownExpanded = false
                            }
                        )
                        contactLists.forEach { list ->
                            val cnt = contacts.count { it.listId == list.id && it.canReceiveEmail }
                            DropdownMenuItem(
                                text = { Text("${list.name} ($cnt active)") },
                                onClick = {
                                    selectedListId = list.id
                                    selectedListName = list.name
                                    listDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                // Required Single Connected Gmail Sender Selector (supports 50+ accounts cleanly)
                val senderFieldText = when {
                    connectedAccounts.isEmpty() -> "No connected Gmail accounts available"
                    selectedSenderAccount == null -> "Select a connected Gmail account"
                    selectedSenderAccount.defaultAccount -> "${selectedSenderAccount.email} (Default)"
                    else -> selectedSenderAccount.email
                }
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = senderFieldText,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Select Gmail Sender *") },
                        supportingText = {
                            if (connectedAccounts.isEmpty()) {
                                Text("Connect an authorized Gmail account in Gmail Accounts first.")
                            } else {
                                val acct = selectedSenderAccount
                                if (acct != null) {
                                    val remaining = (acct.dailyLimit - acct.dailySentCount).coerceAtLeast(0L)
                                    Text("Sends strictly from ${acct.email} ($remaining/${acct.dailyLimit} quota remaining today). No cross-account rotation.")
                                } else {
                                    Text("${connectedAccounts.size} connected Gmail account(s) available")
                                }
                            }
                        },
                        trailingIcon = {
                            Icon(Icons.Outlined.ArrowDropDown, contentDescription = "Choose Gmail sender")
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("campaign_sender_dropdown")
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable(enabled = connectedAccounts.isNotEmpty()) {
                                showSenderPickerDialog = true
                            }
                    )
                }

                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it; validationError = null },
                    label = { Text("Email Subject *") },
                    placeholder = { Text("Quick question for {{company}}") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("campaign_subject_input")
                )

                Text(
                    text = "Insert Personalization Token",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tokens.forEach { token ->
                        AssistChip(
                            onClick = { bodyTemplate = "$bodyTemplate $token" },
                            label = { Text(token) }
                        )
                    }
                }

                OutlinedTextField(
                    value = bodyTemplate,
                    onValueChange = { bodyTemplate = it; validationError = null },
                    label = { Text("Message Body *") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("campaign_body_input")
                )

                // Live Preview
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Live Preview (${sampleContact.email})",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "From: ${selectedSenderAccount?.email ?: "(Select Gmail Sender)"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Subject: ${CampaignExecutionWorker.personalizeTemplate(subject.ifBlank { "(No subject)" }, sampleContact)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = CampaignExecutionWorker.personalizeTemplate(bodyTemplate, sampleContact),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Sending Interval
                Text(
                    text = "Sending Interval Between Emails",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(5L, 15L, 30L, 60L, 120L).forEach { sec ->
                        FilterChip(
                            selected = intervalSeconds == sec,
                            onClick = { intervalSeconds = sec },
                            label = { Text("${sec}s") }
                        )
                    }
                }

                // Schedule Option
                Text(
                    text = "Launch Timing",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        0L to "Immediate",
                        15L to "In 15 min",
                        60L to "In 1 hour",
                        240L to "In 4 hours"
                    ).forEach { (mins, label) ->
                        FilterChip(
                            selected = scheduleDelayMinutes == mins,
                            onClick = { scheduleDelayMinutes = mins },
                            label = { Text(label) }
                        )
                    }
                }

                if (!validationError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = validationError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (name.isBlank() || subject.isBlank() || bodyTemplate.isBlank()) {
                                validationError = "Name, subject, and body are required."
                                return@OutlinedButton
                            }
                            val sender = selectedSenderAccount
                            if (sender == null) {
                                validationError = "Select a connected Gmail sender account."
                                return@OutlinedButton
                            }
                            val scheduledEpoch = if (scheduleDelayMinutes > 0L) {
                                System.currentTimeMillis() + scheduleDelayMinutes * 60_000L
                            } else 0L
                            val camp = (initialCampaign ?: Campaign()).copy(
                                name = name.trim(),
                                subject = subject.trim(),
                                bodyTemplate = bodyTemplate.trim(),
                                listId = selectedListId,
                                listName = selectedListName,
                                senderAccountId = sender.id,
                                senderEmail = sender.email,
                                senderAccountIds = listOf(sender.id),
                                senderEmails = listOf(sender.email),
                                intervalSeconds = intervalSeconds,
                                scheduledAtEpochMs = scheduledEpoch
                            )
                            onSave(camp, isNew, false)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("campaign_save_draft_btn")
                    ) {
                        Text("Save Draft")
                    }

                    Button(
                        onClick = {
                            if (name.isBlank() || subject.isBlank() || bodyTemplate.isBlank()) {
                                validationError = "Name, subject, and body are required."
                                return@Button
                            }
                            val sender = selectedSenderAccount
                            if (sender == null) {
                                validationError = "Select a connected Gmail sender account before launching."
                                return@Button
                            }
                            if (recipientCount == 0) {
                                validationError = "Target list has 0 active contacts."
                                return@Button
                            }
                            val scheduledEpoch = if (scheduleDelayMinutes > 0L) {
                                System.currentTimeMillis() + scheduleDelayMinutes * 60_000L
                            } else 0L
                            val camp = (initialCampaign ?: Campaign()).copy(
                                name = name.trim(),
                                subject = subject.trim(),
                                bodyTemplate = bodyTemplate.trim(),
                                listId = selectedListId,
                                listName = selectedListName,
                                senderAccountId = sender.id,
                                senderEmail = sender.email,
                                senderAccountIds = listOf(sender.id),
                                senderEmails = listOf(sender.email),
                                intervalSeconds = intervalSeconds,
                                scheduledAtEpochMs = scheduledEpoch
                            )
                            onSave(camp, isNew, true)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("campaign_launch_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (scheduleDelayMinutes > 0L) "Schedule" else "Launch")
                    }
                }
            }
        }
    }

    if (showSenderPickerDialog) {
        SearchableSenderPickerDialog(
            connectedAccounts = connectedAccounts,
            selectedSenderId = selectedSenderId,
            onSelect = { acct ->
                selectedSenderId = acct.id
                validationError = null
                showSenderPickerDialog = false
            },
            onDismiss = { showSenderPickerDialog = false }
        )
    }
}

@Composable
private fun SearchableSenderPickerDialog(
    connectedAccounts: List<GmailAccount>,
    selectedSenderId: String,
    onSelect: (GmailAccount) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(connectedAccounts, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) connectedAccounts
        else connectedAccounts.filter {
            it.email.lowercase().contains(q) || it.displayName.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Gmail Sender (${connectedAccounts.size})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search connected Gmail accounts...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search senders") },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sender_picker_search_input")
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                text = "No connected Gmail account matches \"$query\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { acct ->
                            val isSelected = acct.id == selectedSenderId
                            val remaining = (acct.dailyLimit - acct.dailySentCount).coerceAtLeast(0L)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(acct) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                                    .testTag("sender_picker_item_${acct.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { onSelect(acct) }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (acct.defaultAccount) "${acct.email} (Default)" else acct.email,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${acct.displayName.ifBlank { "Authorized" }} · $remaining/${acct.dailyLimit} quota left today",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
