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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.example.data.model.UiState
import com.example.data.model.UserSettings
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.LoadingStateBox
import com.example.ui.components.SaaSCard
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.FilterChip
import androidx.compose.ui.platform.LocalContext
import com.example.BuildConfig
import com.example.ui.components.HelpHintBanner
import com.example.ui.theme.ThemeMode
import com.example.ui.components.SectionHeader

@Composable
fun SettingsScreen(
    settingsState: UiState<UserSettings?>,
    userDisplayName: String,
    userEmail: String,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onSelectThemeMode: (ThemeMode) -> Unit = {},
    onSaveSettings: (UserSettings) -> Unit,
    onSignOut: () -> Unit,
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val loaded = (settingsState as? UiState.Success)?.data

    var displayName by remember { mutableStateOf(userDisplayName) }
    var dailyQuota by remember { mutableStateOf("200") }
    var defaultInterval by remember { mutableStateOf("15") }
    var footerEnabled by remember { mutableStateOf(true) }
    var footerText by remember { mutableStateOf("If you prefer not to receive future emails, simply reply with UNSUBSCRIBE.") }
    var notifyStart by remember { mutableStateOf(true) }
    var notifyComplete by remember { mutableStateOf(true) }
    var notifyError by remember { mutableStateOf(true) }
    var notifyAuth by remember { mutableStateOf(true) }
    var activeInfoPage by remember { mutableStateOf<PublicInfoPage?>(null) }

    activeInfoPage?.let { page ->
        PublicInfoScreen(
            initialPage = page,
            onClose = { activeInfoPage = null }
        )
        return
    }

    LaunchedEffect(loaded) {
        if (loaded != null) {
            displayName = loaded.displayName
            dailyQuota = loaded.dailySendQuota.toString()
            defaultInterval = loaded.defaultSendIntervalSec.toString()
            footerEnabled = loaded.unsubscribeFooterEnabled
            footerText = loaded.unsubscribeFooterText
            notifyStart = loaded.notifyCampaignStart
            notifyComplete = loaded.notifyCampaignComplete
            notifyError = loaded.notifyCampaignError
            notifyAuth = loaded.notifyGmailAuth
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "Workspace Settings",
                subtitle = "Account profile, sending quotas, and compliance defaults"
            )
        }

        item {
            SaaSCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Appearance",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = "Switch between System, Dark Obsidian, or Light mode.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { onSelectThemeMode(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("settings_theme_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        when (settingsState) {
            is UiState.Loading -> item { LoadingStateBox("Loading settings...") }
            is UiState.Error -> item { ErrorBannerCard(settingsState.message) }
            is UiState.Success -> {
                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Account & Sending Limits",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "Signed in as ${userEmail.ifBlank { loaded?.email.orEmpty() }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = displayName,
                                onValueChange = { displayName = it },
                                label = { Text("Sender Display Name") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_display_name_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = dailyQuota,
                                    onValueChange = { v -> dailyQuota = v.filter { it.isDigit() } },
                                    label = { Text("Daily Quota (1–5000)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = defaultInterval,
                                    onValueChange = { v -> defaultInterval = v.filter { it.isDigit() } },
                                    label = { Text("Default Delay (sec)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Compliance Unsubscribe Footer",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Automatically append opt-out instructions to campaign emails",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = footerEnabled,
                                    onCheckedChange = { footerEnabled = it }
                                )
                            }
                            if (footerEnabled) {
                                OutlinedTextField(
                                    value = footerText,
                                    onValueChange = { footerText = it },
                                    label = { Text("Unsubscribe Footer Text") },
                                    minLines = 2,
                                    maxLines = 4,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Notification Preferences",
                                style = MaterialTheme.typography.titleMedium
                            )
                            SettingsToggleRow("Campaign Started", notifyStart) { notifyStart = it }
                            SettingsToggleRow("Campaign Completed", notifyComplete) { notifyComplete = it }
                            SettingsToggleRow("Campaign Errors & Limits", notifyError) { notifyError = it }
                            SettingsToggleRow("Gmail OAuth Expiration Alerts", notifyAuth) { notifyAuth = it }
                        }
                    }
                }

                item {
                    Button(
                        onClick = {
                            val base = loaded ?: UserSettings(
                                userId = "",
                                displayName = userDisplayName,
                                email = userEmail
                            )
                            val updated = base.copy(
                                displayName = displayName.trim().ifBlank { userDisplayName },
                                email = base.email.ifBlank { userEmail },
                                dailySendQuota = (dailyQuota.toLongOrNull() ?: 200L).coerceIn(1L, 5000L),
                                defaultSendIntervalSec = (defaultInterval.toLongOrNull() ?: 15L).coerceIn(3L, 3600L),
                                unsubscribeFooterEnabled = footerEnabled,
                                unsubscribeFooterText = footerText.trim(),
                                notifyCampaignStart = notifyStart,
                                notifyCampaignComplete = notifyComplete,
                                notifyCampaignError = notifyError,
                                notifyGmailAuth = notifyAuth
                            )
                            onSaveSettings(updated)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("settings_save_button")
                    ) {
                        Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Workspace Settings")
                    }
                }

                item {
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("settings_sign_out_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign Out", color = MaterialTheme.colorScheme.error)
                    }
                }

                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Updates & Backup",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "Installed version: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            val intent = Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://emailscoutier.web.app/download")
                                            )
                                            context.startActivity(intent)
                                        } catch (_: Exception) {
                                            onNotify("Open https://emailscoutier.web.app/download in your browser.")
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("settings_check_updates_btn")
                                ) {
                                    Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Check Updates")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val backupJson = """
                                            {
                                              "app": "EmailScoutier",
                                              "version": "${BuildConfig.VERSION_NAME}",
                                              "versionCode": ${BuildConfig.VERSION_CODE},
                                              "displayName": "${displayName.replace("\"", "\\\"")}",
                                              "dailySendQuota": ${(dailyQuota.toLongOrNull() ?: 200L).coerceIn(1L, 5000L)},
                                              "defaultSendIntervalSec": ${(defaultInterval.toLongOrNull() ?: 15L).coerceIn(3L, 3600L)},
                                              "unsubscribeFooterEnabled": $footerEnabled,
                                              "unsubscribeFooterText": "${footerText.replace("\"", "\\\"").replace("\n", "\\n")}",
                                              "themeMode": "${themeMode.name}",
                                              "notifyCampaignStart": $notifyStart,
                                              "notifyCampaignComplete": $notifyComplete,
                                              "notifyCampaignError": $notifyError,
                                              "notifyGmailAuth": $notifyAuth
                                            }
                                        """.trimIndent()
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/json"
                                            putExtra(Intent.EXTRA_SUBJECT, "EmailScoutier Settings Backup")
                                            putExtra(Intent.EXTRA_TEXT, backupJson)
                                        }
                                        context.startActivity(Intent.createChooser(share, "Export settings backup"))
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("settings_backup_export_btn")
                                ) {
                                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Export Backup")
                                }
                            }
                            HelpHintBanner(text = "Backups exclude OAuth tokens and passwords for your security.")
                        }
                    }
                }

                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "About & Legal",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                TextButton(
                                    onClick = { activeInfoPage = PublicInfoPage.HOME },
                                    modifier = Modifier.testTag("settings_link_overview")
                                ) {
                                    Text("Overview")
                                }
                                TextButton(
                                    onClick = { activeInfoPage = PublicInfoPage.PRIVACY },
                                    modifier = Modifier.testTag("settings_link_privacy")
                                ) {
                                    Text("Privacy Policy")
                                }
                                TextButton(
                                    onClick = { activeInfoPage = PublicInfoPage.TERMS },
                                    modifier = Modifier.testTag("settings_link_terms")
                                ) {
                                    Text("Terms")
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
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
