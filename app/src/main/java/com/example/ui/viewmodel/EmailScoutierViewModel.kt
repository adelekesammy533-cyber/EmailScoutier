package com.example.ui.viewmodel

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.csv.CsvImportParser
import com.example.csv.CsvTargetField
import com.example.csv.CsvValidationPreview
import com.example.csv.ParsedCsvTable
import com.example.data.local.DashboardHistoryPrefs
import com.example.data.local.PendingVerificationFlags
import com.example.data.model.AppNotification
import com.example.data.model.Campaign
import com.example.data.model.CampaignLog
import com.example.data.model.CampaignStatus
import com.example.data.model.Contact
import com.example.data.model.ContactList
import com.example.data.model.ContactStatus
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus
import com.example.data.model.NotificationType
import com.example.data.model.PremiumEntitlement
import com.example.data.model.UiState
import com.example.data.model.UserSettings
import com.example.data.remote.GmailApiClient
import com.example.data.remote.GmailAuthOutcome
import com.example.data.remote.GmailOAuthManager
import com.example.data.remote.GmailSendOutcome
import com.example.data.remote.TokenCipher
import com.example.data.repository.EmailScoutierRepository
import com.example.scraper.BulkEmailScraper
import com.example.scraper.DomainScrapeRow
import com.example.scraper.DomainScrapeStatus
import com.example.util.AppErrorMapper
import com.example.worker.CampaignWorkScheduler
import com.example.worker.RedeemCodeOutcome
import com.example.worker.StorePersonalizer
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

data class CsvWizardState(
    val step: Int = 1,
    val parsedTable: ParsedCsvTable? = null,
    val columnMapping: Map<Int, CsvTargetField> = emptyMap(),
    val targetListId: String = "",
    val targetListName: String = "Unassigned",
    val validationPreview: CsvValidationPreview? = null,
    val isImporting: Boolean = false,
    val importedCount: Int? = null,
    val errorMessage: String? = null
)

data class BulkScraperUiState(
    val rawInput: String = "",
    val checkContactPages: Boolean = true,
    val rows: List<DomainScrapeRow> = emptyList(),
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val isImporting: Boolean = false,
    val chunkSize: Int = BulkEmailScraper.DEFAULT_CHUNK_SIZE,
    val currentChunk: Int = 0,
    val totalChunks: Int = 0,
    val duplicatesRemoved: Int = 0,
    val errorMessage: String? = null
) {
    val totalCount: Int get() = rows.size
    val completedCount: Int get() = rows.count { it.status != DomainScrapeStatus.PENDING && it.status != DomainScrapeStatus.RUNNING }
    val pendingCount: Int get() = rows.count { it.status == DomainScrapeStatus.PENDING }
    val withEmailsCount: Int get() = rows.count { it.emails.isNotEmpty() }
    val errorOrBlockedCount: Int get() = rows.count { it.status == DomainScrapeStatus.ERROR || it.status == DomainScrapeStatus.BLOCKED_ROBOTS }
    val uniqueEmailCount: Int get() = rows.asSequence().flatMap { it.emails.asSequence() }.map { it.lowercase() }.distinct().count()
    val selectedEmailCount: Int get() = rows.asSequence().flatMap { it.selectedEmails.asSequence() }.map { it.lowercase() }.distinct().count()
}

class EmailScoutierViewModel(
    private val repository: EmailScoutierRepository,
    private val currentUserId: String,
    private val userDisplayName: String,
    private val userEmail: String,
    private val historyPrefs: DashboardHistoryPrefs? = null
) : ViewModel() {

    private fun <T> Flow<T>.asUiState(label: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing $label", rootError)
                emit(UiState.Error(AppErrorMapper.mapFirestoreError(rootError, action = "load $label")))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val settingsState: StateFlow<UiState<UserSettings?>> =
        repository.observeUserSettings(currentUserId).asUiState("workspace settings")

    val cachedSettingsState: StateFlow<UserSettings?> =
        (historyPrefs?.observeCachedUserSettings(currentUserId) ?: flowOf(null))
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = null
            )

    val pendingFlagsState: StateFlow<PendingVerificationFlags> =
        (historyPrefs?.observeVerificationPendingFlags(currentUserId) ?: flowOf(PendingVerificationFlags()))
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = PendingVerificationFlags()
            )

    val gmailAccountsState: StateFlow<UiState<List<GmailAccount>>> =
        repository.observeGmailAccounts(currentUserId).asUiState("Gmail accounts")

    val contactListsState: StateFlow<UiState<List<ContactList>>> =
        repository.observeContactLists(currentUserId).asUiState("contact lists")

    val contactsState: StateFlow<UiState<List<Contact>>> =
        repository.observeContacts(currentUserId).asUiState("contacts")

    val campaignsState: StateFlow<UiState<List<Campaign>>> =
        repository.observeCampaigns(currentUserId).asUiState("campaigns")

    val notificationsState: StateFlow<UiState<List<AppNotification>>> =
        repository.observeNotifications(currentUserId).asUiState("notifications")

    val premiumEntitlementState: StateFlow<UiState<PremiumEntitlement?>> =
        repository.observePremiumEntitlement(currentUserId).asUiState("premium status")

    val assistantConfigState: StateFlow<UiState<com.example.data.model.AssistantConfig>> =
        repository.observeAssistantConfig(currentUserId).asUiState("customer assistant")

    val supportMessagesState: StateFlow<UiState<List<com.example.data.model.SupportMessage>>> =
        repository.observeUserSupportMessages(currentUserId).asUiState("support messages")

    val adminRequestsState: StateFlow<UiState<List<com.example.data.model.AdminRequest>>> =
        repository.observeUserAdminRequests(currentUserId).asUiState("admin requests")

    private val _selectedCampaignId = MutableStateFlow<String?>(null)
    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedCampaignLogsState: StateFlow<UiState<List<CampaignLog>>> =
        _selectedCampaignId.flatMapLatest { cid ->
            if (cid.isNullOrBlank()) flowOf(emptyList())
            else repository.observeCampaignLogs(currentUserId, cid)
        }.asUiState("campaign logs")

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _pendingGmailConsentIntent = MutableStateFlow<PendingIntent?>(null)
    val pendingGmailConsentIntent: StateFlow<PendingIntent?> = _pendingGmailConsentIntent.asStateFlow()

    private val _pendingAccountPicker = MutableStateFlow(false)
    val pendingAccountPicker: StateFlow<Boolean> = _pendingAccountPicker.asStateFlow()

    private val _pendingRejectDuplicates = MutableStateFlow(false)

    private val _bulkScraper = MutableStateFlow(BulkScraperUiState())
    val bulkScraper: StateFlow<BulkScraperUiState> = _bulkScraper.asStateFlow()
    private var activeScrapeJob: Job? = null
    @Volatile private var scrapePauseRequested: Boolean = false

    private val _isAuthorizingGmail = MutableStateFlow(false)
    val isAuthorizingGmail: StateFlow<Boolean> = _isAuthorizingGmail.asStateFlow()

    private val _isSendingDirectEmail = MutableStateFlow(false)
    val isSendingDirectEmail: StateFlow<Boolean> = _isSendingDirectEmail.asStateFlow()

    private val _directEmailFeedback = MutableStateFlow<String?>(null)
    val directEmailFeedback: StateFlow<String?> = _directEmailFeedback.asStateFlow()

    private val _isRedeemingCode = MutableStateFlow(false)
    val isRedeemingCode: StateFlow<Boolean> = _isRedeemingCode.asStateFlow()

    private val _redeemFeedback = MutableStateFlow<Pair<Boolean, String>?>(null)
    val redeemFeedback: StateFlow<Pair<Boolean, String>?> = _redeemFeedback.asStateFlow()

    private val _csvWizard = MutableStateFlow(CsvWizardState())
    val csvWizard: StateFlow<CsvWizardState> = _csvWizard.asStateFlow()

    private val _isSavingProfile = MutableStateFlow(false)
    val isSavingProfile: StateFlow<Boolean> = _isSavingProfile.asStateFlow()

    private val _profileSaveError = MutableStateFlow<String?>(null)
    val profileSaveError: StateFlow<String?> = _profileSaveError.asStateFlow()

    private val _isSubmittingSupport = MutableStateFlow(false)
    val isSubmittingSupport: StateFlow<Boolean> = _isSubmittingSupport.asStateFlow()

    private val _supportSubmitFeedback = MutableStateFlow<Pair<Boolean, String>?>(null)
    val supportSubmitFeedback: StateFlow<Pair<Boolean, String>?> = _supportSubmitFeedback.asStateFlow()

    private val _isSubmittingAdminRequest = MutableStateFlow(false)
    val isSubmittingAdminRequest: StateFlow<Boolean> = _isSubmittingAdminRequest.asStateFlow()

    private val _adminRequestSubmitFeedback = MutableStateFlow<Pair<Boolean, String>?>(null)
    val adminRequestSubmitFeedback: StateFlow<Pair<Boolean, String>?> = _adminRequestSubmitFeedback.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureUserSettingsInitialized(userDisplayName, userEmail)
        }
        if (historyPrefs != null) {
            viewModelScope.launch {
                settingsState.collect { st ->
                    val remote = (st as? UiState.Success)?.data ?: return@collect
                    historyPrefs.saveCachedUserSettings(currentUserId, remote)
                }
            }
        }
    }

    fun recordEmailVerified(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            historyPrefs?.setEmailVerificationPending(currentUserId, false)
            repository.recordEmailVerified()
            onComplete()
        }
    }

    fun recordPhoneVerified(e164Phone: String, onComplete: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            historyPrefs?.setPhoneVerificationPending(currentUserId, false)
            val res = repository.recordPhoneVerified(e164Phone)
            if (res.isSuccess) {
                postToast("Phone number verified")
            }
            onComplete(res)
        }
    }

    fun markEmailVerificationPending() {
        viewModelScope.launch {
            historyPrefs?.setEmailVerificationPending(currentUserId, true)
            runCatching { repository.updateVerificationPendingFlags(emailPending = true) }
            postToast("Continuing for now — complete email verification anytime in Settings.")
        }
    }

    fun markPhoneVerificationPending() {
        viewModelScope.launch {
            historyPrefs?.setPhoneVerificationPending(currentUserId, true)
            runCatching { repository.updateVerificationPendingFlags(phonePending = true) }
            postToast("Continuing for now — complete phone verification anytime in Settings.")
        }
    }

    fun dismissVerificationBanner() {
        viewModelScope.launch {
            historyPrefs?.setVerificationBannerDismissed(currentUserId, true)
        }
    }

    fun updatePhoneNumberForVerification(e164Phone: String, onComplete: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.updatePhoneNumberOnly(e164Phone)
            onComplete(res)
        }
    }

    fun selectCampaignForMonitoring(campaignId: String?) {
        _selectedCampaignId.value = campaignId
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun consumeGmailConsentIntent() {
        _pendingGmailConsentIntent.value = null
    }

    fun consumeAccountPicker() {
        _pendingAccountPicker.value = false
    }

    fun clearDirectEmailFeedback() {
        _directEmailFeedback.value = null
    }

    private fun postToast(msg: String) {
        _snackbarMessage.value = msg
    }

    fun showMessage(msg: String) {
        postToast(msg)
    }

    // region Gmail OAuth & Accounts

    fun requestConnectAnotherGmail() {
        if (_isAuthorizingGmail.value) return
        _pendingRejectDuplicates.value = true
        _pendingAccountPicker.value = true
    }

    fun handlePickedGoogleAccount(context: Context, pickedEmail: String?) {
        val clean = pickedEmail?.trim().orEmpty()
        if (clean.isBlank()) {
            _pendingRejectDuplicates.value = false
            return
        }
        val existing = (gmailAccountsState.value as? UiState.Success)?.data.orEmpty()
        val alreadyConnected = existing.firstOrNull {
            it.email.equals(clean, ignoreCase = true) && it.accountStatus == GmailAccountStatus.CONNECTED
        }
        if (alreadyConnected != null && alreadyConnected.hasModifyScope) {
            _pendingRejectDuplicates.value = false
            postToast("${alreadyConnected.email} is already connected with full scopes.")
            return
        }
        val rejectDupes = alreadyConnected == null
        connectGmailAccount(context, targetEmail = clean, rejectIfAlreadyConnected = rejectDupes)
    }

    fun connectGmailAccount(
        context: Context,
        targetEmail: String? = null,
        rejectIfAlreadyConnected: Boolean = false
    ) {
        if (_isAuthorizingGmail.value) return
        viewModelScope.launch {
            _isAuthorizingGmail.value = true
            _pendingRejectDuplicates.value = rejectIfAlreadyConnected
            try {
                when (val outcome = GmailOAuthManager.authorizeGmailAccount(context, targetEmail)) {
                    is GmailAuthOutcome.Authorized -> {
                        saveAuthorizedGmailAccount(outcome, rejectIfAlreadyConnected)
                    }
                    is GmailAuthOutcome.ResolutionRequired -> {
                        _pendingGmailConsentIntent.value = outcome.pendingIntent
                    }
                    is GmailAuthOutcome.Failed -> {
                        postToast(outcome.message)
                    }
                }
            } finally {
                _isAuthorizingGmail.value = false
            }
        }
    }

    fun verifyGmailAccount(context: Context, account: GmailAccount) {
        if (_isAuthorizingGmail.value) return
        viewModelScope.launch {
            _isAuthorizingGmail.value = true
            _pendingRejectDuplicates.value = false
            try {
                when (
                    val outcome = GmailOAuthManager.verifyAccountConnection(
                        context = context,
                        expectedEmail = account.email,
                        encryptedPersistedToken = account.encryptedAccessToken,
                        tokenExpiryEpochMs = account.tokenExpiryEpochMs,
                        knownHasModifyScope = account.hasModifyScope
                    )
                ) {
                    is GmailAuthOutcome.Authorized -> {
                        val encAccess = TokenCipher.encrypt(outcome.accessToken)
                        repository.updateGmailAccountStatus(
                            accountId = account.id,
                            status = GmailAccountStatus.CONNECTED,
                            lastError = null,
                            encryptedAccessToken = encAccess,
                            tokenExpiryEpochMs = outcome.expiryEpochMs,
                            displayName = outcome.displayName,
                            googleAccountId = outcome.googleAccountId,
                            photoUrl = outcome.photoUrl,
                            hasModifyScope = outcome.hasModifyScope
                        )
                        if (outcome.hasModifyScope) {
                            postToast("Verified ${outcome.emailAddress} with full Inbox Modify, Read & Send access.")
                        } else {
                            postToast("${outcome.emailAddress} verified without modify access — ${com.example.data.remote.GmailScopeSupport.MODIFY_SCOPE_DECLINED_MESSAGE}")
                        }
                    }
                    is GmailAuthOutcome.ResolutionRequired -> {
                        _pendingGmailConsentIntent.value = outcome.pendingIntent
                    }
                    is GmailAuthOutcome.Failed -> {
                        repository.updateGmailAccountStatus(
                            accountId = account.id,
                            status = GmailAccountStatus.ERROR,
                            lastError = outcome.message
                        )
                        postToast(outcome.message)
                    }
                }
            } finally {
                _isAuthorizingGmail.value = false
            }
        }
    }

    fun handleGmailConsentResult(context: Context, intent: Intent?) {
        val rejectDupes = _pendingRejectDuplicates.value
        _pendingRejectDuplicates.value = false
        viewModelScope.launch {
            _isAuthorizingGmail.value = true
            try {
                when (val outcome = GmailOAuthManager.handleAuthorizationIntentResult(context, intent)) {
                    is GmailAuthOutcome.Authorized -> {
                        saveAuthorizedGmailAccount(outcome, rejectDupes)
                    }
                    is GmailAuthOutcome.ResolutionRequired -> {
                        _pendingGmailConsentIntent.value = outcome.pendingIntent
                    }
                    is GmailAuthOutcome.Failed -> {
                        postToast(outcome.message)
                    }
                }
            } finally {
                _isAuthorizingGmail.value = false
            }
        }
    }

    private suspend fun saveAuthorizedGmailAccount(
        outcome: GmailAuthOutcome.Authorized,
        rejectIfAlreadyConnected: Boolean
    ) {
        val currentSettings = (settingsState.value as? UiState.Success)?.data
        val quota = currentSettings?.dailySendQuota ?: 200L
        val encAccess = TokenCipher.encrypt(outcome.accessToken)
        val encRefresh = TokenCipher.encrypt("play_services:${outcome.emailAddress.lowercase()}")
        val res = repository.upsertGmailAccount(
            email = outcome.emailAddress,
            displayName = outcome.displayName.ifBlank { outcome.emailAddress },
            googleAccountId = outcome.googleAccountId,
            photoUrl = outcome.photoUrl,
            encryptedAccessToken = encAccess,
            encryptedRefreshToken = encRefresh,
            tokenExpiryEpochMs = outcome.expiryEpochMs,
            dailyLimit = quota,
            hasModifyScope = outcome.hasModifyScope,
            rejectIfAlreadyConnected = rejectIfAlreadyConnected
        )
        if (res.isSuccess) {
            repository.createNotification(
                NotificationType.ACCOUNT_ACTIVITY,
                "Gmail Account Connected",
                if (outcome.hasModifyScope) {
                    "Authorized ${outcome.emailAddress} with Inbox Read, Send, and Modify permissions."
                } else {
                    "Authorized ${outcome.emailAddress} (Read & Send). Reconnect later to grant Modify access for Archive/Mark Read."
                }
            )
            postToast(
                if (outcome.hasModifyScope) {
                    "Connected ${outcome.emailAddress}"
                } else {
                    "Connected ${outcome.emailAddress} — ${com.example.data.remote.GmailScopeSupport.MODIFY_SCOPE_DECLINED_MESSAGE}"
                }
            )
        } else {
            postToast(AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "save Gmail account"))
        }
    }

    fun setDefaultGmailAccount(account: GmailAccount) {
        viewModelScope.launch {
            val res = repository.setDefaultGmailAccount(account.id)
            postToast(
                if (res.isSuccess) "${account.email} set as default sender"
                else AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "update default sender")
            )
        }
    }

    fun updateGmailAccountDailyLimit(account: GmailAccount, dailyLimit: Long) {
        viewModelScope.launch {
            val res = repository.updateGmailAccountDailyLimit(account.id, dailyLimit)
            postToast(
                if (res.isSuccess) "Updated daily limit for ${account.email} to ${dailyLimit.coerceIn(1L, 5000L)}"
                else AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "update daily limit")
            )
        }
    }

    fun sendDirectEmail(
        context: Context,
        senderAccount: GmailAccount,
        toEmail: String,
        subject: String,
        bodyText: String
    ) {
        if (_isSendingDirectEmail.value) return
        val cleanTo = toEmail.trim()
        val cleanSubject = subject.trim()
        val cleanBody = bodyText.trim()
        if (cleanTo.isBlank() || !cleanTo.contains("@")) {
            _directEmailFeedback.value = "Enter a valid recipient email address."
            return
        }
        if (cleanSubject.isBlank() || cleanBody.isBlank()) {
            _directEmailFeedback.value = "Subject and message body are required."
            return
        }
        if (senderAccount.accountStatus != GmailAccountStatus.CONNECTED) {
            _directEmailFeedback.value = "${senderAccount.email} is ${senderAccount.accountStatus.label}. Reconnect first."
            return
        }
        if (senderAccount.dailySentCount >= senderAccount.dailyLimit) {
            _directEmailFeedback.value = "Daily sending limit (${senderAccount.dailyLimit}) reached for ${senderAccount.email}."
            return
        }

        viewModelScope.launch {
            _isSendingDirectEmail.value = true
            _directEmailFeedback.value = null
            try {
                val token = GmailOAuthManager.getFreshTokenSilently(
                    context = context,
                    expectedEmail = senderAccount.email,
                    encryptedPersistedToken = senderAccount.encryptedAccessToken,
                    tokenExpiryEpochMs = senderAccount.tokenExpiryEpochMs
                )
                if (token.isNullOrBlank()) {
                    val errMsg = "Authorization expired for ${senderAccount.email}. Reconnect this account."
                    repository.updateGmailAccountStatus(
                        accountId = senderAccount.id,
                        status = GmailAccountStatus.TOKEN_EXPIRED,
                        lastError = errMsg
                    )
                    _directEmailFeedback.value = errMsg
                    return@launch
                }

                when (
                    val outcome = GmailApiClient.sendEmail(
                        accessToken = token,
                        fromEmail = senderAccount.email,
                        fromName = senderAccount.displayName,
                        toEmail = cleanTo,
                        subject = cleanSubject,
                        bodyText = cleanBody
                    )
                ) {
                    is GmailSendOutcome.Sent -> {
                        repository.recordDirectEmailSent(currentUserId, senderAccount.id)
                        val msg = "Sent from ${senderAccount.email} to $cleanTo (Gmail ID: ${outcome.messageId})"
                        _directEmailFeedback.value = msg
                        postToast("Sent via ${senderAccount.email}")
                    }
                    is GmailSendOutcome.AuthError -> {
                        GmailOAuthManager.invalidateToken(senderAccount.email)
                        repository.updateGmailAccountStatus(
                            accountId = senderAccount.id,
                            status = GmailAccountStatus.TOKEN_EXPIRED,
                            lastError = outcome.message
                        )
                        _directEmailFeedback.value = outcome.message
                    }
                    is GmailSendOutcome.RateLimited -> {
                        _directEmailFeedback.value = outcome.message
                    }
                    is GmailSendOutcome.Error -> {
                        _directEmailFeedback.value = outcome.message
                    }
                }
            } finally {
                _isSendingDirectEmail.value = false
            }
        }
    }

    fun disconnectGmailAccount(account: GmailAccount) {
        viewModelScope.launch {
            GmailOAuthManager.invalidateToken(account.email)
            val res = repository.updateGmailAccountStatus(account.id, GmailAccountStatus.DISCONNECTED)
            postToast(if (res.isSuccess) "Disconnected ${account.email}" else "Failed to disconnect")
        }
    }

    fun deleteGmailAccount(account: GmailAccount) {
        viewModelScope.launch {
            GmailOAuthManager.invalidateToken(account.email)
            val res = repository.deleteGmailAccount(account.id)
            postToast(if (res.isSuccess) "Removed ${account.email}" else "Failed to remove account")
        }
    }

    // endregion

    // region Contacts & Lists

    fun createContactList(name: String, description: String) {
        viewModelScope.launch {
            val res = repository.createContactList(name, description)
            postToast(
                if (res.isSuccess) "Created list \"$name\""
                else AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "create contact list")
            )
        }
    }

    fun deleteContactList(listId: String) {
        viewModelScope.launch {
            val res = repository.deleteContactList(listId)
            postToast(if (res.isSuccess) "Contact list deleted" else "Failed to delete list")
        }
    }

    fun saveContact(contact: Contact, isNew: Boolean) {
        viewModelScope.launch {
            val existing = (contactsState.value as? UiState.Success)?.data.orEmpty()
            val normalized = contact.email.trim().lowercase()
            val duplicate = existing.any { it.email.equals(normalized, ignoreCase = true) && it.id != contact.id }
            if (duplicate) {
                postToast("A contact with $normalized already exists.")
                return@launch
            }
            val res = if (isNew) repository.addContact(contact) else repository.updateContact(contact)
            postToast(
                if (res.isSuccess) {
                    if (isNew) "Contact added" else "Contact updated"
                } else {
                    AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "save contact")
                }
            )
        }
    }

    fun deleteContacts(ids: List<String>) {
        viewModelScope.launch {
            val res = repository.deleteContacts(ids)
            postToast(if (res.isSuccess) "Deleted ${ids.size} contact(s)" else "Failed to delete contacts")
        }
    }

    fun bulkUpdateContactStatus(ids: List<String>, status: ContactStatus) {
        viewModelScope.launch {
            val res = repository.bulkUpdateContactStatus(ids, status)
            postToast(if (res.isSuccess) "Updated ${ids.size} contact(s) to ${status.label}" else "Bulk update failed")
        }
    }

    // endregion

    // region CSV Import Wizard

    fun loadCsvFile(context: Context, uri: Uri) {
        viewModelScope.launch {
            try {
                val parsed = CsvImportParser.parseUri(context, uri)
                _csvWizard.update {
                    it.copy(
                        step = 2,
                        parsedTable = parsed,
                        columnMapping = parsed.suggestedMapping,
                        validationPreview = null,
                        importedCount = null,
                        errorMessage = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _csvWizard.update {
                    it.copy(
                        errorMessage = AppErrorMapper.sanitizeUserMessage(
                            t.localizedMessage,
                            fallback = "Unable to read CSV file."
                        )
                    )
                }
            }
        }
    }

    fun updateCsvColumnMapping(colIdx: Int, field: CsvTargetField) {
        _csvWizard.update { state ->
            val updated = state.columnMapping.toMutableMap()
            if (field != CsvTargetField.IGNORE) {
                updated.entries.filter { it.value == field && it.key != colIdx }.forEach {
                    updated[it.key] = CsvTargetField.IGNORE
                }
            }
            updated[colIdx] = field
            state.copy(columnMapping = updated, errorMessage = null)
        }
    }

    fun setCsvTargetList(listId: String, listName: String) {
        _csvWizard.update { it.copy(targetListId = listId, targetListName = listName) }
    }

    fun generateCsvPreview() {
        val state = _csvWizard.value
        val table = state.parsedTable ?: return
        if (state.columnMapping.values.none { it == CsvTargetField.EMAIL }) {
            _csvWizard.update { it.copy(errorMessage = "Please map one column to Email Address.") }
            return
        }
        val existingEmails = (contactsState.value as? UiState.Success)?.data
            ?.map { it.email.lowercase() }?.toSet().orEmpty()

        val preview = CsvImportParser.validateAndBuildContacts(
            table = table,
            mapping = state.columnMapping,
            existingEmails = existingEmails,
            listId = state.targetListId,
            listName = state.targetListName
        )
        _csvWizard.update {
            it.copy(step = 3, validationPreview = preview, errorMessage = null)
        }
    }

    fun confirmCsvImport() {
        val state = _csvWizard.value
        val preview = state.validationPreview ?: return
        if (preview.validContacts.isEmpty()) {
            _csvWizard.update { it.copy(errorMessage = "No valid non-duplicate contacts to import.") }
            return
        }
        viewModelScope.launch {
            _csvWizard.update { it.copy(isImporting = true, errorMessage = null) }
            val res = repository.batchImportContacts(
                contacts = preview.validContacts,
                listId = state.targetListId,
                listName = state.targetListName
            )
            if (res.isSuccess) {
                val count = res.getOrDefault(0)
                repository.createNotification(
                    NotificationType.IMPORT_COMPLETED,
                    "CSV Import Complete",
                    "Imported $count contacts (${preview.duplicateEmails.size} duplicates skipped, ${preview.invalidRows.size} invalid)."
                )
                _csvWizard.update {
                    it.copy(step = 4, isImporting = false, importedCount = count)
                }
            } else {
                _csvWizard.update {
                    it.copy(
                        isImporting = false,
                        errorMessage = AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "import contacts")
                    )
                }
            }
        }
    }

    fun resetCsvWizard() {
        _csvWizard.value = CsvWizardState()
    }

    // endregion

    // region Campaigns & Background Execution

    fun saveCampaign(
        context: Context,
        campaign: Campaign,
        isNew: Boolean,
        launchImmediately: Boolean,
        ctaText: String = StorePersonalizer.DEFAULT_CTA_TEXT,
        subjectB: String = ""
    ) {
        viewModelScope.launch {
            val assignedSenderId = campaign.senderAccountId.ifBlank {
                campaign.resolvedSenderAccountIds().firstOrNull().orEmpty()
            }
            val assignedSenderEmail = campaign.senderEmail.ifBlank {
                campaign.resolvedSenderEmails().firstOrNull().orEmpty()
            }
            if (assignedSenderId.isBlank()) {
                postToast("Select a connected Gmail sender account.")
                return@launch
            }
            val accounts = (gmailAccountsState.value as? UiState.Success)?.data.orEmpty()
            val assignedAccount = accounts.firstOrNull { it.id == assignedSenderId }
            if (launchImmediately) {
                if (assignedAccount == null || assignedAccount.accountStatus != GmailAccountStatus.CONNECTED) {
                    val label = assignedAccount?.email ?: assignedSenderEmail.ifBlank { "Selected Gmail sender" }
                    postToast("$label is not connected. Reconnect it in Gmail Accounts before launching.")
                    return@launch
                }
                if (assignedAccount.dailySentCount >= assignedAccount.dailyLimit) {
                    postToast("Daily sending limit (${assignedAccount.dailyLimit}) reached for ${assignedAccount.email}.")
                    return@launch
                }
            }

            val allContacts = (contactsState.value as? UiState.Success)?.data.orEmpty()
            val targetCount = if (campaign.listId == "ALL_ACTIVE" || campaign.listId.isBlank()) {
                allContacts.size.toLong()
            } else {
                allContacts.count { it.listId == campaign.listId }.toLong()
            }

            val desiredStatus = when {
                launchImmediately && campaign.scheduledAtEpochMs > System.currentTimeMillis() -> CampaignStatus.SCHEDULED
                launchImmediately -> CampaignStatus.QUEUED
                else -> CampaignStatus.DRAFT
            }

            val effectiveCta = ctaText.trim().ifBlank { StorePersonalizer.DEFAULT_CTA_TEXT }
            val bodyWithCta = StorePersonalizer.appendCta(campaign.bodyTemplate, effectiveCta)
            val canonicalEmail = assignedAccount?.email ?: assignedSenderEmail
            val prepared = campaign.copy(
                bodyTemplate = bodyWithCta,
                senderAccountId = assignedSenderId,
                senderEmail = canonicalEmail,
                senderAccountIds = listOf(assignedSenderId),
                senderEmails = listOfNotNull(canonicalEmail.takeIf { it.isNotBlank() }),
                status = desiredStatus.name,
                totalRecipients = targetCount
            )
            val prefs = DashboardHistoryPrefs(context.applicationContext)

            if (isNew) {
                val res = repository.createCampaign(prepared)
                if (res.isSuccess) {
                    val created = res.getOrThrow()
                    prefs.saveCampaignCta(currentUserId, created.id, effectiveCta)
                    prefs.saveCampaignSubjectB(currentUserId, created.id, subjectB)
                    if (launchImmediately) {
                        val delayMs = (created.scheduledAtEpochMs - System.currentTimeMillis()).coerceAtLeast(0L)
                        CampaignWorkScheduler.enqueueCampaign(context, currentUserId, created.id, delayMs)
                        postToast(
                            if (delayMs > 0L) "Campaign scheduled" else "Campaign queued for background delivery"
                        )
                    } else {
                        postToast("Campaign saved as draft")
                    }
                } else {
                    postToast(AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "create campaign"))
                }
            } else {
                val res = repository.updateCampaign(prepared)
                if (res.isSuccess) {
                    prefs.saveCampaignCta(currentUserId, prepared.id, effectiveCta)
                    prefs.saveCampaignSubjectB(currentUserId, prepared.id, subjectB)
                    if (launchImmediately) {
                        val delayMs = (prepared.scheduledAtEpochMs - System.currentTimeMillis()).coerceAtLeast(0L)
                        CampaignWorkScheduler.enqueueCampaign(context, currentUserId, prepared.id, delayMs)
                        postToast(if (delayMs > 0L) "Campaign scheduled" else "Campaign queued")
                    } else {
                        postToast("Campaign updated")
                    }
                } else {
                    postToast(AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "update campaign"))
                }
            }
        }
    }

    fun startOrResumeCampaign(context: Context, campaign: Campaign) {
        viewModelScope.launch {
            val assignedId = campaign.senderAccountId.ifBlank {
                campaign.resolvedSenderAccountIds().firstOrNull().orEmpty()
            }
            if (assignedId.isBlank()) {
                postToast("Select a connected Gmail sender account before launching.")
                return@launch
            }
            val accounts = (gmailAccountsState.value as? UiState.Success)?.data.orEmpty()
            val assignedAccount = accounts.firstOrNull { it.id == assignedId }
            if (assignedAccount == null || assignedAccount.accountStatus != GmailAccountStatus.CONNECTED) {
                val label = assignedAccount?.email ?: campaign.senderEmail.ifBlank { "Assigned Gmail sender" }
                postToast("$label is not connected. Reconnect it in Gmail Accounts before launching.")
                return@launch
            }
            if (assignedAccount.dailySentCount >= assignedAccount.dailyLimit) {
                postToast("Daily sending limit (${assignedAccount.dailyLimit}) reached for ${assignedAccount.email}.")
                return@launch
            }
            val allContacts = (contactsState.value as? UiState.Success)?.data.orEmpty()
            val recipientCount = if (campaign.listId == "ALL_ACTIVE" || campaign.listId.isBlank()) {
                allContacts.size.toLong()
            } else {
                allContacts.count { it.listId == campaign.listId }.toLong()
            }
            if (recipientCount == 0L) {
                postToast("Target list has 0 contacts. Add or import contacts first.")
                return@launch
            }
            val delayMs = if (campaign.scheduledAtEpochMs > System.currentTimeMillis()) {
                campaign.scheduledAtEpochMs - System.currentTimeMillis()
            } else 0L
            val nextStatus = if (delayMs > 0L) CampaignStatus.SCHEDULED else CampaignStatus.QUEUED
            val res = repository.transitionCampaignStatus(
                campaignId = campaign.id,
                newStatus = nextStatus,
                totalRecipients = recipientCount
            )
            if (res.isSuccess) {
                CampaignWorkScheduler.enqueueCampaign(context, currentUserId, campaign.id, delayMs)
                postToast(if (delayMs > 0L) "Campaign scheduled" else "Campaign started")
            } else {
                postToast(AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "start campaign"))
            }
        }
    }

    fun pauseCampaign(context: Context, campaign: Campaign) {
        viewModelScope.launch {
            CampaignWorkScheduler.cancelCampaignWork(context, campaign.id)
            val res = repository.transitionCampaignStatus(campaign.id, CampaignStatus.PAUSED)
            if (res.isSuccess) {
                repository.createNotification(
                    NotificationType.CAMPAIGN_PAUSED,
                    "Campaign Paused",
                    "\"${campaign.name}\" was paused at ${campaign.processedCount}/${campaign.totalRecipients} contacts.",
                    campaign.id
                )
                postToast("Campaign paused")
            }
        }
    }

    fun stopCampaign(context: Context, campaign: Campaign) {
        viewModelScope.launch {
            CampaignWorkScheduler.cancelCampaignWork(context, campaign.id)
            val res = repository.transitionCampaignStatus(
                campaignId = campaign.id,
                newStatus = CampaignStatus.CANCELLED,
                markCompleted = true
            )
            postToast(if (res.isSuccess) "Campaign cancelled" else "Failed to stop campaign")
        }
    }

    fun duplicateCampaign(campaign: Campaign) {
        viewModelScope.launch {
            val res = repository.duplicateCampaign(campaign)
            postToast(if (res.isSuccess) "Campaign duplicated as draft" else "Failed to duplicate")
        }
    }

    fun deleteCampaign(context: Context, campaignId: String) {
        viewModelScope.launch {
            CampaignWorkScheduler.cancelCampaignWork(context, campaignId)
            val res = repository.deleteCampaign(campaignId)
            postToast(if (res.isSuccess) "Campaign deleted" else "Failed to delete campaign")
        }
    }

    fun retryFailedCampaignContacts(context: Context, campaign: Campaign) {
        viewModelScope.launch {
            val assignedId = campaign.senderAccountId.ifBlank {
                campaign.resolvedSenderAccountIds().firstOrNull().orEmpty()
            }
            val accounts = (gmailAccountsState.value as? UiState.Success)?.data.orEmpty()
            val acct = accounts.firstOrNull { it.id == assignedId }
            if (acct == null || acct.accountStatus != GmailAccountStatus.CONNECTED) {
                postToast("${campaign.senderEmail.ifBlank { "Assigned Gmail sender" }} must be connected to retry failed sends.")
                return@launch
            }
            if (acct.dailySentCount >= acct.dailyLimit) {
                postToast("Daily sending limit (${acct.dailyLimit}) reached for ${acct.email}.")
                return@launch
            }
            val res = repository.retryFailedCampaignLogs(currentUserId, campaign.id)
            if (res.isSuccess) {
                val count = res.getOrDefault(0)
                if (count > 0) {
                    CampaignWorkScheduler.enqueueCampaign(context, currentUserId, campaign.id, 0L)
                    postToast("Retrying $count failed store(s) via ${acct.email}.")
                } else {
                    postToast("No failed deliveries found to retry.")
                }
            } else {
                postToast(AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "queue retries"))
            }
        }
    }

    fun launchSplitCampaigns(
        context: Context,
        request: com.example.ui.screens.SplitSendLaunchRequest,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val appContext = context.applicationContext
            val prefs = DashboardHistoryPrefs(appContext)
            var resolvedListId = request.listId
            var resolvedListName = request.listName

            // Persist any scraped stores that don't yet have Firestore contact IDs
            val emailToId = mutableMapOf<String, String>()
            val existingContacts = (contactsState.value as? UiState.Success)?.data.orEmpty()
            existingContacts.forEach { c ->
                if (c.id.isNotBlank()) emailToId[c.email.trim().lowercase()] = c.id
            }

            if (request.listId == "__SCRAPED__") {
                val targetName = request.batchName.take(40).ifBlank { "Scraped Split Batch" }
                val listRes = repository.createContactList(targetName, "Created for split campaign send")
                if (listRes.isSuccess) {
                    val createdList = listRes.getOrThrow()
                    resolvedListId = createdList.id
                    resolvedListName = createdList.name.ifBlank { targetName }
                } else {
                    resolvedListId = "ALL_ACTIVE"
                    resolvedListName = "All Active Contacts"
                }
                val toInsert = request.allocations
                    .flatMap { it.assignedContacts }
                    .filter { it.id.isBlank() && it.email.trim().lowercase() !in emailToId }
                    .map { c ->
                        c.copy(
                            listId = if (resolvedListId == "ALL_ACTIVE") "" else resolvedListId,
                            listName = resolvedListName
                        )
                    }
                if (toInsert.isNotEmpty()) {
                    repository.batchImportContacts(
                        contacts = toInsert,
                        listId = if (resolvedListId == "ALL_ACTIVE") "" else resolvedListId,
                        listName = resolvedListName
                    )
                }
                val remoteMap = runCatching { repository.getAllContactIdsByEmailOnce(currentUserId) }.getOrDefault(emptyMap())
                emailToId.putAll(remoteMap)
            }

            val batchId = "split_${System.currentTimeMillis()}"
            val effectiveCta = request.ctaText.trim().ifBlank { StorePersonalizer.DEFAULT_CTA_TEXT }
            val bodyWithCta = StorePersonalizer.appendCta(request.bodyTemplate, effectiveCta)
            var createdCount = 0

            request.allocations.forEach { alloc ->
                val assignedIds = alloc.assignedContacts.mapNotNull { c ->
                    c.id.takeIf { it.isNotBlank() } ?: emailToId[c.email.trim().lowercase()]
                }.distinct()
                if (assignedIds.isEmpty()) return@forEach

                val senderLabel = alloc.account.email.substringBefore('@')
                val camp = Campaign(
                    name = "${request.batchName} · $senderLabel (${assignedIds.size})".take(120),
                    subject = request.subject,
                    bodyTemplate = bodyWithCta,
                    listId = if (request.listId == "__SCRAPED__") "ALL_ACTIVE" else resolvedListId,
                    listName = resolvedListName,
                    senderAccountId = alloc.account.id,
                    senderEmail = alloc.account.email,
                    senderAccountIds = listOf(alloc.account.id),
                    senderEmails = listOf(alloc.account.email),
                    status = CampaignStatus.QUEUED.name,
                    intervalSeconds = request.intervalSeconds,
                    totalRecipients = assignedIds.size.toLong()
                )
                val res = repository.createCampaign(camp)
                if (res.isSuccess) {
                    val created = res.getOrThrow()
                    prefs.saveCampaignCta(currentUserId, created.id, effectiveCta)
                    prefs.saveCampaignSubjectB(currentUserId, created.id, request.subjectB)
                    prefs.saveSplitAssignment(
                        userId = currentUserId,
                        campaignId = created.id,
                        batchId = batchId,
                        batchLabel = request.batchName,
                        assignedContactIds = assignedIds
                    )
                    CampaignWorkScheduler.enqueueCampaign(appContext, currentUserId, created.id, 0L)
                    createdCount++
                }
            }

            onComplete()
            if (createdCount > 0) {
                repository.createNotification(
                    NotificationType.CAMPAIGN_STARTED,
                    "Split Campaign Queued",
                    "\"${request.batchName}\" split across $createdCount Gmail sender(s)."
                )
                postToast("Queued split batch across $createdCount Gmail sender(s).")
            } else {
                postToast("Could not create split campaigns. Check your Gmail connections and contact list.")
            }
        }
    }

    // endregion

    // region Notifications & Settings

    fun markNotificationRead(id: String) {
        viewModelScope.launch {
            repository.markNotificationRead(id)
        }
    }

    fun markAllNotificationsRead(notifications: List<AppNotification>) {
        val unreadIds = notifications.filter { !it.read }.map { it.id }
        if (unreadIds.isEmpty()) return
        viewModelScope.launch {
            repository.markAllNotificationsRead(unreadIds)
        }
    }

    fun deleteNotification(id: String) {
        viewModelScope.launch {
            repository.deleteNotification(id)
        }
    }

    fun clearAllNotifications(notifications: List<AppNotification>) {
        viewModelScope.launch {
            val res = repository.clearAllNotifications(notifications.map { it.id })
            if (res.isSuccess) {
                postToast("Activity history cleared")
            } else {
                postToast(AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "clear activity history"))
            }
        }
    }

    fun updateSettings(settings: UserSettings) {
        viewModelScope.launch {
            historyPrefs?.saveCachedUserSettings(currentUserId, settings)
            val res = repository.updateUserSettings(settings)
            postToast(
                if (res.isSuccess) "Settings saved"
                else AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "save settings")
            )
        }
    }

    fun clearProfileSaveError() {
        _profileSaveError.value = null
    }

    fun retryInitializeUserProfile() {
        viewModelScope.launch {
            repository.ensureUserSettingsInitialized(userDisplayName, userEmail)
        }
    }

    fun saveUserProfile(
        form: com.example.profile.UserProfileForm,
        onSuccess: () -> Unit = {}
    ) {
        val validation = com.example.profile.ProfileValidator.validate(form)
        if (!validation.isValid) {
            _profileSaveError.value = validation.summaryMessage ?: "Please fill in all required profile fields."
            return
        }
        if (_isSavingProfile.value) return
        viewModelScope.launch {
            _isSavingProfile.value = true
            _profileSaveError.value = null
            try {
                val base = (settingsState.value as? UiState.Success)?.data
                    ?: cachedSettingsState.value
                    ?: UserSettings(userId = currentUserId, email = userEmail)
                val cleanPhone = form.phoneNumber.trim().take(40)
                val prevVerifiedNorm = com.example.auth.VerificationSupport.combineToE164("", base.phoneVerifiedNumber)
                val newPhoneNorm = com.example.auth.VerificationSupport.combineToE164("", cleanPhone)
                val phoneChanged = prevVerifiedNorm.isNotBlank() && newPhoneNorm != prevVerifiedNorm
                val mergedLocal = base.copy(
                    userId = currentUserId,
                    displayName = form.fullName.trim().take(120),
                    email = base.email.ifBlank { userEmail },
                    profileCompleted = true,
                    phoneNumber = cleanPhone,
                    country = form.country.trim().take(80),
                    city = form.city.trim().take(80),
                    businessRole = form.businessRole.trim().take(120),
                    website = com.example.profile.ProfileValidator.normalizeWebsite(form.website).take(240),
                    avatarType = form.avatarType.trim().uppercase(),
                    avatarValue = form.avatarValue.trim().take(80_000),
                    avatarUpdatedAtMs = System.currentTimeMillis(),
                    verificationGateEnforced = if (!base.profileCompleted || base.verificationGateEnforced) true else false,
                    phoneVerified = if (phoneChanged) false else base.phoneVerified,
                    phoneVerifiedNumber = if (phoneChanged) "" else base.phoneVerifiedNumber,
                    phoneVerifiedAtMs = if (phoneChanged) 0L else base.phoneVerifiedAtMs
                )
                historyPrefs?.saveCachedUserSettings(currentUserId, mergedLocal)

                val res = repository.saveUserProfile(form, userEmail)
                if (res.isSuccess) {
                    postToast("Profile saved")
                    onSuccess()
                } else {
                    if (historyPrefs != null) {
                        postToast("Profile saved on this device. Cloud sync will retry when available.")
                        _profileSaveError.value = null
                        onSuccess()
                    } else {
                        val err = AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "save profile")
                        _profileSaveError.value = err
                        postToast(err)
                    }
                }
            } finally {
                _isSavingProfile.value = false
            }
        }
    }

    suspend fun fetchAllSentCampaignLogs(): List<CampaignLog> {
        val currentCampaigns = (campaignsState.value as? UiState.Success)?.data.orEmpty()
        return repository.fetchSubmittedCampaignLogs(currentUserId, currentCampaigns)
    }

    fun clearRedeemFeedback() {
        _redeemFeedback.value = null
    }

    fun clearLocalWorkspaceData(context: Context, onComplete: () -> Unit = {}) {
        val appContext = context.applicationContext
        clearScraperResults()
        _bulkScraper.update { BulkScraperUiState() }
        _csvWizard.value = CsvWizardState()
        _selectedCampaignId.value = null
        _directEmailFeedback.value = null
        _redeemFeedback.value = null
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    appContext.cacheDir?.listFiles()?.forEach { child ->
                        runCatching { child.deleteRecursively() }
                    }
                }
                runCatching {
                    DashboardHistoryPrefs(appContext).clearAllLocalData(currentUserId)
                }
            }
            onComplete()
            postToast("Local data and cache cleared. You are still signed in and cloud data is safe.")
        }
    }

    fun redeemCode(rawCode: String) {
        if (_isRedeemingCode.value) return
        viewModelScope.launch {
            _isRedeemingCode.value = true
            _redeemFeedback.value = null
            try {
                when (val outcome = repository.redeemPremiumCode(rawCode)) {
                    is RedeemCodeOutcome.Success -> {
                        val msg = "Premium (${outcome.tier}) unlocked on your account."
                        _redeemFeedback.value = true to msg
                        postToast(msg)
                    }
                    is RedeemCodeOutcome.Failure -> {
                        _redeemFeedback.value = false to outcome.message
                    }
                }
            } finally {
                _isRedeemingCode.value = false
            }
        }
    }

    // endregion

    // region Bulk Email Scraper (Per Domain / URL)

    fun updateScraperInput(text: String) {
        _bulkScraper.update { it.copy(rawInput = text, errorMessage = null) }
    }

    fun setScraperCheckContactPages(enabled: Boolean) {
        _bulkScraper.update { it.copy(checkContactPages = enabled) }
    }

    fun startBulkScrape() {
        val current = _bulkScraper.value
        val rawText = current.rawInput
        if (rawText.isBlank()) {
            _bulkScraper.update { it.copy(errorMessage = "Enter at least one domain or URL (one per line).") }
            return
        }
        activeScrapeJob?.cancel()
        scrapePauseRequested = false
        val chunkSize = current.chunkSize.coerceAtLeast(10)
        val checkSubpages = current.checkContactPages

        activeScrapeJob = viewModelScope.launch {
            val (parsedBatch, initialRows) = withContext(Dispatchers.Default) {
                val batch = BulkEmailScraper.parseInputWithStats(rawText)
                val rows = batch.domains.map { input ->
                    val previewTarget = BulkEmailScraper.normalizeUrl(input).getOrNull()
                    DomainScrapeRow(
                        input = input,
                        normalizedUrl = previewTarget?.url.orEmpty(),
                        domain = previewTarget?.host.orEmpty(),
                        status = DomainScrapeStatus.PENDING
                    )
                }
                batch to rows
            }
            if (parsedBatch.domains.isEmpty()) {
                _bulkScraper.update {
                    it.copy(
                        isRunning = false,
                        isPaused = false,
                        errorMessage = "Enter at least one domain or URL (one per line)."
                    )
                }
                return@launch
            }
            val totalChunks = ((initialRows.size + chunkSize - 1) / chunkSize).coerceAtLeast(1)
            _bulkScraper.update {
                it.copy(
                    rows = initialRows,
                    isRunning = true,
                    isPaused = false,
                    currentChunk = 1,
                    totalChunks = totalChunks,
                    duplicatesRemoved = parsedBatch.duplicateCount,
                    errorMessage = null
                )
            }
            runScraperChunks(
                pendingRows = initialRows,
                chunkSize = chunkSize,
                checkSubpages = checkSubpages,
                startChunkOffset = 0,
                totalChunks = totalChunks
            )
        }
    }

    fun pauseBulkScrape() {
        if (!_bulkScraper.value.isRunning) return
        scrapePauseRequested = true
        activeScrapeJob?.cancel()
        activeScrapeJob = null
        _bulkScraper.update { state ->
            state.copy(
                isRunning = false,
                isPaused = true,
                rows = state.rows.map { r ->
                    if (r.status == DomainScrapeStatus.RUNNING) {
                        r.copy(status = DomainScrapeStatus.PENDING)
                    } else r
                }
            )
        }
        postToast("Scan paused — tap Resume to continue remaining domains.")
    }

    fun resumeBulkScrape() {
        val current = _bulkScraper.value
        val remaining = current.rows.filter {
            it.status == DomainScrapeStatus.PENDING || it.status == DomainScrapeStatus.CANCELLED
        }
        if (remaining.isEmpty()) {
            _bulkScraper.update { it.copy(isPaused = false, isRunning = false) }
            return
        }
        activeScrapeJob?.cancel()
        scrapePauseRequested = false
        val chunkSize = current.chunkSize.coerceAtLeast(10)
        val completedChunks = ((current.completedCount) / chunkSize)
        val totalChunks = ((current.rows.size + chunkSize - 1) / chunkSize).coerceAtLeast(1)
        val resetIds = remaining.map { it.id }.toSet()
        _bulkScraper.update { state ->
            state.copy(
                isRunning = true,
                isPaused = false,
                currentChunk = (completedChunks + 1).coerceAtMost(totalChunks),
                totalChunks = totalChunks,
                rows = state.rows.map { r ->
                    if (r.id in resetIds && r.status == DomainScrapeStatus.CANCELLED) {
                        r.copy(status = DomainScrapeStatus.PENDING)
                    } else r
                }
            )
        }
        val checkSubpages = current.checkContactPages
        activeScrapeJob = viewModelScope.launch {
            runScraperChunks(
                pendingRows = remaining.map { it.copy(status = DomainScrapeStatus.PENDING) },
                chunkSize = chunkSize,
                checkSubpages = checkSubpages,
                startChunkOffset = completedChunks,
                totalChunks = totalChunks
            )
        }
    }

    private suspend fun runScraperChunks(
        pendingRows: List<DomainScrapeRow>,
        chunkSize: Int,
        checkSubpages: Boolean,
        startChunkOffset: Int,
        totalChunks: Int
    ) {
        val semaphore = Semaphore(6)
        var finishedNormally = false
        try {
            val chunks = pendingRows.chunked(chunkSize)
            chunks.forEachIndexed { chunkIdx, chunkRows ->
                if (scrapePauseRequested) return
                val activeChunkNumber = (startChunkOffset + chunkIdx + 1).coerceAtMost(totalChunks)
                _bulkScraper.update { it.copy(currentChunk = activeChunkNumber, totalChunks = totalChunks) }
                withContext(Dispatchers.IO) {
                    chunkRows.map { row ->
                        async {
                            semaphore.withPermit {
                                if (scrapePauseRequested) return@withPermit
                                updateScraperRow(row.id) {
                                    it.copy(status = DomainScrapeStatus.RUNNING, errorMessage = null)
                                }
                                val result = BulkEmailScraper.scrapeRow(
                                    row = row,
                                    checkContactPages = checkSubpages
                                )
                                updateScraperRow(row.id) { result }
                            }
                        }
                    }.awaitAll()
                }
                yield()
            }
            finishedNormally = !scrapePauseRequested
        } catch (e: CancellationException) {
            if (!scrapePauseRequested) {
                _bulkScraper.update { state ->
                    state.copy(
                        rows = state.rows.map { r ->
                            if (r.status == DomainScrapeStatus.PENDING || r.status == DomainScrapeStatus.RUNNING) {
                                r.copy(status = DomainScrapeStatus.CANCELLED)
                            } else r
                        }
                    )
                }
            }
            throw e
        } finally {
            _bulkScraper.update {
                it.copy(
                    isRunning = false,
                    isPaused = scrapePauseRequested && it.rows.any { r -> r.status == DomainScrapeStatus.PENDING }
                )
            }
        }
        if (finishedNormally) {
            val done = _bulkScraper.value
            postToast("Scan complete: ${done.uniqueEmailCount} unique emails found across ${done.withEmailsCount}/${done.totalCount} domains.")
        }
    }

    fun stopBulkScrape() {
        scrapePauseRequested = false
        activeScrapeJob?.cancel()
        activeScrapeJob = null
        _bulkScraper.update { state ->
            state.copy(
                isRunning = false,
                isPaused = false,
                rows = state.rows.map { r ->
                    if (r.status == DomainScrapeStatus.PENDING || r.status == DomainScrapeStatus.RUNNING) {
                        r.copy(status = DomainScrapeStatus.CANCELLED)
                    } else r
                }
            )
        }
        postToast("Domain scan cancelled")
    }

    fun retryScraperRow(rowId: String) {
        val target = _bulkScraper.value.rows.firstOrNull { it.id == rowId } ?: return
        val checkSubpages = _bulkScraper.value.checkContactPages
        viewModelScope.launch {
            updateScraperRow(rowId) { it.copy(status = DomainScrapeStatus.RUNNING, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                BulkEmailScraper.scrapeRow(
                    row = target.copy(
                        emails = emptyList(),
                        emailSources = emptyMap(),
                        pagesChecked = emptyList(),
                        selectedEmails = emptySet()
                    ),
                    checkContactPages = checkSubpages
                )
            }
            updateScraperRow(rowId) { result }
        }
    }

    fun removeScraperRow(rowId: String) {
        _bulkScraper.update { state ->
            state.copy(rows = state.rows.filterNot { it.id == rowId })
        }
    }

    fun clearScraperResults() {
        scrapePauseRequested = false
        activeScrapeJob?.cancel()
        activeScrapeJob = null
        _bulkScraper.update {
            it.copy(
                rows = emptyList(),
                isRunning = false,
                isPaused = false,
                currentChunk = 0,
                totalChunks = 0,
                duplicatesRemoved = 0,
                errorMessage = null
            )
        }
    }

    fun toggleScraperEmailSelection(rowId: String, email: String) {
        updateScraperRow(rowId) { row ->
            val updated = row.selectedEmails.toMutableSet()
            if (!updated.add(email)) updated.remove(email)
            row.copy(selectedEmails = updated)
        }
    }

    fun selectAllScraperEmails() {
        _bulkScraper.update { state ->
            val allSelected = state.rows.all { r -> r.selectedEmails.size == r.emails.size }
            state.copy(
                rows = state.rows.map { r ->
                    r.copy(selectedEmails = if (allSelected) emptySet() else r.emails.toSet())
                }
            )
        }
    }

    fun importSelectedScrapedEmails(
        listId: String,
        listName: String,
        customTags: List<String> = emptyList()
    ) {
        val rows = _bulkScraper.value.rows
        val existingEmails = (contactsState.value as? UiState.Success)?.data
            ?.map { it.email.trim().lowercase() }
            ?.toSet()
            .orEmpty()

        val cleanedCustomTags = customTags
            .map { it.trim().take(32) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(5)

        val seenInBatch = mutableSetOf<String>()
        val contactsToImport = mutableListOf<Contact>()
        var duplicateCount = 0

        rows.forEach { row ->
            row.selectedEmails.forEach { email ->
                val normalized = email.trim().lowercase()
                if (normalized.isBlank()) return@forEach
                if (normalized in existingEmails || !seenInBatch.add(normalized)) {
                    duplicateCount++
                } else {
                    val sourceLabel = row.emailSources[email]
                        ?.let { BulkEmailScraper.formatSourcePage(it, row.domain.ifBlank { row.input }) }
                        ?.replace(" (home)", "")
                        ?.trim()
                        .orEmpty()
                    val scrapeTags = buildList {
                        add("domain-finder")
                        if (sourceLabel.isNotBlank()) {
                            add("src:$sourceLabel".take(40))
                        }
                        when (row.status) {
                            DomainScrapeStatus.ERROR -> add("site-error")
                            DomainScrapeStatus.BLOCKED_ROBOTS -> add("robots-blocked")
                            DomainScrapeStatus.NO_EMAILS -> add("no-contact-email")
                            else -> Unit
                        }
                        addAll(cleanedCustomTags)
                    }.distinct().take(10)
                    contactsToImport.add(
                        Contact(
                            email = normalized,
                            company = row.domain.removePrefix("www.").take(120),
                            listId = listId,
                            listName = listName,
                            tags = scrapeTags,
                            status = ContactStatus.ACTIVE.name
                        )
                    )
                }
            }
        }

        if (contactsToImport.isEmpty()) {
            postToast(
                if (duplicateCount > 0) "All $duplicateCount selected emails already exist in Contacts."
                else "Select at least one discovered email to import."
            )
            return
        }

        viewModelScope.launch {
            _bulkScraper.update { it.copy(isImporting = true) }
            try {
                val res = repository.batchImportContacts(
                    contacts = contactsToImport,
                    listId = listId,
                    listName = listName
                )
                if (res.isSuccess) {
                    val inserted = res.getOrDefault(0)
                    repository.createNotification(
                        NotificationType.IMPORT_COMPLETED,
                        "Email Scraper Import Complete",
                        "Added $inserted contact(s) to $listName ($duplicateCount duplicate(s) skipped)."
                    )
                    postToast("Imported $inserted contacts into $listName ($duplicateCount duplicates skipped).")
                } else {
                    postToast(AppErrorMapper.mapFirestoreError(res.exceptionOrNull(), "import scraped contacts"))
                }
            } finally {
                _bulkScraper.update { it.copy(isImporting = false) }
            }
        }
    }

    private fun updateScraperRow(rowId: String, transform: (DomainScrapeRow) -> DomainScrapeRow) {
        _bulkScraper.update { state ->
            state.copy(
                rows = state.rows.map { r -> if (r.id == rowId) transform(r) else r }
            )
        }
    }

    // endregion

    // region Customer Assistant & Admin Requests

    fun submitSupportMessage(
        category: com.example.data.model.SupportMessageCategory,
        subject: String,
        message: String,
        onSubmitted: () -> Unit = {}
    ) {
        if (_isSubmittingSupport.value) return
        val currentSettings = (settingsState.value as? UiState.Success)?.data
        val effectiveName = currentSettings?.displayName?.ifBlank { userDisplayName } ?: userDisplayName
        val effectiveEmail = currentSettings?.email?.ifBlank { userEmail } ?: userEmail
        viewModelScope.launch {
            _isSubmittingSupport.value = true
            _supportSubmitFeedback.value = null
            val res = repository.createSupportMessage(
                userName = effectiveName,
                userEmail = effectiveEmail,
                category = category,
                subject = subject,
                message = message
            )
            _isSubmittingSupport.value = false
            if (res.isSuccess) {
                _supportSubmitFeedback.value = true to "Support message sent. Replies from the team will appear below."
                postToast("Support message sent")
                onSubmitted()
            } else {
                val err = res.exceptionOrNull()
                val msg = if (err is com.google.firebase.firestore.FirebaseFirestoreException &&
                    err.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
                ) {
                    "Support messaging requires updated Firestore rules to be deployed first."
                } else {
                    AppErrorMapper.mapFirestoreError(err, "send support message")
                }
                _supportSubmitFeedback.value = false to msg
            }
        }
    }

    fun submitAdminRequest(
        requestType: com.example.data.model.AdminRequestType,
        title: String,
        details: String,
        onSubmitted: () -> Unit = {}
    ) {
        if (_isSubmittingAdminRequest.value) return
        val currentSettings = (settingsState.value as? UiState.Success)?.data
        val effectiveName = currentSettings?.displayName?.ifBlank { userDisplayName } ?: userDisplayName
        val effectiveEmail = currentSettings?.email?.ifBlank { userEmail } ?: userEmail
        viewModelScope.launch {
            _isSubmittingAdminRequest.value = true
            _adminRequestSubmitFeedback.value = null
            val res = repository.createAdminRequest(
                userName = effectiveName,
                userEmail = effectiveEmail,
                requestType = requestType,
                title = title,
                details = details
            )
            _isSubmittingAdminRequest.value = false
            if (res.isSuccess) {
                _adminRequestSubmitFeedback.value = true to "Request submitted. Status updates and admin notes will appear below."
                postToast("Admin request submitted")
                onSubmitted()
            } else {
                val err = res.exceptionOrNull()
                val msg = if (err is com.google.firebase.firestore.FirebaseFirestoreException &&
                    err.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
                ) {
                    "Admin requests require updated Firestore rules to be deployed first."
                } else {
                    AppErrorMapper.mapFirestoreError(err, "submit admin request")
                }
                _adminRequestSubmitFeedback.value = false to msg
            }
        }
    }

    fun clearSupportFeedback() {
        _supportSubmitFeedback.value = null
    }

    fun clearAdminRequestFeedback() {
        _adminRequestSubmitFeedback.value = null
    }

    // endregion

    override fun onCleared() {
        activeScrapeJob?.cancel()
        super.onCleared()
    }

    companion object {
        private const val TAG = "EmailScoutierVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
