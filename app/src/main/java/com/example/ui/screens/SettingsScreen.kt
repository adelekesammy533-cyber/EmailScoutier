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
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.ui.platform.LocalContext
import com.example.BuildConfig
import com.example.data.model.PremiumEntitlement
import com.example.ui.components.HelpHintBanner
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberContainerLight
import com.example.ui.theme.AmberOnContainerLight
import com.example.ui.theme.CobaltContainerLight
import com.example.ui.theme.CobaltOnContainerLight
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldOnContainerLight
import com.example.ui.theme.ThemeMode
import com.example.ui.components.SectionHeader
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    settingsState: UiState<UserSettings?>,
    userDisplayName: String,
    userEmail: String,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onSelectThemeMode: (ThemeMode) -> Unit = {},
    onSaveSettings: (UserSettings) -> Unit,
    onSignOut: () -> Unit,
    onClearLocalData: () -> Unit = {},
    onNotify: (String) -> Unit = {},
    premiumEntitlementState: UiState<PremiumEntitlement?> = UiState.Success(null),
    isRedeemingCode: Boolean = false,
    redeemFeedback: Pair<Boolean, String>? = null,
    onRedeemCode: (String) -> Unit = {},
    onClearRedeemFeedback: () -> Unit = {},
    onEditProfile: () -> Unit = {},
    isEmailVerified: Boolean = true,
    isPhoneVerified: Boolean = false,
    isEmailVerificationPending: Boolean = false,
    isPhoneVerificationPending: Boolean = false,
    onVerifyEmail: () -> Unit = {},
    onVerifyPhone: () -> Unit = {},
    onOpenSupport: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val loaded = (settingsState as? UiState.Success)?.data
    val entitlement = (premiumEntitlementState as? UiState.Success)?.data
    val isPremiumActive = entitlement?.isCurrentlyActive() == true

    var displayName by remember { mutableStateOf(userDisplayName) }
    var dailyQuota by remember { mutableStateOf("200") }
    var defaultInterval by remember { mutableStateOf("15") }
    var footerEnabled by remember { mutableStateOf(true) }
    var footerText by remember { mutableStateOf("If you prefer not to receive future emails, simply reply with UNSUBSCRIBE.") }
    var notifyStart by remember { mutableStateOf(true) }
    var notifyComplete by remember { mutableStateOf(true) }
    var notifyError by remember { mutableStateOf(true) }
    var notifyAuth by remember { mutableStateOf(true) }
    var redeemCodeInput by remember { mutableStateOf("") }
    var activeInfoPage by remember { mutableStateOf<PublicInfoPage?>(null) }
    var showClearLocalDialog by remember { mutableStateOf(false) }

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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        com.example.ui.components.UserAvatar(
                            avatarType = loaded?.avatarType.orEmpty(),
                            avatarValue = loaded?.avatarValue.orEmpty(),
                            fullName = loaded?.displayName?.ifBlank { userDisplayName } ?: userDisplayName,
                            email = userEmail,
                            size = 58.dp,
                            borderWidth = 2.dp
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = loaded?.displayName?.ifBlank { userDisplayName } ?: userDisplayName,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val roleText = loaded?.businessRole.orEmpty()
                            if (roleText.isNotBlank()) {
                                Text(
                                    text = roleText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            val location = listOf(loaded?.city.orEmpty(), loaded?.country.orEmpty())
                                .filter { it.isNotBlank() }
                                .joinToString(", ")
                            if (location.isNotBlank() || !loaded?.phoneNumber.isNullOrBlank()) {
                                Text(
                                    text = listOf(location, loaded?.phoneNumber.orEmpty())
                                        .filter { it.isNotBlank() }
                                        .joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!loaded?.website.isNullOrBlank()) {
                                Text(
                                    text = loaded?.website.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onEditProfile,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_edit_profile_button")
                        ) {
                            Text("Edit Profile")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = when {
                                isEmailVerified -> "Email Verified"
                                isEmailVerificationPending -> "Email Pending — Verify"
                                else -> "Email Unverified"
                            },
                            containerColor = if (isEmailVerified) EmeraldContainerLight else AmberContainerLight,
                            contentColor = if (isEmailVerified) EmeraldOnContainerLight else AmberOnContainerLight
                        )
                        StatusPill(
                            text = when {
                                isPhoneVerified -> "Phone Verified"
                                isPhoneVerificationPending -> "Phone Pending — Verify"
                                else -> "Phone Unverified"
                            },
                            containerColor = if (isPhoneVerified) EmeraldContainerLight else AmberContainerLight,
                            contentColor = if (isPhoneVerified) EmeraldOnContainerLight else AmberOnContainerLight
                        )
                    }

                    if (!isEmailVerified || !isPhoneVerified) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!isEmailVerified) {
                                OutlinedButton(
                                    onClick = onVerifyEmail,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("settings_verify_email_btn")
                                ) {
                                    Text("Verify Email")
                                }
                            }
                            if (!isPhoneVerified) {
                                OutlinedButton(
                                    onClick = onVerifyPhone,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("settings_verify_phone_btn")
                                ) {
                                    Text("Verify Phone")
                                }
                            }
                        }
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WorkspacePremium,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Premium & Redeem Code",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        StatusPill(
                            text = if (isPremiumActive) entitlement?.tier.orEmpty().ifBlank { "PRO" } else "FREE",
                            containerColor = if (isPremiumActive) EmeraldContainerLight else CobaltContainerLight,
                            contentColor = if (isPremiumActive) EmeraldOnContainerLight else CobaltOnContainerLight
                        )
                    }

                    if (isPremiumActive) {
                        val exp = entitlement?.expiresAtEpochMs
                        val expiryText = if (exp != null && exp > 0L) {
                            val fmt = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
                            "Active until ${fmt.format(Date(exp))}"
                        } else {
                            "Active — no expiry date"
                        }
                        Text(
                            text = expiryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = "Enter an access code to unlock premium features. Codes are verified securely against Firestore.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = redeemCodeInput,
                            onValueChange = {
                                redeemCodeInput = it.uppercase(Locale.ROOT)
                                if (redeemFeedback != null) onClearRedeemFeedback()
                            },
                            label = { Text("Redeem Code") },
                            placeholder = { Text("Enter code") },
                            singleLine = true,
                            enabled = !isRedeemingCode,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_redeem_code_input")
                        )
                        Button(
                            onClick = { onRedeemCode(redeemCodeInput) },
                            enabled = redeemCodeInput.trim().length >= 6 && !isRedeemingCode,
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("settings_redeem_code_button")
                        ) {
                            if (isRedeemingCode) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Redeem,
                                    contentDescription = "Redeem code",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Redeem")
                            }
                        }
                    }

                    if (redeemFeedback != null) {
                        val (ok, msg) = redeemFeedback
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("settings_redeem_feedback")
                        )
                    }

                    HelpHintBanner(
                        text = "Codes are hashed with SHA-256 and checked for expiry, max uses, and single redemption per account."
                    )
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
                                text = "Local Data & Cache",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "Clear locally displayed contacts, campaigns, activity/history, and app cache on this device. You will stay logged in and your account and cloud data remain intact.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = { showClearLocalDialog = true },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_clear_local_data_button")
                            ) {
                                Icon(
                                    Icons.Outlined.DeleteSweep,
                                    contentDescription = "Clear or reset local data",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Clear / Reset data", color = MaterialTheme.colorScheme.error)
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
                                        val backupJson = JSONObject().apply {
                                            put("app", "EmailScoutier")
                                            put("version", BuildConfig.VERSION_NAME)
                                            put("versionCode", BuildConfig.VERSION_CODE)
                                            put("displayName", displayName.trim())
                                            put("dailySendQuota", (dailyQuota.toLongOrNull() ?: 200L).coerceIn(1L, 5000L))
                                            put("defaultSendIntervalSec", (defaultInterval.toLongOrNull() ?: 15L).coerceIn(3L, 3600L))
                                            put("unsubscribeFooterEnabled", footerEnabled)
                                            put("unsubscribeFooterText", footerText.trim())
                                            put("themeMode", themeMode.name)
                                            put("notifyCampaignStart", notifyStart)
                                            put("notifyCampaignComplete", notifyComplete)
                                            put("notifyCampaignError", notifyError)
                                            put("notifyGmailAuth", notifyAuth)
                                        }.toString(2)
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/json"
                                            putExtra(Intent.EXTRA_SUBJECT, "EmailScoutier Settings Backup")
                                            putExtra(Intent.EXTRA_TEXT, backupJson)
                                        }
                                        try {
                                            context.startActivity(Intent.createChooser(share, "Export settings backup"))
                                        } catch (_: Exception) {
                                            onNotify("No app available to export settings backup.")
                                        }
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
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = onOpenSupport,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_open_support_btn")
                            ) {
                                Icon(Icons.Outlined.SupportAgent, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Customer Assistant & Support")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearLocalDialog) {
        AlertDialog(
            onDismissRequest = { showClearLocalDialog = false },
            title = { Text("Clear / Reset local data?") },
            text = {
                Text(
                    "This clears local contacts, campaigns, activity/history, scraper results, and app cache on this device. You will stay logged in, and your account and cloud/Firestore data will not be deleted."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearLocalDialog = false
                        onClearLocalData()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_clear_local_data_button")
                ) {
                    Text("Clear Local Data")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearLocalDialog = false }) {
                    Text("Cancel")
                }
            }
        )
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
