package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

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

class DashboardHistoryPrefs(private val context: Context) {
    private fun analysisKey(userId: String) = longPreferencesKey("analysis_cleared_at_$userId")
    private fun activityKey(userId: String) = longPreferencesKey("activity_cleared_at_$userId")
    private fun overviewJobsKey(userId: String) = longPreferencesKey("overview_jobs_cleared_at_$userId")
    private fun localResetKey(userId: String) = longPreferencesKey("local_reset_at_$userId")
    private fun campaignCtaKey(userId: String, campaignId: String) =
        stringPreferencesKey("campaign_cta_${userId}_$campaignId")
    private fun campaignSubjectBKey(userId: String, campaignId: String) =
        stringPreferencesKey("campaign_subject_b_${userId}_$campaignId")
    private val themeModeKey = stringPreferencesKey("app_theme_mode")

    fun observeThemeMode(): Flow<String> {
        return context.dashboardHistoryDataStore.data.map { prefs ->
            prefs[themeModeKey] ?: "SYSTEM"
        }
    }

    suspend fun saveThemeMode(mode: String) {
        context.dashboardHistoryDataStore.edit { prefs ->
            prefs[themeModeKey] = mode
        }
    }

    fun observeHistoryClearState(userId: String): Flow<HistoryClearState> {
        return context.dashboardHistoryDataStore.data.map { prefs ->
            HistoryClearState(
                recentAnalysisClearedAtMs = prefs[analysisKey(userId)] ?: 0L,
                activityClearedAtMs = prefs[activityKey(userId)] ?: 0L,
                localResetAtMs = prefs[localResetKey(userId)] ?: 0L,
                overviewJobsClearedAtMs = prefs[overviewJobsKey(userId)] ?: 0L
            )
        }
    }

    suspend fun clearRecentAnalysis(userId: String, timestampMs: Long = System.currentTimeMillis()) {
        context.dashboardHistoryDataStore.edit { prefs ->
            prefs[analysisKey(userId)] = timestampMs
        }
    }

    suspend fun clearActivityHistory(userId: String, timestampMs: Long = System.currentTimeMillis()) {
        context.dashboardHistoryDataStore.edit { prefs ->
            prefs[activityKey(userId)] = timestampMs
        }
    }

    /**
     * Clears only the job cards currently shown in Workspace Overview without touching
     * activity/history totals, KPI stats, contacts, campaigns, or any other screen.
     */
    suspend fun clearWorkspaceOverviewJobs(userId: String, timestampMs: Long = System.currentTimeMillis()) {
        context.dashboardHistoryDataStore.edit { prefs ->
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
        context.dashboardHistoryDataStore.edit { prefs ->
            val keysToRemove = prefs.asMap().keys.filter { key ->
                key.name.startsWith(ctaPrefix) ||
                    key.name.startsWith(subjectBPrefix) ||
                    key.name.startsWith(splitIdsPrefix) ||
                    key.name.startsWith(splitBatchPrefix) ||
                    key.name.startsWith(splitLabelPrefix) ||
                    key.name == "bot_audit_log_$userId"
            }
            keysToRemove.forEach { prefs.remove(it) }
            prefs[analysisKey(userId)] = timestampMs
            prefs[activityKey(userId)] = timestampMs
            prefs[localResetKey(userId)] = timestampMs
        }
    }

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
        context.dashboardHistoryDataStore.edit { prefs ->
            prefs[splitIdsKey(userId, campaignId)] = com.example.worker.SplitSendPlanner.encodeContactIds(assignedContactIds)
            prefs[splitBatchKey(userId, campaignId)] = batchId.trim().take(80)
            prefs[splitLabelKey(userId, campaignId)] = batchLabel.trim().take(120)
        }
    }

    suspend fun getAssignedContactIds(userId: String, campaignId: String): Set<String> {
        if (campaignId.isBlank()) return emptySet()
        val raw = context.dashboardHistoryDataStore.data.first()[splitIdsKey(userId, campaignId)].orEmpty()
        return com.example.worker.SplitSendPlanner.decodeContactIds(raw)
    }

    fun observeSplitBatchMap(userId: String): Flow<Map<String, Pair<String, String>>> {
        val batchPrefix = "split_batch_${userId}_"
        val labelPrefix = "split_label_${userId}_"
        return context.dashboardHistoryDataStore.data.map { prefs ->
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
        context.dashboardHistoryDataStore.edit { prefs ->
            prefs[campaignCtaKey(userId, campaignId)] = ctaText.trim().take(500)
        }
    }

    suspend fun getCampaignCta(userId: String, campaignId: String): String? {
        if (campaignId.isBlank()) return null
        return context.dashboardHistoryDataStore.data.first()[campaignCtaKey(userId, campaignId)]
    }

    fun observeAllCampaignCtas(userId: String): Flow<Map<String, String>> {
        val prefix = "campaign_cta_${userId}_"
        return context.dashboardHistoryDataStore.data.map { prefs ->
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
        context.dashboardHistoryDataStore.edit { prefs ->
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
        return context.dashboardHistoryDataStore.data.first()[campaignSubjectBKey(userId, campaignId)]
    }

    fun observeAllCampaignSubjectBs(userId: String): Flow<Map<String, String>> {
        val prefix = "campaign_subject_b_${userId}_"
        return context.dashboardHistoryDataStore.data.map { prefs ->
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
        return context.dashboardHistoryDataStore.data.map { prefs ->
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
        context.dashboardHistoryDataStore.edit { prefs ->
            val current = decodeBotAudit(prefs[botAuditKey(userId)].orEmpty())
            val updated = (listOf(record) + current).take(50)
            prefs[botAuditKey(userId)] = encodeBotAudit(updated)
        }
    }

    suspend fun clearBotAuditLog(userId: String) {
        context.dashboardHistoryDataStore.edit { prefs ->
            prefs.remove(botAuditKey(userId))
        }
    }

    private val rememberMeKey = androidx.datastore.preferences.core.booleanPreferencesKey("auth_remember_me")
    private val rememberedEmailKey = stringPreferencesKey("auth_remembered_email")

    fun observeRememberedAuth(): Flow<Pair<Boolean, String>> {
        return context.dashboardHistoryDataStore.data.map { prefs ->
            val enabled = prefs[rememberMeKey] ?: true
            val email = if (enabled) prefs[rememberedEmailKey].orEmpty() else ""
            enabled to email
        }
    }

    suspend fun saveRememberedAuth(enabled: Boolean, email: String) {
        context.dashboardHistoryDataStore.edit { prefs ->
            prefs[rememberMeKey] = enabled
            if (enabled && email.isNotBlank()) {
                prefs[rememberedEmailKey] = email.trim()
            } else {
                prefs.remove(rememberedEmailKey)
            }
        }
    }

    private fun encodeBotAudit(items: List<BotAuditRecord>): String {
        val arr = org.json.JSONArray()
        items.forEach { item ->
            val obj = org.json.JSONObject()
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
            val arr = org.json.JSONArray(raw)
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
}

data class BotAuditRecord(
    val timestampMs: Long,
    val action: String,
    val summary: String,
    val status: String
)

