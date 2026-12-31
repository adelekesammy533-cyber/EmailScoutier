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
import com.example.data.model.UiState
import com.example.data.remote.GmailOAuthManager
import com.example.scraper.BulkEmailScraper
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
import com.example.ui.screens.GmailAccountsScreen
import com.example.ui.screens.GmailInboxScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.EmailScoutierViewModel
import com.example.worker.CampaignProTools
import com.example.worker.OperatorClearTarget
import com.example.worker.OperatorExportType
import com.example.worker.OperatorScreenTarget
import kotlinx.coroutines.launch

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
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, true)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppShell(
    viewModel: EmailScoutierViewModel,
    userDisplayName: String,
    userEmail: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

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

    var syncedInboxUnreadCount by remember { mutableStateOf<Int?>(null) }
    var syncedReplyThreadsCount by remember { mutableStateOf<Int?>(null) }

    val historyPrefs = remember(context) { DashboardHistoryPrefs(context.applicationContext) }
    val currentUid = remember(userEmail) { Firebase.auth.currentUser?.uid ?: userEmail }
    val historyClearState by remember(historyPrefs, currentUid) {
        historyPrefs.observeHistoryClearState(currentUid)
    }.collectAsStateWithLifecycle(initialValue = HistoryClearState())
    val campaignCtas by remember(historyPrefs, currentUid) {
        historyPrefs.observeAllCampaignCtas(currentUid)
    }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val campaignSubjectBs by remember(historyPrefs, currentUid) {
        historyPrefs.observeAllCampaignSubjectBs(currentUid)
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
    val contacts = (contactsState as? UiState.Success)?.data.orEmpty()
    val gmailAccounts = (gmailAccountsState as? UiState.Success)?.data.orEmpty()
    val campaigns = (campaignsState as? UiState.Success)?.data.orEmpty()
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
                    TopAppBar(
                        windowInsets = WindowInsets.statusBars,
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    if (isExpandedLayout) {
                                        railExpanded = !railExpanded
                                    } else {
                                        scope.launch { drawerState.open() }
                                    }
                                },
                                modifier = Modifier.testTag("topbar_menu_button")
                            ) {
                                Icon(Icons.Outlined.Menu, contentDescription = "Open navigation menu")
                            }
                        },
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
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
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { navigateTo(AppDestination.CONTACTS) },
                                modifier = Modifier.testTag("topbar_search_contacts_button")
                            ) {
                                Icon(Icons.Outlined.Search, contentDescription = "Search contacts")
                            }
                            IconButton(
                                onClick = { navigateTo(AppDestination.NOTIFICATIONS) },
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
                                        contentDescription = "Notifications"
                                    )
                                }
                            }
                            Box {
                                IconButton(
                                    onClick = { profileMenuExpanded = true },
                                    modifier = Modifier.testTag("topbar_profile_button")
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = userDisplayName.firstOrNull()?.uppercase() ?: "E",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                }
                                DropdownMenu(
                                    expanded = profileMenuExpanded,
                                    onDismissRequest = { profileMenuExpanded = false }
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                        Text(
                                            text = userDisplayName.ifBlank { "Workspace User" },
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = userEmail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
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
                },
                bottomBar = {
                    if (!isExpandedLayout) {
                        NavigationBar(
                            windowInsets = WindowInsets.navigationBars,
                            containerColor = MaterialTheme.colorScheme.surface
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

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.background),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 1040.dp)
                                .fillMaxSize()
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
                                        contactsState = contactsState,
                                        campaignsState = campaignsState,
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
                                        }
                                    )

                                    AppDestination.CAMPAIGNS -> CampaignsScreen(
                                        campaignsState = campaignsState,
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
                                        onConsumeExternalCreateRequest = { createCampaignRequested = false }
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
                                        onOpenGmailAccounts = { navigateTo(AppDestination.GMAIL_ACCOUNTS) },
                                        onRepliesStatsSynced = { unread, replies ->
                                            syncedInboxUnreadCount = unread
                                            syncedReplyThreadsCount = replies
                                        },
                                        onNotify = { viewModel.showMessage(it) }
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
                                                                put("version", "2.1")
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
                                        contactsState = contactsState,
                                        contactLists = contactLists,
                                        onSaveContact = { contact, isNew -> viewModel.saveContact(contact, isNew) },
                                        onDeleteContacts = { viewModel.deleteContacts(it) },
                                        onBulkUpdateStatus = { ids, st -> viewModel.bulkUpdateContactStatus(ids, st) },
                                        onCreateList = { n, d -> viewModel.createContactList(n, d) },
                                        onDeleteList = { viewModel.deleteContactList(it) },
                                        onOpenImportCsv = { navigateTo(AppDestination.IMPORT_CSV) },
                                        onOpenEmailScraper = { navigateTo(AppDestination.EMAIL_SCRAPER) }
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
                                        onNotify = { viewModel.showMessage(it) }
                                    )

                                    AppDestination.ANALYTICS -> AnalyticsScreen(
                                        campaignsState = campaignsState,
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
                                        onNotify = { viewModel.showMessage(it) }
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
                                Image(
                                    painter = painterResource(id = R.drawable.img_app_icon_emblem),
                                    contentDescription = "EmailScoutier",
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(9.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "EmailScoutier",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = userEmail,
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
    }
}
