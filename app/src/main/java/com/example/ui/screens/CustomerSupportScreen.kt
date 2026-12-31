package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.MarkChatRead
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AdminRequest
import com.example.data.model.AdminRequestStatus
import com.example.data.model.AdminRequestType
import com.example.data.model.AssistantConfig
import com.example.data.model.SupportMessage
import com.example.data.model.SupportMessageCategory
import com.example.data.model.SupportMessageStatus
import com.example.data.model.SupportValidation
import com.example.data.model.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.HelpHintBanner
import com.example.ui.components.LoadingStateBox
import com.example.ui.components.SaaSCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatTimestampShort
import com.example.ui.theme.AmberContainerLight
import com.example.ui.theme.AmberOnContainerLight
import com.example.ui.theme.CobaltContainerLight
import com.example.ui.theme.CobaltOnContainerLight
import com.example.ui.theme.CrimsonContainerLight
import com.example.ui.theme.CrimsonOnContainerLight
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldOnContainerLight

enum class CustomerSupportTab(val label: String) {
    FAQS("FAQs & Help"),
    MESSAGES("Support Messages"),
    REQUESTS("Admin Requests")
}

@Composable
fun CustomerSupportScreen(
    assistantConfigState: UiState<AssistantConfig>,
    supportMessagesState: UiState<List<SupportMessage>>,
    adminRequestsState: UiState<List<AdminRequest>>,
    isSubmittingSupport: Boolean,
    supportFeedback: Pair<Boolean, String>?,
    isSubmittingAdminRequest: Boolean,
    adminRequestFeedback: Pair<Boolean, String>?,
    onSubmitSupportMessage: (category: SupportMessageCategory, subject: String, message: String) -> Unit,
    onSubmitAdminRequest: (type: AdminRequestType, title: String, details: String) -> Unit,
    onClearSupportFeedback: () -> Unit,
    onClearAdminRequestFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf(CustomerSupportTab.FAQS) }
    var expandedFaqIndex by remember { mutableStateOf<Int?>(0) }

    // Support Message form state
    var msgCategory by remember { mutableStateOf(SupportMessageCategory.GENERAL) }
    var msgSubject by remember { mutableStateOf("") }
    var msgBody by remember { mutableStateOf("") }
    var msgLocalError by remember { mutableStateOf<String?>(null) }

    // Admin Request form state
    var reqType by remember { mutableStateOf(AdminRequestType.PREMIUM_HELP) }
    var reqTitle by remember { mutableStateOf("") }
    var reqDetails by remember { mutableStateOf("") }
    var reqLocalError by remember { mutableStateOf<String?>(null) }

    val config = remember(assistantConfigState) {
        when (assistantConfigState) {
            is UiState.Success -> SupportValidation.resolveEffectiveConfig(assistantConfigState.data)
            else -> AssistantConfig.DEFAULT
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "Customer Assistant & Support",
                subtitle = "FAQs, direct support messages, and admin requests"
            )
        }

        // Assistant Welcome Card driven by appSettings/assistant
        item {
            SaaSCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SupportAgent,
                                contentDescription = config.assistantName,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                            Text(
                                text = config.assistantName,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        StatusPill(
                            text = if (config.enabled) "Online" else "Maintenance",
                            containerColor = if (config.enabled) EmeraldContainerLight else AmberContainerLight,
                            contentColor = if (config.enabled) EmeraldOnContainerLight else AmberOnContainerLight
                        )
                    }

                    Text(
                        text = config.greeting,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Outlined.Email,
                                contentDescription = "Support email",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = config.supportEmail,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = "Support hours",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = config.supportHours,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (!config.enabled) {
                        HelpHintBanner("Live customer assistant submissions are temporarily paused by your administrator. You can still browse FAQs and check existing tickets.")
                    }
                }
            }
        }

        // Section Switch Tabs
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CustomerSupportTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(tab.label) },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("support_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (activeTab) {
            CustomerSupportTab.FAQS -> {
                items(
                    items = config.faqs.mapIndexed { idx, faq -> idx to faq },
                    key = { (idx, faq) -> "${idx}_${faq.question}" }
                ) { (idx, faq) ->
                    val expanded = expandedFaqIndex == idx
                    SaaSCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedFaqIndex = if (expanded) null else idx }
                            .testTag("support_faq_$idx")
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.HelpOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = faq.question,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Icon(
                                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = if (expanded) "Collapse answer" else "Expand answer"
                                )
                            }
                            AnimatedVisibility(visible = expanded) {
                                Column {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    HorizontalDivider()
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = faq.answer,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { activeTab = CustomerSupportTab.MESSAGES },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("support_cta_message_btn")
                        ) {
                            Text("Message Support")
                        }
                        OutlinedButton(
                            onClick = { activeTab = CustomerSupportTab.REQUESTS },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("support_cta_request_btn")
                        ) {
                            Text("Admin Request")
                        }
                    }
                }
            }

            CustomerSupportTab.MESSAGES -> {
                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Send Support Message",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SupportMessageCategory.entries.forEach { cat ->
                                    FilterChip(
                                        selected = msgCategory == cat,
                                        onClick = {
                                            msgCategory = cat
                                            onClearSupportFeedback()
                                        },
                                        label = { Text(cat.label) },
                                        modifier = Modifier.height(48.dp)
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = msgSubject,
                                onValueChange = {
                                    msgSubject = it
                                    msgLocalError = null
                                    onClearSupportFeedback()
                                },
                                label = { Text("Subject *") },
                                placeholder = { Text("e.g., Question about Gmail modify permission") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("support_msg_subject_input")
                            )
                            OutlinedTextField(
                                value = msgBody,
                                onValueChange = {
                                    msgBody = it
                                    msgLocalError = null
                                    onClearSupportFeedback()
                                },
                                label = { Text("How can we help? *") },
                                placeholder = { Text("Include any steps or error details...") },
                                minLines = 3,
                                maxLines = 6,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("support_msg_body_input")
                            )

                            msgLocalError?.let { ErrorBannerCard(it) }
                            supportFeedback?.let { (ok, text) ->
                                if (ok) {
                                    Surface(
                                        color = EmeraldContainerLight,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = text,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = EmeraldOnContainerLight,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                } else {
                                    ErrorBannerCard(text)
                                }
                            }

                            Button(
                                onClick = {
                                    val err = SupportValidation.validateSupportMessage(msgSubject, msgBody)
                                    if (err != null) {
                                        msgLocalError = err
                                    } else {
                                        onSubmitSupportMessage(msgCategory, msgSubject.trim(), msgBody.trim())
                                        msgSubject = ""
                                        msgBody = ""
                                    }
                                },
                                enabled = config.enabled && !isSubmittingSupport,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("support_msg_submit_btn")
                            ) {
                                if (isSubmittingSupport) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isSubmittingSupport) "Sending..." else "Send Support Message")
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Your Previous Support Messages",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                when (supportMessagesState) {
                    is UiState.Loading -> item { LoadingStateBox("Loading support messages...") }
                    is UiState.Error -> item { ErrorBannerCard(supportMessagesState.message) }
                    is UiState.Success -> {
                        val msgs = supportMessagesState.data
                        if (msgs.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    title = "No support messages yet",
                                    description = "When you send a message above, admin replies and status updates will appear here.",
                                    icon = Icons.Outlined.MarkChatRead
                                )
                            }
                        } else {
                            items(msgs, key = { it.id }) { itemMsg ->
                                SupportMessageCard(itemMsg)
                            }
                        }
                    }
                }
            }

            CustomerSupportTab.REQUESTS -> {
                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Submit an Admin Request",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "Request redeem code assistance, account verification review, or new feature suggestions. Only an administrator can approve or update requests.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AdminRequestType.entries.forEach { t ->
                                    FilterChip(
                                        selected = reqType == t,
                                        onClick = {
                                            reqType = t
                                            onClearAdminRequestFeedback()
                                        },
                                        label = { Text(t.label) },
                                        modifier = Modifier.height(48.dp)
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = reqTitle,
                                onValueChange = {
                                    reqTitle = it
                                    reqLocalError = null
                                    onClearAdminRequestFeedback()
                                },
                                label = { Text("Request Title *") },
                                placeholder = { Text("e.g., Redeem code assistance or Account check") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_req_title_input")
                            )
                            OutlinedTextField(
                                value = reqDetails,
                                onValueChange = {
                                    reqDetails = it
                                    reqLocalError = null
                                    onClearAdminRequestFeedback()
                                },
                                label = { Text("Details *") },
                                placeholder = { Text("Explain what you need help with...") },
                                minLines = 3,
                                maxLines = 6,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_req_details_input")
                            )

                            reqLocalError?.let { ErrorBannerCard(it) }
                            adminRequestFeedback?.let { (ok, text) ->
                                if (ok) {
                                    Surface(
                                        color = EmeraldContainerLight,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = text,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = EmeraldOnContainerLight,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                } else {
                                    ErrorBannerCard(text)
                                }
                            }

                            Button(
                                onClick = {
                                    val err = SupportValidation.validateAdminRequest(reqTitle, reqDetails)
                                    if (err != null) {
                                        reqLocalError = err
                                    } else {
                                        onSubmitAdminRequest(reqType, reqTitle.trim(), reqDetails.trim())
                                        reqTitle = ""
                                        reqDetails = ""
                                    }
                                },
                                enabled = config.enabled && !isSubmittingAdminRequest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("admin_req_submit_btn")
                            ) {
                                if (isSubmittingAdminRequest) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isSubmittingAdminRequest) "Submitting..." else "Submit Admin Request")
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Your Requests & Status",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                when (adminRequestsState) {
                    is UiState.Loading -> item { LoadingStateBox("Loading your requests...") }
                    is UiState.Error -> item { ErrorBannerCard(adminRequestsState.message) }
                    is UiState.Success -> {
                        val list = adminRequestsState.data
                        if (list.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    title = "No admin requests yet",
                                    description = "Submit a request above and track its review status here.",
                                    icon = Icons.Outlined.AdminPanelSettings
                                )
                            }
                        } else {
                            items(list, key = { it.id }) { req ->
                                AdminRequestCard(req)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportMessageCard(msg: SupportMessage) {
    val (bg, fg) = when (msg.messageStatus) {
        SupportMessageStatus.OPEN -> CobaltContainerLight to CobaltOnContainerLight
        SupportMessageStatus.IN_PROGRESS -> AmberContainerLight to AmberOnContainerLight
        SupportMessageStatus.REPLIED -> EmeraldContainerLight to EmeraldOnContainerLight
        SupportMessageStatus.RESOLVED -> EmeraldContainerLight to EmeraldOnContainerLight
    }
    SaaSCard(modifier = Modifier.fillMaxWidth().testTag("support_msg_card_${msg.id}")) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = msg.subject,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                StatusPill(text = msg.messageStatus.label, containerColor = bg, contentColor = fg)
            }
            Text(
                text = "${msg.messageCategory.label} · ${formatTimestampShort(msg.createdAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = msg.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (msg.adminReply.isNotBlank()) {
                HorizontalDivider()
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Admin Reply",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = msg.adminReply,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminRequestCard(req: AdminRequest) {
    val (bg, fg) = when (req.statusEnum) {
        AdminRequestStatus.PENDING -> CobaltContainerLight to CobaltOnContainerLight
        AdminRequestStatus.IN_REVIEW -> AmberContainerLight to AmberOnContainerLight
        AdminRequestStatus.APPROVED, AdminRequestStatus.COMPLETED -> EmeraldContainerLight to EmeraldOnContainerLight
        AdminRequestStatus.REJECTED -> CrimsonContainerLight to CrimsonOnContainerLight
    }
    SaaSCard(modifier = Modifier.fillMaxWidth().testTag("admin_req_card_${req.id}")) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = req.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                StatusPill(text = req.statusEnum.label, containerColor = bg, contentColor = fg)
            }
            Text(
                text = "${req.typeEnum.label} · ${formatTimestampShort(req.createdAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = req.details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (req.adminNote.isNotBlank()) {
                HorizontalDivider()
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Admin Note",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = req.adminNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}
