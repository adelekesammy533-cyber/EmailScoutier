package com.example.ui.navigation

import android.accounts.AccountManager
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.auth.signOut
import com.example.data.local.DashboardHistoryPrefs
import com.example.data.local.HistoryClearState
import com.example.data.model.Campaign
import com.example.data.model.Contact
import com.example.data.model.ContactSource
import com.example.data.model.ContactStatus
import com.example.data.model.UiState
import com.example.data.remote.GmailApiClient
import com.example.data.remote.GmailOAuthManager
import com.example.data.remote.InboxThreadItem
import com.example.scraper.BulkEmailScraper
import com.example.scraper.DomainScrapeRow
import com.example.scraper.DomainScrapeStatus
import com.example.search.GlobalSearchTarget
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.example.ui.screens.AgentOperatorCallbacks
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.BulkScraperScreen
import com.example.ui.screens.CampaignsScreen
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.CsvImportScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.GlobalSearchDialog
import com.example.ui.screens.GmailAccountsScreen
import com.example.ui.screens.GmailInboxScreen
import com.example.profile.ProfileValidator
import com.example.ui.components.FrostedCircleIconButton
import com.example.ui.components.UserAvatar
import com.example.ui.components.blueHeaderGradientBrush
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.ProfileEditDialog
import com.example.ui.screens.CustomerSupportScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplitSendDialog
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.EmailScoutierViewModel
import com.example.worker.CampaignProTools
import com.example.worker.OperatorClearTarget
import com.example.worker.OperatorExportType
import com.example.worker.OperatorScreenTarget
import kotlinx.coroutines.launch
import java.util.Locale

enum class AppDestination(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val showInMobileBottomBar: Boolean
) {
    DASHBOARD("Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard, true),
    CAMPAIGNS("Campaigns", Icons.Filled.Campaign, Icons.Outlined.Campaign, true),
    CONTACTS("Contacts", Icons.Filled.Contacts, Icons.Outlined.Contacts, true),
    IMPORT_CSV("Import CSV", Icons.Filled.UploadFile, Icons.Outlined.UploadFile, false),
    EMAIL_SCRAPER("Email Scraper", Icons.Filled.TravelExplore, Icons.Outlined.TravelExplore, false),
    GMAIL_ACCOUNTS("Gmail", Icons.Filled.Mail, Icons.Outlined.MailOutline, false),
    GMAIL_INBOX("Inbox", Icons.Filled.Inbox, Icons.Outlined.Inbox, false),
    AI_ASSISTANT("AI Assistant", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, false),
    ANALYTICS("Analytics", Icons.Filled.Analytics, Icons.Outlined.Analytics, true),
    NOTIFICATIONS("Notifications", Icons.Filled.Notifications, Icons.Outlined.NotificationsNone, false),
    CUSTOMER_SUPPORT("Help & Support", Icons.Filled.SupportAgent, Icons.Outlined.SupportAgent, false),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, true)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppShell(
    viewModel: EmailScoutierViewModel,
    userId: String,
    userDisplayName: String,
    userEmail: String,
    authEmailVerified: Boolean = true,
    authPhoneNumber: String = "",
    hasPendingEmailVerification: Boolean = false,
    hasPendingPhoneVerification: Boolean = false,
    pendingBannerDismissed: Boolean = false,
    onDismissPendingBanner: () -> Unit = {},
    onEmailVerifiedInSettings: () -> Unit = {},
    onPhoneVerifiedInSettings: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    var currentDestination by remember { mutableStateOf(AppDestination.DASHBOARD) }
    var selectedCampaignId by remember { mutableStateOf<String?>(null) }
    var createCampaignRequested by remember { mutableStateOf(false) }
    var profileMenuExpanded by remember { mutableStateOf(false) }
    var railExpanded by remember { mutableStateOf(false) }

    val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
    val gmailAccountsState by viewModel.gmailAccountsState.collectAsStateWithLifecycle()
    val contactListsState by viewModel.contactListsState.collectAsStateWithLifecycle()
    val contactsState by viewModel.contactsState.collectAsStateWithLifecycle()
    val campaignsState by viewModel.campaignsState.collectAsStateWithLifecycle()
    val notificationsState by viewModel.notificationsState.collectAsStateWithLifecycle()
    val selectedCampaignLogsState by viewModel.selectedCampaignLogsState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val pendingGmailIntent by viewModel.pendingGmailConsentIntent.collectAsStateWithLifecycle()
    val pendingAccountPicker by viewModel.pendingAccountPicker.collectAsStateWithLifecycle()
    val isAuthorizingGmail by viewModel.isAuthorizingGmail.collectAsStateWithLifecycle()
    val isSendingDirectEmail by viewModel.isSendingDirectEmail.collectAsStateWithLifecycle()
    val directEmailFeedback by viewModel.directEmailFeedback.collectAsStateWithLifecycle()
    val csvWizard by viewModel.csvWizard.collectAsStateWithLifecycle()
    val bulkScraperState by viewModel.bulkScraper.collectAsStateWithLifecycle()
    val premiumEntitlementState by viewModel.premiumEntitlementState.collectAsStateWithLifecycle()
    val isRedeemingCode by viewModel.isRedeemingCode.collectAsStateWithLifecycle()
    val redeemFeedback by viewModel.redeemFeedback.collectAsStateWithLifecycle()
    val isSavingProfile by viewModel.isSavingProfile.collectAsStateWithLifecycle()
    val profileSaveError by viewModel.profileSaveError.collectAsStateWithLifecycle()
    val assistantConfigState by viewModel.assistantConfigState.collectAsStateWithLifecycle()
    val supportMessagesState by viewModel.supportMessagesState.collectAsStateWithLifecycle()
    val adminRequestsState by viewModel.adminRequestsState.collectAsStateWithLifecycle()
    val isSubmittingSupport by viewModel.isSubmittingSupport.collectAsStateWithLifecycle()
    val supportSubmitFeedback by viewModel.supportSubmitFeedback.collectAsStateWithLifecycle()
    val isSubmittingAdminRequest by viewModel.isSubmittingAdminRequest.collectAsStateWithLifecycle()
    val adminRequestSubmitFeedback by viewModel.adminRequestSubmitFeedback.collectAsStateWithLifecycle()
    val isDarkTheme = LocalIsDarkTheme.current

    var syncedInboxUnreadCount by remember { mutableStateOf<Int?>(null) }
    var syncedReplyThreadsCount by remember { mutableStateOf<Int?>(null) }

    var showGlobalSearch by remember { mutableStateOf(false) }
    var showSplitSendDialog by remember { mutableStateOf(false) }
    var showProfileEditDialog by remember { mutableStateOf(false) }
    var showEmailVerifyDialog by remember { mutableStateOf(false) }
    var showPhoneVerifyDialog by remember { mutableStateOf(false) }
    var splitSendPreloadedContacts by remember { mutableStateOf<List<Contact>?>(null) }
    var pendingContactSearchQuery by remember { mutableStateOf("") }
    var pendingInboxThread by remember { mutableStateOf<InboxThreadItem?>(null) }
    var cachedInboxThreads by remember { mutableStateOf<List<InboxThreadItem>>(emptyList()) }

    val historyPrefs = remember(context) { DashboardHistoryPrefs(context.applicationContext) }
    val currentUid = remember(userId, userEmail) {
        userId.ifBlank { Firebase.auth.currentUser?.uid ?: userEmail }
    }
    val historyClearState by remember(historyPrefs, currentUid) {
        historyPrefs.observeHistoryClearState(currentUid)
    }.collectAsStateWithLifecycle(initialValue = HistoryClearState())
    val campaignCtas by remember(historyPrefs, currentUid) {
        historyPrefs.observeAllCampaignCtas(currentUid)
    }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val campaignSubjectBs by remember(historyPrefs, currentUid) {
        historyPrefs.observeAllCampaignSubjectBs(currentUid)
    }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val splitBatchMap by remember(historyPrefs, currentUid) {
        historyPrefs.observeSplitBatchMap(currentUid)
    }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val storedThemeMode by remember(historyPrefs) {
        historyPrefs.observeThemeMode()
    }.collectAsStateWithLifecycle(initialValue = "SYSTEM")
    val botAuditLog by remember(historyPrefs, currentUid) {
        historyPrefs.observeBotAuditLog(currentUid)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val themeMode = ThemeMode.fromStored(storedThemeMode)

    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val accountPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val chosenEmail = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            viewModel.handlePickedGoogleAccount(context, chosenEmail)
        } else {
            viewModel.handlePickedGoogleAccount(context, null)
        }
    }

    // Launch real Google OAuth consent flow when Identity.getAuthorizationClient requests resolution
    val gmailConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.handleGmailConsentResult(context, result.data)
        } else {
            viewModel.handleGmailConsentResult(context, null)
        }
    }

    LaunchedEffect(pendingAccountPicker) {
        if (!pendingAccountPicker) return@LaunchedEffect
        viewModel.consumeAccountPicker()
        try {
            accountPickerLauncher.launch(GmailOAuthManager.createAccountPickerIntent())
        } catch (_: ActivityNotFoundException) {
            viewModel.connectGmailAccount(context, targetEmail = null, rejectIfAlreadyConnected = true)
        }
    }

    LaunchedEffect(pendingGmailIntent) {
        val pi = pendingGmailIntent ?: return@LaunchedEffect
        viewModel.consumeGmailConsentIntent()
        gmailConsentLauncher.launch(IntentSenderRequest.Builder(pi).build())
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    LaunchedEffect(selectedCampaignId) {
        viewModel.selectCampaignForMonitoring(selectedCampaignId)
    }

    BackHandler(enabled = currentDestination != AppDestination.DASHBOARD && selectedCampaignId == null) {
        currentDestination = AppDestination.DASHBOARD
    }

    val notifications = (notificationsState as? UiState.Success)?.data.orEmpty()
    val unreadNotifCount = notifications.count { !it.read }
    val contactLists = (contactListsState as? UiState.Success)?.data.orEmpty()
    val gmailAccounts = (gmailAccountsState as? UiState.Success)?.data.orEmpty()

    val visibleContactsState = remember(contactsState, historyClearState.localResetAtMs) {
        when (val st = contactsState) {
            is UiState.Success -> UiState.Success(
                st.data.filter { historyClearState.isVisibleAfterLocalReset(it.createdAt?.toDate()?.time) }
            )
            else -> st
        }
    }
    val visibleCampaignsState = remember(campaignsState, historyClearState.localResetAtMs) {
        when (val st = campaignsState) {
            is UiState.Success -> UiState.Success(
                st.data.filter { historyClearState.isVisibleAfterLocalReset(it.createdAt?.toDate()?.time) }
            )
            else -> st
        }
    }

    val contacts = (visibleContactsState as? UiState.Success)?.data.orEmpty()
    val campaigns = (visibleCampaignsState as? UiState.Success)?.data.orEmpty()
    val defaultInterval = (settingsState as? UiState.Success)?.data?.defaultSendIntervalSec ?: 15L
    val currentSettings = (settingsState as? UiState.Success)?.data
    val unsubscribeFooterEnabled = currentSettings?.unsubscribeFooterEnabled ?: true
    val unsubscribeFooterText = currentSettings?.unsubscribeFooterText
        ?: "If you prefer not to receive future emails, simply reply with UNSUBSCRIBE."

    val navigateTo: (AppDestination) -> Unit = { dest ->
        if (dest != AppDestination.CAMPAIGNS) {
            selectedCampaignId = null
        }
        currentDestination = dest
    }

    LaunchedEffect(showGlobalSearch) {
        if (showGlobalSearch) {
            val localSentLogs = runCatching { viewModel.fetchAllSentCampaignLogs() }.getOrDefault(emptyList())
            if (localSentLogs.isNotEmpty()) {
                val namesById = campaigns.associate { it.id to it.name }
                val subjectsById = campaigns.associate { it.id to it.subject }
                val primarySender = gmailAccounts.firstOrNull { it.defaultAccount }?.email
                    ?: gmailAccounts.firstOrNull()?.email
                    ?: ""
                val mergedSent = GmailApiClient.mergeAndDedupeSentItems(
                    gmailThreads = emptyList(),
                    campaignLogs = localSentLogs,
                    campaignNamesById = namesById,
                    campaignSubjectsById = subjectsById,
                    accountEmail = primarySender
                )
                val existingKeys = cachedInboxThreads.map { it.latestMessageId.ifBlank { it.threadId } }.toSet()
                cachedInboxThreads = (cachedInboxThreads + mergedSent.filter {
                    it.latestMessageId.ifBlank { it.threadId } !in existingKeys
                }).sortedByDescending { it.timestampMs }
            }
        }
    }

    val performSignOut: () -> Unit = {
        signOut(credentialManager = credentialManager, scope = scope)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedLayout = maxWidth >= 840.dp

        val scaffoldContent: @Composable () -> Unit = {
            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    val headerBrush = remember(isDarkTheme) { blueHeaderGradientBrush(isDarkTheme) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(headerBrush)
                    ) {
                        TopAppBar(
                            windowInsets = WindowInsets.statusBars,
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent,
                                titleContentColor = Color.White,
                                navigationIconContentColor = Color.White,
                                actionIconContentColor = Color.White
                            ),
                            navigationIcon = {
                                FrostedCircleIconButton(
                                    onClick = {
                                        if (isExpandedLayout) {
                                            railExpanded = !railExpanded
                                        } else {
                                            scope.launch { drawerState.open() }
                                        }
                                    },
                                    contentDescription = "Open navigation menu",
                                    modifier = Modifier.testTag("topbar_menu_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.Menu,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 4.dp)
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_app_icon_emblem),
                                        contentDescription = "EmailScoutier logo",
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(7.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = currentDestination.title,
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            actions = {
                                FrostedCircleIconButton(
                                    onClick = { showGlobalSearch = true },
                                    contentDescription = "Search everything",
                                    modifier = Modifier.testTag("topbar_search_contacts_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                FrostedCircleIconButton(
                                    onClick = { navigateTo(AppDestination.NOTIFICATIONS) },
                                    contentDescription = "Notifications",
                                    modifier = Modifier.testTag("topbar_notifications_button")
                                ) {
                                    BadgedBox(
                                        badge = {
                                            if (unreadNotifCount > 0) {
                                                Badge {
                                                    Text(
                                                        text = if (unreadNotifCount > 99) "99+" else unreadNotifCount.toString()
                                                    )
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            Icons.Outlined.NotificationsNone,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Box {
                                    IconButton(
                                        onClick = { profileMenuExpanded = true },
                                        modifier = Modifier.testTag("topbar_profile_button")
                                    ) {
                                        UserAvatar(
                                            avatarType = currentSettings?.avatarType.orEmpty(),
                                            avatarValue = currentSettings?.avatarValue.orEmpty(),
                                            fullName = currentSettings?.displayName?.ifBlank { userDisplayName } ?: userDisplayName,
                                            email = userEmail,
                                            size = 34.dp,
                                            borderColor = Color.White.copy(alpha = 0.55f),
                                            borderWidth = 1.5.dp
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = profileMenuExpanded,
                                        onDismissRequest = { profileMenuExpanded = false }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                        ) {
                                            UserAvatar(
                                                avatarType = currentSettings?.avatarType.orEmpty(),
                                                avatarValue = currentSettings?.avatarValue.orEmpty(),
                                                fullName = currentSettings?.displayName?.ifBlank { userDisplayName } ?: userDisplayName,
                                                email = userEmail,
                                                size = 38.dp,
                                                borderWidth = 1.5.dp
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = currentSettings?.displayName?.ifBlank { userDisplayName } ?: userDisplayName.ifBlank { "Workspace User" },
                                                    style = MaterialTheme.typography.titleSmall
                                                )
                                                Text(
                                                    text = userEmail,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("Gmail Accounts") },
                                            leadingIcon = { Icon(Icons.Outlined.MailOutline, contentDescription = null) },
                                            onClick = {
                                                profileMenuExpanded = false
                                                navigateTo(AppDestination.GMAIL_ACCOUNTS)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Workspace Settings") },
                                            leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                                            onClick = {
                                                profileMenuExpanded = false
                                                navigateTo(AppDestination.SETTINGS)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Sign Out", color = MaterialTheme.colorScheme.error) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.AutoMirrored.Outlined.Logout,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            },
                                            onClick = {
                                                profileMenuExpanded = false
                                                performSignOut()
                                            }
                                        )
                                    }
                                }
                            }
                        )
                    }
                },
                bottomBar = {
                    if (!isExpandedLayout) {
                        Column {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            NavigationBar(
                                windowInsets = WindowInsets.navigationBars,
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp
                            ) {
                                AppDestination.entries.filter { it.showInMobileBottomBar }.forEach { dest ->
                                    val selected = currentDestination == dest
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTo(dest) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.title
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = dest.title,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier.testTag("bottom_nav_${dest.name}")
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isExpandedLayout) {
                        NavigationRail(
                            modifier = Modifier
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.surface)
                        ) {
                            AppDestination.entries.forEach { dest ->
                                val selected = currentDestination == dest
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTo(dest) },
                                    icon = {
                                        if (dest == AppDestination.NOTIFICATIONS && unreadNotifCount > 0) {
                                            BadgedBox(badge = { Badge { Text(unreadNotifCount.toString()) } }) {
                                                Icon(
                                                    if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = dest.title
                                                )
                                            }
                                        } else {
                                            Icon(
                                                if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.title
                                            )
                                        }
                                    },
                                    label = if (railExpanded) {
                                        { Text(dest.title, maxLines = 1) }
                                    } else null
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.background),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if ((hasPendingEmailVerification || hasPendingPhoneVerification) && !pendingBannerDismissed) {
                            val pendingLabel = when {
                                hasPendingEmailVerification && hasPendingPhoneVerification ->
                                    "Email and phone verification are still pending."
                                hasPendingEmailVerification ->
                                    "Email verification is still pending."
                                else ->
                                    "Phone verification is still pending."
                            }
                            Surface(
                                color = com.example.ui.theme.AmberContainerLight,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 1040.dp)
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag("pending_verification_banner"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pendingLabel,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = com.example.ui.theme.AmberOnContainerLight
                                        )
                                        Text(
                                            text = "Complete verification anytime in Settings.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = com.example.ui.theme.AmberOnContainerLight
                                        )
                                    }
                                    androidx.compose.material3.TextButton(
                                        onClick = { currentDestination = AppDestination.SETTINGS },
                                        modifier = Modifier.testTag("pending_banner_open_settings_btn")
                                    ) {
                                        Text("Settings", color = com.example.ui.theme.AmberOnContainerLight)
                                    }
                                    androidx.compose.material3.TextButton(
                                        onClick = onDismissPendingBanner,
                                        modifier = Modifier.testTag("pending_banner_dismiss_btn")
                                    ) {
                                        Text("Dismiss", color = com.example.ui.theme.AmberOnContainerLight)
                                    }
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .widthIn(max = 1040.dp)
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            AnimatedContent(
                                targetState = currentDestination,
                                transitionSpec = {
                                    fadeIn(animationSpec = tween(180)) togetherWith
                                        fadeOut(animationSpec = tween(140))
                                },
                                label = "destination_transition"
                            ) { destination ->
                                when (destination) {
                                    AppDestination.DASHBOARD -> DashboardScreen(
                                        contactsState = visibleContactsState,
                                        campaignsState = visibleCampaignsState,
                                        gmailAccountsState = gmailAccountsState,
                                        historyClearState = historyClearState,
                                        recentScrapeDomainsCount = bulkScraperState.totalCount,
                                        recentScrapeEmailsCount = bulkScraperState.uniqueEmailCount,
                                        syncedInboxUnreadCount = syncedInboxUnreadCount,
                                        syncedReplyThreadsCount = syncedReplyThreadsCount,
                                        onCreateCampaign = {
                                            createCampaignRequested = true
                                            navigateTo(AppDestination.CAMPAIGNS)
                                        },
                                        onOpenImportCsv = { navigateTo(AppDestination.IMPORT_CSV) },
                                        onOpenGmailAccounts = { navigateTo(AppDestination.GMAIL_ACCOUNTS) },
                                        onOpenInbox = { navigateTo(AppDestination.GMAIL_INBOX) },
                                        onOpenAssistant = { navigateTo(AppDestination.AI_ASSISTANT) },
                                        onOpenCampaignDetail = { cid ->
                                            selectedCampaignId = cid
                                            navigateTo(AppDestination.CAMPAIGNS)
                                        },
                                        onViewAllCampaigns = { navigateTo(AppDestination.CAMPAIGNS) },
                                        onClearRecentAnalysis = {
                                            scope.launch {
                                                historyPrefs.clearRecentAnalysis(currentUid)
                                                viewModel.clearScraperResults()
                                                viewModel.showMessage("Recent analysis cleared")
                                            }
                                        },
                                        onClearActivity = {
                                            scope.launch {
                                                historyPrefs.clearActivityHistory(currentUid)
                                                viewModel.showMessage("Recent activity cleared")
                                            }
                                        },
                                        onClearWorkspaceOverviewJobs = {
                                            scope.launch {
                                                historyPrefs.clearWorkspaceOverviewJobs(currentUid)
                                                viewModel.showMessage("Workspace Overview jobs cleared")
                                            }
                                        }
                                    )

                                    AppDestination.CAMPAIGNS -> CampaignsScreen(
                                        campaignsState = visibleCampaignsState,
                                        contactLists = contactLists,
                                        contacts = contacts,
                                        gmailAccounts = gmailAccounts,
                                        selectedCampaignId = selectedCampaignId,
                                        selectedCampaignLogsState = selectedCampaignLogsState,
                                        scrapeRows = bulkScraperState.rows,
                                        campaignCtas = campaignCtas,
                                        campaignSubjectBs = campaignSubjectBs,
                                        defaultIntervalSec = defaultInterval,
                                        unsubscribeFooterEnabled = unsubscribeFooterEnabled,
                                        unsubscribeFooterText = unsubscribeFooterText,
                                        onSelectCampaign = { selectedCampaignId = it },
                                        onSaveCampaign = { camp, isNew, launch, cta, subjectB ->
                                            viewModel.saveCampaign(context, camp, isNew, launch, cta, subjectB)
                                        },
                                        onStartOrResume = { viewModel.startOrResumeCampaign(context, it) },
                                        onPause = { viewModel.pauseCampaign(context, it) },
                                        onStop = { viewModel.stopCampaign(context, it) },
                                        onDuplicate = { viewModel.duplicateCampaign(it) },
                                        onDelete = { viewModel.deleteCampaign(context, it) },
                                        externalCreateRequest = createCampaignRequested,
                                        onConsumeExternalCreateRequest = { createCampaignRequested = false },
                                        splitBatchMap = splitBatchMap,
                                        onOpenSplitSend = {
                                            splitSendPreloadedContacts = null
                                            showSplitSendDialog = true
                                        },
                                        onRetryFailed = { viewModel.retryFailedCampaignContacts(context, it) }
                                    )

                                    AppDestination.GMAIL_ACCOUNTS -> GmailAccountsScreen(
                                        accountsState = gmailAccountsState,
                                        campaigns = campaigns,
                                        isAuthorizing = isAuthorizingGmail,
                                        isSendingEmail = isSendingDirectEmail,
                                        emailSendFeedback = directEmailFeedback,
                                        onConnectAnotherGmail = { viewModel.requestConnectAnotherGmail() },
                                        onReconnectGmail = { email -> viewModel.connectGmailAccount(context, email) },
                                        onVerifyAccount = { acct -> viewModel.verifyGmailAccount(context, acct) },
                                        onSetDefaultAccount = { acct -> viewModel.setDefaultGmailAccount(acct) },
                                        onUpdateDailyLimit = { acct, limit -> viewModel.updateGmailAccountDailyLimit(acct, limit) },
                                        onDisconnectAccount = { viewModel.disconnectGmailAccount(it) },
                                        onDeleteAccount = { viewModel.deleteGmailAccount(it) },
                                        onSendTestEmail = { sender, to, subj, body ->
                                            viewModel.sendDirectEmail(context, sender, to, subj, body)
                                        },
                                        onClearEmailFeedback = { viewModel.clearDirectEmailFeedback() }
                                    )

                                    AppDestination.GMAIL_INBOX -> GmailInboxScreen(
                                        accountsState = gmailAccountsState,
                                        campaigns = campaigns,
                                        onLoadSentCampaignLogs = { viewModel.fetchAllSentCampaignLogs() },
                                        onOpenGmailAccounts = { navigateTo(AppDestination.GMAIL_ACCOUNTS) },
                                        onReconnectGmail = { email -> viewModel.connectGmailAccount(context, email) },
                                        onRepliesStatsSynced = { unread, replies ->
                                            syncedInboxUnreadCount = unread
                                            syncedReplyThreadsCount = replies
                                        },
                                        onNotify = { viewModel.showMessage(it) },
                                        initialThreadToOpen = pendingInboxThread,
                                        onConsumeInitialThread = { pendingInboxThread = null },
                                        onThreadsLoaded = { loaded ->
                                            val existingKeys = cachedInboxThreads.map { it.latestMessageId.ifBlank { it.threadId } }.toSet()
                                            val merged = loaded + cachedInboxThreads.filter {
                                                it.latestMessageId.ifBlank { it.threadId } !in existingKeys
                                            }
                                            cachedInboxThreads = merged.distinctBy { it.latestMessageId.ifBlank { it.threadId } }
                                                .sortedByDescending { it.timestampMs }
                                                .take(200)
                                        },
                                        userId = currentUid
                                    )

                                    AppDestination.AI_ASSISTANT -> AiAssistantScreen(
                                        scrapeRows = bulkScraperState.rows,
                                        contacts = contacts,
                                        contactLists = contactLists,
                                        gmailAccounts = gmailAccounts,
                                        hasUnsubscribeFooter = unsubscribeFooterEnabled,
                                        unsubscribeFooterText = unsubscribeFooterText,
                                        syncedInboxUnreadCount = syncedInboxUnreadCount,
                                        syncedReplyThreadsCount = syncedReplyThreadsCount,
                                        auditLog = botAuditLog,
                                        operatorCallbacks = remember(context, currentUid, contacts, bulkScraperState.rows, notifications, defaultInterval, currentSettings) {
                                            AgentOperatorCallbacks(
                                                onNavigate = { target ->
                                                    val dest = when (target) {
                                                        OperatorScreenTarget.DASHBOARD -> AppDestination.DASHBOARD
                                                        OperatorScreenTarget.CAMPAIGNS -> AppDestination.CAMPAIGNS
                                                        OperatorScreenTarget.CONTACTS -> AppDestination.CONTACTS
                                                        OperatorScreenTarget.IMPORT_CSV -> AppDestination.IMPORT_CSV
                                                        OperatorScreenTarget.EMAIL_SCRAPER -> AppDestination.EMAIL_SCRAPER
                                                        OperatorScreenTarget.GMAIL_ACCOUNTS -> AppDestination.GMAIL_ACCOUNTS
                                                        OperatorScreenTarget.GMAIL_INBOX -> AppDestination.GMAIL_INBOX
                                                        OperatorScreenTarget.ANALYTICS -> AppDestination.ANALYTICS
                                                        OperatorScreenTarget.NOTIFICATIONS -> AppDestination.NOTIFICATIONS
                                                        OperatorScreenTarget.SETTINGS -> AppDestination.SETTINGS
                                                    }
                                                    navigateTo(dest)
                                                },
                                                onExecuteScoutPlan = { plan ->
                                                    plan.selectedAccountIds.forEachIndexed { idx, acctId ->
                                                        val acctEmail = plan.selectedAccountEmails.getOrNull(idx).orEmpty()
                                                        val labelPrefix = if (plan.selectedAccountIds.size > 1) {
                                                            "Scout ${plan.effectiveTotal} (${acctEmail.substringBefore('@')})"
                                                        } else {
                                                            "Scout ${plan.effectiveTotal} Outreach"
                                                        }
                                                        val camp = Campaign(
                                                            name = "$labelPrefix · ${plan.perAccountLimit}/acct",
                                                            subject = plan.subject,
                                                            bodyTemplate = plan.bodyTemplate,
                                                            listId = plan.listId,
                                                            listName = plan.listName,
                                                            senderAccountId = acctId,
                                                            senderEmail = acctEmail,
                                                            intervalSeconds = defaultInterval,
                                                            scheduledAtEpochMs = plan.scheduledAtEpochMs
                                                        )
                                                        viewModel.saveCampaign(
                                                            context = context,
                                                            campaign = camp,
                                                            isNew = true,
                                                            launchImmediately = plan.launchImmediately,
                                                            ctaText = plan.ctaText
                                                        )
                                                    }
                                                    navigateTo(AppDestination.CAMPAIGNS)
                                                },
                                                onStartScraper = { domainsText, autoStart ->
                                                    viewModel.updateScraperInput(domainsText)
                                                    navigateTo(AppDestination.EMAIL_SCRAPER)
                                                    if (autoStart) {
                                                        viewModel.startBulkScrape()
                                                    }
                                                },
                                                onClearHistory = { target ->
                                                    scope.launch {
                                                        when (target) {
                                                            OperatorClearTarget.RECENT_ANALYSIS -> {
                                                                historyPrefs.clearRecentAnalysis(currentUid)
                                                                viewModel.clearScraperResults()
                                                                viewModel.showMessage("Recent analysis cleared")
                                                            }
                                                            OperatorClearTarget.ACTIVITY -> {
                                                                historyPrefs.clearActivityHistory(currentUid)
                                                                viewModel.showMessage("Recent activity cleared")
                                                            }
                                                            OperatorClearTarget.NOTIFICATIONS -> {
                                                                viewModel.clearAllNotifications(notifications)
                                                            }
                                                        }
                                                    }
                                                },
                                                onExportData = { exportType ->
                                                    val (subject, mime, payload) = when (exportType) {
                                                        OperatorExportType.CONTACTS_CSV -> Triple(
                                                            "EmailScoutier Contacts CSV",
                                                            "text/csv",
                                                            CampaignProTools.buildContactsCsv(contacts)
                                                        )
                                                        OperatorExportType.SCRAPER_CSV -> Triple(
                                                            "EmailScoutier Scraper Results CSV",
                                                            "text/csv",
                                                            BulkEmailScraper.buildCsvExport(bulkScraperState.rows)
                                                        )
                                                        OperatorExportType.SETTINGS_BACKUP -> {
                                                            val s = currentSettings
                                                            val backup = org.json.JSONObject().apply {
                                                                put("app", "EmailScoutier")
                                                                put("version", com.example.BuildConfig.VERSION_NAME)
                                                                put("themeMode", themeMode.name)
                                                                put("dailyQuota", s?.dailySendQuota ?: 200L)
                                                                put("intervalSec", s?.defaultSendIntervalSec ?: 15L)
                                                                put("unsubscribeFooterEnabled", s?.unsubscribeFooterEnabled ?: true)
                                                                put("unsubscribeFooterText", s?.unsubscribeFooterText.orEmpty())
                                                            }.toString(2)
                                                            Triple("EmailScoutier Settings Backup", "application/json", backup)
                                                        }
                                                    }
                                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                        type = mime
                                                        putExtra(Intent.EXTRA_SUBJECT, subject)
                                                        putExtra(Intent.EXTRA_TEXT, payload)
                                                    }
                                                    runCatching {
                                                        context.startActivity(Intent.createChooser(sendIntent, subject))
                                                    }.onFailure {
                                                        viewModel.showMessage("No app available to share export.")
                                                    }
                                                },
                                                onOpenUpdateUrl = { url ->
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                                    }.onFailure {
                                                        viewModel.showMessage("No browser available to open update page.")
                                                    }
                                                },
                                                onRecordAudit = { action, summary, status ->
                                                    scope.launch {
                                                        historyPrefs.appendBotAudit(currentUid, action, summary, status)
                                                    }
                                                },
                                                onClearAuditLog = {
                                                    scope.launch {
                                                        historyPrefs.clearBotAuditLog(currentUid)
                                                    }
                                                }
                                            )
                                        },
                                        onNotify = { viewModel.showMessage(it) }
                                    )

                                    AppDestination.CONTACTS -> ContactsScreen(
                                        contactsState = visibleContactsState,
                                        contactLists = contactLists,
                                        onSaveContact = { contact, isNew -> viewModel.saveContact(contact, isNew) },
                                        onDeleteContacts = { viewModel.deleteContacts(it) },
                                        onBulkUpdateStatus = { ids, st -> viewModel.bulkUpdateContactStatus(ids, st) },
                                        onCreateList = { n, d -> viewModel.createContactList(n, d) },
                                        onDeleteList = { viewModel.deleteContactList(it) },
                                        onOpenImportCsv = { navigateTo(AppDestination.IMPORT_CSV) },
                                        onOpenEmailScraper = { navigateTo(AppDestination.EMAIL_SCRAPER) },
                                        initialSearchQuery = pendingContactSearchQuery,
                                        onConsumeInitialSearchQuery = { pendingContactSearchQuery = "" }
                                    )

                                    AppDestination.IMPORT_CSV -> CsvImportScreen(
                                        wizardState = csvWizard,
                                        contactLists = contactLists,
                                        onPickCsvUri = { uri -> viewModel.loadCsvFile(context, uri) },
                                        onMapColumn = { idx, field -> viewModel.updateCsvColumnMapping(idx, field) },
                                        onSelectTargetList = { id, name -> viewModel.setCsvTargetList(id, name) },
                                        onCreateListInline = { name -> viewModel.createContactList(name, "Created from CSV import") },
                                        onGeneratePreview = { viewModel.generateCsvPreview() },
                                        onConfirmImport = { viewModel.confirmCsvImport() },
                                        onResetWizard = { viewModel.resetCsvWizard() },
                                        onNavigateToContacts = { navigateTo(AppDestination.CONTACTS) }
                                    )

                                    AppDestination.EMAIL_SCRAPER -> BulkScraperScreen(
                                        state = bulkScraperState,
                                        contactLists = contactLists,
                                        onInputChange = { viewModel.updateScraperInput(it) },
                                        onToggleContactPages = { viewModel.setScraperCheckContactPages(it) },
                                        onStartScan = { viewModel.startBulkScrape() },
                                        onPauseScan = { viewModel.pauseBulkScrape() },
                                        onResumeScan = { viewModel.resumeBulkScrape() },
                                        onStopScan = { viewModel.stopBulkScrape() },
                                        onRetryRow = { viewModel.retryScraperRow(it) },
                                        onRemoveRow = { viewModel.removeScraperRow(it) },
                                        onClearResults = { viewModel.clearScraperResults() },
                                        onToggleEmailSelection = { rowId, email -> viewModel.toggleScraperEmailSelection(rowId, email) },
                                        onSelectAllEmails = { viewModel.selectAllScraperEmails() },
                                        onImportSelected = { listId, listName, tags ->
                                            viewModel.importSelectedScrapedEmails(listId, listName, tags)
                                        },
                                        onSplitSendScraped = {
                                            val preloaded = buildContactsFromScrapedRows(bulkScraperState.rows, currentUid)
                                            if (preloaded.isEmpty()) {
                                                viewModel.showMessage("Select at least one scraped email before starting Split Send.")
                                            } else {
                                                splitSendPreloadedContacts = preloaded
                                                showSplitSendDialog = true
                                            }
                                        },
                                        onNotify = { viewModel.showMessage(it) }
                                    )

                                    AppDestination.ANALYTICS -> AnalyticsScreen(
                                        campaignsState = visibleCampaignsState,
                                        gmailAccountsState = gmailAccountsState
                                    )

                                    AppDestination.NOTIFICATIONS -> NotificationsScreen(
                                        notificationsState = notificationsState,
                                        onMarkRead = { viewModel.markNotificationRead(it) },
                                        onMarkAllRead = { viewModel.markAllNotificationsRead(it) },
                                        onDeleteNotification = { viewModel.deleteNotification(it) },
                                        onClearAll = { viewModel.clearAllNotifications(it) },
                                        onOpenCampaign = { cid ->
                                            selectedCampaignId = cid
                                            navigateTo(AppDestination.CAMPAIGNS)
                                        }
                                    )

                                    AppDestination.SETTINGS -> SettingsScreen(
                                        settingsState = settingsState,
                                        userDisplayName = userDisplayName,
                                        userEmail = userEmail,
                                        themeMode = themeMode,
                                        onSelectThemeMode = { mode ->
                                            scope.launch { historyPrefs.saveThemeMode(mode.name) }
                                        },
                                        onSaveSettings = { viewModel.updateSettings(it) },
                                        onSignOut = performSignOut,
                                        onClearLocalData = {
                                            viewModel.clearLocalWorkspaceData(context) {
                                                selectedCampaignId = null
                                                syncedInboxUnreadCount = null
                                                syncedReplyThreadsCount = null
                                                cachedInboxThreads = emptyList()
                                                pendingInboxThread = null
                                                pendingContactSearchQuery = ""
                                            }
                                        },
                                        onNotify = { viewModel.showMessage(it) },
                                        premiumEntitlementState = premiumEntitlementState,
                                        isRedeemingCode = isRedeemingCode,
                                        redeemFeedback = redeemFeedback,
                                        onRedeemCode = { code -> viewModel.redeemCode(code) },
                                        onClearRedeemFeedback = { viewModel.clearRedeemFeedback() },
                                        onEditProfile = {
                                            viewModel.clearProfileSaveError()
                                            showProfileEditDialog = true
                                        },
                                        isEmailVerified = authEmailVerified || currentSettings?.emailVerified == true,
                                        isPhoneVerified = run {
                                            val savedE164 = com.example.auth.VerificationSupport.combineToE164(
                                                "",
                                                currentSettings?.phoneNumber.orEmpty()
                                            ).ifBlank {
                                                val (dial, local) = com.example.auth.VerificationSupport.splitE164(
                                                    currentSettings?.phoneNumber,
                                                    currentSettings?.country
                                                )
                                                com.example.auth.VerificationSupport.combineToE164(dial.dialCode, local)
                                            }
                                            val authE164 = com.example.auth.VerificationSupport.combineToE164("", authPhoneNumber)
                                            val storedE164 = com.example.auth.VerificationSupport.combineToE164(
                                                "",
                                                currentSettings?.phoneVerifiedNumber.orEmpty()
                                            )
                                            val matchesAuth = authE164.isNotBlank() &&
                                                com.example.auth.VerificationSupport.isValidE164(authE164) &&
                                                (savedE164.isBlank() || authE164 == savedE164)
                                            val matchesStored = currentSettings?.phoneVerified == true &&
                                                storedE164.isNotBlank() &&
                                                (savedE164.isBlank() || storedE164 == savedE164)
                                            matchesAuth || matchesStored
                                        },
                                        isEmailVerificationPending = hasPendingEmailVerification,
                                        isPhoneVerificationPending = hasPendingPhoneVerification,
                                        onVerifyEmail = { showEmailVerifyDialog = true },
                                        onVerifyPhone = { showPhoneVerifyDialog = true },
                                        onOpenSupport = { navigateTo(AppDestination.CUSTOMER_SUPPORT) }
                                    )

                                    AppDestination.CUSTOMER_SUPPORT -> CustomerSupportScreen(
                                        assistantConfigState = assistantConfigState,
                                        supportMessagesState = supportMessagesState,
                                        adminRequestsState = adminRequestsState,
                                        isSubmittingSupport = isSubmittingSupport,
                                        supportFeedback = supportSubmitFeedback,
                                        isSubmittingAdminRequest = isSubmittingAdminRequest,
                                        adminRequestFeedback = adminRequestSubmitFeedback,
                                        onSubmitSupportMessage = { category, subject, message ->
                                            viewModel.submitSupportMessage(category, subject, message)
                                        },
                                        onSubmitAdminRequest = { type, title, details ->
                                            viewModel.submitAdminRequest(type, title, details)
                                        },
                                        onClearSupportFeedback = { viewModel.clearSupportFeedback() },
                                        onClearAdminRequestFeedback = { viewModel.clearAdminRequestFeedback() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isExpandedLayout) {
            scaffoldContent()
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(modifier = Modifier.width(292.dp)) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                            ) {
                                UserAvatar(
                                    avatarType = currentSettings?.avatarType.orEmpty(),
                                    avatarValue = currentSettings?.avatarValue.orEmpty(),
                                    fullName = currentSettings?.displayName?.ifBlank { userDisplayName } ?: userDisplayName,
                                    email = userEmail,
                                    size = 42.dp,
                                    borderWidth = 1.5.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = currentSettings?.displayName?.ifBlank { userDisplayName } ?: "EmailScoutier",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = currentSettings?.businessRole?.takeIf { it.isNotBlank() } ?: userEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            AppDestination.entries.forEach { dest ->
                                val selected = currentDestination == dest
                                NavigationDrawerItem(
                                    label = { Text(dest.title) },
                                    selected = selected,
                                    icon = {
                                        Icon(
                                            if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.title
                                        )
                                    },
                                    badge = if (dest == AppDestination.NOTIFICATIONS && unreadNotifCount > 0) {
                                        { Text(unreadNotifCount.toString()) }
                                    } else null,
                                    onClick = {
                                        navigateTo(dest)
                                        scope.launch { drawerState.close() }
                                    },
                                    modifier = Modifier
                                        .padding(vertical = 2.dp)
                                        .testTag("drawer_nav_${dest.name}")
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider()
                            Spacer(modifier = Modifier.height(8.dp))
                            NavigationDrawerItem(
                                label = { Text("Sign Out", color = MaterialTheme.colorScheme.error) },
                                selected = false,
                                icon = {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.Logout,
                                        contentDescription = "Sign Out",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    performSignOut()
                                }
                            )
                        }
                    }
                },
                content = scaffoldContent
            )
        }

        if (showGlobalSearch) {
            GlobalSearchDialog(
                contacts = contacts,
                campaigns = campaigns,
                gmailAccounts = gmailAccounts,
                inboxThreads = cachedInboxThreads,
                onSelectTarget = { target ->
                    showGlobalSearch = false
                    when (target) {
                        is GlobalSearchTarget.OpenContact -> {
                            pendingContactSearchQuery = target.query
                            navigateTo(AppDestination.CONTACTS)
                        }
                        is GlobalSearchTarget.OpenCampaign -> {
                            selectedCampaignId = target.campaignId
                            currentDestination = AppDestination.CAMPAIGNS
                        }
                        is GlobalSearchTarget.OpenGmailAccount -> {
                            navigateTo(AppDestination.GMAIL_ACCOUNTS)
                        }
                        is GlobalSearchTarget.OpenInboxThread -> {
                            pendingInboxThread = target.thread
                            navigateTo(AppDestination.GMAIL_INBOX)
                        }
                        is GlobalSearchTarget.OpenSettings -> {
                            navigateTo(AppDestination.SETTINGS)
                        }
                        is GlobalSearchTarget.OpenFeature -> {
                            when (target.featureKey) {
                                "SPLIT_SEND" -> {
                                    splitSendPreloadedContacts = null
                                    showSplitSendDialog = true
                                }
                                "DASHBOARD" -> navigateTo(AppDestination.DASHBOARD)
                                "CAMPAIGNS" -> navigateTo(AppDestination.CAMPAIGNS)
                                "CONTACTS" -> navigateTo(AppDestination.CONTACTS)
                                "IMPORT_CSV" -> navigateTo(AppDestination.IMPORT_CSV)
                                "EMAIL_SCRAPER" -> navigateTo(AppDestination.EMAIL_SCRAPER)
                                "GMAIL_ACCOUNTS" -> navigateTo(AppDestination.GMAIL_ACCOUNTS)
                                "GMAIL_INBOX" -> navigateTo(AppDestination.GMAIL_INBOX)
                                "AI_ASSISTANT" -> navigateTo(AppDestination.AI_ASSISTANT)
                                "ANALYTICS" -> navigateTo(AppDestination.ANALYTICS)
                                "NOTIFICATIONS" -> navigateTo(AppDestination.NOTIFICATIONS)
                                "CUSTOMER_SUPPORT" -> navigateTo(AppDestination.CUSTOMER_SUPPORT)
                                "SETTINGS" -> navigateTo(AppDestination.SETTINGS)
                                else -> navigateTo(AppDestination.DASHBOARD)
                            }
                        }
                        is GlobalSearchTarget.OpenHelpTopic -> Unit
                    }
                },
                onDismiss = { showGlobalSearch = false }
            )
        }

        if (showSplitSendDialog) {
            SplitSendDialog(
                contactLists = contactLists,
                contacts = contacts,
                gmailAccounts = gmailAccounts,
                scrapeRows = bulkScraperState.rows,
                preloadedScrapedContacts = splitSendPreloadedContacts,
                workspaceDailyQuota = currentSettings?.dailySendQuota ?: 5000L,
                defaultIntervalSec = defaultInterval,
                unsubscribeFooterEnabled = unsubscribeFooterEnabled,
                unsubscribeFooterText = unsubscribeFooterText,
                onDismiss = {
                    showSplitSendDialog = false
                    splitSendPreloadedContacts = null
                },
                onConfirmLaunch = { request ->
                    showSplitSendDialog = false
                    splitSendPreloadedContacts = null
                    viewModel.launchSplitCampaigns(context, request) {
                        navigateTo(AppDestination.CAMPAIGNS)
                    }
                }
            )
        }

        if (showProfileEditDialog) {
            ProfileEditDialog(
                initialForm = ProfileValidator.formFromSettings(currentSettings, userDisplayName),
                userEmail = userEmail,
                isSaving = isSavingProfile,
                errorMessage = profileSaveError,
                onSaveProfile = { form ->
                    viewModel.saveUserProfile(form) {
                        showProfileEditDialog = false
                    }
                },
                onDismiss = {
                    viewModel.clearProfileSaveError()
                    showProfileEditDialog = false
                }
            )
        }

        if (showEmailVerifyDialog) {
            com.example.ui.screens.EmailVerificationDialog(
                userEmail = userEmail,
                onEmailVerified = {
                    showEmailVerifyDialog = false
                    onEmailVerifiedInSettings()
                },
                onDismiss = { showEmailVerifyDialog = false }
            )
        }

        if (showPhoneVerifyDialog) {
            com.example.ui.screens.PhoneVerificationDialog(
                initialPhone = currentSettings?.phoneNumber.orEmpty(),
                initialCountryName = currentSettings?.country.orEmpty(),
                onPhoneVerified = { verifiedE164 ->
                    showPhoneVerifyDialog = false
                    onPhoneVerifiedInSettings(verifiedE164)
                },
                onPhoneNumberChanged = { newE164 ->
                    if (newE164.isNotBlank() && newE164 != currentSettings?.phoneNumber) {
                        viewModel.updatePhoneNumberForVerification(newE164)
                    }
                },
                onDismiss = { showPhoneVerifyDialog = false }
            )
        }
    }
}

private fun buildContactsFromScrapedRows(
    rows: List<DomainScrapeRow>,
    userId: String
): List<Contact> {
    val seen = mutableSetOf<String>()
    val result = mutableListOf<Contact>()
    for (row in rows) {
        val chosen = row.selectedEmails.ifEmpty { emptySet() }
        if (chosen.isEmpty()) continue
        val cleanDomain = row.domain.ifBlank { row.input }
            .trim()
            .lowercase(Locale.ROOT)
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .substringBefore('/')
        val primaryIssue = row.detectedIssues.firstOrNull().orEmpty().trim()
        val secondaryIssue = row.detectedIssues.getOrNull(1).orEmpty().trim()
        val inferredBlocker = when {
            primaryIssue.contains("meta", ignoreCase = true) ||
                primaryIssue.contains("title", ignoreCase = true) ||
                primaryIssue.contains("H1", ignoreCase = true) ->
                "lower organic search clicks and missed high-intent shoppers"
            primaryIssue.contains("policy", ignoreCase = true) ||
                primaryIssue.contains("FAQ", ignoreCase = true) ->
                "hesitation at checkout when buyers look for shipping or return clarity"
            row.status == DomainScrapeStatus.ERROR ->
                "visitors running into errors before reaching your team or checking out"
            else ->
                "friction on key store pages that reduces conversions"
        }
        val inferredOpportunity = when {
            primaryIssue.contains("meta", ignoreCase = true) ||
                primaryIssue.contains("title", ignoreCase = true) ||
                primaryIssue.contains("H1", ignoreCase = true) ->
                "sharpening homepage SEO headings and snippet to attract more qualified traffic"
            primaryIssue.contains("policy", ignoreCase = true) ||
                primaryIssue.contains("FAQ", ignoreCase = true) ->
                "making trust, return policy, and FAQ answers easier to find before checkout"
            row.status == DomainScrapeStatus.ERROR ->
                "fixing the error so more visitors convert smoothly into customers"
            else ->
                "fixing these specific gaps to turn more visits into confirmed orders"
        }
        val tags = buildList {
            add("scraped")
            if (primaryIssue.isNotBlank()) add("issue:${primaryIssue.take(80)}")
            if (secondaryIssue.isNotBlank()) {
                add("error:${secondaryIssue.take(80)}")
            } else if (primaryIssue.isNotBlank()) {
                add("error:${primaryIssue.take(80)}")
            } else if (!row.errorMessage.isNullOrBlank()) {
                add("error:${row.errorMessage.take(80)}")
            }
            add("blocker:${inferredBlocker.take(80)}")
            add("opportunity:${inferredOpportunity.take(80)}")
        }.take(10)

        for (rawEmail in chosen) {
            val email = rawEmail.trim().lowercase(Locale.ROOT)
            if (email.isBlank() || !seen.add(email)) continue
            val storeLabel = cleanDomain.substringBefore('.')
                .replace('-', ' ')
                .replace('_', ' ')
                .replaceFirstChar { it.uppercase() }
                .ifBlank { cleanDomain }
            result.add(
                Contact(
                    id = "",
                    userId = userId,
                    email = email,
                    firstName = "",
                    lastName = "",
                    company = cleanDomain.ifBlank { storeLabel },
                    role = "",
                    tags = tags,
                    status = ContactStatus.ACTIVE.name,
                    source = ContactSource.CSV_IMPORT.name
                )
            )
        }
    }
    return result
}
