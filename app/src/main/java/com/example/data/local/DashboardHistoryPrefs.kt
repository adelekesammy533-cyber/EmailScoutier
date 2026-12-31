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
    val activityClearedAtMs: Long = 0L
)

class DashboardHistoryPrefs(private val context: Context) {
    private fun analysisKey(userId: String) = longPreferencesKey("analysis_cleared_at_$userId")
    private fun activityKey(userId: String) = longPreferencesKey("activity_cleared_at_$userId")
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
                activityClearedAtMs = prefs[activityKey(userId)] ?: 0L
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

