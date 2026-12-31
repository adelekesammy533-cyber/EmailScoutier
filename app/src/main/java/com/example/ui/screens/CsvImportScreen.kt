package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.csv.CsvTargetField
import com.example.data.model.ContactList
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.SaaSCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MonoFontFamily
import com.example.ui.viewmodel.CsvWizardState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CsvImportScreen(
    wizardState: CsvWizardState,
    contactLists: List<ContactList>,
    onPickCsvUri: (Uri) -> Unit,
    onMapColumn: (Int, CsvTargetField) -> Unit,
    onSelectTargetList: (String, String) -> Unit,
    onCreateListInline: (String) -> Unit,
    onGeneratePreview: () -> Unit,
    onConfirmImport: () -> Unit,
    onResetWizard: () -> Unit,
    onNavigateToContacts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onPickCsvUri(uri)
        }
    }

    var newListName by remember { mutableStateOf("") }
    var listDropdownExpanded by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "CSV Contact Importer",
                subtitle = "Step ${wizardState.step} of 4 · Zero-permission Storage Access Framework"
            )
        }

        if (!wizardState.errorMessage.isNullOrBlank()) {
            item { ErrorBannerCard(message = wizardState.errorMessage) }
        }

        when (wizardState.step) {
            1 -> {
                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.UploadFile,
                                contentDescription = "Upload CSV",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Select a CSV File from Device",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Supported headers: email, first_name, last_name, company, role, tags. Duplicates and malformed emails are automatically flagged before import.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            Button(
                                onClick = {
                                    documentPicker.launch(
                                        arrayOf("text/csv", "text/comma-separated-values", "application/csv", "text/*")
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("csv_pick_file_button")
                            ) {
                                Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Choose CSV File")
                            }
                        }
                    }
                }
            }

            2 -> {
                val table = wizardState.parsedTable
                if (table != null) {
                    item {
                        SaaSCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "${table.fileName} · ${table.rows.size} rows detected",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                ExposedDropdownMenuBox(
                                    expanded = listDropdownExpanded,
                                    onExpandedChange = { listDropdownExpanded = it }
                                ) {
                                    OutlinedTextField(
                                        value = wizardState.targetListName.ifBlank { "Unassigned" },
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Destination Contact List") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = listDropdownExpanded) },
                                        modifier = Modifier
                                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                            .fillMaxWidth()
                                    )
                                    ExposedDropdownMenu(
                                        expanded = listDropdownExpanded,
                                        onDismissRequest = { listDropdownExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Unassigned") },
                                            onClick = {
                                                onSelectTargetList("", "Unassigned")
                                                listDropdownExpanded = false
                                            }
                                        )
                                        contactLists.forEach { list ->
                                            DropdownMenuItem(
                                                text = { Text(list.name) },
                                                onClick = {
                                                    onSelectTargetList(list.id, list.name)
                                                    listDropdownExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = newListName,
                                        onValueChange = { newListName = it },
                                        label = { Text("Or quick-create list") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            if (newListName.isNotBlank()) {
                                                onCreateListInline(newListName.trim())
                                                newListName = ""
                                            }
                                        },
                                        enabled = newListName.isNotBlank(),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text("Create")
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "Map CSV Columns",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    items(table.headers.indices.toList()) { colIdx ->
                        val header = table.headers[colIdx]
                        val sampleVal = table.rows.firstOrNull()?.getOrNull(colIdx).orEmpty()
                        val mapped = wizardState.columnMapping[colIdx] ?: CsvTargetField.IGNORE
                        var expanded by remember(colIdx) { mutableStateOf(false) }

                        SaaSCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = header,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Sample: ${sampleVal.ifBlank { "—" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                ExposedDropdownMenuBox(
                                    expanded = expanded,
                                    onExpandedChange = { expanded = it },
                                    modifier = Modifier.weight(1.1f)
                                ) {
                                    OutlinedTextField(
                                        value = mapped.label,
                                        onValueChange = {},
                                        readOnly = true,
                                        singleLine = true,
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                                        modifier = Modifier
                                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                            .fillMaxWidth()
                                    )
                                    ExposedDropdownMenu(
                                        expanded = expanded,
                                        onDismissRequest = { expanded = false }
                                    ) {
                                        CsvTargetField.entries.forEach { field ->
                                            DropdownMenuItem(
                                                text = { Text(field.label) },
                                                onClick = {
                                                    onMapColumn(colIdx, field)
                                                    expanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onResetWizard,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Start Over")
                            }
                            Button(
                                onClick = onGeneratePreview,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("csv_validate_button")
                            ) {
                                Text("Validate Rows")
                            }
                        }
                    }
                }
            }

            3 -> {
                val preview = wizardState.validationPreview
                if (preview != null) {
                    item {
                        SaaSCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Validation Summary (${preview.totalDataRows} rows)",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    ValidationCountTile("Ready", preview.validContacts.size, EmeraldSuccess)
                                    ValidationCountTile("Duplicates", preview.duplicateEmails.size, AmberWarning)
                                    ValidationCountTile("Invalid", preview.invalidRows.size, CrimsonError)
                                }
                            }
                        }
                    }

                    if (preview.invalidRows.isNotEmpty()) {
                        item {
                            Text(
                                text = "Invalid Rows (${preview.invalidRows.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        items(preview.invalidRows.take(15)) { inv ->
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Row ${inv.rowNumber} (${inv.rawEmail.ifBlank { "blank" }}): ${inv.reason}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }

                    if (preview.validContacts.isNotEmpty()) {
                        item {
                            Text(
                                text = "Preview Valid Records (first ${minOf(10, preview.validContacts.size)})",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        items(preview.validContacts.take(10)) { c ->
                            SaaSCard(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(c.fullName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${c.email} · ${c.company.ifBlank { "No company" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onResetWizard,
                                enabled = !wizardState.isImporting,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = onConfirmImport,
                                enabled = !wizardState.isImporting && preview.validContacts.isNotEmpty(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("csv_confirm_import_button")
                            ) {
                                if (wizardState.isImporting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Importing...")
                                } else {
                                    Text("Import ${preview.validContacts.size} Contacts")
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircleOutline,
                                contentDescription = "Import complete",
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Imported ${wizardState.importedCount ?: 0} Contacts",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Contacts are now saved to Firestore and ready for personalized outreach campaigns.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = onResetWizard,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text("Import Another")
                                }
                                Button(
                                    onClick = onNavigateToContacts,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("csv_view_contacts_button")
                                ) {
                                    Text("View Contacts")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ValidationCountTile(
    label: String,
    count: Int,
    color: androidx.compose.ui.graphics.Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
