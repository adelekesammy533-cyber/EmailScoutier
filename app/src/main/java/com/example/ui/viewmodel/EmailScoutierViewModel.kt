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
import com.example.worker.CampaignWorkScheduler
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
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
    val isImporting: Boolean = false,
    val errorMessage: String? = null
) {
    val totalCount: Int get() = rows.size
    val completedCount: Int get() = rows.count { it.status != DomainScrapeStatus.PENDING && it.status != DomainScrapeStatus.RUNNING }
    val withEmailsCount: Int get() = rows.count { it.emails.isNotEmpty() }
    val errorOrBlockedCount: Int get() = rows.count { it.status == DomainScrapeStatus.ERROR || it.status == DomainScrapeStatus.BLOCKED_ROBOTS }
    val uniqueEmailCount: Int get() = rows.flatMap { it.emails }.map { it.lowercase() }.distinct().size
    val selectedEmailCount: Int get() = rows.flatMap { it.selectedEmails }.map { it.lowercase() }.distinct().size
}

class EmailScoutierViewModel(
    private val repository: EmailScoutierRepository,
    private val currentUserId: String,
    userDisplayName: String,
    userEmail: String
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
                emit(UiState.Error(rootError.message ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val settingsState: StateFlow<UiState<UserSettings?>> =
        repository.observeUserSettings(currentUserId).asUiState("workspace settings")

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

    private val _isAuthorizingGmail = MutableStateFlow(false)
    val isAuthorizingGmail: StateFlow<Boolean> = _isAuthorizingGmail.asStateFlow()

    private val _isSendingDirectEmail = MutableStateFlow(false)
    val isSendingDirectEmail: StateFlow<Boolean> = _isSendingDirectEmail.asStateFlow()

    private val _directEmailFeedback = MutableStateFlow<String?>(null)
    val directEmailFeedback: StateFlow<String?> = _directEmailFeedback.asStateFlow()

    private val _csvWizard = MutableStateFlow(CsvWizardState())
    val csvWizard: StateFlow<CsvWizardState> = _csvWizard.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureUserSettingsInitialized(userDisplayName, userEmail)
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
        if (alreadyConnected != null) {
            _pendingRejectDuplicates.value = false
            postToast("${alreadyConnected.email} is already connected.")
            return
        }
        connectGmailAccount(context, targetEmail = clean, rejectIfAlreadyConnected = true)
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
                        tokenExpiryEpochMs = account.tokenExpiryEpochMs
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
                            photoUrl = outcome.photoUrl
                        )
                        postToast("Verified ${outcome.emailAddress} with Gmail API")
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
            rejectIfAlreadyConnected = rejectIfAlreadyConnected
        )
        if (res.isSuccess) {
            repository.createNotification(
                NotificationType.ACCOUNT_ACTIVITY,
                "Gmail Account Connected",
                "Authorized ${outcome.emailAddress} for Gmail API outreach."
            )
            postToast("Connected ${outcome.emailAddress}")
        } else {
            postToast(res.exceptionOrNull()?.localizedMessage ?: "Failed to save Gmail account")
        }
    }

    fun setDefaultGmailAccount(account: GmailAccount) {
        viewModelScope.launch {
            val res = repository.setDefaultGmailAccount(account.id)
            postToast(
                if (res.isSuccess) "${account.email} set as default sender"
                else res.exceptionOrNull()?.localizedMessage ?: "Failed to update default account"
            )
        }
    }

    fun updateGmailAccountDailyLimit(account: GmailAccount, dailyLimit: Long) {
        viewModelScope.launch {
            val res = repository.updateGmailAccountDailyLimit(account.id, dailyLimit)
            postToast(
                if (res.isSuccess) "Updated daily limit for ${account.email} to ${dailyLimit.coerceIn(1L, 5000L)}"
                else res.exceptionOrNull()?.localizedMessage ?: "Failed to update daily limit"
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
            postToast(if (res.isSuccess) "Created list \"$name\"" else res.exceptionOrNull()?.localizedMessage ?: "Failed to create list")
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
                    res.exceptionOrNull()?.localizedMessage ?: "Unable to save contact"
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
            } catch (e: Exception) {
                _csvWizard.update {
                    it.copy(errorMessage = e.localizedMessage ?: "Unable to read CSV file")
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
                        errorMessage = res.exceptionOrNull()?.localizedMessage ?: "Import failed"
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
        launchImmediately: Boolean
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

            val canonicalEmail = assignedAccount?.email ?: assignedSenderEmail
            val prepared = campaign.copy(
                senderAccountId = assignedSenderId,
                senderEmail = canonicalEmail,
                senderAccountIds = listOf(assignedSenderId),
                senderEmails = listOfNotNull(canonicalEmail.takeIf { it.isNotBlank() }),
                status = desiredStatus.name,
                totalRecipients = targetCount
            )

            if (isNew) {
                val res = repository.createCampaign(prepared)
                if (res.isSuccess) {
                    val created = res.getOrThrow()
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
                    postToast(res.exceptionOrNull()?.localizedMessage ?: "Failed to create campaign")
                }
            } else {
                val res = repository.updateCampaign(prepared)
                if (res.isSuccess) {
                    if (launchImmediately) {
                        val delayMs = (prepared.scheduledAtEpochMs - System.currentTimeMillis()).coerceAtLeast(0L)
                        CampaignWorkScheduler.enqueueCampaign(context, currentUserId, prepared.id, delayMs)
                        postToast(if (delayMs > 0L) "Campaign scheduled" else "Campaign queued")
                    } else {
                        postToast("Campaign updated")
                    }
                } else {
                    postToast(res.exceptionOrNull()?.localizedMessage ?: "Failed to update campaign")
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
                postToast(res.exceptionOrNull()?.localizedMessage ?: "Failed to start campaign")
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

    fun updateSettings(settings: UserSettings) {
        viewModelScope.launch {
            val res = repository.updateUserSettings(settings)
            postToast(if (res.isSuccess) "Settings saved" else res.exceptionOrNull()?.localizedMessage ?: "Failed to save settings")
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
        val inputs = BulkEmailScraper.parseInputLines(current.rawInput)
        if (inputs.isEmpty()) {
            _bulkScraper.update { it.copy(errorMessage = "Enter at least one domain or URL (one per line).") }
            return
        }
        activeScrapeJob?.cancel()
        val initialRows = inputs.map { input ->
            val previewTarget = BulkEmailScraper.normalizeUrl(input).getOrNull()
            DomainScrapeRow(
                input = input,
                normalizedUrl = previewTarget?.url.orEmpty(),
                domain = previewTarget?.host.orEmpty(),
                status = DomainScrapeStatus.PENDING
            )
        }
        _bulkScraper.update {
            it.copy(
                rows = initialRows,
                isRunning = true,
                errorMessage = null
            )
        }
        val checkSubpages = current.checkContactPages
        val semaphore = Semaphore(3)

        activeScrapeJob = viewModelScope.launch {
            try {
                initialRows.map { row ->
                    async {
                        semaphore.withPermit {
                            updateScraperRow(row.id) { it.copy(status = DomainScrapeStatus.RUNNING, errorMessage = null) }
                            val result = BulkEmailScraper.scrapeRow(
                                row = row,
                                checkContactPages = checkSubpages
                            )
                            updateScraperRow(row.id) { result }
                        }
                    }
                }.awaitAll()
            } catch (e: CancellationException) {
                _bulkScraper.update { state ->
                    state.copy(
                        rows = state.rows.map { r ->
                            if (r.status == DomainScrapeStatus.PENDING || r.status == DomainScrapeStatus.RUNNING) {
                                r.copy(status = DomainScrapeStatus.CANCELLED)
                            } else r
                        }
                    )
                }
                throw e
            } finally {
                _bulkScraper.update { it.copy(isRunning = false) }
            }
            val done = _bulkScraper.value
            postToast("Scan complete: ${done.uniqueEmailCount} unique emails found across ${done.withEmailsCount}/${done.totalCount} domains.")
        }
    }

    fun stopBulkScrape() {
        activeScrapeJob?.cancel()
        activeScrapeJob = null
        _bulkScraper.update { state ->
            state.copy(
                isRunning = false,
                rows = state.rows.map { r ->
                    if (r.status == DomainScrapeStatus.PENDING || r.status == DomainScrapeStatus.RUNNING) {
                        r.copy(status = DomainScrapeStatus.CANCELLED)
                    } else r
                }
            )
        }
        postToast("Domain scan stopped")
    }

    fun retryScraperRow(rowId: String) {
        val target = _bulkScraper.value.rows.firstOrNull { it.id == rowId } ?: return
        val checkSubpages = _bulkScraper.value.checkContactPages
        viewModelScope.launch {
            updateScraperRow(rowId) { it.copy(status = DomainScrapeStatus.RUNNING, errorMessage = null) }
            val result = BulkEmailScraper.scrapeRow(
                row = target.copy(emails = emptyList(), pagesChecked = emptyList(), selectedEmails = emptySet()),
                checkContactPages = checkSubpages
            )
            updateScraperRow(rowId) { result }
        }
    }

    fun removeScraperRow(rowId: String) {
        _bulkScraper.update { state ->
            state.copy(rows = state.rows.filterNot { it.id == rowId })
        }
    }

    fun clearScraperResults() {
        activeScrapeJob?.cancel()
        activeScrapeJob = null
        _bulkScraper.update {
            it.copy(rows = emptyList(), isRunning = false, errorMessage = null)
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

    fun importSelectedScrapedEmails(listId: String, listName: String) {
        val rows = _bulkScraper.value.rows
        val existingEmails = (contactsState.value as? UiState.Success)?.data
            ?.map { it.email.trim().lowercase() }
            ?.toSet()
            .orEmpty()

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
                    contactsToImport.add(
                        Contact(
                            email = normalized,
                            company = row.domain.removePrefix("www.").take(120),
                            listId = listId,
                            listName = listName,
                            tags = listOf("domain-finder"),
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
                    postToast(res.exceptionOrNull()?.localizedMessage ?: "Failed to import scraped contacts")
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

    override fun onCleared() {
        activeScrapeJob?.cancel()
        super.onCleared()
    }

    // endregion

    companion object {
        private const val TAG = "EmailScoutierVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
