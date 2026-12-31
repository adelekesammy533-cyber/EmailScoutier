package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.remote.FirebaseInitVerification
import com.example.data.remote.FirebaseInitializer
import com.example.data.repository.EmailScoutierRepository
import com.example.ui.components.ErrorBannerCard
import com.example.ui.navigation.MainAppShell
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.EmailScoutierTheme
import com.example.ui.viewmodel.EmailScoutierViewModel
import com.example.worker.NotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.DashboardHistoryPrefs
import com.example.ui.theme.ThemeMode
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val APP_CHECK_TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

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
            Log.d(APP_CHECK_TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    Log.d(APP_CHECK_TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(APP_CHECK_TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(APP_CHECK_TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(APP_CHECK_TAG, "Failed to initialize Firebase App Check", e)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        NotificationHelper.ensureChannels(this)
        val firebaseStatus = FirebaseInitializer.ensureInitialized(this)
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
                    message = status.errorMessage ?: stringResource(R.string.firebase_config_error_fallback),
                    modifier = Modifier.testTag("firebase_init_error")
                )
            }
        }
    }
}

@Composable
fun AppNavigation() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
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
                            userEmail = email
                        )
                    }
                }
            )
            val localContext = LocalContext.current
            val credentialManager = remember(localContext) { CredentialManager.create(localContext) }
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
            val isSavingProfile by viewModel.isSavingProfile.collectAsStateWithLifecycle()
            val profileSaveError by viewModel.profileSaveError.collectAsStateWithLifecycle()

            val performSignOut: () -> Unit = {
                com.example.data.auth.signOut(credentialManager = credentialManager, scope = scope)
            }

            when (val st = settingsState) {
                is com.example.data.model.UiState.Loading -> {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            androidx.compose.material3.CircularProgressIndicator()
                            Text(
                                text = "Loading your profile...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                is com.example.data.model.UiState.Error -> {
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
                                ErrorBannerCard(message = st.message)
                                androidx.compose.material3.Button(
                                    onClick = { viewModel.retryInitializeUserProfile() },
                                    modifier = Modifier.testTag("profile_retry_btn")
                                ) {
                                    Text("Retry")
                                }
                                androidx.compose.material3.TextButton(
                                    onClick = performSignOut,
                                    modifier = Modifier.testTag("profile_error_sign_out_btn")
                                ) {
                                    Text("Sign Out")
                                }
                            }
                        }
                    }
                }
                is com.example.data.model.UiState.Success -> {
                    val loadedSettings = st.data
                    var authEmailVerified by remember(uid) {
                        mutableStateOf(Firebase.auth.currentUser?.isEmailVerified == true)
                    }
                    var authPhoneNumber by remember(uid) {
                        mutableStateOf(Firebase.auth.currentUser?.phoneNumber.orEmpty())
                    }
                    var initialAuthReloadDone by remember(uid) { mutableStateOf(false) }

                    // Reload Firebase Auth on app launch / account switch so an email link clicked
                    // outside the app or a phone credential linked on another session is picked up immediately.
                    LaunchedEffect(uid) {
                        com.example.data.auth.reloadAndCheckEmailVerified(
                            onResult = { verified, _ ->
                                authEmailVerified = verified
                                authPhoneNumber = Firebase.auth.currentUser?.phoneNumber.orEmpty()
                                initialAuthReloadDone = true
                                if (verified && loadedSettings?.emailVerified != true) {
                                    viewModel.recordEmailVerified()
                                }
                            },
                            scope = scope
                        )
                    }

                    val decision = com.example.auth.VerificationGate.evaluate(
                        settings = loadedSettings,
                        authEmailVerified = authEmailVerified,
                        authPhoneNumber = authPhoneNumber
                    )

                    if (!initialAuthReloadDone && !decision.isLegacyGrandfathered && !decision.emailVerified) {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                androidx.compose.material3.CircularProgressIndicator()
                                Text(
                                    text = "Checking verification status...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        when (decision.step) {
                            com.example.auth.VerificationGateStep.EMAIL_VERIFICATION -> {
                                com.example.ui.screens.EmailVerificationScreen(
                                    userEmail = email,
                                    isModal = false,
                                    onEmailVerified = {
                                        authEmailVerified = true
                                        viewModel.recordEmailVerified()
                                    },
                                    onSignOutOrClose = performSignOut
                                )
                            }
                            com.example.auth.VerificationGateStep.PROFILE_COMPLETION -> {
                                val initialForm = remember(loadedSettings?.updatedAt, loadedSettings?.profileCompleted, displayName) {
                                    com.example.profile.ProfileValidator.formFromSettings(loadedSettings, displayName)
                                }
                                com.example.ui.screens.ProfileCompletionScreen(
                                    initialForm = initialForm,
                                    userEmail = email,
                                    isSaving = isSavingProfile,
                                    errorMessage = profileSaveError,
                                    onSaveProfile = { form -> viewModel.saveUserProfile(form) },
                                    onSignOut = performSignOut
                                )
                            }
                            com.example.auth.VerificationGateStep.PHONE_VERIFICATION -> {
                                com.example.ui.screens.PhoneVerificationScreen(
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
                                    onSignOutOrClose = performSignOut
                                )
                            }
                            com.example.auth.VerificationGateStep.READY -> {
                                MainAppShell(
                                    viewModel = viewModel,
                                    userId = uid,
                                    userDisplayName = loadedSettings?.displayName?.takeIf { it.isNotBlank() } ?: displayName,
                                    userEmail = email,
                                    authEmailVerified = authEmailVerified,
                                    authPhoneNumber = authPhoneNumber,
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
            }
        }
    }
}
