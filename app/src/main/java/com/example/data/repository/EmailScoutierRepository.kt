package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.AdminRequest
import com.example.data.model.AdminRequestStatus
import com.example.data.model.AdminRequestType
import com.example.data.model.AppNotification
import com.example.data.model.AssistantConfig
import com.example.data.model.Campaign
import com.example.data.model.CampaignLog
import com.example.data.model.CampaignLogStatus
import com.example.data.model.CampaignStatus
import com.example.data.model.Contact
import com.example.data.model.ContactList
import com.example.data.model.ContactSource
import com.example.data.model.ContactStatus
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus
import com.example.data.model.NotificationType
import com.example.data.model.PremiumEntitlement
import com.example.data.model.SupportMessage
import com.example.data.model.SupportMessageCategory
import com.example.data.model.SupportMessageStatus
import com.example.data.model.SupportValidation
import com.example.data.model.UserSettings
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.worker.RedeemCodeManager
import com.example.worker.RedeemCodeOutcome
import com.example.worker.RedeemValidationResult
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class EmailScoutierRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    private fun <T> Flow<T>.logFirestoreErrors(
        uid: String,
        op: OperationType,
        path: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
        throw error
    }

    // region Realtime Observers

    fun observeUserSettings(userId: String): Flow<UserSettings?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId"
        emitAll(
            userDoc(userId).snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .logFirestoreErrors(userId, OperationType.GET, path)
        )
    }

    fun observeGmailAccounts(userId: String): Flow<List<GmailAccount>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/gmail_accounts"
        emitAll(
            userDoc(userId).collection("gmail_accounts")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(GmailAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    fun observeContactLists(userId: String): Flow<List<ContactList>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/contact_lists"
        emitAll(
            userDoc(userId).collection("contact_lists")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(ContactList::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    fun observeContacts(userId: String): Flow<List<Contact>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/contacts"
        emitAll(
            userDoc(userId).collection("contacts")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(Contact::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    fun observeCampaigns(userId: String): Flow<List<Campaign>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/campaigns"
        emitAll(
            userDoc(userId).collection("campaigns")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(Campaign::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    fun observeCampaignLogs(userId: String, campaignId: String): Flow<List<CampaignLog>> = flow {
        require(userId.isNotBlank() && campaignId.isNotBlank()) { "IDs must not be blank" }
        val path = "users/$userId/campaigns/$campaignId/logs"
        emitAll(
            userDoc(userId).collection("campaigns").document(campaignId).collection("logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(250)
                .snapshots()
                .map { snap -> snap.toObjects(CampaignLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    suspend fun fetchSubmittedCampaignLogs(
        userId: String,
        campaigns: List<Campaign>,
        maxCampaigns: Int = 25,
        perCampaignLimit: Long = 100L
    ): List<CampaignLog> {
        if (userId.isBlank() || campaigns.isEmpty()) return emptyList()
        val results = mutableListOf<CampaignLog>()
        campaigns.take(maxCampaigns).forEach { campaign ->
            if (campaign.id.isBlank()) return@forEach
            val snap = runCatching {
                userDoc(userId)
                    .collection("campaigns")
                    .document(campaign.id)
                    .collection("logs")
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(perCampaignLimit)
                    .get()
                    .await()
            }.getOrNull() ?: return@forEach
            val logs = snap.toObjects(CampaignLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .filter { it.logStatus == CampaignLogStatus.SUBMITTED }
            results.addAll(logs)
        }
        return results.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
    }

    fun observeNotifications(userId: String): Flow<List<AppNotification>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/notifications"
        emitAll(
            userDoc(userId).collection("notifications")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snap -> snap.toObjects(AppNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    // endregion

    // region User Settings

    private suspend fun healOrCreateBaseUserSettingsDoc(
        uid: String,
        displayName: String = auth.currentUser?.displayName.orEmpty(),
        email: String = auth.currentUser?.email.orEmpty()
    ) {
        val docRef = userDoc(uid)
        val snap = docRef.get().await()
        if (!snap.exists()) {
            val payload = mapOf(
                "userId" to uid,
                "displayName" to displayName.trim().take(120).ifBlank { "Workspace User" },
                "email" to email.trim().take(254),
                "dailySendQuota" to 200L,
                "defaultSendIntervalSec" to 15L,
                "notifyCampaignStart" to true,
                "notifyCampaignComplete" to true,
                "notifyCampaignError" to true,
                "notifyGmailAuth" to true,
                "unsubscribeFooterEnabled" to true,
                "unsubscribeFooterText" to "If you prefer not to receive future emails, simply reply with UNSUBSCRIBE.",
                "verificationGateEnforced" to true,
                "emailVerified" to (auth.currentUser?.isEmailVerified == true),
                "emailVerifiedAtMs" to if (auth.currentUser?.isEmailVerified == true) System.currentTimeMillis() else 0L,
                "emailVerificationPending" to false,
                "phoneVerified" to !auth.currentUser?.phoneNumber.isNullOrBlank(),
                "phoneVerifiedNumber" to auth.currentUser?.phoneNumber.orEmpty(),
                "phoneVerifiedAtMs" to if (!auth.currentUser?.phoneNumber.isNullOrBlank()) System.currentTimeMillis() else 0L,
                "phoneVerificationPending" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
        }
    }

    suspend fun ensureUserSettingsInitialized(
        displayName: String,
        email: String
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            docPath = userDoc(uid).path
            kotlinx.coroutines.withTimeout(15_000L) {
                healOrCreateBaseUserSettingsDoc(uid, displayName, email)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            (t as? Exception)?.let { handleFirestoreError(it, OperationType.WRITE, docPath) }
            Result.failure(t)
        }
    }

    suspend fun updateUserSettings(settings: UserSettings): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid)
            docPath = docRef.path
            kotlinx.coroutines.withTimeout(15_000L) {
                healOrCreateBaseUserSettingsDoc(uid, settings.displayName, settings.email)
                val payload = mapOf(
                    "displayName" to settings.displayName.trim().take(120),
                    "email" to settings.email.trim().take(254),
                    "dailySendQuota" to settings.dailySendQuota.coerceIn(1L, 5000L),
                    "defaultSendIntervalSec" to settings.defaultSendIntervalSec.coerceIn(3L, 3600L),
                    "notifyCampaignStart" to settings.notifyCampaignStart,
                    "notifyCampaignComplete" to settings.notifyCampaignComplete,
                    "notifyCampaignError" to settings.notifyCampaignError,
                    "notifyGmailAuth" to settings.notifyGmailAuth,
                    "unsubscribeFooterEnabled" to settings.unsubscribeFooterEnabled,
                    "unsubscribeFooterText" to settings.unsubscribeFooterText.trim().take(500),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            (t as? Exception)?.let { handleFirestoreError(it, OperationType.UPDATE, docPath) }
            Result.failure(t)
        }
    }

    suspend fun saveUserProfile(
        form: com.example.profile.UserProfileForm,
        fallbackEmail: String
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid)
            docPath = docRef.path
            kotlinx.coroutines.withTimeout(15_000L) {
                val snap = docRef.get().await()
                val cleanName = form.fullName.trim().take(120)
                val cleanPhone = form.phoneNumber.trim().take(40)
                val cleanCountry = form.country.trim().take(80)
                val cleanCity = form.city.trim().take(80)
                val cleanRole = form.businessRole.trim().take(120)
                val cleanWebsite = com.example.profile.ProfileValidator.normalizeWebsite(form.website).take(240)
                val cleanAvatarType = form.avatarType.trim().uppercase()
                val cleanAvatarValue = form.avatarValue.trim().take(80_000)
                val nowMs = System.currentTimeMillis()

                if (!snap.exists()) {
                    val authPhone = auth.currentUser?.phoneNumber.orEmpty()
                    val matchesAuthPhone = authPhone.isNotBlank() &&
                        com.example.auth.VerificationSupport.combineToE164("", authPhone) ==
                        com.example.auth.VerificationSupport.combineToE164("", cleanPhone)
                    val payload = mapOf(
                        "userId" to uid,
                        "displayName" to cleanName,
                        "email" to (auth.currentUser?.email ?: fallbackEmail).trim().take(254),
                        "dailySendQuota" to 200L,
                        "defaultSendIntervalSec" to 15L,
                        "notifyCampaignStart" to true,
                        "notifyCampaignComplete" to true,
                        "notifyCampaignError" to true,
                        "notifyGmailAuth" to true,
                        "unsubscribeFooterEnabled" to true,
                        "unsubscribeFooterText" to "If you prefer not to receive future emails, simply reply with UNSUBSCRIBE.",
                        "profileCompleted" to true,
                        "phoneNumber" to cleanPhone,
                        "country" to cleanCountry,
                        "city" to cleanCity,
                        "businessRole" to cleanRole,
                        "website" to cleanWebsite,
                        "avatarType" to cleanAvatarType,
                        "avatarValue" to cleanAvatarValue,
                        "avatarUpdatedAtMs" to nowMs,
                        "verificationGateEnforced" to true,
                        "emailVerified" to (auth.currentUser?.isEmailVerified == true),
                        "emailVerifiedAtMs" to if (auth.currentUser?.isEmailVerified == true) nowMs else 0L,
                        "emailVerificationPending" to false,
                        "phoneVerified" to matchesAuthPhone,
                        "phoneVerifiedNumber" to if (matchesAuthPhone) authPhone else "",
                        "phoneVerifiedAtMs" to if (matchesAuthPhone) nowMs else 0L,
                        "phoneVerificationPending" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    docRef.set(payload).await()
                } else {
                    val prevVerifiedNumber = snap.getString("phoneVerifiedNumber").orEmpty()
                    val prevNormalized = com.example.auth.VerificationSupport.combineToE164("", prevVerifiedNumber)
                    val newNormalized = com.example.auth.VerificationSupport.combineToE164("", cleanPhone)
                    val wasProfileCompleted = snap.getBoolean("profileCompleted") == true
                    val prevGateEnforced = snap.getBoolean("verificationGateEnforced") == true
                    val phoneChanged = prevNormalized.isNotBlank() && newNormalized != prevNormalized
                    val payload = mutableMapOf<String, Any>(
                        "displayName" to cleanName,
                        "profileCompleted" to true,
                        "phoneNumber" to cleanPhone,
                        "country" to cleanCountry,
                        "city" to cleanCity,
                        "businessRole" to cleanRole,
                        "website" to cleanWebsite,
                        "avatarType" to cleanAvatarType,
                        "avatarValue" to cleanAvatarValue,
                        "avatarUpdatedAtMs" to nowMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    // Enforce verification gate for incomplete accounts; preserve grandfathered legacy users
                    if (!wasProfileCompleted || prevGateEnforced) {
                        payload["verificationGateEnforced"] = true
                    }
                    if (phoneChanged) {
                        payload["phoneVerified"] = false
                        payload["phoneVerifiedNumber"] = ""
                        payload["phoneVerifiedAtMs"] = 0L
                    }
                    docRef.update(payload).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            (t as? Exception)?.let { handleFirestoreError(it, OperationType.UPDATE, docPath) }
            Result.failure(t)
        }
    }

    suspend fun recordEmailVerified(): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid)
            docPath = docRef.path
            kotlinx.coroutines.withTimeout(15_000L) {
                healOrCreateBaseUserSettingsDoc(uid)
                val payload = mapOf(
                    "emailVerified" to true,
                    "emailVerifiedAtMs" to System.currentTimeMillis(),
                    "emailVerificationPending" to false,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            (t as? Exception)?.let { handleFirestoreError(it, OperationType.UPDATE, docPath) }
            Result.failure(t)
        }
    }

    suspend fun recordPhoneVerified(e164Phone: String): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid)
            docPath = docRef.path
            val clean = e164Phone.trim().take(40)
            kotlinx.coroutines.withTimeout(15_000L) {
                healOrCreateBaseUserSettingsDoc(uid)
                val payload = mapOf(
                    "phoneNumber" to clean,
                    "phoneVerified" to true,
                    "phoneVerifiedNumber" to clean,
                    "phoneVerifiedAtMs" to System.currentTimeMillis(),
                    "phoneVerificationPending" to false,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            (t as? Exception)?.let { handleFirestoreError(it, OperationType.UPDATE, docPath) }
            Result.failure(t)
        }
    }

    suspend fun updatePhoneNumberOnly(e164Phone: String): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid)
            docPath = docRef.path
            val clean = e164Phone.trim().take(40)
            kotlinx.coroutines.withTimeout(15_000L) {
                healOrCreateBaseUserSettingsDoc(uid)
                val payload = mapOf(
                    "phoneNumber" to clean,
                    "phoneVerified" to false,
                    "phoneVerifiedNumber" to "",
                    "phoneVerifiedAtMs" to 0L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            (t as? Exception)?.let { handleFirestoreError(it, OperationType.UPDATE, docPath) }
            Result.failure(t)
        }
    }

    suspend fun updateVerificationPendingFlags(
        emailPending: Boolean? = null,
        phonePending: Boolean? = null
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid)
            docPath = docRef.path
            kotlinx.coroutines.withTimeout(12_000L) {
                healOrCreateBaseUserSettingsDoc(uid)
                val updates = mutableMapOf<String, Any>(
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (emailPending != null) updates["emailVerificationPending"] = emailPending
                if (phonePending != null) updates["phoneVerificationPending"] = phonePending
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            (t as? Exception)?.let { handleFirestoreError(it, OperationType.UPDATE, docPath) }
            Result.failure(t)
        }
    }

    // endregion

    // region Gmail Accounts

    suspend fun upsertGmailAccount(
        email: String,
        displayName: String,
        googleAccountId: String = "",
        photoUrl: String = "",
        encryptedAccessToken: String = "",
        encryptedRefreshToken: String = "",
        tokenExpiryEpochMs: Long = 0L,
        dailyLimit: Long = 200L,
        hasModifyScope: Boolean = false,
        rejectIfAlreadyConnected: Boolean = false
    ): Result<String> {
        var docPath = "users/unauthenticated/gmail_accounts"
        return try {
            val uid = requireUserId()
            // Ensure the Firebase Auth ID token is ready before executing Firestore rules-checked read/writes
            try {
                auth.currentUser?.getIdToken(false)?.await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Proceed with cached auth state if token refresh cannot reach network
            }
            val normalizedEmail = email.trim().lowercase().take(254)
            require(normalizedEmail.length >= 3) { "Invalid Gmail address" }
            val safeId = normalizedEmail.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
            val collection = userDoc(uid).collection("gmail_accounts")
            val docRef = collection.document(safeId)
            docPath = docRef.path
            val existing = docRef.get().await()
            val allAccountsSnap = collection.get().await()
            if (rejectIfAlreadyConnected) {
                val duplicateDoc = allAccountsSnap.documents.firstOrNull { doc ->
                    val statusConnected = doc.getString("status") == GmailAccountStatus.CONNECTED.name
                    if (!statusConnected) return@firstOrNull false
                    val sameEmail = doc.id == safeId ||
                        doc.getString("email").orEmpty().equals(normalizedEmail, ignoreCase = true)
                    val sameGoogleId = googleAccountId.isNotBlank() &&
                        doc.getString("googleAccountId").orEmpty() == googleAccountId.trim()
                    sameEmail || sameGoogleId
                }
                if (duplicateDoc != null) {
                    val dupEmail = duplicateDoc.getString("email").orEmpty().ifBlank { normalizedEmail }
                    return Result.failure(
                        IllegalStateException("$dupEmail is already connected.")
                    )
                }
            }
            if (existing.exists() && existing.get("createdAt") != null) {
                val updates = mutableMapOf<String, Any?>(
                    "displayName" to displayName.trim().take(120).ifBlank { normalizedEmail },
                    "googleAccountId" to googleAccountId.trim().take(128),
                    "photoUrl" to photoUrl.trim().take(1000),
                    "encryptedAccessToken" to encryptedAccessToken.take(4096),
                    "encryptedRefreshToken" to encryptedRefreshToken.take(4096),
                    "tokenExpiryEpochMs" to tokenExpiryEpochMs.coerceAtLeast(0L),
                    "status" to GmailAccountStatus.CONNECTED.name,
                    "hasModifyScope" to hasModifyScope,
                    "dailyLimit" to dailyLimit.coerceIn(1L, 5000L),
                    "lastError" to null,
                    "lastVerifiedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (existing.get("dailySentCount") == null) updates["dailySentCount"] = 0L
                if (existing.get("totalSentCount") == null) updates["totalSentCount"] = 0L
                if (existing.get("defaultAccount") == null) updates["defaultAccount"] = false
                docRef.update(updates).await()
            } else {
                val shouldBeDefault = allAccountsSnap.isEmpty ||
                    allAccountsSnap.documents.none { it.getBoolean("defaultAccount") == true }
                val payload = mapOf(
                    "userId" to uid,
                    "email" to normalizedEmail,
                    "displayName" to displayName.trim().take(120).ifBlank { normalizedEmail },
                    "googleAccountId" to googleAccountId.trim().take(128),
                    "photoUrl" to photoUrl.trim().take(1000),
                    "encryptedAccessToken" to encryptedAccessToken.take(4096),
                    "encryptedRefreshToken" to encryptedRefreshToken.take(4096),
                    "tokenExpiryEpochMs" to tokenExpiryEpochMs.coerceAtLeast(0L),
                    "status" to GmailAccountStatus.CONNECTED.name,
                    "defaultAccount" to shouldBeDefault,
                    "hasModifyScope" to hasModifyScope,
                    "dailySentCount" to 0L,
                    "dailyLimit" to dailyLimit.coerceIn(1L, 5000L),
                    "totalSentCount" to 0L,
                    "lastVerifiedAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(safeId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun setDefaultGmailAccount(accountId: String): Result<Unit> {
        var docPath = "users/unauthenticated/gmail_accounts/$accountId"
        return try {
            val uid = requireUserId()
            require(accountId.isNotBlank())
            val col = userDoc(uid).collection("gmail_accounts")
            docPath = col.path
            val snapshot = col.get().await()
            val targetExists = snapshot.documents.any { it.id == accountId }
            require(targetExists) { "Selected Gmail account was not found." }
            val batch = db.batch()
            snapshot.documents.forEach { doc ->
                batch.update(
                    doc.reference,
                    mapOf(
                        "defaultAccount" to (doc.id == accountId),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateGmailAccountDailyLimit(accountId: String, dailyLimit: Long): Result<Unit> {
        var docPath = "users/unauthenticated/gmail_accounts/$accountId"
        return try {
            val uid = requireUserId()
            require(accountId.isNotBlank())
            val docRef = userDoc(uid).collection("gmail_accounts").document(accountId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "dailyLimit" to dailyLimit.coerceIn(1L, 5000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordDirectEmailSent(userId: String, accountId: String): Result<Unit> {
        var docPath = "users/$userId/gmail_accounts/$accountId"
        return try {
            require(userId.isNotBlank() && accountId.isNotBlank())
            val docRef = userDoc(userId).collection("gmail_accounts").document(accountId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "dailySentCount" to FieldValue.increment(1L),
                    "totalSentCount" to FieldValue.increment(1L),
                    "lastUsedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateGmailAccountStatus(
        accountId: String,
        status: GmailAccountStatus,
        lastError: String? = null,
        dailyLimit: Long? = null,
        encryptedAccessToken: String? = null,
        tokenExpiryEpochMs: Long? = null,
        displayName: String? = null,
        googleAccountId: String? = null,
        photoUrl: String? = null,
        hasModifyScope: Boolean? = null
    ): Result<Unit> {
        var docPath = "users/unauthenticated/gmail_accounts/$accountId"
        return try {
            val uid = requireUserId()
            require(accountId.isNotBlank())
            val docRef = userDoc(uid).collection("gmail_accounts").document(accountId)
            docPath = docRef.path
            val updates = mutableMapOf<String, Any?>(
                "status" to status.name,
                "lastError" to lastError?.take(1000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (status == GmailAccountStatus.CONNECTED) {
                updates["lastVerifiedAt"] = FieldValue.serverTimestamp()
            }
            if (status == GmailAccountStatus.DISCONNECTED || status == GmailAccountStatus.TOKEN_EXPIRED) {
                updates["encryptedAccessToken"] = ""
                updates["tokenExpiryEpochMs"] = 0L
            }
            if (dailyLimit != null) {
                updates["dailyLimit"] = dailyLimit.coerceIn(1L, 5000L)
            }
            if (encryptedAccessToken != null) {
                updates["encryptedAccessToken"] = encryptedAccessToken.take(4096)
            }
            if (tokenExpiryEpochMs != null) {
                updates["tokenExpiryEpochMs"] = tokenExpiryEpochMs.coerceAtLeast(0L)
            }
            if (!displayName.isNullOrBlank()) {
                updates["displayName"] = displayName.trim().take(120)
            }
            if (!googleAccountId.isNullOrBlank()) {
                updates["googleAccountId"] = googleAccountId.trim().take(128)
            }
            if (!photoUrl.isNullOrBlank()) {
                updates["photoUrl"] = photoUrl.trim().take(1000)
            }
            if (hasModifyScope != null) {
                updates["hasModifyScope"] = hasModifyScope
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteGmailAccount(accountId: String): Result<Unit> {
        var docPath = "users/unauthenticated/gmail_accounts/$accountId"
        return try {
            val uid = requireUserId()
            val col = userDoc(uid).collection("gmail_accounts")
            val docRef = col.document(accountId)
            docPath = docRef.path
            val snap = docRef.get().await()
            val wasDefault = snap.getBoolean("defaultAccount") == true
            docRef.delete().await()
            if (wasDefault) {
                val remaining = col.get().await().documents
                val replacement = remaining.firstOrNull {
                    it.getString("status") == GmailAccountStatus.CONNECTED.name
                } ?: remaining.firstOrNull()
                replacement?.reference?.update(
                    mapOf(
                        "defaultAccount" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )?.await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // endregion

    // region Contact Lists & Contacts

    suspend fun createContactList(name: String, description: String): Result<ContactList> {
        var docPath = "users/unauthenticated/contact_lists"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "List name cannot be empty" }
            val docRef = userDoc(uid).collection("contact_lists").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "description" to description.trim().take(250),
                "contactCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(
                ContactList(
                    id = docRef.id,
                    userId = uid,
                    name = cleanName,
                    description = description.trim().take(250),
                    contactCount = 0L
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteContactList(listId: String): Result<Unit> {
        var docPath = "users/unauthenticated/contact_lists/$listId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("contact_lists").document(listId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addContact(contact: Contact): Result<Unit> {
        var docPath = "users/unauthenticated/contacts"
        return try {
            val uid = requireUserId()
            val normalizedEmail = contact.email.trim().lowercase().take(254)
            require(normalizedEmail.length >= 3 && normalizedEmail.contains("@")) {
                "Enter a valid email address"
            }
            val docRef = userDoc(uid).collection("contacts").document()
            docPath = docRef.path
            val safeTags = contact.tags.map { it.trim().take(40) }.filter { it.isNotBlank() }.take(10)
            val payload = mapOf(
                "userId" to uid,
                "email" to normalizedEmail,
                "firstName" to contact.firstName.trim().take(80),
                "lastName" to contact.lastName.trim().take(80),
                "company" to contact.company.trim().take(120),
                "role" to contact.role.trim().take(120),
                "listId" to contact.listId.trim().take(128),
                "listName" to contact.listName.trim().take(80),
                "tags" to safeTags,
                "status" to contact.contactStatus.name,
                "source" to contact.source,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            if (contact.listId.isNotBlank()) {
                runCatching {
                    userDoc(uid).collection("contact_lists").document(contact.listId)
                        .update(
                            mapOf(
                                "contactCount" to FieldValue.increment(1L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateContact(contact: Contact): Result<Unit> {
        var docPath = "users/unauthenticated/contacts/${contact.id}"
        return try {
            val uid = requireUserId()
            require(contact.id.isNotBlank()) { "Contact ID must not be blank" }
            val normalizedEmail = contact.email.trim().lowercase().take(254)
            require(normalizedEmail.length >= 3 && normalizedEmail.contains("@")) {
                "Enter a valid email address"
            }
            val docRef = userDoc(uid).collection("contacts").document(contact.id)
            docPath = docRef.path
            val safeTags = contact.tags.map { it.trim().take(40) }.filter { it.isNotBlank() }.take(10)
            val payload = mapOf(
                "email" to normalizedEmail,
                "firstName" to contact.firstName.trim().take(80),
                "lastName" to contact.lastName.trim().take(80),
                "company" to contact.company.trim().take(120),
                "role" to contact.role.trim().take(120),
                "listId" to contact.listId.trim().take(128),
                "listName" to contact.listName.trim().take(80),
                "tags" to safeTags,
                "status" to contact.contactStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteContacts(contactIds: List<String>): Result<Unit> {
        var docPath = "users/unauthenticated/contacts"
        return try {
            val uid = requireUserId()
            val collection = userDoc(uid).collection("contacts")
            docPath = collection.path
            contactIds.filter { it.isNotBlank() }.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id -> batch.delete(collection.document(id)) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun bulkUpdateContactStatus(
        contactIds: List<String>,
        status: ContactStatus
    ): Result<Unit> {
        var docPath = "users/unauthenticated/contacts"
        return try {
            val uid = requireUserId()
            val collection = userDoc(uid).collection("contacts")
            docPath = collection.path
            contactIds.filter { it.isNotBlank() }.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id ->
                    batch.update(
                        collection.document(id),
                        mapOf(
                            "status" to status.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun batchImportContacts(
        contacts: List<Contact>,
        listId: String,
        listName: String
    ): Result<Int> {
        var docPath = "users/unauthenticated/contacts"
        return try {
            val uid = requireUserId()
            val collection = userDoc(uid).collection("contacts")
            docPath = collection.path
            var inserted = 0
            contacts.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { c ->
                    val docRef = collection.document()
                    val payload = mapOf(
                        "userId" to uid,
                        "email" to c.email.trim().lowercase().take(254),
                        "firstName" to c.firstName.trim().take(80),
                        "lastName" to c.lastName.trim().take(80),
                        "company" to c.company.trim().take(120),
                        "role" to c.role.trim().take(120),
                        "listId" to listId.take(128),
                        "listName" to listName.take(80),
                        "tags" to c.tags.map { it.trim().take(40) }.filter { it.isNotBlank() }.take(10),
                        "status" to ContactStatus.ACTIVE.name,
                        "source" to ContactSource.CSV_IMPORT.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    batch.set(docRef, payload)
                    inserted++
                }
                batch.commit().await()
            }
            if (listId.isNotBlank() && inserted > 0) {
                runCatching {
                    userDoc(uid).collection("contact_lists").document(listId)
                        .update(
                            mapOf(
                                "contactCount" to FieldValue.increment(inserted.toLong()),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                }
            }
            Result.success(inserted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    // endregion

    // region Campaigns & Logs

    suspend fun createCampaign(campaign: Campaign): Result<Campaign> {
        var docPath = "users/unauthenticated/campaigns"
        return try {
            val uid = requireUserId()
            val cleanName = campaign.name.trim().take(120)
            val cleanSubject = campaign.subject.trim().take(240)
            val cleanBody = campaign.bodyTemplate.trim().take(20000)
            require(cleanName.isNotEmpty() && cleanSubject.isNotEmpty() && cleanBody.isNotEmpty()) {
                "Campaign name, subject, and message body are required"
            }
            val senderIds = campaign.resolvedSenderAccountIds().map { it.take(128) }.take(20)
            val senderEmails = campaign.resolvedSenderEmails().map { it.take(254) }.take(20)
            val docRef = userDoc(uid).collection("campaigns").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "subject" to cleanSubject,
                "bodyTemplate" to cleanBody,
                "listId" to campaign.listId.ifBlank { "ALL_ACTIVE" }.take(128),
                "listName" to campaign.listName.ifBlank { "All Active Contacts" }.take(80),
                "senderAccountId" to senderIds.firstOrNull().orEmpty(),
                "senderEmail" to senderEmails.firstOrNull().orEmpty(),
                "senderAccountIds" to senderIds,
                "senderEmails" to senderEmails,
                "status" to campaign.campaignStatus.name,
                "intervalSeconds" to campaign.intervalSeconds.coerceIn(3L, 3600L),
                "scheduledAtEpochMs" to campaign.scheduledAtEpochMs.coerceAtLeast(0L),
                "totalRecipients" to campaign.totalRecipients.coerceAtLeast(0L),
                "processedCount" to 0L,
                "submittedCount" to 0L,
                "failedCount" to 0L,
                "suppressedSkippedCount" to 0L,
                "lastSentContactId" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(
                campaign.copy(
                    id = docRef.id,
                    userId = uid,
                    senderAccountId = senderIds.firstOrNull().orEmpty(),
                    senderEmail = senderEmails.firstOrNull().orEmpty(),
                    senderAccountIds = senderIds,
                    senderEmails = senderEmails
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateCampaign(campaign: Campaign): Result<Unit> {
        var docPath = "users/unauthenticated/campaigns/${campaign.id}"
        return try {
            val uid = requireUserId()
            require(campaign.id.isNotBlank()) { "Campaign ID must not be blank" }
            val senderIds = campaign.resolvedSenderAccountIds().map { it.take(128) }.take(20)
            val senderEmails = campaign.resolvedSenderEmails().map { it.take(254) }.take(20)
            val docRef = userDoc(uid).collection("campaigns").document(campaign.id)
            docPath = docRef.path
            val payload = mapOf(
                "name" to campaign.name.trim().take(120),
                "subject" to campaign.subject.trim().take(240),
                "bodyTemplate" to campaign.bodyTemplate.trim().take(20000),
                "listId" to campaign.listId.ifBlank { "ALL_ACTIVE" }.take(128),
                "listName" to campaign.listName.ifBlank { "All Active Contacts" }.take(80),
                "senderAccountId" to senderIds.firstOrNull().orEmpty(),
                "senderEmail" to senderEmails.firstOrNull().orEmpty(),
                "senderAccountIds" to senderIds,
                "senderEmails" to senderEmails,
                "status" to campaign.campaignStatus.name,
                "intervalSeconds" to campaign.intervalSeconds.coerceIn(3L, 3600L),
                "scheduledAtEpochMs" to campaign.scheduledAtEpochMs.coerceAtLeast(0L),
                "totalRecipients" to campaign.totalRecipients.coerceAtLeast(0L),
                "lastError" to campaign.lastError?.take(1000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun transitionCampaignStatus(
        campaignId: String,
        newStatus: CampaignStatus,
        totalRecipients: Long? = null,
        lastError: String? = null,
        markStarted: Boolean = false,
        markCompleted: Boolean = false
    ): Result<Unit> {
        var docPath = "users/unauthenticated/campaigns/$campaignId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("campaigns").document(campaignId)
            docPath = docRef.path
            val updates = mutableMapOf<String, Any?>(
                "status" to newStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (totalRecipients != null) {
                updates["totalRecipients"] = totalRecipients.coerceAtLeast(0L)
            }
            if (lastError != null || newStatus == CampaignStatus.RUNNING || newStatus == CampaignStatus.QUEUED) {
                updates["lastError"] = lastError?.take(1000)
            }
            if (markStarted) {
                updates["startedAt"] = FieldValue.serverTimestamp()
            }
            if (markCompleted) {
                updates["completedAt"] = FieldValue.serverTimestamp()
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun duplicateCampaign(source: Campaign): Result<Campaign> {
        val copy = source.copy(
            id = "",
            name = "${source.name} (Copy)".take(120),
            status = CampaignStatus.DRAFT.name,
            scheduledAtEpochMs = 0L,
            processedCount = 0L,
            submittedCount = 0L,
            failedCount = 0L,
            suppressedSkippedCount = 0L,
            lastSentContactId = "",
            lastError = null,
            startedAt = null,
            completedAt = null,
            createdAt = null,
            updatedAt = null
        )
        return createCampaign(copy)
    }

    suspend fun deleteCampaign(campaignId: String): Result<Unit> {
        var docPath = "users/unauthenticated/campaigns/$campaignId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("campaigns").document(campaignId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun getCampaignOnce(userId: String, campaignId: String): Campaign? {
        return userDoc(userId).collection("campaigns").document(campaignId)
            .get().await()
            .toObject(Campaign::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    }

    suspend fun getUserSettingsOnce(userId: String): UserSettings? {
        return userDoc(userId).get().await()
            .toObject(UserSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    }

    suspend fun getGmailAccountOnce(userId: String, accountId: String): GmailAccount? {
        return userDoc(userId).collection("gmail_accounts").document(accountId)
            .get().await()
            .toObject(GmailAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    }

    suspend fun getContactsForCampaignOnce(userId: String, listId: String): List<Contact> {
        val snap = userDoc(userId).collection("contacts").get().await()
        val all = snap.toObjects(Contact::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        return if (listId == "ALL_ACTIVE" || listId.isBlank()) {
            all
        } else {
            all.filter { it.listId == listId }
        }
    }

    suspend fun getLoggedContactIdsOnce(userId: String, campaignId: String): Set<String> {
        val snap = userDoc(userId).collection("campaigns").document(campaignId)
            .collection("logs").get().await()
        return snap.documents.mapNotNull { it.getString("contactId") }.toSet()
    }

    /**
     * Removes only FAILED log entries for [campaignId] and adjusts counters so a subsequent
     * worker run retries only failed stores without double-sending to SUBMITTED or SKIPPED ones.
     */
    suspend fun retryFailedCampaignLogs(userId: String, campaignId: String): Result<Int> {
        var docPath = "users/$userId/campaigns/$campaignId/logs"
        return try {
            val campRef = userDoc(userId).collection("campaigns").document(campaignId)
            val failedSnap = campRef.collection("logs")
                .whereEqualTo("status", CampaignLogStatus.FAILED.name)
                .get()
                .await()
            val failedDocs = failedSnap.documents
            if (failedDocs.isEmpty()) return Result.success(0)

            failedDocs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }
            val removed = failedDocs.size.toLong()
            val campSnap = campRef.get().await()
            val curProcessed = campSnap.getLong("processedCount") ?: 0L
            val curFailed = campSnap.getLong("failedCount") ?: 0L
            docPath = campRef.path
            campRef.update(
                mapOf(
                    "processedCount" to (curProcessed - removed).coerceAtLeast(0L),
                    "failedCount" to (curFailed - removed).coerceAtLeast(0L),
                    "lastError" to null,
                    "status" to CampaignStatus.QUEUED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(failedDocs.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun getAllContactIdsByEmailOnce(userId: String): Map<String, String> {
        val snap = userDoc(userId).collection("contacts").get().await()
        return buildMap {
            snap.documents.forEach { doc ->
                val email = doc.getString("email")?.trim()?.lowercase().orEmpty()
                if (email.isNotBlank()) put(email, doc.id)
            }
        }
    }

    suspend fun recordCampaignSendResult(
        userId: String,
        campaignId: String,
        senderAccountId: String,
        contact: Contact,
        senderEmail: String,
        status: CampaignLogStatus,
        gmailMessageId: String? = null,
        errorMessage: String? = null
    ): Result<Unit> {
        var docPath = "users/$userId/campaigns/$campaignId/logs"
        return try {
            val campRef = userDoc(userId).collection("campaigns").document(campaignId)
            val logRef = campRef.collection("logs").document()
            docPath = logRef.path

            val logPayload = mutableMapOf<String, Any>(
                "userId" to userId,
                "campaignId" to campaignId,
                "contactId" to contact.id,
                "recipientEmail" to contact.email.take(254),
                "senderEmail" to senderEmail.take(254),
                "status" to status.name,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (!gmailMessageId.isNullOrBlank()) {
                logPayload["gmailMessageId"] = gmailMessageId.take(200)
            }
            if (!errorMessage.isNullOrBlank()) {
                logPayload["errorMessage"] = errorMessage.take(1000)
            }

            val campaignUpdates = mutableMapOf<String, Any?>(
                "processedCount" to FieldValue.increment(1L),
                "lastSentContactId" to contact.id.take(128),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            when (status) {
                CampaignLogStatus.SUBMITTED -> {
                    campaignUpdates["submittedCount"] = FieldValue.increment(1L)
                }
                CampaignLogStatus.FAILED -> {
                    campaignUpdates["failedCount"] = FieldValue.increment(1L)
                    if (!errorMessage.isNullOrBlank()) {
                        campaignUpdates["lastError"] = errorMessage.take(1000)
                    }
                }
                CampaignLogStatus.SKIPPED_SUPPRESSED -> {
                    campaignUpdates["suppressedSkippedCount"] = FieldValue.increment(1L)
                }
            }

            val batch = db.batch()
            batch.set(logRef, logPayload)
            batch.update(campRef, campaignUpdates)
            if (status == CampaignLogStatus.SUBMITTED && senderAccountId.isNotBlank()) {
                val acctRef = userDoc(userId).collection("gmail_accounts").document(senderAccountId)
                batch.update(
                    acctRef,
                    mapOf(
                        "dailySentCount" to FieldValue.increment(1L),
                        "totalSentCount" to FieldValue.increment(1L),
                        "lastUsedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    // endregion

    // region Notifications

    suspend fun createNotification(
        type: NotificationType,
        title: String,
        message: String,
        campaignId: String? = null
    ): Result<Unit> {
        var docPath = "users/unauthenticated/notifications"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("notifications").document()
            docPath = docRef.path
            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("type", type.name)
                put("title", title.trim().take(120))
                put("message", message.trim().take(500))
                campaignId?.takeIf { it.isNotBlank() }?.take(128)?.let { put("campaignId", it) }
                put("read", false)
                put("createdAt", FieldValue.serverTimestamp())
            }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        var docPath = "users/unauthenticated/notifications/$notificationId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("notifications").document(notificationId)
            docPath = docRef.path
            docRef.update(mapOf("read" to true)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markAllNotificationsRead(unreadIds: List<String>): Result<Unit> {
        var docPath = "users/unauthenticated/notifications"
        return try {
            val uid = requireUserId()
            val col = userDoc(uid).collection("notifications")
            docPath = col.path
            unreadIds.filter { it.isNotBlank() }.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id -> batch.update(col.document(id), mapOf("read" to true)) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteNotification(notificationId: String): Result<Unit> {
        var docPath = "users/unauthenticated/notifications/$notificationId"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("notifications").document(notificationId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearAllNotifications(notificationIds: List<String>): Result<Int> {
        var docPath = "users/unauthenticated/notifications"
        return try {
            val uid = requireUserId()
            val col = userDoc(uid).collection("notifications")
            docPath = col.path
            val idsToDelete = if (notificationIds.isNotEmpty()) {
                notificationIds.filter { it.isNotBlank() }.distinct()
            } else {
                col.get().await().documents.map { it.id }
            }
            var deleted = 0
            idsToDelete.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id ->
                    batch.delete(col.document(id))
                    deleted++
                }
                batch.commit().await()
            }
            Result.success(deleted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // endregion

    // region Premium Entitlements & Redeem Codes

    fun observePremiumEntitlement(userId: String): Flow<PremiumEntitlement?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/entitlements/premium"
        emitAll(
            userDoc(userId).collection("entitlements").document("premium")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(PremiumEntitlement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .logFirestoreErrors(userId, OperationType.GET, path)
        )
    }

    suspend fun redeemPremiumCode(rawCode: String): RedeemCodeOutcome {
        val uid = auth.currentUser?.uid
            ?: return RedeemCodeOutcome.Failure(null, "Please sign in before redeeming a code.")
        if (!RedeemCodeManager.isValidInputFormat(rawCode)) {
            return RedeemCodeOutcome.Failure(
                null,
                "Enter a valid code (6–64 letters, numbers, dashes, or underscores)."
            )
        }
        val codeHash = RedeemCodeManager.hashCode(rawCode)
        val codeRef = db.collection("redeemCodes").document(codeHash)
        val redemptionRef = codeRef.collection("redemptions").document(uid)
        val entitlementRef = userDoc(uid).collection("entitlements").document("premium")

        return try {
            db.runTransaction { tx ->
                val codeSnap = tx.get(codeRef)
                val redemptionSnap = tx.get(redemptionRef)
                val active = codeSnap.getBoolean("active") ?: false
                val usedCount = codeSnap.getLong("usedCount") ?: 0L
                val maxUses = codeSnap.getLong("maxUses") ?: 0L
                val expiresAtEpochMs = when (val rawExp = codeSnap.get("expiresAtEpochMs")) {
                    is Number -> rawExp.toLong()
                    is com.google.firebase.Timestamp -> rawExp.toDate().time
                    else -> null
                }
                val tier = codeSnap.getString("tier")?.trim()?.take(40)?.ifBlank { "PRO" } ?: "PRO"

                val status = RedeemCodeManager.validateCodeState(
                    exists = codeSnap.exists(),
                    active = active,
                    usedCount = usedCount,
                    maxUses = maxUses,
                    expiresAtEpochMs = expiresAtEpochMs,
                    alreadyRedeemed = redemptionSnap.exists()
                )
                if (!status.isSuccess) {
                    return@runTransaction RedeemCodeOutcome.Failure(
                        reason = status,
                        message = RedeemCodeManager.messageFor(status)
                    )
                }

                tx.update(
                    codeRef,
                    mapOf(
                        "usedCount" to (usedCount + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    redemptionRef,
                    mapOf(
                        "userId" to uid,
                        "redeemedAt" to FieldValue.serverTimestamp()
                    )
                )
                val entitlementPayload = buildMap<String, Any?> {
                    put("userId", uid)
                    put("tier", tier)
                    put("active", true)
                    put("redeemedCodeHash", codeHash)
                    put("expiresAtEpochMs", expiresAtEpochMs ?: 0L)
                    put("redeemedAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                tx.set(entitlementRef, entitlementPayload)
                RedeemCodeOutcome.Success(tier = tier, expiresAtEpochMs = expiresAtEpochMs)
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            handleFirestoreError(e, OperationType.WRITE, codeRef.path)
            val friendly = when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Unable to redeem this code. It may be inactive, expired, already used, or your account lacks permission."
                FirebaseFirestoreException.Code.NOT_FOUND ->
                    RedeemCodeManager.messageFor(RedeemValidationResult.NOT_FOUND)
                FirebaseFirestoreException.Code.UNAVAILABLE ->
                    "Network unavailable. Check your connection and try again."
                else -> com.example.util.AppErrorMapper.mapFirestoreError(e, "redeem code")
            }
            RedeemCodeOutcome.Failure(null, friendly)
        } catch (t: Throwable) {
            (t as? Exception)?.let { handleFirestoreError(it, OperationType.WRITE, codeRef.path) }
            RedeemCodeOutcome.Failure(null, com.example.util.AppErrorMapper.mapFirestoreError(t, "redeem code"))
        }
    }

    // endregion

    // region Customer Assistant, Support Messages & Admin Requests

    fun observeAssistantConfig(userId: String): Flow<AssistantConfig> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val docRef = db.collection("appSettings").document("assistant")
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        val parsed = snap.toObject(
                            AssistantConfig::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                        SupportValidation.resolveEffectiveConfig(parsed)
                    } else {
                        AssistantConfig.DEFAULT
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, "appSettings/assistant")
                    }
                    // Gracefully fall back to bundled FAQs/greeting when rules or doc aren't deployed yet
                    emit(AssistantConfig.DEFAULT)
                }
        )
    }

    fun observeUserSupportMessages(userId: String): Flow<List<SupportMessage>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "supportMessages"
        emitAll(
            db.collection(path)
                .whereEqualTo("userId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SupportMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    suspend fun createSupportMessage(
        userName: String,
        userEmail: String,
        category: SupportMessageCategory,
        subject: String,
        message: String
    ): Result<String> {
        val uid = requireUserId()
        val cleanSubject = subject.trim()
        val cleanMessage = message.trim()
        val validationError = SupportValidation.validateSupportMessage(cleanSubject, cleanMessage)
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        val docRef = db.collection("supportMessages").document()
        return try {
            val payload = mapOf(
                "userId" to uid,
                "userName" to userName.trim().take(120),
                "userEmail" to userEmail.trim().take(254),
                "category" to category.name,
                "subject" to cleanSubject,
                "message" to cleanMessage,
                "status" to SupportMessageStatus.OPEN.name,
                "adminReply" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeUserAdminRequests(userId: String): Flow<List<AdminRequest>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "adminRequests"
        emitAll(
            db.collection(path)
                .whereEqualTo("userId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AdminRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .logFirestoreErrors(userId, OperationType.LIST, path)
        )
    }

    suspend fun createAdminRequest(
        userName: String,
        userEmail: String,
        requestType: AdminRequestType,
        title: String,
        details: String
    ): Result<String> {
        val uid = requireUserId()
        val cleanTitle = title.trim()
        val cleanDetails = details.trim()
        val validationError = SupportValidation.validateAdminRequest(cleanTitle, cleanDetails)
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        val docRef = db.collection("adminRequests").document()
        return try {
            val payload = mapOf(
                "userId" to uid,
                "userName" to userName.trim().take(120),
                "userEmail" to userEmail.trim().take(254),
                "requestType" to requestType.name,
                "title" to cleanTitle,
                "details" to cleanDetails,
                "status" to AdminRequestStatus.PENDING.name,
                "adminNote" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    // endregion
}
