package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.example.ai.GeminiAiService
import com.example.ai.PersonalizedStoreEmailOutcome
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Contact
import com.example.data.model.ContactList
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus
import com.example.scraper.DomainScrapeRow
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.FrostedCircleIconButton
import com.example.ui.components.HelpHintBanner
import com.example.ui.components.SaaSCard
import com.example.ui.components.StatusPill
import com.example.ui.components.blueHeaderGradientBrush
import com.example.ui.theme.CobaltContainerLight
import com.example.ui.theme.CobaltOnContainerLight
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldOnContainerLight
import com.example.ui.theme.LocalIsDarkTheme
import com.example.worker.CampaignProTools
import com.example.worker.ResolvedSenderAllocation
import com.example.worker.SenderSplitInput
import com.example.worker.SplitSendPlanner
import com.example.worker.StorePersonalizer

data class SplitSendLaunchRequest(
    val batchName: String,
    val subject: String,
    val subjectB: String,
    val bodyTemplate: String,
    val ctaText: String,
    val intervalSeconds: Long,
    val listId: String,
    val listName: String,
    val allocations: List<ResolvedSenderAllocation>,
    val excludedSuppressedCount: Int,
    val sourceContacts: List<Contact>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitSendDialog(
    contactLists: List<ContactList>,
    contacts: List<Contact>,
    gmailAccounts: List<GmailAccount>,
    scrapeRows: List<DomainScrapeRow>,
    preloadedScrapedContacts: List<Contact>? = null,
    workspaceDailyQuota: Long = 5000L,
    defaultIntervalSec: Long = 15L,
    unsubscribeFooterEnabled: Boolean = true,
    unsubscribeFooterText: String = "",
    onDismiss: () -> Unit,
    onConfirmLaunch: (SplitSendLaunchRequest) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val connectedAccounts = remember(gmailAccounts) {
        gmailAccounts.filter { it.accountStatus == GmailAccountStatus.CONNECTED }
    }

    val useScrapedPreload = !preloadedScrapedContacts.isNullOrEmpty()
    var selectedListId by remember { mutableStateOf(if (useScrapedPreload) "__SCRAPED__" else "ALL_ACTIVE") }
    var selectedListName by remember { mutableStateOf(if (useScrapedPreload) "Selected Scraped Stores" else "All Active Contacts") }
    var listDropdownExpanded by remember { mutableStateOf(false) }

    var batchName by remember {
        mutableStateOf(if (useScrapedPreload) "Scraped Store Split Outreach" else "Split Outreach Batch")
    }
    var subject by remember { mutableStateOf("Quick idea for {{store_name}}") }
    var subjectB by remember { mutableStateOf("") }
    var bodyTemplate by remember { mutableStateOf(StorePersonalizer.DEFAULT_BODY_TEMPLATE) }
    var ctaText by remember { mutableStateOf(StorePersonalizer.DEFAULT_CTA_TEXT) }
    var intervalSeconds by remember { mutableLongStateOf(defaultIntervalSec.coerceIn(5L, 300L)) }

    var step by remember { mutableIntStateOf(1) } // 1 = Configure Split, 2 = Distribution & Message Preview
    var showConfirmDialog by remember { mutableStateOf(false) }
    var previewIndex by remember { mutableIntStateOf(0) }
    var expandedSenderId by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val geminiService = remember { GeminiAiService() }
    val aiPreviewByEmail = remember { mutableStateMapOf<String, PersonalizedStoreEmailOutcome>() }
    var isGeneratingAiPreview by remember { mutableStateOf(false) }

    val targetContacts = remember(selectedListId, contacts, preloadedScrapedContacts) {
        when (selectedListId) {
            "__SCRAPED__" -> preloadedScrapedContacts.orEmpty()
            "ALL_ACTIVE" -> contacts
            else -> contacts.filter { it.listId == selectedListId }
        }
    }
    val sendableCount = remember(targetContacts) {
        targetContacts.distinctBy { it.id.ifBlank { it.email.trim().lowercase() } }.count { it.canReceiveEmail }
    }
    val suppressedCount = remember(targetContacts) {
        val unique = targetContacts.distinctBy { it.id.ifBlank { it.email.trim().lowercase() } }
        unique.size - unique.count { it.canReceiveEmail }
    }

    val senderCountStrings = remember(connectedAccounts) {
        mutableStateMapOf<String, String>().apply {
            val even = SplitSendPlanner.buildEvenCounts(sendableCount, connectedAccounts, workspaceDailyQuota)
            connectedAccounts.forEachIndexed { idx, acct ->
                val v = if (connectedAccounts.size > 1 && idx == connectedAccounts.lastIndex) {
                    "0"
                } else {
                    (even[acct.id] ?: 0).toString()
                }
                put(acct.id, v)
            }
        }
    }
    var remainderAccountId by remember(connectedAccounts) {
        mutableStateOf(connectedAccounts.lastOrNull()?.id.orEmpty())
    }

    val senderInputs = connectedAccounts.map { acct ->
        val isRest = acct.id == remainderAccountId
        val parsed = senderCountStrings[acct.id]?.trim()?.toIntOrNull() ?: 0
        SenderSplitInput(
            account = acct,
            requestedCount = if (isRest) 0 else parsed,
            takeRemainder = isRest
        )
    }

    val validation = remember(targetContacts, senderInputs, workspaceDailyQuota) {
        SplitSendPlanner.validateAndPartition(
            contacts = targetContacts,
            senderInputs = senderInputs,
            workspaceDailyQuota = workspaceDailyQuota
        )
    }

    val headerBrush = remember(isDark) { blueHeaderGradientBrush(isDark) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(headerBrush)
                ) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            titleContentColor = Color.White,
                            navigationIconContentColor = Color.White
                        ),
                        title = {
                            Text(
                                text = if (step == 1) "Split Send Across Gmail" else "Preview Distribution",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White
                            )
                        },
                        navigationIcon = {
                            FrostedCircleIconButton(
                                onClick = { if (step == 2) step = 1 else onDismiss() },
                                contentDescription = if (step == 2) "Back to split setup" else "Close split send",
                                modifier = Modifier.testTag("split_send_close_btn")
                            ) {
                                Icon(
                                    if (step == 2) Icons.AutoMirrored.Outlined.ArrowBack else Icons.Outlined.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(innerPadding)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (step == 1) {
                        OutlinedTextField(
                            value = batchName,
                            onValueChange = { batchName = it },
                            label = { Text("Split Batch Name *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("split_batch_name_input")
                        )

                        ExposedDropdownMenuBox(
                            expanded = listDropdownExpanded,
                            onExpandedChange = { listDropdownExpanded = it }
                        ) {
                            OutlinedTextField(
                                value = "$selectedListName ($sendableCount active)",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Target Stores / Contacts") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = listDropdownExpanded) },
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                    .fillMaxWidth()
                                    .testTag("split_list_dropdown")
                            )
                            ExposedDropdownMenu(
                                expanded = listDropdownExpanded,
                                onDismissRequest = { listDropdownExpanded = false }
                            ) {
                                if (useScrapedPreload) {
                                    DropdownMenuItem(
                                        text = { Text("Selected Scraped Stores (${preloadedScrapedContacts?.size ?: 0})") },
                                        onClick = {
                                            selectedListId = "__SCRAPED__"
                                            selectedListName = "Selected Scraped Stores"
                                            listDropdownExpanded = false
                                        }
                                    )
                                }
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

                        if (suppressedCount > 0) {
                            HelpHintBanner("$suppressedCount opted-out / suppressed contact(s) are automatically excluded and will never be emailed.")
                        }

                        SaaSCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Gmail Sender Split ($sendableCount stores)",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        Text(
                                            text = "Assign exact counts per sender and optionally pick one for the remainder.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (connectedAccounts.isNotEmpty()) {
                                        TextButton(
                                            onClick = {
                                                val even = SplitSendPlanner.buildEvenCounts(sendableCount, connectedAccounts, workspaceDailyQuota)
                                                connectedAccounts.forEach { acct ->
                                                    senderCountStrings[acct.id] = (even[acct.id] ?: 0).toString()
                                                }
                                                remainderAccountId = connectedAccounts.lastOrNull()?.id.orEmpty()
                                            },
                                            modifier = Modifier.height(48.dp).testTag("split_even_btn")
                                        ) {
                                            Text("Even Split")
                                        }
                                    }
                                }

                                if (connectedAccounts.isEmpty()) {
                                    ErrorBannerCard("No connected Gmail accounts available. Connect at least one Gmail sender first.")
                                } else {
                                    connectedAccounts.forEach { acct ->
                                        val isRest = acct.id == remainderAccountId
                                        val quotaLeft = SplitSendPlanner.remainingQuota(acct, workspaceDailyQuota)
                                        val resolvedCount = validation.allocations.firstOrNull { it.account.id == acct.id }?.assignedCount ?: 0

                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isRest) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = acct.email,
                                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "Remaining daily limit: $quotaLeft/${minOf(acct.dailyLimit, workspaceDailyQuota)}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    OutlinedTextField(
                                                        value = if (isRest) resolvedCount.toString() else senderCountStrings[acct.id].orEmpty(),
                                                        onValueChange = { raw ->
                                                            if (!isRest) {
                                                                senderCountStrings[acct.id] = raw.filter { it.isDigit() }.take(5)
                                                            }
                                                        },
                                                        enabled = !isRest,
                                                        singleLine = true,
                                                        label = { Text(if (isRest) "Rest" else "Count") },
                                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                        modifier = Modifier
                                                            .width(96.dp)
                                                            .testTag("split_sender_count_${acct.id}")
                                                    )
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    RadioButton(
                                                        selected = isRest,
                                                        onClick = {
                                                            remainderAccountId = if (isRest) "" else acct.id
                                                        },
                                                        modifier = Modifier.testTag("split_sender_rest_${acct.id}")
                                                    )
                                                    Text(
                                                        text = if (isRest) "Gets remainder ($resolvedCount store(s))" else "Use remainder for this sender",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = if (isRest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Assigned: ${validation.totalAssigned} / ${validation.totalSendable}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        StatusPill(
                                            text = if (validation.isValid) "Exact Match" else "Needs Adjustment",
                                            containerColor = if (validation.isValid) EmeraldContainerLight else CobaltContainerLight,
                                            contentColor = if (validation.isValid) EmeraldOnContainerLight else CobaltOnContainerLight
                                        )
                                    }
                                    validation.errors.forEach { err ->
                                        ErrorBannerCard(err)
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = subject,
                            onValueChange = { subject = it },
                            label = { Text("Email Subject A *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("split_subject_input")
                        )
                        OutlinedTextField(
                            value = subjectB,
                            onValueChange = { subjectB = it },
                            label = { Text("Email Subject B (Optional A/B)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StorePersonalizer.AVAILABLE_TOKENS.forEach { token ->
                                AssistChip(
                                    onClick = { bodyTemplate = "$bodyTemplate $token" },
                                    label = { Text(token) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = bodyTemplate,
                            onValueChange = { bodyTemplate = it },
                            label = { Text("Personalized Message Template *") },
                            supportingText = { Text("Each store receives content tailored to its detected issue, error, growth blocker & opportunity.") },
                            minLines = 4,
                            maxLines = 8,
                            modifier = Modifier.fillMaxWidth().testTag("split_body_input")
                        )
                        OutlinedTextField(
                            value = ctaText,
                            onValueChange = { ctaText = it },
                            label = { Text("Call to Action (appended to every email)") },
                            minLines = 2,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(5L, 15L, 30L, 60L, 120L).forEach { sec ->
                                FilterChip(
                                    selected = intervalSeconds == sec,
                                    onClick = { intervalSeconds = sec },
                                    label = { Text("${sec}s delay") }
                                )
                            }
                        }

                        Button(
                            enabled = validation.isValid && batchName.isNotBlank() && subject.isNotBlank() && bodyTemplate.isNotBlank(),
                            onClick = {
                                previewIndex = 0
                                step = 2
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("split_review_preview_btn")
                        ) {
                            Text("Preview Distribution & Messages")
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    } else {
                        // Step 2: Distribution & Personalized Preview
                        HelpHintBanner("Review exactly which stores each Gmail sender will receive. No email is sent until you confirm.")

                        val activeAllocations = validation.allocations.filter { it.assignedCount > 0 }
                        activeAllocations.forEach { alloc ->
                            val isExpanded = expandedSenderId == alloc.account.id
                            SaaSCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = alloc.account.email,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${alloc.assignedCount} store(s) · quota left today: ${alloc.remainingQuotaToday}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = {
                                            expandedSenderId = if (isExpanded) null else alloc.account.id
                                        }) {
                                            Icon(
                                                if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                                contentDescription = "Toggle assigned stores list"
                                            )
                                        }
                                    }
                                    if (isExpanded) {
                                        HorizontalDivider()
                                        alloc.assignedContacts.forEachIndexed { idx, c ->
                                            Text(
                                                text = "${idx + 1}. ${c.company.ifBlank { c.fullName }} (${c.email})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        val sample = alloc.assignedContacts.take(3).joinToString(", ") {
                                            it.company.ifBlank { it.email }
                                        }
                                        val extra = (alloc.assignedContacts.size - 3).coerceAtLeast(0)
                                        Text(
                                            text = "Stores: $sample${if (extra > 0) " +$extra more" else ""}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        val flatPairs = activeAllocations.flatMap { alloc ->
                            alloc.assignedContacts.map { alloc.account.email to it }
                        }
                        if (flatPairs.isNotEmpty()) {
                            val safeIdx = previewIndex.coerceIn(0, flatPairs.lastIndex)
                            val (senderEmail, sampleContact) = flatPairs[safeIdx]
                            val aiOutcome = aiPreviewByEmail[sampleContact.email]
                            val renderedSubject = aiOutcome?.subject ?: StorePersonalizer.renderTemplate(subject, sampleContact, scrapeRows)
                            val renderedBody = aiOutcome?.body ?: StorePersonalizer.composeFullPreviewBody(
                                bodyTemplate = bodyTemplate,
                                ctaText = ctaText,
                                contact = sampleContact,
                                scrapeRows = scrapeRows,
                                unsubscribeFooterEnabled = unsubscribeFooterEnabled,
                                unsubscribeFooterText = unsubscribeFooterText
                            )
                            SaaSCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Personalized Preview (${safeIdx + 1}/${flatPairs.size})",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Row {
                                            IconButton(onClick = {
                                                previewIndex = if (safeIdx == 0) flatPairs.lastIndex else safeIdx - 1
                                            }) {
                                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Previous store")
                                            }
                                            IconButton(onClick = {
                                                previewIndex = (safeIdx + 1) % flatPairs.size
                                            }) {
                                                Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = "Next store")
                                            }
                                        }
                                    }
                                    Text("From: $senderEmail → To: ${sampleContact.email}", style = MaterialTheme.typography.labelSmall)
                                    Text(
                                        text = "Subject: $renderedSubject",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    if (aiOutcome != null) {
                                        Text(
                                            text = if (aiOutcome.usedGemini) {
                                                "Tailored via Gemini AI (${aiOutcome.modelUsed})"
                                            } else {
                                                aiOutcome.fallbackReason ?: "Tailored via Local Store Personalizer"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    HorizontalDivider()
                                    Text(
                                        text = renderedBody,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                isGeneratingAiPreview = true
                                                scope.launch {
                                                    val res = geminiService.personalizeStoreMessage(
                                                        contact = sampleContact,
                                                        scrapeRows = scrapeRows,
                                                        baseSubject = subject,
                                                        baseBodyTemplate = bodyTemplate,
                                                        ctaText = ctaText,
                                                        unsubscribeFooterEnabled = unsubscribeFooterEnabled,
                                                        unsubscribeFooterText = unsubscribeFooterText
                                                    )
                                                    aiPreviewByEmail[sampleContact.email] = res
                                                    isGeneratingAiPreview = false
                                                }
                                            },
                                            enabled = !isGeneratingAiPreview,
                                            modifier = Modifier.height(48.dp).testTag("split_ai_personalize_btn")
                                        ) {
                                            if (isGeneratingAiPreview) {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (isGeneratingAiPreview) "Personalizing..." else "AI Personalize Store")
                                        }
                                        if (aiOutcome != null) {
                                            TextButton(
                                                onClick = { aiPreviewByEmail.remove(sampleContact.email) },
                                                modifier = Modifier.height(48.dp)
                                            ) {
                                                Text("Reset")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { step = 1 },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text("Edit Split")
                            }
                            Button(
                                onClick = { showConfirmDialog = true },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("split_confirm_open_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Confirm & Send")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConfirmDialog) {
        val activeAllocations = validation.allocations.filter { it.assignedCount > 0 }
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text("Confirm Split Campaign Send?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("You are about to queue ${validation.totalSendable} personalized email(s) across ${activeAllocations.size} Gmail sender(s):")
                    activeAllocations.forEach { alloc ->
                        Text(
                            text = "• ${alloc.account.email}: ${alloc.assignedCount} store(s)",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                        )
                    }
                    if (validation.excludedSuppressedCount > 0) {
                        Text(
                            text = "${validation.excludedSuppressedCount} opted-out/suppressed contact(s) are excluded.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Each sender runs independently with its own daily limit and ${intervalSeconds}s delay. Disconnecting a sender pauses only that slice with zero double-sends.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        onConfirmLaunch(
                            SplitSendLaunchRequest(
                                batchName = batchName.trim(),
                                subject = subject.trim(),
                                subjectB = subjectB.trim(),
                                bodyTemplate = bodyTemplate.trim(),
                                ctaText = ctaText.trim().ifBlank { StorePersonalizer.DEFAULT_CTA_TEXT },
                                intervalSeconds = intervalSeconds,
                                listId = selectedListId,
                                listName = selectedListName,
                                allocations = activeAllocations,
                                excludedSuppressedCount = validation.excludedSuppressedCount,
                                sourceContacts = targetContacts
                            )
                        )
                    },
                    modifier = Modifier.testTag("split_final_confirm_btn")
                ) {
                    Text("Send Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) { Text("Cancel") }
            }
        )
    }
}
