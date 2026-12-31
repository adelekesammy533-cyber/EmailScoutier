package com.example.data.remote

import android.accounts.Account
import android.accounts.AccountManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.auth.findActivity
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

sealed interface GmailAuthOutcome {
    data class Authorized(
        val accessToken: String,
        val emailAddress: String,
        val displayName: String,
        val googleAccountId: String,
        val photoUrl: String,
        val expiryEpochMs: Long,
        val hasModifyScope: Boolean = false,
        val grantedScopes: List<String> = emptyList()
    ) : GmailAuthOutcome

    data class ResolutionRequired(
        val pendingIntent: PendingIntent
    ) : GmailAuthOutcome

    data class Failed(
        val message: String
    ) : GmailAuthOutcome
}

object GmailOAuthManager {
    private const val TAG = "GmailOAuthManager"
    private val SCOPE_URIS: List<String> = GmailScopeSupport.REQUESTED_SCOPES

    private val GMAIL_SCOPES by lazy {
        SCOPE_URIS.map { Scope(it) }
    }

    fun requestedScopeStrings(): List<String> = SCOPE_URIS

    private data class CachedToken(
        val accessToken: String,
        val expiryEpochMs: Long
    )

    // Independent per-account in-memory token cache keyed by normalized lowercase email
    private val tokenCache = ConcurrentHashMap<String, CachedToken>()
    private const val TOKEN_TTL_MS = 50 * 60 * 1000L

    fun createAccountPickerIntent(): Intent {
        return AccountManager.newChooseAccountIntent(
            null,
            null,
            arrayOf("com.google"),
            null,
            null,
            null,
            null
        )
    }

    fun cacheToken(email: String, accessToken: String, expiryEpochMs: Long = System.currentTimeMillis() + TOKEN_TTL_MS) {
        if (email.isNotBlank() && accessToken.isNotBlank()) {
            tokenCache[email.trim().lowercase()] = CachedToken(accessToken, expiryEpochMs)
        }
    }

    fun getCachedToken(email: String): String? {
        val normalized = email.trim().lowercase()
        val entry = tokenCache[normalized] ?: return null
        return if (System.currentTimeMillis() + 60_000L < entry.expiryEpochMs) {
            entry.accessToken
        } else {
            tokenCache.remove(normalized)
            null
        }
    }

    fun invalidateToken(email: String) {
        tokenCache.remove(email.trim().lowercase())
    }

    fun clearAllTokens() {
        tokenCache.clear()
    }

    suspend fun authorizeGmailAccount(
        context: Context,
        targetEmail: String? = null
    ): GmailAuthOutcome {
        return try {
            val builder = AuthorizationRequest.builder()
                .setRequestedScopes(GMAIL_SCOPES)
            val cleanTarget = targetEmail?.trim()?.takeIf { it.isNotBlank() }
            if (cleanTarget != null) {
                builder.setAccount(Account(cleanTarget, "com.google"))
            }
            val authContext = context.findActivity() ?: context
            val result = kotlinx.coroutines.withTimeout(20_000L) {
                Identity.getAuthorizationClient(authContext)
                    .authorize(builder.build())
                    .await()
            }

            if (result.hasResolution()) {
                val pendingIntent = result.pendingIntent
                if (pendingIntent != null) {
                    GmailAuthOutcome.ResolutionRequired(pendingIntent)
                } else {
                    GmailAuthOutcome.Failed("Google authorization consent dialog could not be opened.")
                }
            } else {
                val token = result.accessToken
                if (token.isNullOrBlank()) {
                    GmailAuthOutcome.Failed("No Gmail authorization token was returned. Please try again.")
                } else {
                    val granted = result.grantedScopes.orEmpty()
                    val modifyGranted = GmailScopeSupport.hasModifyScope(granted)
                    resolveProfileAndCache(
                        accessToken = token,
                        grantedScopes = granted,
                        hasModifyScope = modifyGranted
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Gmail OAuth authorization failed", t)
            GmailAuthOutcome.Failed(com.example.util.AppErrorMapper.mapGmailError(error = t))
        }
    }

    suspend fun handleAuthorizationIntentResult(
        context: Context,
        dataIntent: Intent?
    ): GmailAuthOutcome {
        if (dataIntent == null) {
            return GmailAuthOutcome.Failed(
                GmailScopeSupport.MODIFY_SCOPE_DECLINED_MESSAGE +
                    " (If you saw Error 403: access_denied, add that Gmail address under Google Cloud Console → OAuth consent screen → Test users.)"
            )
        }
        return try {
            val authContext = context.findActivity() ?: context
            val result = Identity.getAuthorizationClient(authContext)
                .getAuthorizationResultFromIntent(dataIntent)
            val token = result.accessToken
            if (token.isNullOrBlank()) {
                GmailAuthOutcome.Failed(
                    "Authorization ended without a Gmail access token. " +
                        "Reading/sending require Gmail permissions, and Archive/Mark Read require gmail.modify."
                )
            } else {
                val granted = result.grantedScopes.orEmpty()
                val modifyGranted = GmailScopeSupport.hasModifyScope(granted)
                resolveProfileAndCache(
                    accessToken = token,
                    grantedScopes = granted,
                    hasModifyScope = modifyGranted
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to extract Gmail authorization result", t)
            GmailAuthOutcome.Failed(com.example.util.AppErrorMapper.mapGmailError(error = t))
        }
    }

    internal fun formatOAuthFailureMessage(raw: String?): String =
        GmailScopeSupport.formatOAuthFailureMessage(raw)

    suspend fun getFreshTokenSilently(
        context: Context,
        expectedEmail: String,
        encryptedPersistedToken: String = "",
        tokenExpiryEpochMs: Long = 0L
    ): String? {
        getCachedToken(expectedEmail)?.let { return it }

        if (encryptedPersistedToken.isNotBlank() && tokenExpiryEpochMs > System.currentTimeMillis() + 60_000L) {
            val decrypted = TokenCipher.decrypt(encryptedPersistedToken)
            if (decrypted.isNotBlank()) {
                cacheToken(expectedEmail, decrypted, tokenExpiryEpochMs)
                return decrypted
            }
        }

        return when (val outcome = authorizeGmailAccount(context.applicationContext, targetEmail = expectedEmail)) {
            is GmailAuthOutcome.Authorized -> {
                if (outcome.emailAddress.equals(expectedEmail, ignoreCase = true) || expectedEmail.isBlank()) {
                    outcome.accessToken
                } else {
                    null
                }
            }
            else -> null
        }
    }

    suspend fun verifyAccountConnection(
        context: Context,
        expectedEmail: String,
        encryptedPersistedToken: String = "",
        tokenExpiryEpochMs: Long = 0L,
        knownHasModifyScope: Boolean = false
    ): GmailAuthOutcome {
        // Re-request authorization when upgrading accounts missing gmail.modify scope
        if (knownHasModifyScope) {
            val cached = getCachedToken(expectedEmail) ?: run {
                if (encryptedPersistedToken.isNotBlank() && tokenExpiryEpochMs > System.currentTimeMillis() + 60_000L) {
                    TokenCipher.decrypt(encryptedPersistedToken).takeIf { it.isNotBlank() }
                } else null
            }
            if (!cached.isNullOrBlank()) {
                val check = resolveProfileAndCache(
                    accessToken = cached,
                    existingExpiryMs = tokenExpiryEpochMs,
                    hasModifyScope = true
                )
                if (check is GmailAuthOutcome.Authorized) {
                    return check
                }
                invalidateToken(expectedEmail)
            }
        }
        return authorizeGmailAccount(context, targetEmail = expectedEmail)
    }

    private suspend fun resolveProfileAndCache(
        accessToken: String,
        existingExpiryMs: Long = 0L,
        grantedScopes: List<String> = emptyList(),
        hasModifyScope: Boolean = false
    ): GmailAuthOutcome {
        val response = kotlinx.coroutines.withTimeout(15_000L) {
            GmailApiClient.api.getProfile("Bearer $accessToken")
        }
        return if (response.isSuccessful) {
            val email = response.body()?.emailAddress.orEmpty()
            if (email.isBlank()) {
                GmailAuthOutcome.Failed("Gmail profile lookup returned no email address.")
            } else {
                var displayName = email.substringBefore("@")
                var googleAccountId = ""
                var photoUrl = ""
                try {
                    val userInfoResp = kotlinx.coroutines.withTimeout(10_000L) {
                        GmailApiClient.api.getGoogleUserInfo("Bearer $accessToken")
                    }
                    if (userInfoResp.isSuccessful) {
                        userInfoResp.body()?.let { info ->
                            if (info.name.isNotBlank()) displayName = info.name
                            googleAccountId = info.id
                            photoUrl = info.picture
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Best-effort profile enrichment; Gmail profile API already confirmed email
                }
                val expiry = if (existingExpiryMs > System.currentTimeMillis() + 60_000L) {
                    existingExpiryMs
                } else {
                    System.currentTimeMillis() + TOKEN_TTL_MS
                }
                cacheToken(email, accessToken, expiry)
                GmailAuthOutcome.Authorized(
                    accessToken = accessToken,
                    emailAddress = email,
                    displayName = displayName,
                    googleAccountId = googleAccountId,
                    photoUrl = photoUrl,
                    expiryEpochMs = expiry,
                    hasModifyScope = hasModifyScope,
                    grantedScopes = grantedScopes
                )
            }
        } else {
            val errBody = response.errorBody()?.string()?.take(250).orEmpty()
            GmailAuthOutcome.Failed(
                com.example.util.AppErrorMapper.mapGmailError(
                    httpCode = response.code(),
                    rawBody = errBody.ifBlank { response.message() }
                )
            )
        }
    }
}
