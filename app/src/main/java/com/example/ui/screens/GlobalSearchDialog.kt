package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Campaign
import com.example.data.model.Contact
import com.example.data.model.GmailAccount
import com.example.data.remote.InboxThreadItem
import com.example.search.GlobalSearchCategory
import com.example.search.GlobalSearchEngine
import com.example.search.GlobalSearchResult
import com.example.search.GlobalSearchTarget
import com.example.search.HelpTopic
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FrostedCircleIconButton
import com.example.ui.components.SaaSCard
import com.example.ui.components.StatusPill
import com.example.ui.components.blueHeaderGradientBrush
import com.example.ui.theme.CobaltContainerLight
import com.example.ui.theme.CobaltOnContainerLight
import com.example.ui.theme.LocalIsDarkTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchDialog(
    contacts: List<Contact>,
    campaigns: List<Campaign>,
    gmailAccounts: List<GmailAccount>,
    inboxThreads: List<InboxThreadItem>,
    onSelectTarget: (GlobalSearchTarget) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(GlobalSearchCategory.ALL) }
    var openHelpTopic by remember { mutableStateOf<HelpTopic?>(null) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val allResults = remember(query, contacts, campaigns, gmailAccounts, inboxThreads) {
        GlobalSearchEngine.search(
            query = query,
            contacts = contacts,
            campaigns = campaigns,
            gmailAccounts = gmailAccounts,
            inboxThreads = inboxThreads
        )
    }

    val filteredResults = remember(allResults, selectedCategory) {
        if (selectedCategory == GlobalSearchCategory.ALL) allResults
        else allResults.filter { it.category == selectedCategory }
    }

    val grouped = remember(filteredResults) {
        val order = GlobalSearchCategory.entries.filter { it != GlobalSearchCategory.ALL }
        order.mapNotNull { cat ->
            val items = filteredResults.filter { it.category == cat }
            if (items.isEmpty()) null else cat to items
        }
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
                                text = if (query.isBlank()) "Search Everything" else "Search Results (${filteredResults.size})",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        navigationIcon = {
                            FrostedCircleIconButton(
                                onClick = onDismiss,
                                contentDescription = "Close global search",
                                modifier = Modifier.testTag("global_search_close_btn")
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(20.dp))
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
                Column(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Search contacts, campaigns, Gmail, inbox, settings, help...") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search") },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(
                                        onClick = { query = "" },
                                        modifier = Modifier.testTag("global_search_clear_btn")
                                    ) {
                                        Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                filteredResults.firstOrNull()?.let { first ->
                                    if (first.target is GlobalSearchTarget.OpenHelpTopic) {
                                        openHelpTopic = first.target.topic
                                    } else {
                                        onSelectTarget(first.target)
                                        onDismiss()
                                    }
                                }
                            }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp)
                                .focusRequester(focusRequester)
                                .testTag("global_search_input")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlobalSearchCategory.entries.forEach { cat ->
                            val count = if (cat == GlobalSearchCategory.ALL) allResults.size
                            else allResults.count { it.category == cat }
                            if (cat == GlobalSearchCategory.ALL || count > 0 || selectedCategory == cat) {
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(if (cat == GlobalSearchCategory.ALL) "All ($count)" else "${cat.label} ($count)") },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("global_search_cat_${cat.name.lowercase()}")
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = true, enter = fadeIn(), exit = fadeOut()) {
                        if (grouped.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                EmptyStateCard(
                                    title = "No matching results",
                                    description = if (query.isBlank()) {
                                        "Try searching for a contact email, campaign name, Gmail sender, inbox subject, setting, or help topic."
                                    } else {
                                        "No contacts, campaigns, Gmail accounts, inbox threads, settings, features, or help topics match \"$query\"."
                                    },
                                    icon = Icons.Outlined.Search
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (query.isBlank()) {
                                    item {
                                        Text(
                                            text = "Quick Jump & Suggestions",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(bottom = 2.dp)
                                        )
                                    }
                                }
                                grouped.forEach { (category, catItems) ->
                                    item(key = "hdr_${category.name}") {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                                        ) {
                                            Icon(
                                                imageVector = categoryIcon(category),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "${category.label} (${catItems.size})",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    items(catItems, key = { it.id }) { item ->
                                        GlobalSearchResultCard(
                                            result = item,
                                            onClick = {
                                                if (item.target is GlobalSearchTarget.OpenHelpTopic) {
                                                    openHelpTopic = item.target.topic
                                                } else {
                                                    onSelectTarget(item.target)
                                                    onDismiss()
                                                }
                                            }
                                        )
                                    }
                                }
                                item { Spacer(modifier = Modifier.height(16.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }

    openHelpTopic?.let { topic ->
        AlertDialog(
            onDismissRequest = { openHelpTopic = null },
            title = { Text(topic.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = topic.summary,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = topic.body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { openHelpTopic = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun GlobalSearchResultCard(
    result: GlobalSearchResult,
    onClick: () -> Unit
) {
    SaaSCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("global_search_result_${result.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = categoryIcon(result.category),
                contentDescription = result.category.label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (result.subtitle.isNotBlank()) {
                    Text(
                        text = result.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (result.badge.isNotBlank()) {
                StatusPill(
                    text = result.badge,
                    containerColor = CobaltContainerLight,
                    contentColor = CobaltOnContainerLight
                )
            }
        }
    }
}

private fun categoryIcon(category: GlobalSearchCategory): ImageVector = when (category) {
    GlobalSearchCategory.ALL -> Icons.Outlined.Search
    GlobalSearchCategory.FEATURES -> Icons.Outlined.Widgets
    GlobalSearchCategory.CONTACTS -> Icons.Outlined.Contacts
    GlobalSearchCategory.CAMPAIGNS -> Icons.Outlined.Campaign
    GlobalSearchCategory.GMAIL_ACCOUNTS -> Icons.Outlined.AlternateEmail
    GlobalSearchCategory.INBOX -> Icons.Outlined.Inbox
    GlobalSearchCategory.SETTINGS -> Icons.Outlined.Settings
    GlobalSearchCategory.HELP -> Icons.AutoMirrored.Outlined.HelpOutline
}
