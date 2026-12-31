package com.example.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.csv.CsvImportParser
import com.example.data.model.Contact
import com.example.data.model.ContactList
import com.example.data.model.ContactStatus
import android.content.Intent
import androidx.compose.material.icons.outlined.Download
import androidx.compose.ui.platform.LocalContext
import com.example.worker.CampaignProTools
import com.example.data.model.UiState
import com.example.ui.components.ContactStatusBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.LoadingStateBox
import com.example.ui.components.SaaSCard
import com.example.ui.components.SectionHeader

@Composable
fun ContactsScreen(
    contactsState: UiState<List<Contact>>,
    contactLists: List<ContactList>,
    onSaveContact: (Contact, Boolean) -> Unit,
    onDeleteContacts: (List<String>) -> Unit,
    onBulkUpdateStatus: (List<String>, ContactStatus) -> Unit,
    onCreateList: (String, String) -> Unit,
    onDeleteList: (String) -> Unit,
    onOpenImportCsv: () -> Unit,
    onOpenEmailScraper: () -> Unit = {},
    initialSearchQuery: String = "",
    onConsumeInitialSearchQuery: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedStatusFilter by remember { mutableStateOf<ContactStatus?>(null) }
    var selectedListFilterId by remember { mutableStateOf<String?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(initialSearchQuery) {
        if (initialSearchQuery.isNotBlank()) {
            searchQuery = initialSearchQuery
            selectedStatusFilter = null
            selectedListFilterId = null
            onConsumeInitialSearchQuery()
        }
    }

    var editingContact by remember { mutableStateOf<Contact?>(null) }
    var showContactDialog by remember { mutableStateOf(false) }
    var showListsDialog by remember { mutableStateOf(false) }

    val contacts = (contactsState as? UiState.Success)?.data.orEmpty()
    val filteredContacts = remember(contacts, searchQuery, selectedStatusFilter, selectedListFilterId) {
        val q = searchQuery.trim().lowercase()
        contacts.filter { c ->
            val matchesQuery = q.isBlank() ||
                c.email.lowercase().contains(q) ||
                c.firstName.lowercase().contains(q) ||
                c.lastName.lowercase().contains(q) ||
                c.company.lowercase().contains(q)
            val matchesStatus = selectedStatusFilter == null || c.contactStatus == selectedStatusFilter
            val matchesList = selectedListFilterId == null || c.listId == selectedListFilterId
            matchesQuery && matchesStatus && matchesList
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingContact = null
                    showContactDialog = true
                },
                modifier = Modifier.testTag("contacts_fab_add")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Add contact")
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
                    title = "Contacts & Lists",
                    subtitle = "${contacts.size} total · ${contacts.count { it.canReceiveEmail }} active",
                    action = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { showListsDialog = true },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("contacts_manage_lists_btn")
                            ) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Lists")
                            }
                            OutlinedButton(
                                onClick = onOpenImportCsv,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("contacts_import_csv_btn")
                            ) {
                                Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("CSV")
                            }
                            OutlinedButton(
                                onClick = onOpenEmailScraper,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("contacts_open_scraper_btn")
                            ) {
                                Icon(Icons.Outlined.TravelExplore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Scrape")
                            }
                        }
                    }
                )
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search name, email, or company...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search") },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contacts_search_input")
                )
            }

            // Status & List Filter Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedStatusFilter == null,
                            onClick = { selectedStatusFilter = null },
                            label = { Text("All Status") }
                        )
                        ContactStatus.entries.forEach { st ->
                            FilterChip(
                                selected = selectedStatusFilter == st,
                                onClick = { selectedStatusFilter = if (selectedStatusFilter == st) null else st },
                                label = { Text("${st.label} (${contacts.count { it.contactStatus == st }})") }
                            )
                        }
                        if (filteredContacts.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    val csv = CampaignProTools.buildContactsCsv(filteredContacts)
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/csv"
                                        putExtra(Intent.EXTRA_SUBJECT, "EmailScoutier Contacts Export")
                                        putExtra(Intent.EXTRA_TEXT, csv)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(intent, "Export contacts CSV"))
                                    }.onFailure {
                                        android.widget.Toast.makeText(
                                            context,
                                            "No app available to share contacts CSV.",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("contacts_export_csv_btn")
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Export CSV")
                            }
                        }
                    }
                    if (contactLists.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = selectedListFilterId == null,
                                onClick = { selectedListFilterId = null },
                                label = { Text("All Lists") }
                            )
                            contactLists.forEach { list ->
                                FilterChip(
                                    selected = selectedListFilterId == list.id,
                                    onClick = {
                                        selectedListFilterId = if (selectedListFilterId == list.id) null else list.id
                                    },
                                    label = { Text(list.name) }
                                )
                            }
                        }
                    }
                }
            }

            // Bulk Operations Bar
            if (selectedIds.isNotEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${selectedIds.size} selected",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Row {
                                IconButton(
                                    onClick = {
                                        onBulkUpdateStatus(selectedIds.toList(), ContactStatus.ACTIVE)
                                        selectedIds = emptySet()
                                    }
                                ) {
                                    Icon(Icons.Outlined.CheckCircleOutline, contentDescription = "Mark active")
                                }
                                IconButton(
                                    onClick = {
                                        onBulkUpdateStatus(selectedIds.toList(), ContactStatus.SUPPRESSED)
                                        selectedIds = emptySet()
                                    }
                                ) {
                                    Icon(Icons.Outlined.Block, contentDescription = "Suppress selected")
                                }
                                IconButton(
                                    onClick = {
                                        onDeleteContacts(selectedIds.toList())
                                        selectedIds = emptySet()
                                    }
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete selected",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                                IconButton(onClick = { selectedIds = emptySet() }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Clear selection")
                                }
                            }
                        }
                    }
                }
            }

            when (contactsState) {
                is UiState.Loading -> item { LoadingStateBox("Loading contacts...") }
                is UiState.Error -> item { ErrorBannerCard(contactsState.message) }
                is UiState.Success -> {
                    if (filteredContacts.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = if (contacts.isEmpty()) "No contacts yet" else "No matching contacts",
                                description = "Add contacts individually or import a CSV spreadsheet with automatic column mapping.",
                                icon = Icons.Outlined.Contacts,
                                actionLabel = "Add Contact",
                                onAction = {
                                    editingContact = null
                                    showContactDialog = true
                                },
                                actionTag = "contacts_empty_add_btn"
                            )
                        }
                    } else {
                        items(filteredContacts, key = { it.id }) { contact ->
                            val isSelected = contact.id in selectedIds
                            SaaSCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedIds = if (isSelected) selectedIds - contact.id else selectedIds + contact.id
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { checked ->
                                            selectedIds = if (checked) selectedIds + contact.id else selectedIds - contact.id
                                        }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = contact.fullName,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            ContactStatusBadge(status = contact.contactStatus)
                                        }
                                        Text(
                                            text = contact.email,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val meta = listOfNotNull(
                                            contact.company.takeIf { it.isNotBlank() },
                                            contact.role.takeIf { it.isNotBlank() },
                                            contact.listName.takeIf { it.isNotBlank() }
                                        ).joinToString(" · ")
                                        if (meta.isNotBlank()) {
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            editingContact = contact
                                            showContactDialog = true
                                        },
                                        modifier = Modifier.testTag("contact_edit_${contact.id}")
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Edit contact")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showContactDialog) {
        ContactEditorDialog(
            initial = editingContact,
            contactLists = contactLists,
            onDismiss = { showContactDialog = false },
            onSave = { contact, isNew ->
                onSaveContact(contact, isNew)
                showContactDialog = false
            }
        )
    }

    if (showListsDialog) {
        ContactListsManagerDialog(
            lists = contactLists,
            onCreateList = onCreateList,
            onDeleteList = onDeleteList,
            onDismiss = { showListsDialog = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContactEditorDialog(
    initial: Contact?,
    contactLists: List<ContactList>,
    onDismiss: () -> Unit,
    onSave: (Contact, Boolean) -> Unit
) {
    val isNew = initial == null
    var email by remember { mutableStateOf(initial?.email ?: "") }
    var firstName by remember { mutableStateOf(initial?.firstName ?: "") }
    var lastName by remember { mutableStateOf(initial?.lastName ?: "") }
    var company by remember { mutableStateOf(initial?.company ?: "") }
    var role by remember { mutableStateOf(initial?.role ?: "") }
    var tagsText by remember { mutableStateOf(initial?.tags?.joinToString(", ") ?: "") }
    var status by remember { mutableStateOf(initial?.contactStatus ?: ContactStatus.ACTIVE) }
    var listId by remember { mutableStateOf(initial?.listId ?: "") }
    var listName by remember { mutableStateOf(initial?.listName ?: "Unassigned") }
    var listExpanded by remember { mutableStateOf(false) }
    var statusExpanded by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add Contact" else "Edit Contact") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMsg = null },
                    label = { Text("Email Address *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_email_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = firstName,
                        onValueChange = { firstName = it },
                        label = { Text("First Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lastName,
                        onValueChange = { lastName = it },
                        label = { Text("Last Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = company,
                    onValueChange = { company = it },
                    label = { Text("Company") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = role,
                    onValueChange = { role = it },
                    label = { Text("Role / Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ExposedDropdownMenuBox(
                    expanded = listExpanded,
                    onExpandedChange = { listExpanded = it }
                ) {
                    OutlinedTextField(
                        value = listName.ifBlank { "Unassigned" },
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Contact List") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = listExpanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = listExpanded,
                        onDismissRequest = { listExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Unassigned") },
                            onClick = {
                                listId = ""
                                listName = "Unassigned"
                                listExpanded = false
                            }
                        )
                        contactLists.forEach { l ->
                            DropdownMenuItem(
                                text = { Text(l.name) },
                                onClick = {
                                    listId = l.id
                                    listName = l.name
                                    listExpanded = false
                                }
                            )
                        }
                    }
                }
                ExposedDropdownMenuBox(
                    expanded = statusExpanded,
                    onExpandedChange = { statusExpanded = it }
                ) {
                    OutlinedTextField(
                        value = status.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Compliance Status") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = statusExpanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = statusExpanded,
                        onDismissRequest = { statusExpanded = false }
                    ) {
                        ContactStatus.entries.forEach { st ->
                            DropdownMenuItem(
                                text = { Text(st.label) },
                                onClick = {
                                    status = st
                                    statusExpanded = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Tags (comma separated)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                errorMsg?.takeIf { it.isNotBlank() }?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!CsvImportParser.isValidEmail(email)) {
                        errorMsg = "Please enter a valid email address."
                        return@Button
                    }
                    val tags = tagsText.split(",").map { it.trim() }.filter { it.isNotBlank() }.take(10)
                    val contact = (initial ?: Contact()).copy(
                        email = email.trim().lowercase(),
                        firstName = firstName.trim(),
                        lastName = lastName.trim(),
                        company = company.trim(),
                        role = role.trim(),
                        listId = listId,
                        listName = listName,
                        tags = tags,
                        status = status.name
                    )
                    onSave(contact, isNew)
                },
                modifier = Modifier.testTag("contact_save_btn")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ContactListsManagerDialog(
    lists: List<ContactList>,
    onCreateList: (String, String) -> Unit,
    onDeleteList: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Contact Lists") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("New List Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Description (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreateList(name.trim(), desc.trim())
                            name = ""
                            desc = ""
                        }
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Create List")
                }

                Spacer(modifier = Modifier.height(6.dp))
                if (lists.isEmpty()) {
                    Text(
                        text = "No custom lists created yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    lists.forEach { l ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(l.name, style = MaterialTheme.typography.titleSmall)
                                if (l.description.isNotBlank()) {
                                    Text(
                                        l.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(onClick = { onDeleteList(l.id) }) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete list",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
