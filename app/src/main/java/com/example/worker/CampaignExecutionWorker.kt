package com.example.worker

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.local.DashboardHistoryPrefs
import com.example.data.model.CampaignLogStatus
import com.example.data.model.CampaignStatus
import com.example.data.model.Contact
import com.example.data.model.GmailAccount
import com.example.data.model.GmailAccountStatus
import com.example.data.model.NotificationType
import com.example.data.remote.FirebaseInitializer
import com.example.data.remote.GmailApiClient
import com.example.data.remote.GmailOAuthManager
import com.example.data.remote.GmailSendOutcome
import com.example.data.repository.EmailScoutierRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

object CampaignWorkScheduler {
    private const val WORK_PREFIX = "campaign_exec_"

    fun enqueueCampaign(
        context: Context,
        userId: String,
        campaignId: String,
        delayMillis: Long = 0L
    ) {
        val data = Data.Builder()
            .putString(CampaignExecutionWorker.KEY_USER_ID, userId)
            .putString(CampaignExecutionWorker.KEY_CAMPAIGN_ID, campaignId)
            .build()

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val builder = OneTimeWorkRequestBuilder<CampaignExecutionWorker>()
            .setInputData(data)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)

        if (delayMillis > 0L) {
            builder.setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
        }

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(
                "$WORK_PREFIX$campaignId",
                ExistingWorkPolicy.REPLACE,
                builder.build()
            )
    }

    fun cancelCampaignWork(context: Context, campaignId: String) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork("$WORK_PREFIX$campaignId")
    }
}

class CampaignExecutionWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val firebaseStatus = FirebaseInitializer.ensureInitialized(applicationContext)
        if (!firebaseStatus.initialized) {
            Log.e(TAG, "Worker stopped: ${firebaseStatus.errorMessage}")
            return Result.failure()
        }

        val userId = inputData.getString(KEY_USER_ID).orEmpty()
        val campaignId = inputData.getString(KEY_CAMPAIGN_ID).orEmpty()
        if (userId.isBlank() || campaignId.isBlank()) return Result.failure()

        val currentUid = Firebase.auth.currentUser?.uid
        if (currentUid != userId) {
            Log.w(TAG, "Worker stopped: user session mismatch or signed out.")
            return Result.failure()
        }

        val db = FirebaseFirestore.getInstance(firebaseStatus.databaseId)
        val repository = EmailScoutierRepository(db)

        return try {
            val campaign = repository.getCampaignOnce(userId, campaignId) ?: return Result.failure()
            if (campaign.campaignStatus.isTerminal || campaign.campaignStatus == CampaignStatus.PAUSED) {
                return Result.success()
            }

            val settings = repository.getUserSettingsOnce(userId)
            val contacts = repository.getContactsForCampaignOnce(userId, campaign.listId)
            val alreadyProcessedIds = repository.getLoggedContactIdsOnce(userId, campaignId)
            val pendingContacts = contacts.filter { it.id !in alreadyProcessedIds }

            val assignedSenderId = campaign.senderAccountId.ifBlank {
                campaign.resolvedSenderAccountIds().firstOrNull().orEmpty()
            }
            val assignedAccount = assignedSenderId.takeIf { it.isNotBlank() }?.let { id ->
                repository.getGmailAccountOnce(userId, id)
            }
            val loadedAccounts = listOfNotNull(assignedAccount)
            val planner = MultiAccountSenderPlanner(
                accounts = loadedAccounts,
                workspaceDailyQuota = settings?.dailySendQuota ?: 5000L,
                initialCursor = 0,
                allowRotation = false
            )

            if (!planner.hasAnyActiveConnectedAccount()) {
                val msg = planner.pauseReason()
                val targetStatus = if (assignedAccount == null || assignedAccount.accountStatus == GmailAccountStatus.DISCONNECTED) {
                    CampaignStatus.PAUSED
                } else if (assignedAccount.accountStatus != GmailAccountStatus.CONNECTED) {
                    CampaignStatus.PAUSED
                } else {
                    CampaignStatus.PAUSED
                }
                repository.transitionCampaignStatus(campaignId, targetStatus, lastError = msg)
                repository.createNotification(
                    if (assignedAccount?.accountStatus != GmailAccountStatus.CONNECTED) {
                        NotificationType.GMAIL_AUTH_EXPIRED
                    } else {
                        NotificationType.QUOTA_REACHED
                    },
                    "Campaign Paused: ${campaign.name}",
                    msg,
                    campaignId
                )
                if (settings?.notifyCampaignError != false) {
                    NotificationHelper.showNotification(
                        applicationContext,
                        NotificationHelper.CHANNEL_ALERTS,
                        campaignId.hashCode(),
                        "Campaign Paused",
                        msg
                    )
                }
                return Result.success()
            }

            // Transition campaign to RUNNING
            repository.transitionCampaignStatus(
                campaignId = campaignId,
                newStatus = CampaignStatus.RUNNING,
                totalRecipients = contacts.size.toLong(),
                markStarted = campaign.startedAt == null
            )

            val senderSummary = planner.activeSenderSummary()
            if (campaign.processedCount == 0L) {
                repository.createNotification(
                    NotificationType.CAMPAIGN_STARTED,
                    "Campaign Started: ${campaign.name}",
                    "Sending to ${contacts.size} contacts via $senderSummary.",
                    campaignId
                )
                if (settings?.notifyCampaignStart != false) {
                    NotificationHelper.showNotification(
                        applicationContext,
                        NotificationHelper.CHANNEL_CAMPAIGNS,
                        campaignId.hashCode(),
                        "Campaign Started: ${campaign.name}",
                        "Delivering to ${contacts.size} contacts via $senderSummary"
                    )
                }
            }

            val fallbackSenderEmail = assignedAccount?.email ?: campaign.senderEmail

            for ((index, contact) in pendingContacts.withIndex()) {
                // Re-check remote campaign state before every send so Pause/Cancel is immediate
                val latestCampaign = repository.getCampaignOnce(userId, campaignId) ?: break
                if (latestCampaign.campaignStatus != CampaignStatus.RUNNING) {
                    Log.i(TAG, "Campaign $campaignId status changed to ${latestCampaign.status}; stopping worker.")
                    return Result.success()
                }

                // Compliance check: skip suppressed, unsubscribed, or bounced recipients
                if (!contact.canReceiveEmail) {
                    repository.recordCampaignSendResult(
                        userId = userId,
                        campaignId = campaignId,
                        senderAccountId = "",
                        contact = contact,
                        senderEmail = fallbackSenderEmail,
                        status = CampaignLogStatus.SKIPPED_SUPPRESSED,
                        errorMessage = "Contact status is ${contact.contactStatus.label}"
                    )
                    continue
                }

                val historyPrefs = DashboardHistoryPrefs(applicationContext)
                val savedCta = historyPrefs
                    .getCampaignCta(userId, campaignId)
                    ?.takeIf { it.isNotBlank() }
                    ?: StorePersonalizer.DEFAULT_CTA_TEXT
                val savedSubjectB = historyPrefs.getCampaignSubjectB(userId, campaignId)
                val chosenSubjectTemplate = CampaignProTools.pickAbSubject(
                    subjectA = latestCampaign.subject,
                    subjectB = savedSubjectB,
                    recipientKey = contact.email
                )
                val personalizedSubject = StorePersonalizer.renderTemplate(chosenSubjectTemplate, contact)
                val personalizedBody = StorePersonalizer.composeFullPreviewBody(
                    bodyTemplate = latestCampaign.bodyTemplate,
                    ctaText = savedCta,
                    contact = contact,
                    unsubscribeFooterEnabled = settings?.unsubscribeFooterEnabled == true,
                    unsubscribeFooterText = settings?.unsubscribeFooterText.orEmpty()
                )

                var handledRecipient = false
                var attempts = 0
                val maxAttempts = loadedAccounts.size.coerceAtLeast(1)

                while (!handledRecipient && attempts < maxAttempts) {
                    attempts++
                    val senderAccount: GmailAccount? = planner.nextAvailableSender()
                    if (senderAccount == null) {
                        val reason = planner.pauseReason()
                        repository.transitionCampaignStatus(
                            campaignId = campaignId,
                            newStatus = CampaignStatus.PAUSED,
                            lastError = reason
                        )
                        repository.createNotification(
                            NotificationType.QUOTA_REACHED,
                            "Campaign Paused: ${latestCampaign.name}",
                            reason,
                            campaignId
                        )
                        NotificationHelper.showNotification(
                            applicationContext,
                            NotificationHelper.CHANNEL_ALERTS,
                            campaignId.hashCode(),
                            "Campaign Paused",
                            reason
                        )
                        return Result.success()
                    }

                    // Reload latest account state so remote Disconnect / Pause of the assigned account takes effect immediately
                    val freshAccount = repository.getGmailAccountOnce(userId, senderAccount.id)
                    if (freshAccount == null || freshAccount.accountStatus != GmailAccountStatus.CONNECTED) {
                        val newStatus = freshAccount?.accountStatus ?: GmailAccountStatus.DISCONNECTED
                        planner.markAccountUnavailable(senderAccount.id, newStatus)
                        val msg = "Assigned Gmail sender (${senderAccount.email}) is ${newStatus.label}. Campaign paused without rotating."
                        repository.createNotification(
                            NotificationType.GMAIL_AUTH_EXPIRED,
                            "Campaign Paused: ${latestCampaign.name}",
                            msg,
                            campaignId
                        )
                        continue
                    }

                    val token = GmailOAuthManager.getFreshTokenSilently(
                        context = applicationContext,
                        expectedEmail = freshAccount.email,
                        encryptedPersistedToken = freshAccount.encryptedAccessToken,
                        tokenExpiryEpochMs = freshAccount.tokenExpiryEpochMs
                    )
                    if (token.isNullOrBlank()) {
                        val authMsg = "Gmail OAuth authorization expired for ${freshAccount.email}. Reconnect in Gmail Accounts."
                        planner.markAccountUnavailable(freshAccount.id, GmailAccountStatus.TOKEN_EXPIRED)
                        repository.updateGmailAccountStatus(
                            accountId = freshAccount.id,
                            status = GmailAccountStatus.TOKEN_EXPIRED,
                            lastError = authMsg
                        )
                        repository.createNotification(
                            NotificationType.GMAIL_AUTH_EXPIRED,
                            "Gmail Reconnection Needed",
                            authMsg,
                            campaignId
                        )
                        if (settings?.notifyGmailAuth != false) {
                            NotificationHelper.showNotification(
                                applicationContext,
                                NotificationHelper.CHANNEL_ALERTS,
                                freshAccount.id.hashCode(),
                                "Gmail Authorization Expired",
                                authMsg
                            )
                        }
                        continue
                    }

                    when (
                        val outcome = GmailApiClient.sendEmail(
                            accessToken = token,
                            fromEmail = freshAccount.email,
                            fromName = freshAccount.displayName,
                            toEmail = contact.email,
                            subject = personalizedSubject,
                            bodyText = personalizedBody
                        )
                    ) {
                        is GmailSendOutcome.Sent -> {
                            planner.recordSent(freshAccount.id)
                            repository.recordCampaignSendResult(
                                userId = userId,
                                campaignId = campaignId,
                                senderAccountId = freshAccount.id,
                                contact = contact,
                                senderEmail = freshAccount.email,
                                status = CampaignLogStatus.SUBMITTED,
                                gmailMessageId = outcome.messageId
                            )
                            handledRecipient = true
                        }
                        is GmailSendOutcome.AuthError -> {
                            GmailOAuthManager.invalidateToken(freshAccount.email)
                            planner.markAccountUnavailable(freshAccount.id, GmailAccountStatus.TOKEN_EXPIRED)
                            repository.updateGmailAccountStatus(
                                accountId = freshAccount.id,
                                status = GmailAccountStatus.TOKEN_EXPIRED,
                                lastError = outcome.message
                            )
                            repository.createNotification(
                                NotificationType.GMAIL_AUTH_EXPIRED,
                                "Gmail Auth Error: ${freshAccount.email}",
                                outcome.message,
                                campaignId
                            )
                            if (!planner.hasAnyActiveConnectedAccount()) {
                                repository.recordCampaignSendResult(
                                    userId = userId,
                                    campaignId = campaignId,
                                    senderAccountId = freshAccount.id,
                                    contact = contact,
                                    senderEmail = freshAccount.email,
                                    status = CampaignLogStatus.FAILED,
                                    errorMessage = outcome.message
                                )
                                repository.transitionCampaignStatus(
                                    campaignId = campaignId,
                                    newStatus = CampaignStatus.PAUSED,
                                    lastError = outcome.message
                                )
                                return Result.success()
                            }
                        }
                        is GmailSendOutcome.RateLimited -> {
                            planner.markAccountRateLimited(freshAccount.id)
                            repository.updateGmailAccountStatus(
                                accountId = freshAccount.id,
                                status = GmailAccountStatus.CONNECTED,
                                lastError = outcome.message
                            )
                            if (!planner.hasAnyActiveConnectedAccount()) {
                                repository.transitionCampaignStatus(
                                    campaignId = campaignId,
                                    newStatus = CampaignStatus.PAUSED,
                                    lastError = outcome.message
                                )
                                repository.createNotification(
                                    NotificationType.QUOTA_REACHED,
                                    "Gmail Rate Limit Reached",
                                    outcome.message,
                                    campaignId
                                )
                                return Result.success()
                            }
                        }
                        is GmailSendOutcome.Error -> {
                            repository.recordCampaignSendResult(
                                userId = userId,
                                campaignId = campaignId,
                                senderAccountId = freshAccount.id,
                                contact = contact,
                                senderEmail = freshAccount.email,
                                status = CampaignLogStatus.FAILED,
                                errorMessage = outcome.message
                            )
                            handledRecipient = true
                        }
                    }
                }

                if (!handledRecipient && !planner.hasAnyActiveConnectedAccount()) {
                    val reason = planner.pauseReason()
                    repository.transitionCampaignStatus(
                        campaignId = campaignId,
                        newStatus = CampaignStatus.PAUSED,
                        lastError = reason
                    )
                    return Result.success()
                }

                // Respect sending interval before the next recipient
                if (index < pendingContacts.lastIndex) {
                    delay(latestCampaign.intervalSeconds.coerceIn(3L, 3600L) * 1000L)
                }
            }

            // Mark completed if still RUNNING
            val finalState = repository.getCampaignOnce(userId, campaignId)
            if (finalState?.campaignStatus == CampaignStatus.RUNNING) {
                repository.transitionCampaignStatus(
                    campaignId = campaignId,
                    newStatus = CampaignStatus.COMPLETED,
                    markCompleted = true
                )
                repository.createNotification(
                    NotificationType.CAMPAIGN_COMPLETED,
                    "Campaign Completed: ${finalState.name}",
                    "Submitted ${finalState.submittedCount} emails (${finalState.failedCount} failed, ${finalState.suppressedSkippedCount} skipped).",
                    campaignId
                )
                if (settings?.notifyCampaignComplete != false) {
                    NotificationHelper.showNotification(
                        applicationContext,
                        NotificationHelper.CHANNEL_CAMPAIGNS,
                        campaignId.hashCode(),
                        "Campaign Completed: ${finalState.name}",
                        "Submitted ${finalState.submittedCount} emails via ${finalState.senderSummary()}"
                    )
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Campaign execution failed unexpectedly", e)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "CampaignExecWorker"
        const val KEY_USER_ID = "user_id"
        const val KEY_CAMPAIGN_ID = "campaign_id"

        fun personalizeTemplate(template: String, contact: Contact): String {
            return StorePersonalizer.renderTemplate(template, contact)
        }
    }
}
