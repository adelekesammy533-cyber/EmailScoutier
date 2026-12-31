package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.VerificationGate
import com.example.auth.VerificationGateStep
import com.example.data.auth.reloadAndCheckEmailVerified
import com.example.data.auth.signOut
import com.example.data.local.DashboardHistoryPrefs
import com.example.data.local.PendingVerificationFlags
import com.example.data.model.UiState
import com.example.data.model.UserSettings
import com.example.data.remote.FirebaseInitVerification
import com.example.data.remote.FirebaseInitializer
import com.example.data.repository.EmailScoutierRepository
import com.example.profile.ProfileValidator
import com.example.ui.components.ErrorBannerCard
import com.example.ui.navigation.MainAppShell
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.EmailVerificationScreen
import com.example.ui.screens.PhoneVerificationScreen
import com.example.ui.screens.ProfileCompletionScreen
import com.example.ui.theme.EmailScoutierTheme
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.EmailScoutierViewModel
import com.example.util.AppErrorMapper
import com.example.worker.NotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay

private const val APP_CHECK_TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

@Volatile
internal var appCheckDegraded: Boolean = false
    private set

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(APP_CHECK_TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(APP_CHECK_TAG, "No debug token found in Intent extra.")
            }
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            appCheckDegraded = false
            Log.d(APP_CHECK_TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    appCheckDegraded = false
                    Log.d(APP_CHECK_TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    appCheckDegraded = true
                    Log.w(APP_CHECK_TAG, "recaptcha_site_key resource string is blank; App Check running in degraded mode.")
                }
            } else {
                appCheckDegraded = true
                Log.w(APP_CHECK_TAG, "recaptcha_site_key string resource not found; App Check running in degraded mode.")
            }
        }
    } catch (t: Throwable) {
        appCheckDegraded = true
        Log.w(APP_CHECK_TAG, "Firebase App Check unavailable; continuing in degraded mode.", t)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { configureAppCheck(this, intent) }
            .onFailure {
                appCheckDegraded = true
                Log.w(APP_CHECK_TAG, "App Check init threw; continuing cleanly", it)
            }
        runCatching { enableEdgeToEdge() }
        runCatching { NotificationHelper.ensureChannels(this) }
            .onFailure { Log.w("MainActivity", "Notification channel init skipped", it) }

        val firebaseStatus = runCatching { FirebaseInitializer.ensureInitialized(this) }
            .getOrElse { t ->
                Log.e("MainActivity", "Unexpected Firebase bootstrap error", t)
                FirebaseInitVerification(
                    initialized = false,
                    projectId = "",
                    applicationId = "",
                    databaseId = "",
                    errorMessage = AppErrorMapper.DEFAULT_FALLBACK
                )
            }
        val historyPrefs = DashboardHistoryPrefs(applicationContext)
        setContent {
            val storedMode by remember(historyPrefs) {
                historyPrefs.observeThemeMode()
            }.collectAsStateWithLifecycle(initialValue = "SYSTEM")
            val themeMode = ThemeMode.fromStored(storedMode)
            val isDark = when (themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            EmailScoutierTheme(darkTheme = isDark) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (firebaseStatus.initialized) {
                        AppNavigation()
                    } else {
                        FirebaseConfigErrorScreen(status = firebaseStatus)
                    }
                }
            }
        }
    }
}

@Composable
private fun FirebaseConfigErrorScreen(status: FirebaseInitVerification) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Column(modifier = Modifier.widthIn(max = 520.dp)) {
                Text(
                    text = stringResource(R.string.firebase_config_error_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))
                ErrorBannerCard(
                    message = AppErrorMapper.sanitizeUserMessage(
                        status.errorMessage,
                        fallback = stringResource(R.string.firebase_config_error_fallback)
                    ),
                    modifier = Modifier.testTag("firebase_init_error")
                )
            }
        }
    }
}

@Composable
fun AppNavigation() {
    var currentUser by remember {
        mutableStateOf(runCatching { Firebase.auth.currentUser }.getOrNull())
    }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        runCatching { Firebase.auth.addAuthStateListener(listener) }
        onDispose { runCatching { Firebase.auth.removeAuthStateListener(listener) } }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {
            currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        })
    } else {
        val uid = user.uid
        val displayName = user.displayName?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
            ?: "Workspace User"
        val email = user.email ?: ""

        key(uid) {
            val viewModel: EmailScoutierViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        EmailScoutierViewModel(
                            repository = EmailScoutierRepository(db),
                            currentUserId = uid,
                            userDisplayName = displayName,
                            userEmail = email,
                            historyPrefs = DashboardHistoryPrefs(app.applicationContext)
                        )
                    }
                }
            )
            val localContext = LocalContext.current
            val credentialManager = remember(localContext) {
                runCatching { CredentialManager.create(localContext) }.getOrNull()
            }
            val scope = rememberCoroutineScope()
            val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
            val cachedSettings by viewModel.cachedSettingsState.collectAsStateWithLifecycle()
            val pendingFlags by viewModel.pendingFlagsState.collectAsStateWithLifecycle()
            val isSavingProfile by viewModel.isSavingProfile.collectAsStateWithLifecycle()
            val profileSaveError by viewModel.profileSaveError.collectAsStateWithLifecycle()

            var loadingTimedOut by remember(uid) { mutableStateOf(false) }
            var offlineBypassActive by remember(uid) { mutableStateOf(false) }

            LaunchedEffect(uid, settingsState) {
                if (settingsState is UiState.Loading) {
                    loadingTimedOut = false
                    delay(7_000L)
                    loadingTimedOut = true
                } else {
                    loadingTimedOut = false
                    if (settingsState is UiState.Success) {
                        offlineBypassActive = false
                    }
                }
            }

            val performSignOut: () -> Unit = {
                signOut(credentialManager = credentialManager, scope = scope)
            }

            when {
                settingsState is UiState.Success -> {
                    val loadedSettings = (settingsState as UiState.Success<UserSettings?>).data ?: cachedSettings
                    AuthenticatedWorkspaceRouter(
                        viewModel = viewModel,
                        uid = uid,
                        displayName = displayName,
                        email = email,
                        loadedSettings = loadedSettings,
                        pendingFlags = pendingFlags,
                        isSavingProfile = isSavingProfile,
                        profileSaveError = profileSaveError,
                        performSignOut = performSignOut
                    )
                }

                offlineBypassActive || (loadingTimedOut && cachedSettings != null) -> {
                    val fallbackSettings = cachedSettings ?: UserSettings(
                        userId = uid,
                        displayName = displayName,
                        email = email,
                        verificationGateEnforced = true
                    )
                    AuthenticatedWorkspaceRouter(
                        viewModel = viewModel,
                        uid = uid,
                        displayName = displayName,
                        email = email,
                        loadedSettings = fallbackSettings,
                        pendingFlags = pendingFlags,
                        isSavingProfile = isSavingProfile,
                        profileSaveError = profileSaveError,
                        performSignOut = performSignOut
                    )
                }

                settingsState is UiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.widthIn(max = 420.dp)
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = "Loading your profile...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (loadingTimedOut) {
                                Text(
                                    text = "Cloud sync is taking longer than expected. You can retry or continue with your offline workspace.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            loadingTimedOut = false
                                            viewModel.retryInitializeUserProfile()
                                        },
                                        modifier = Modifier.testTag("profile_loading_retry_btn")
                                    ) {
                                        Text("Retry")
                                    }
                                    OutlinedButton(
                                        onClick = { offlineBypassActive = true },
                                        modifier = Modifier.testTag("profile_loading_continue_btn")
                                    ) {
                                        Text("Continue Offline")
                                    }
                                }
                                TextButton(
                                    onClick = performSignOut,
                                    modifier = Modifier.testTag("profile_loading_signout_btn")
                                ) {
                                    Text("Sign Out")
                                }
                            }
                        }
                    }
                }

                settingsState is UiState.Error -> {
                    val errState = settingsState as UiState.Error
                    Scaffold { innerPadding ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Column(
                                modifier = Modifier.widthIn(max = 460.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ErrorBannerCard(
                                    message = AppErrorMapper.sanitizeUserMessage(errState.message)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { viewModel.retryInitializeUserProfile() },
                                        modifier = Modifier.testTag("profile_retry_btn")
                                    ) {
                                        Text("Retry")
                                    }
                                    OutlinedButton(
                                        onClick = { offlineBypassActive = true },
                                        modifier = Modifier.testTag("profile_continue_workspace_btn")
                                    ) {
                                        Text("Continue to Workspace")
                                    }
                                }
                                TextButton(
                                    onClick = performSignOut,
                                    modifier = Modifier.testTag("profile_error_sign_out_btn")
                                ) {
                                    Text("Sign Out")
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
private fun AuthenticatedWorkspaceRouter(
    viewModel: EmailScoutierViewModel,
    uid: String,
    displayName: String,
    email: String,
    loadedSettings: UserSettings?,
    pendingFlags: PendingVerificationFlags,
    isSavingProfile: Boolean,
    profileSaveError: String?,
    performSignOut: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var authEmailVerified by remember(uid) {
        mutableStateOf(runCatching { Firebase.auth.currentUser?.isEmailVerified == true }.getOrDefault(false))
    }
    var authPhoneNumber by remember(uid) {
        mutableStateOf(runCatching { Firebase.auth.currentUser?.phoneNumber.orEmpty() }.getOrDefault(""))
    }
    var initialAuthReloadDone by remember(uid) { mutableStateOf(false) }

    // Reload Firebase Auth on launch / account switch, with a hard 6s ceiling so UI never spins indefinitely.
    LaunchedEffect(uid) {
        reloadAndCheckEmailVerified(
            onResult = { verified, _ ->
                authEmailVerified = verified
                authPhoneNumber = runCatching { Firebase.auth.currentUser?.phoneNumber.orEmpty() }.getOrDefault("")
                initialAuthReloadDone = true
                if (verified && loadedSettings?.emailVerified != true) {
                    viewModel.recordEmailVerified()
                }
            },
            scope = scope
        )
        delay(6_000L)
        if (!initialAuthReloadDone) {
            initialAuthReloadDone = true
        }
    }

    val decision = VerificationGate.evaluate(
        settings = loadedSettings,
        authEmailVerified = authEmailVerified,
        authPhoneNumber = authPhoneNumber,
        emailVerificationPending = pendingFlags.emailVerificationPending,
        phoneVerificationPending = pendingFlags.phoneVerificationPending
    )

    if (!initialAuthReloadDone && !decision.isLegacyGrandfathered && !decision.emailVerified && !decision.emailVerificationPending) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator()
                Text(
                    text = "Checking verification status...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    } else {
        when (decision.step) {
            VerificationGateStep.EMAIL_VERIFICATION -> {
                EmailVerificationScreen(
                    userEmail = email,
                    isModal = false,
                    onEmailVerified = {
                        authEmailVerified = true
                        viewModel.recordEmailVerified()
                    },
                    onContinueForNow = {
                        viewModel.markEmailVerificationPending()
                    },
                    onSignOutOrClose = performSignOut
                )
            }
            VerificationGateStep.PROFILE_COMPLETION -> {
                val initialForm = remember(loadedSettings?.updatedAt, loadedSettings?.profileCompleted, displayName) {
                    ProfileValidator.formFromSettings(loadedSettings, displayName)
                }
                ProfileCompletionScreen(
                    initialForm = initialForm,
                    userEmail = email,
                    isSaving = isSavingProfile,
                    errorMessage = profileSaveError,
                    onSaveProfile = { form -> viewModel.saveUserProfile(form) },
                    onSignOut = performSignOut
                )
            }
            VerificationGateStep.PHONE_VERIFICATION -> {
                PhoneVerificationScreen(
                    initialPhone = loadedSettings?.phoneNumber.orEmpty(),
                    initialCountryName = loadedSettings?.country.orEmpty(),
                    isModal = false,
                    onPhoneVerified = { verifiedE164 ->
                        authPhoneNumber = verifiedE164
                        viewModel.recordPhoneVerified(verifiedE164)
                    },
                    onPhoneNumberChanged = { newE164 ->
                        if (newE164.isNotBlank() && newE164 != loadedSettings?.phoneNumber) {
                            viewModel.updatePhoneNumberForVerification(newE164)
                        }
                    },
                    onContinueForNow = {
                        viewModel.markPhoneVerificationPending()
                    },
                    onSignOutOrClose = performSignOut
                )
            }
            VerificationGateStep.READY -> {
                MainAppShell(
                    viewModel = viewModel,
                    userId = uid,
                    userDisplayName = loadedSettings?.displayName?.takeIf { it.isNotBlank() } ?: displayName,
                    userEmail = email,
                    authEmailVerified = authEmailVerified,
                    authPhoneNumber = authPhoneNumber,
                    hasPendingEmailVerification = decision.emailVerificationPending,
                    hasPendingPhoneVerification = decision.phoneVerificationPending,
                    pendingBannerDismissed = pendingFlags.bannerDismissed,
                    onDismissPendingBanner = { viewModel.dismissVerificationBanner() },
                    onEmailVerifiedInSettings = {
                        authEmailVerified = true
                        viewModel.recordEmailVerified()
                    },
                    onPhoneVerifiedInSettings = { verifiedE164 ->
                        authPhoneNumber = verifiedE164
                        viewModel.recordPhoneVerified(verifiedE164)
                    }
                )
            }
        }
    }
}
