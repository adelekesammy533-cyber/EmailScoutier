package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

data class FirebaseInitVerification(
    val initialized: Boolean,
    val projectId: String,
    val applicationId: String,
    val databaseId: String,
    val errorMessage: String? = null
)

object FirebaseInitializer {
    private const val TAG = "FirebaseInitializer"

    fun buildOptions(
        projectId: String,
        applicationId: String,
        apiKey: String,
        gcmSenderId: String,
        storageBucket: String
    ): FirebaseOptions {
        require(projectId.isNotBlank()) { "Firebase projectId must not be blank." }
        require(applicationId.isNotBlank()) { "Firebase applicationId must not be blank." }
        require(apiKey.isNotBlank()) { "Firebase apiKey must not be blank." }
        return FirebaseOptions.Builder()
            .setProjectId(projectId.trim())
            .setApplicationId(applicationId.trim())
            .setApiKey(apiKey.trim())
            .apply {
                if (gcmSenderId.isNotBlank()) setGcmSenderId(gcmSenderId.trim())
                if (storageBucket.isNotBlank()) setStorageBucket(storageBucket.trim())
            }
            .build()
    }

    fun ensureInitialized(context: Context): FirebaseInitVerification {
        val appContext = context.applicationContext
        val databaseId = readStringOrEmpty(appContext, R.string.firestore_database_id)
        return try {
            val app = FirebaseApp.getApps(appContext).firstOrNull()
                ?: FirebaseApp.initializeApp(appContext)
                ?: run {
                    val res = appContext.resources
                    val pkg = appContext.packageName
                    val projectId = readResByName(res, pkg, "project_id")
                    val appId = readResByName(res, pkg, "google_app_id")
                    val apiKey = readResByName(res, pkg, "google_api_key")
                    val senderId = readResByName(res, pkg, "gcm_defaultSenderId")
                    val bucket = readResByName(res, pkg, "google_storage_bucket")
                    val options = buildOptions(projectId, appId, apiKey, senderId, bucket)
                    FirebaseApp.initializeApp(appContext, options)
                }

            val options = app.options
            val pid = options.projectId.orEmpty()
            val aid = options.applicationId
            if (pid.isBlank()) {
                val msg = "FirebaseApp initialized without a projectId."
                Log.e(TAG, msg)
                FirebaseInitVerification(false, "", aid, databaseId, msg)
            } else if (databaseId.isBlank()) {
                val msg = "Missing firestore_database_id string resource."
                Log.e(TAG, msg)
                FirebaseInitVerification(false, pid, aid, "", msg)
            } else {
                FirebaseInitVerification(true, pid, aid, databaseId, null)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Firebase initialization failed", t)
            FirebaseInitVerification(
                initialized = false,
                projectId = "",
                applicationId = "",
                databaseId = databaseId,
                errorMessage = com.example.util.AppErrorMapper.sanitizeUserMessage(
                    t.localizedMessage ?: t.message,
                    fallback = "App cloud services are starting in degraded mode."
                )
            )
        }
    }

    private fun readStringOrEmpty(context: Context, resId: Int): String = try {
        context.getString(resId).trim()
    } catch (_: Exception) {
        ""
    }

    private fun readResByName(res: android.content.res.Resources, pkg: String, name: String): String {
        val id = res.getIdentifier(name, "string", pkg)
        return if (id != 0) res.getString(id).trim() else ""
    }
}
