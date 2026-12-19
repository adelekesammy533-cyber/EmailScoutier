package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.FirebaseInitializer
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FirebaseConfigVerificationTest {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    private fun resolveProjectFile(relativePath: String): File {
        val fromModule = File("..", relativePath)
        if (fromModule.exists()) return fromModule
        val fromRoot = File(relativePath)
        if (fromRoot.exists()) return fromRoot
        throw AssertionError("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun `firebase-applet-config json contains valid non-blank projectId matching google-services and firebase config`() {
        val appletConfigText = resolveProjectFile("firebase-applet-config.json").readText()
        val appletConfig = requireNotNull(mapAdapter.fromJson(appletConfigText))

        val projectId = (appletConfig["projectId"] as? String).orEmpty()
        val appId = (appletConfig["appId"] as? String).orEmpty()
        val apiKey = (appletConfig["apiKey"] as? String).orEmpty()
        val authDomain = (appletConfig["authDomain"] as? String).orEmpty()
        val storageBucket = (appletConfig["storageBucket"] as? String).orEmpty()
        val messagingSenderId = (appletConfig["messagingSenderId"] as? String).orEmpty()
        val firestoreDatabaseId = (appletConfig["firestoreDatabaseId"] as? String).orEmpty()

        assertTrue("projectId must not be blank", projectId.isNotBlank())
        assertTrue("appId must not be blank", appId.isNotBlank())
        assertTrue("apiKey must not be blank", apiKey.isNotBlank())
        assertTrue("messagingSenderId must not be blank", messagingSenderId.isNotBlank())
        assertTrue("firestoreDatabaseId must not be blank", firestoreDatabaseId.isNotBlank())

        // Cross-check against app/google-services.json
        val googleServicesText = resolveProjectFile("app/google-services.json").readText()
        val googleServices = requireNotNull(mapAdapter.fromJson(googleServicesText))
        @Suppress("UNCHECKED_CAST")
        val projectInfo = googleServices["project_info"] as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val clients = googleServices["client"] as List<Map<String, Any?>>
        val firstClient = clients.first()
        @Suppress("UNCHECKED_CAST")
        val clientInfo = firstClient["client_info"] as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val androidClientInfo = clientInfo["android_client_info"] as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val apiKeys = firstClient["api_key"] as List<Map<String, Any?>>

        assertEquals(projectInfo["project_id"], projectId)
        assertEquals(projectInfo["project_number"], messagingSenderId)
        assertEquals(projectInfo["storage_bucket"], storageBucket)
        assertEquals(clientInfo["mobilesdk_app_id"], appId)
        assertEquals("com.aistudio.emailscoutier.kqmxzp", androidClientInfo["package_name"])
        assertEquals(apiKeys.first()["current_key"], apiKey)
        assertEquals("$projectId.firebaseapp.com", authDomain)

        // Cross-check against app/src/main/res/values/firebase_applet_config.xml
        val xmlText = resolveProjectFile("app/src/main/res/values/firebase_applet_config.xml").readText()
        val xmlDbId = Regex("""<string\s+name="firestore_database_id"[^>]*>([^<]+)</string>""")
            .find(xmlText)?.groupValues?.get(1)?.trim().orEmpty()
        assertEquals(xmlDbId, firestoreDatabaseId)

        // Cross-check against firebase.json
        val firebaseJsonText = resolveProjectFile("firebase.json").readText()
        val firebaseJson = requireNotNull(mapAdapter.fromJson(firebaseJsonText))
        @Suppress("UNCHECKED_CAST")
        val firestoreTargets = firebaseJson["firestore"] as List<Map<String, Any?>>
        assertEquals(firestoreTargets.first()["database"], firestoreDatabaseId)
    }

    @Test
    fun `FirebaseApp and FirebaseFirestore initialize with real projectId from Android resources`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Clear any existing FirebaseApp instance to test cold-start initialization cleanly
        FirebaseApp.getApps(context).toList().forEach { it.delete() }

        val verification = FirebaseInitializer.ensureInitialized(context)
        assertTrue(
            "Expected Firebase initialization to succeed but got: ${verification.errorMessage}",
            verification.initialized
        )
        assertNull(verification.errorMessage)
        assertEquals("gen-lang-client-0100685439", verification.projectId)
        assertEquals("1:835743861477:android:191122d81bedac6d9fa20c", verification.applicationId)
        assertEquals(
            "ai-studio-android-emailsco-4a797ede-fe5b-41a7-ad58-77303bc629ee",
            verification.databaseId
        )

        val defaultApp = FirebaseApp.getInstance()
        assertEquals("gen-lang-client-0100685439", defaultApp.options.projectId)
        assertEquals(
            "1:835743861477:android:191122d81bedac6d9fa20c",
            defaultApp.options.applicationId
        )
        assertEquals("835743861477", defaultApp.options.gcmSenderId)
        assertEquals("gen-lang-client-0100685439.firebasestorage.app", defaultApp.options.storageBucket)

        val firestore = FirebaseFirestore.getInstance(verification.databaseId)
        assertNotNull(firestore)
        assertEquals(defaultApp, firestore.app)
    }

    @Test
    fun `FirebaseInitializer buildOptions constructs valid FirebaseOptions with projectId`() {
        val appletConfigText = resolveProjectFile("firebase-applet-config.json").readText()
        val appletConfig = requireNotNull(mapAdapter.fromJson(appletConfigText))

        val projectId = appletConfig["projectId"] as String
        val appId = appletConfig["appId"] as String
        val apiKey = appletConfig["apiKey"] as String
        val senderId = appletConfig["messagingSenderId"] as String
        val storageBucket = appletConfig["storageBucket"] as String

        val options = FirebaseInitializer.buildOptions(
            projectId = projectId,
            applicationId = appId,
            apiKey = apiKey,
            gcmSenderId = senderId,
            storageBucket = storageBucket
        )

        assertEquals("gen-lang-client-0100685439", options.projectId)
        assertEquals("1:835743861477:android:191122d81bedac6d9fa20c", options.applicationId)
        assertEquals(apiKey, options.apiKey)
        assertEquals("835743861477", options.gcmSenderId)
        assertEquals("gen-lang-client-0100685439.firebasestorage.app", options.storageBucket)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `FirebaseInitializer buildOptions rejects blank projectId`() {
        FirebaseInitializer.buildOptions(
            projectId = "   ",
            applicationId = "1:835743861477:android:191122d81bedac6d9fa20c",
            apiKey = "test-api-key",
            gcmSenderId = "835743861477",
            storageBucket = "gen-lang-client-0100685439.firebasestorage.app"
        )
    }

    @Test
    fun `compiled Android resources contain project_id matching firebase-applet-config`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resId = context.resources.getIdentifier("project_id", "string", context.packageName)
        assertTrue("Expected compiled R.string.project_id resource to exist", resId != 0)
        val compiledProjectId = context.getString(resId)
        assertFalse("Compiled project_id must not be empty", compiledProjectId.isBlank())
        assertEquals("gen-lang-client-0100685439", compiledProjectId)
    }
}
