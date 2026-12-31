package com.example.data.local

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.UserSettings
import com.example.data.remote.InboxThreadItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dashboardHistoryDataStore by preferencesDataStore(name = "emailscoutier_history_prefs")

data class HistoryClearState(
    val recentAnalysisClearedAtMs: Long = 0L,
    val activityClearedAtMs: Long = 0L,
    val localResetAtMs: Long = 0L,
    val overviewJobsClearedAtMs: Long = 0L
) {
    fun isVisibleAfterLocalReset(itemCreatedAtMs: Long?): Boolean {
        if (localResetAtMs <= 0L) return true
        // Treat null timestamp (pending local Firestore write) as newly created after reset.
        if (itemCreatedAtMs == null || itemCreatedAtMs <= 0L) return true
        return itemCreatedAtMs >= localResetAtMs
    }

    fun isVisibleInWorkspaceOverview(itemTimestampMs: Long?): Boolean {
        if (overviewJobsClearedAtMs <= 0L) return true
        if (itemTimestampMs == null || itemTimestampMs <= 0L) return true
        return itemTimestampMs > overviewJobsClearedAtMs
    }
}

data class PendingVerificationFlags(
    val emailVerificationPending: Boolean = false,
    val phoneVerificationPending: Boolean = false,
    val bannerDismissed: Boolean = false
)

class DashboardHistoryPrefs(private val context: Context) {
    private val appContext = context.applicationContext

    private fun safeData(): Flow<Preferences> =
        appContext.dashboardHistoryDataStore.data.catch { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "DataStore read error; emitting empty defaults", err)
            emit(emptyPreferences())
        }

    private suspend fun safeEdit(transform: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        try {
            appContext.dashboardHistoryDataStore.edit(transform)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "DataStore edit error ignored", t)
        }
    }

    private suspend fun safeFirst(): Preferences = try {
        safeData().first()
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Log.w(TAG, "DataStore first() error", t)
        emptyPreferences()
    }

    private fun analysisKey(userId: String) = longPreferencesKey("analysis_cleared_at_$userId")
    private fun activityKey(userId: String) = longPreferencesKey("activity_cleared_at_$userId")
    private fun overviewJobsKey(userId: String) = longPreferencesKey("overview_jobs_cleared_at_$userId")
    private fun localResetKey(userId: String) = longPreferencesKey("local_reset_at_$userId")
    private fun campaignCtaKey(userId: String, campaignId: String) =
        stringPreferencesKey("campaign_cta_${userId}_$campaignId")
    private fun campaignSubjectBKey(userId: String, campaignId: String) =
        stringPreferencesKey("campaign_subject_b_${userId}_$campaignId")
    private fun cachedSettingsKey(userId: String) =
        stringPreferencesKey("cached_user_settings_$userId")
    private fun emailPendingKey(userId: String) =
        booleanPreferencesKey("email_verification_pending_$userId")
    private fun phonePendingKey(userId: String) =
        booleanPreferencesKey("phone_verification_pending_$userId")
    private fun verificationBannerDismissedKey(userId: String) =
        booleanPreferencesKey("verification_banner_dismissed_$userId")
    private fun inboxCacheKey(userId: String, accountEmail: String, folder: String): Preferences.Key<String> {
        val safeAccount = accountEmail.trim().lowercase().replace(Regex("[^a-z0-9._-]"), "_").take(80)
        return stringPreferencesKey("inbox_cache_${userId}_${safeAccount}_${folder.uppercase()}")
    }

    private val themeModeKey = stringPreferencesKey("app_theme_mode")

    fun observeThemeMode(): Flow<String> {
        return safeData().map { prefs ->
            prefs[themeModeKey] ?: "SYSTEM"
        }
    }

    suspend fun saveThemeMode(mode: String) {
        safeEdit { prefs ->
            prefs[themeModeKey] = mode
        }
    }

    fun observeHistoryClearState(userId: String): Flow<HistoryClearState> {
        return safeData().map { prefs ->
            HistoryClearState(
                recentAnalysisClearedAtMs = prefs[analysisKey(userId)] ?: 0L,
                activityClearedAtMs = prefs[activityKey(userId)] ?: 0L,
                localResetAtMs = prefs[localResetKey(userId)] ?: 0L,
                overviewJobsClearedAtMs = prefs[overviewJobsKey(userId)] ?: 0L
            )
        }
    }

    suspend fun clearRecentAnalysis(userId: String, timestampMs: Long = System.currentTimeMillis()) {
        safeEdit { prefs ->
            prefs[analysisKey(userId)] = timestampMs
        }
    }

    suspend fun clearActivityHistory(userId: String, timestampMs: Long = System.currentTimeMillis()) {
        safeEdit { prefs ->
            prefs[activityKey(userId)] = timestampMs
        }
    }

    /**
     * Clears only the job cards currently shown in Workspace Overview without touching
     * activity/history totals, KPI stats, contacts, campaigns, or any other screen.
     */
    suspend fun clearWorkspaceOverviewJobs(userId: String, timestampMs: Long = System.currentTimeMillis()) {
        safeEdit { prefs ->
            prefs[overviewJobsKey(userId)] = timestampMs
        }
    }

    /**
     * Clears local per-user history, campaign local overrides (CTAs, Subject Bs),
     * bot audit log, and marks contacts/campaigns created before [timestampMs] as cleared
     * in the local view. Keeps auth remember-me, theme mode, Firebase session, and cloud data intact.
     */
    suspend fun clearAllLocalData(userId: String, timestampMs: Long = System.currentTimeMillis()) {
        val ctaPrefix = "campaign_cta_${userId}_"
        val subjectBPrefix = "campaign_subject_b_${userId}_"
        val splitIdsPrefix = "split_ids_${userId}_"
        val splitBatchPrefix = "split_batch_${userId}_"
        val splitLabelPrefix = "split_label_${userId}_"
        val inboxPrefix = "inbox_cache_${userId}_"
        safeEdit { prefs ->
            val keysToRemove = prefs.asMap().keys.filter { key ->
                key.name.startsWith(ctaPrefix) ||
                    key.name.startsWith(subjectBPrefix) ||
                    key.name.startsWith(splitIdsPrefix) ||
                    key.name.startsWith(splitBatchPrefix) ||
                    key.name.startsWith(splitLabelPrefix) ||
                    key.name.startsWith(inboxPrefix) ||
                    key.name == "bot_audit_log_$userId"
            }
            keysToRemove.forEach { prefs.remove(it) }
            prefs[analysisKey(userId)] = timestampMs
            prefs[activityKey(userId)] = timestampMs
            prefs[localResetKey(userId)] = timestampMs
        }
    }

    // region Local Profile Cache & Verification Pending Flags

    suspend fun saveCachedUserSettings(userId: String, settings: UserSettings) {
        if (userId.isBlank()) return
        val encoded = encodeUserSettings(settings)
        safeEdit { prefs ->
            prefs[cachedSettingsKey(userId)] = encoded
        }
    }

    fun observeCachedUserSettings(userId: String): Flow<UserSettings?> {
        if (userId.isBlank()) return kotlinx.coroutines.flow.flowOf(null)
        return safeData().map { prefs ->
            decodeUserSettings(prefs[cachedSettingsKey(userId)].orEmpty())
        }
    }

    suspend fun getCachedUserSettings(userId: String): UserSettings? {
        if (userId.isBlank()) return null
        return decodeUserSettings(safeFirst()[cachedSettingsKey(userId)].orEmpty())
    }

    fun observeVerificationPendingFlags(userId: String): Flow<PendingVerificationFlags> {
        if (userId.isBlank()) return kotlinx.coroutines.flow.flowOf(PendingVerificationFlags())
        return safeData().map { prefs ->
            PendingVerificationFlags(
                emailVerificationPending = prefs[emailPendingKey(userId)] ?: false,
                phoneVerificationPending = prefs[phonePendingKey(userId)] ?: false,
                bannerDismissed = prefs[verificationBannerDismissedKey(userId)] ?: false
            )
        }
    }

    suspend fun setEmailVerificationPending(userId: String, pending: Boolean) {
        if (userId.isBlank()) return
        safeEdit { prefs ->
            prefs[emailPendingKey(userId)] = pending
            if (pending) prefs[verificationBannerDismissedKey(userId)] = false
        }
    }

    suspend fun setPhoneVerificationPending(userId: String, pending: Boolean) {
        if (userId.isBlank()) return
        safeEdit { prefs ->
            prefs[phonePendingKey(userId)] = pending
            if (pending) prefs[verificationBannerDismissedKey(userId)] = false
        }
    }

    suspend fun setVerificationBannerDismissed(userId: String, dismissed: Boolean) {
        if (userId.isBlank()) return
        safeEdit { prefs ->
            prefs[verificationBannerDismissedKey(userId)] = dismissed
        }
    }

    // endregion

    // region Inbox Offline Thread Cache

    suspend fun saveCachedInboxThreads(
        userId: String,
        accountEmail: String,
        folderName: String,
        threads: List<InboxThreadItem>
    ) {
        if (userId.isBlank() || accountEmail.isBlank()) return
        val encoded = encodeInboxThreads(threads.take(40))
        safeEdit { prefs ->
            prefs[inboxCacheKey(userId, accountEmail, folderName)] = encoded
        }
    }

    suspend fun getCachedInboxThreads(
        userId: String,
        accountEmail: String,
        folderName: String
    ): List<InboxThreadItem> {
        if (userId.isBlank() || accountEmail.isBlank()) return emptyList()
        val raw = safeFirst()[inboxCacheKey(userId, accountEmail, folderName)].orEmpty()
        return decodeInboxThreads(raw)
    }

    // endregion

    private fun splitIdsKey(userId: String, campaignId: String) =
        stringPreferencesKey("split_ids_${userId}_$campaignId")
    private fun splitBatchKey(userId: String, campaignId: String) =
        stringPreferencesKey("split_batch_${userId}_$campaignId")
    private fun splitLabelKey(userId: String, campaignId: String) =
        stringPreferencesKey("split_label_${userId}_$campaignId")

    suspend fun saveSplitAssignment(
        userId: String,
        campaignId: String,
        batchId: String,
        batchLabel: String,
        assignedContactIds: List<String>
    ) {
        if (campaignId.isBlank()) return
        safeEdit { prefs ->
            prefs[splitIdsKey(userId, campaignId)] = com.example.worker.SplitSendPlanner.encodeContactIds(assignedContactIds)
            prefs[splitBatchKey(userId, campaignId)] = batchId.trim().take(80)
            prefs[splitLabelKey(userId, campaignId)] = batchLabel.trim().take(120)
        }
    }

    suspend fun getAssignedContactIds(userId: String, campaignId: String): Set<String> {
        if (campaignId.isBlank()) return emptySet()
        val raw = safeFirst()[splitIdsKey(userId, campaignId)].orEmpty()
        return com.example.worker.SplitSendPlanner.decodeContactIds(raw)
    }

    fun observeSplitBatchMap(userId: String): Flow<Map<String, Pair<String, String>>> {
        val batchPrefix = "split_batch_${userId}_"
        val labelPrefix = "split_label_${userId}_"
        return safeData().map { prefs ->
            buildMap {
                prefs.asMap().forEach { (key, value) ->
                    if (key.name.startsWith(batchPrefix) && value is String && value.isNotBlank()) {
                        val campId = key.name.removePrefix(batchPrefix)
                        val label = prefs[stringPreferencesKey("$labelPrefix$campId")].orEmpty()
                        put(campId, value to label)
                    }
                }
            }
        }
    }

    suspend fun saveCampaignCta(userId: String, campaignId: String, ctaText: String) {
        if (campaignId.isBlank()) return
        safeEdit { prefs ->
            prefs[campaignCtaKey(userId, campaignId)] = ctaText.trim().take(500)
        }
    }

    suspend fun getCampaignCta(userId: String, campaignId: String): String? {
        if (campaignId.isBlank()) return null
        return safeFirst()[campaignCtaKey(userId, campaignId)]
    }

    fun observeAllCampaignCtas(userId: String): Flow<Map<String, String>> {
        val prefix = "campaign_cta_${userId}_"
        return safeData().map { prefs ->
            buildMap {
                prefs.asMap().forEach { (key, value) ->
                    if (key.name.startsWith(prefix) && value is String) {
                        put(key.name.removePrefix(prefix), value)
                    }
                }
            }
        }
    }

    suspend fun saveCampaignSubjectB(userId: String, campaignId: String, subjectB: String) {
        if (campaignId.isBlank()) return
        safeEdit { prefs ->
            val clean = subjectB.trim().take(240)
            if (clean.isBlank()) {
                prefs.remove(campaignSubjectBKey(userId, campaignId))
            } else {
                prefs[campaignSubjectBKey(userId, campaignId)] = clean
            }
        }
    }

    suspend fun getCampaignSubjectB(userId: String, campaignId: String): String? {
        if (campaignId.isBlank()) return null
        return safeFirst()[campaignSubjectBKey(userId, campaignId)]
    }

    fun observeAllCampaignSubjectBs(userId: String): Flow<Map<String, String>> {
        val prefix = "campaign_subject_b_${userId}_"
        return safeData().map { prefs ->
            buildMap {
                prefs.asMap().forEach { (key, value) ->
                    if (key.name.startsWith(prefix) && value is String) {
                        put(key.name.removePrefix(prefix), value)
                    }
                }
            }
        }
    }

    private fun botAuditKey(userId: String) = stringPreferencesKey("bot_audit_log_$userId")

    fun observeBotAuditLog(userId: String): Flow<List<BotAuditRecord>> {
        return safeData().map { prefs ->
            decodeBotAudit(prefs[botAuditKey(userId)].orEmpty())
        }
    }

    suspend fun appendBotAudit(
        userId: String,
        action: String,
        summary: String,
        status: String
    ) {
        val record = BotAuditRecord(
            timestampMs = System.currentTimeMillis(),
            action = action.trim().take(80),
            summary = summary.trim().take(280),
            status = status.trim().take(32)
        )
        safeEdit { prefs ->
            val current = decodeBotAudit(prefs[botAuditKey(userId)].orEmpty())
            val updated = (listOf(record) + current).take(50)
            prefs[botAuditKey(userId)] = encodeBotAudit(updated)
        }
    }

    suspend fun clearBotAuditLog(userId: String) {
        safeEdit { prefs ->
            prefs.remove(botAuditKey(userId))
        }
    }

    private val rememberMeKey = booleanPreferencesKey("auth_remember_me")
    private val rememberedEmailKey = stringPreferencesKey("auth_remembered_email")

    fun observeRememberedAuth(): Flow<Pair<Boolean, String>> {
        return safeData().map { prefs ->
            val enabled = prefs[rememberMeKey] ?: true
            val email = if (enabled) prefs[rememberedEmailKey].orEmpty() else ""
            enabled to email
        }
    }

    suspend fun saveRememberedAuth(enabled: Boolean, email: String) {
        safeEdit { prefs ->
            prefs[rememberMeKey] = enabled
            if (enabled && email.isNotBlank()) {
                prefs[rememberedEmailKey] = email.trim()
            } else {
                prefs.remove(rememberedEmailKey)
            }
        }
    }

    private fun encodeUserSettings(s: UserSettings): String {
        return JSONObject().apply {
            put("userId", s.userId)
            put("displayName", s.displayName)
            put("email", s.email)
            put("dailySendQuota", s.dailySendQuota)
            put("defaultSendIntervalSec", s.defaultSendIntervalSec)
            put("notifyCampaignStart", s.notifyCampaignStart)
            put("notifyCampaignComplete", s.notifyCampaignComplete)
            put("notifyCampaignError", s.notifyCampaignError)
            put("notifyGmailAuth", s.notifyGmailAuth)
            put("unsubscribeFooterEnabled", s.unsubscribeFooterEnabled)
            put("unsubscribeFooterText", s.unsubscribeFooterText)
            put("profileCompleted", s.profileCompleted)
            put("phoneNumber", s.phoneNumber)
            put("country", s.country)
            put("city", s.city)
            put("businessRole", s.businessRole)
            put("website", s.website)
            put("avatarType", s.avatarType)
            put("avatarValue", s.avatarValue)
            put("avatarUpdatedAtMs", s.avatarUpdatedAtMs)
            put("verificationGateEnforced", s.verificationGateEnforced)
            put("emailVerified", s.emailVerified)
            put("emailVerifiedAtMs", s.emailVerifiedAtMs)
            put("emailVerificationPending", s.emailVerificationPending)
            put("phoneVerified", s.phoneVerified)
            put("phoneVerifiedNumber", s.phoneVerifiedNumber)
            put("phoneVerifiedAtMs", s.phoneVerifiedAtMs)
            put("phoneVerificationPending", s.phoneVerificationPending)
        }.toString()
    }

    private fun decodeUserSettings(raw: String): UserSettings? {
        if (raw.isBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            UserSettings(
                id = obj.optString("userId"),
                userId = obj.optString("userId"),
                displayName = obj.optString("displayName"),
                email = obj.optString("email"),
                dailySendQuota = obj.optLong("dailySendQuota", 200L),
                defaultSendIntervalSec = obj.optLong("defaultSendIntervalSec", 15L),
                notifyCampaignStart = obj.optBoolean("notifyCampaignStart", true),
                notifyCampaignComplete = obj.optBoolean("notifyCampaignComplete", true),
                notifyCampaignError = obj.optBoolean("notifyCampaignError", true),
                notifyGmailAuth = obj.optBoolean("notifyGmailAuth", true),
                unsubscribeFooterEnabled = obj.optBoolean("unsubscribeFooterEnabled", true),
                unsubscribeFooterText = obj.optString(
                    "unsubscribeFooterText",
                    "If you prefer not to receive future emails, simply reply with UNSUBSCRIBE."
                ),
                profileCompleted = obj.optBoolean("profileCompleted", false),
                phoneNumber = obj.optString("phoneNumber"),
                country = obj.optString("country"),
                city = obj.optString("city"),
                businessRole = obj.optString("businessRole"),
                website = obj.optString("website"),
                avatarType = obj.optString("avatarType"),
                avatarValue = obj.optString("avatarValue"),
                avatarUpdatedAtMs = obj.optLong("avatarUpdatedAtMs", 0L),
                verificationGateEnforced = obj.optBoolean("verificationGateEnforced", false),
                emailVerified = obj.optBoolean("emailVerified", false),
                emailVerifiedAtMs = obj.optLong("emailVerifiedAtMs", 0L),
                emailVerificationPending = obj.optBoolean("emailVerificationPending", false),
                phoneVerified = obj.optBoolean("phoneVerified", false),
                phoneVerifiedNumber = obj.optString("phoneVerifiedNumber"),
                phoneVerifiedAtMs = obj.optLong("phoneVerifiedAtMs", 0L),
                phoneVerificationPending = obj.optBoolean("phoneVerificationPending", false)
            )
        }.getOrNull()
    }

    private fun encodeInboxThreads(items: List<InboxThreadItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("threadId", item.threadId)
                    put("latestMessageId", item.latestMessageId)
                    put("rfcMessageId", item.rfcMessageId)
                    put("sender", item.sender)
                    put("senderEmail", item.senderEmail)
                    put("subject", item.subject)
                    put("snippet", item.snippet)
                    put("timestampMs", item.timestampMs)
                    put("isUnread", item.isUnread)
                    put("messageCount", item.messageCount)
                    put("isInInbox", item.isInInbox)
                    put("recipientEmail", item.recipientEmail)
                    put("isSent", item.isSent)
                    put("isDraft", item.isDraft)
                    put("isFromCampaignLog", item.isFromCampaignLog)
                    put("campaignName", item.campaignName)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeInboxThreads(raw: String): List<InboxThreadItem> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        InboxThreadItem(
                            threadId = o.optString("threadId"),
                            latestMessageId = o.optString("latestMessageId"),
                            rfcMessageId = o.optString("rfcMessageId"),
                            sender = o.optString("sender"),
                            senderEmail = o.optString("senderEmail"),
                            subject = o.optString("subject"),
                            snippet = o.optString("snippet"),
                            timestampMs = o.optLong("timestampMs", 0L),
                            isUnread = o.optBoolean("isUnread", false),
                            messageCount = o.optInt("messageCount", 1),
                            isInInbox = o.optBoolean("isInInbox", true),
                            recipientEmail = o.optString("recipientEmail"),
                            isSent = o.optBoolean("isSent", false),
                            isDraft = o.optBoolean("isDraft", false),
                            isFromCampaignLog = o.optBoolean("isFromCampaignLog", false),
                            campaignName = o.optString("campaignName")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeBotAudit(items: List<BotAuditRecord>): String {
        val arr = JSONArray()
        items.forEach { item ->
            val obj = JSONObject()
            obj.put("ts", item.timestampMs)
            obj.put("action", item.action)
            obj.put("summary", item.summary)
            obj.put("status", item.status)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeBotAudit(raw: String): List<BotAuditRecord> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        BotAuditRecord(
                            timestampMs = obj.optLong("ts", 0L),
                            action = obj.optString("action", "Action"),
                            summary = obj.optString("summary", ""),
                            status = obj.optString("status", "Recorded")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val TAG = "DashboardHistoryPrefs"
    }
}

data class BotAuditRecord(
    val timestampMs: Long,
    val action: String,
    val summary: String,
    val status: String
)
