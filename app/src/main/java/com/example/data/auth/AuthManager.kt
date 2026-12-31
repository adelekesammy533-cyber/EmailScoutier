package com.example.data.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.example.auth.VerificationSupport
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context")
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type received")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(friendlyAuthError(e))
        }
    }
}

fun friendlyAuthError(error: Throwable): String {
    return when (error) {
        is FirebaseNetworkException ->
            "No internet connection. Please check your network and try again."
        is FirebaseAuthUserCollisionException ->
            "An account already exists with this email. Try logging in or using Google Sign-In."
        is FirebaseAuthWeakPasswordException ->
            "Password is too weak. Use at least 6 characters with a mix of letters and numbers."
        is FirebaseAuthInvalidUserException ->
            "No account found for this email address. Try signing up instead."
        is FirebaseAuthInvalidCredentialsException -> when (error.errorCode) {
            "ERROR_INVALID_EMAIL" ->
                "Please enter a valid email address."
            "ERROR_WRONG_PASSWORD" ->
                "Incorrect password. Please try again or tap Forgot password."
            else ->
                "Incorrect email or password. Please double-check your details and try again."
        }
        is FirebaseAuthException -> friendlyAuthErrorForCode(error.errorCode, error.localizedMessage)
        else -> {
            val msg = error.localizedMessage.orEmpty()
            when {
                msg.contains("network", ignoreCase = true) ||
                    msg.contains("unable to resolve host", ignoreCase = true) ||
                    msg.contains("timed out", ignoreCase = true) ->
                    "No internet connection. Please check your network and try again."
                msg.contains("EMAIL_EXISTS", ignoreCase = true) || msg.contains("already in use", ignoreCase = true) ->
                    "An account already exists with this email. Try logging in instead."
                msg.contains("EMAIL_NOT_FOUND", ignoreCase = true) || msg.contains("no user record", ignoreCase = true) ->
                    "No account found for this email address. Try signing up instead."
                msg.contains("WEAK_PASSWORD", ignoreCase = true) ->
                    "Password is too weak. Use at least 6 characters."
                msg.contains("INVALID_LOGIN_CREDENTIALS", ignoreCase = true) ||
                    msg.contains("credential", ignoreCase = true) ||
                    msg.contains("password", ignoreCase = true) ->
                    "Incorrect email or password. Please double-check your details and try again."
                else -> msg.ifBlank { "Authentication failed. Please try again." }
            }
        }
    }
}

fun friendlyAuthErrorForCode(errorCode: String, fallbackMessage: String? = null): String {
    return when (errorCode) {
        "ERROR_EMAIL_ALREADY_IN_USE" ->
            "An account already exists with this email. Try logging in or using Continue with Google."
        "ERROR_WEAK_PASSWORD" ->
            "Password is too weak. Use at least 6 characters with a mix of letters and numbers."
        "ERROR_USER_NOT_FOUND" ->
            "No account found for this email address. Try signing up instead."
        "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" ->
            "Incorrect email or password. Please double-check your details and try again."
        "ERROR_OPERATION_NOT_ALLOWED" ->
            "Email/Password sign-in is not enabled in Firebase Console. Enable it under Authentication → Sign-in method, or use Continue with Google."
        "ERROR_TOO_MANY_REQUESTS" ->
            "Too many attempts. Please wait a minute and try again."
        "ERROR_USER_DISABLED" ->
            "This account has been disabled. Contact support at samueladeleke533@gmail.com."
        "ERROR_INVALID_EMAIL" ->
            "Please enter a valid email address."
        "ERROR_NETWORK_REQUEST_FAILED" ->
            "No internet connection. Please check your network and try again."
        else -> fallbackMessage?.takeIf { it.isNotBlank() } ?: "Authentication failed. Please try again."
    }
}

fun signInWithEmail(
    email: String,
    password: String,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope
) {
    val cleanEmail = email.trim()
    scope.launch {
        try {
            Firebase.auth.signInWithEmailAndPassword(cleanEmail, password).await()
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Email sign-in failed", e)
            onAuthError(friendlyAuthError(e))
        }
    }
}

fun signUpWithEmail(
    fullName: String,
    email: String,
    password: String,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope
) {
    val cleanName = fullName.trim()
    val cleanEmail = email.trim()
    scope.launch {
        try {
            val result = Firebase.auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            if (cleanName.isNotBlank()) {
                val updates = UserProfileChangeRequest.Builder()
                    .setDisplayName(cleanName)
                    .build()
                runCatching { result.user?.updateProfile(updates)?.await() }
            }
            // Send email verification link right after sign-up (best effort; user can resend anytime)
            runCatching { result.user?.sendEmailVerification()?.await() }
            runCatching { result.user?.reload()?.await() }
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Email sign-up failed", e)
            onAuthError(friendlyAuthError(e))
        }
    }
}

fun sendPasswordReset(
    email: String,
    onSuccess: (String) -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope
) {
    val cleanEmail = email.trim()
    scope.launch {
        try {
            Firebase.auth.sendPasswordResetEmail(cleanEmail).await()
            onSuccess("Password reset link sent to $cleanEmail. Check your inbox and spam folder.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Password reset failed", e)
            onError(friendlyAuthError(e))
        }
    }
}

fun friendlyVerificationError(error: Throwable): String {
    return when (error) {
        is FirebaseNetworkException ->
            VerificationSupport.friendlyVerificationErrorForCode("ERROR_NETWORK_REQUEST_FAILED")
        is FirebaseAuthException ->
            VerificationSupport.friendlyVerificationErrorForCode(error.errorCode, error.localizedMessage)
        else ->
            VerificationSupport.friendlyVerificationErrorForCode(null, error.localizedMessage)
    }
}

fun sendEmailVerificationLink(
    onSuccess: (String) -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope
) {
    val user = Firebase.auth.currentUser
    if (user == null) {
        onError("You are not signed in. Please log in again.")
        return
    }
    scope.launch {
        try {
            runCatching { user.reload().await() }
            if (user.isEmailVerified) {
                onSuccess("Your email is already verified.")
                return@launch
            }
            user.sendEmailVerification().await()
            val emailLabel = user.email.orEmpty().ifBlank { "your email address" }
            onSuccess("Verification email sent to $emailLabel. Open the link (or paste the code/link below), then tap Check again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AuthVerify", "Failed to send verification email")
            onError(friendlyVerificationError(e))
        }
    }
}

fun reloadAndCheckEmailVerified(
    onResult: (verified: Boolean, errorMessage: String?) -> Unit,
    scope: CoroutineScope
) {
    val user = Firebase.auth.currentUser
    if (user == null) {
        onResult(false, "Your session expired. Please sign in again.")
        return
    }
    scope.launch {
        try {
            user.reload().await()
            val fresh = Firebase.auth.currentUser
            val verified = fresh?.isEmailVerified == true
            onResult(verified, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AuthVerify", "Failed to reload email verification status")
            onResult(false, friendlyVerificationError(e))
        }
    }
}

fun applyEmailVerificationCode(
    rawCodeOrLink: String,
    onVerified: () -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope
) {
    val actionCode = VerificationSupport.extractEmailActionCode(rawCodeOrLink)
    if (actionCode.isBlank()) {
        onError("Paste the verification code or full link from your email first.")
        return
    }
    scope.launch {
        try {
            Firebase.auth.applyActionCode(actionCode).await()
            runCatching { Firebase.auth.currentUser?.reload()?.await() }
            if (Firebase.auth.currentUser?.isEmailVerified == true) {
                onVerified()
            } else {
                onError("Code applied, but email is still showing unverified. Tap Check again in a moment.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AuthVerify", "Failed to apply email action code")
            onError(friendlyVerificationError(e))
        }
    }
}

/**
 * Initiates Firebase Phone Auth SMS verification.
 * Never logs or stores verification codes, and never bypasses verification if unconfigured.
 */
fun startPhoneVerification(
    context: Context,
    e164Phone: String,
    resendingToken: PhoneAuthProvider.ForceResendingToken?,
    onCodeSent: (verificationId: String, token: PhoneAuthProvider.ForceResendingToken) -> Unit,
    onAutoVerified: (credential: PhoneAuthCredential) -> Unit,
    onError: (message: String, isSetupError: Boolean) -> Unit
) {
    val cleanPhone = e164Phone.trim()
    if (!VerificationSupport.isValidE164(cleanPhone)) {
        onError(VerificationSupport.friendlyVerificationErrorForCode("ERROR_INVALID_PHONE_NUMBER"), false)
        return
    }
    val activity = context.findActivity()
    if (activity == null) {
        onError("Unable to launch phone verification without an active screen. Please try again.", false)
        return
    }
    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            onAutoVerified(credential)
        }

        override fun onVerificationFailed(e: FirebaseException) {
            val code = (e as? FirebaseAuthException)?.errorCode
            val isSetup = VerificationSupport.isPhoneConfigMissingError(code, e.localizedMessage)
            Log.w("AuthVerify", "Phone verification failed (setupMissing=$isSetup)")
            onError(friendlyVerificationError(e), isSetup)
        }

        override fun onCodeSent(
            verificationId: String,
            token: PhoneAuthProvider.ForceResendingToken
        ) {
            onCodeSent(verificationId, token)
        }
    }
    try {
        val builder = PhoneAuthOptions.newBuilder(Firebase.auth)
            .setPhoneNumber(cleanPhone)
            .setTimeout(VerificationSupport.RESEND_COOLDOWN_SECONDS.toLong(), TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)
        if (resendingToken != null) {
            builder.setForceResendingToken(resendingToken)
        }
        PhoneAuthProvider.verifyPhoneNumber(builder.build())
    } catch (e: Exception) {
        val code = (e as? FirebaseAuthException)?.errorCode
        val isSetup = VerificationSupport.isPhoneConfigMissingError(code, e.localizedMessage)
        Log.w("AuthVerify", "Phone verification launch failed (setupMissing=$isSetup)")
        onError(friendlyVerificationError(e), isSetup)
    }
}

/**
 * Links a Firebase PhoneAuthCredential (from OTP entry or instant auto-verification)
 * to the currently signed-in account. If a phone provider is already linked, updates it.
 * Never logs or persists the OTP code.
 */
fun linkOrUpdatePhoneCredential(
    credential: PhoneAuthCredential,
    expectedE164Phone: String,
    onSuccess: (verifiedE164: String) -> Unit,
    onError: (message: String, isSetupError: Boolean) -> Unit,
    scope: CoroutineScope
) {
    val user = Firebase.auth.currentUser
    if (user == null) {
        onError("Your session expired. Please sign in again.", false)
        return
    }
    scope.launch {
        try {
            val linkedPhone = try {
                val res = user.linkWithCredential(credential).await()
                res.user?.phoneNumber
            } catch (e: FirebaseAuthException) {
                if (e.errorCode == "ERROR_PROVIDER_ALREADY_LINKED") {
                    user.updatePhoneNumber(credential).await()
                    runCatching { user.reload().await() }
                    Firebase.auth.currentUser?.phoneNumber
                } else {
                    throw e
                }
            }
            runCatching { Firebase.auth.currentUser?.reload()?.await() }
            val finalPhone = linkedPhone?.takeIf { it.isNotBlank() }
                ?: Firebase.auth.currentUser?.phoneNumber?.takeIf { it.isNotBlank() }
                ?: expectedE164Phone
            onSuccess(finalPhone)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val code = (e as? FirebaseAuthException)?.errorCode
            val isSetup = VerificationSupport.isPhoneConfigMissingError(code, e.localizedMessage)
            Log.w("AuthVerify", "Phone credential link failed (setupMissing=$isSetup)")
            onError(friendlyVerificationError(e), isSetup)
        }
    }
}

fun verifyPhoneOtpAndLink(
    verificationId: String,
    rawOtpCode: String,
    expectedE164Phone: String,
    onSuccess: (verifiedE164: String) -> Unit,
    onError: (message: String, isSetupError: Boolean) -> Unit,
    scope: CoroutineScope
) {
    val otp = VerificationSupport.sanitizeOtpInput(rawOtpCode)
    if (otp.length != VerificationSupport.OTP_LENGTH) {
        onError("Enter the complete 6-digit verification code from your SMS.", false)
        return
    }
    val credential = PhoneAuthProvider.getCredential(verificationId, otp)
    linkOrUpdatePhoneCredential(credential, expectedE164Phone, onSuccess, onError, scope)
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
