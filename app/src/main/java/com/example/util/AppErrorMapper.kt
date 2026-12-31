package com.example.util

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.TimeoutCancellationException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

/**
 * Central plain-English error mapper and sanitizer.
 * Guarantees that raw "internal error", exception class names, stack traces,
 * GMS status numbers, and raw HTTP JSON payloads are never shown to users.
 */
object AppErrorMapper {

    const val DEFAULT_FALLBACK = "Something went wrong. Please try again."

    fun isNetworkThrowable(error: Throwable?): Boolean {
        if (error == null) return false
        return generateSequence(error) { it.cause }.any { cause ->
            cause is FirebaseNetworkException ||
                cause is UnknownHostException ||
                cause is ConnectException ||
                cause is SocketTimeoutException ||
                cause is TimeoutCancellationException ||
                cause is SSLException ||
                (cause is IOException && cause.message?.contains("network", ignoreCase = true) == true)
        }
    }

    fun isExternalVerificationFailure(
        errorCode: String? = null,
        rawMessage: String? = null,
        error: Throwable? = null
    ): Boolean {
        val code = errorCode.orEmpty().uppercase(Locale.ROOT)
        val msg = (rawMessage ?: error?.message ?: error?.localizedMessage).orEmpty().lowercase(Locale.ROOT)
        if (error is TimeoutCancellationException || error is SocketTimeoutException || isNetworkThrowable(error)) {
            return true
        }
        return code == "ERROR_INTERNAL_ERROR" ||
            code == "ERROR_APP_NOT_AUTHORIZED" ||
            code == "ERROR_CAPTCHA_CHECK_FAILED" ||
            code == "ERROR_INVALID_APP_CREDENTIAL" ||
            code == "ERROR_MISSING_CLIENT_IDENTIFIER" ||
            code == "ERROR_OPERATION_NOT_ALLOWED" ||
            code == "ERROR_TOO_MANY_REQUESTS" ||
            code == "ERROR_QUOTA_EXCEEDED" ||
            code == "ERROR_WEB_CONTEXT_CANCELED" ||
            code == "ERROR_WEB_INTERNAL_ERROR" ||
            "internal error" in msg ||
            "app check" in msg ||
            "play integrity" in msg ||
            "recaptcha" in msg ||
            "captcha" in msg ||
            "billing" in msg ||
            "not authorized to use firebase authentication" in msg ||
            "sha-1" in msg ||
            "sha-256" in msg ||
            "sha1" in msg ||
            "quota" in msg ||
            "timed out" in msg ||
            "timeout" in msg ||
            "permission_denied" in msg ||
            "network" in msg
    }

    fun mapAuthError(error: Throwable, isSignUp: Boolean = false): String {
        if (error is TimeoutCancellationException || error is SocketTimeoutException) {
            return "Sign-in timed out. Check your internet connection and try again."
        }
        if (error is GetCredentialCancellationException) {
            return "Google sign-in was cancelled."
        }
        if (error is NoCredentialException) {
            return "No Google account was found on this device. Add a Google account in device settings or use email and password."
        }
        if (error is GetCredentialException) {
            return mapAuthMessage(
                code = null,
                rawMessage = error.errorMessage?.toString() ?: error.localizedMessage,
                isSignUp = isSignUp
            )
        }
        val apiEx = generateSequence(error) { it.cause }.filterIsInstance<ApiException>().firstOrNull()
        if (apiEx != null) {
            return when (apiEx.statusCode) {
                CommonStatusCodes.CANCELED -> "Google sign-in was cancelled."
                CommonStatusCodes.NETWORK_ERROR, CommonStatusCodes.TIMEOUT ->
                    "Network issue during Google sign-in. Check your connection and try again."
                CommonStatusCodes.DEVELOPER_ERROR ->
                    "Google sign-in is not configured for this build's SHA-1 fingerprint yet. Check Firebase Console or sign in with email and password."
                CommonStatusCodes.SIGN_IN_REQUIRED ->
                    "Please choose a Google account to continue."
                else ->
                    "Google sign-in could not complete right now. Please try again or use email and password."
            }
        }
        if (error is FirebaseNetworkException || isNetworkThrowable(error)) {
            return "No internet connection. Please connect and try again."
        }
        if (error is FirebaseTooManyRequestsException) {
            return "Too many attempts right now. Please wait a minute and try again."
        }
        if (error is FirebaseAuthException) {
            return mapAuthMessage(error.errorCode, error.localizedMessage, isSignUp = isSignUp)
        }
        return mapAuthMessage(null, error.localizedMessage ?: error.message, isSignUp = isSignUp)
    }

    fun mapAuthMessage(code: String?, rawMessage: String?, isSignUp: Boolean = false): String {
        val cleanCode = code.orEmpty().trim().uppercase(Locale.ROOT)
        val msg = rawMessage.orEmpty().lowercase(Locale.ROOT)
        return when (cleanCode) {
            "ERROR_INVALID_EMAIL" -> "Enter a valid email address."
            "ERROR_USER_NOT_FOUND" ->
                "No account found for that email address. Double-check it or create a new account."
            "ERROR_WRONG_PASSWORD",
            "ERROR_INVALID_CREDENTIAL",
            "INVALID_LOGIN_CREDENTIALS" ->
                "Incorrect email or password. Double-check your details or tap Forgot Password."
            "ERROR_USER_DISABLED" ->
                "This account has been disabled. Contact support for help."
            "ERROR_EMAIL_ALREADY_IN_USE" ->
                "An account with this email already exists. Try logging in or resetting your password."
            "ERROR_WEAK_PASSWORD" ->
                "Password is too weak. Use at least 6 characters."
            "ERROR_TOO_MANY_REQUESTS" ->
                "Too many attempts right now. Wait a few minutes and try again."
            "ERROR_OPERATION_NOT_ALLOWED" ->
                "Email/password sign-in is not enabled for this project. Try Google Sign-In."
            "ERROR_NETWORK_REQUEST_FAILED" ->
                "No internet connection. Check your network and try again."
            "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
                "This email is already registered using a different sign-in method. Log in with your original method first."
            "ERROR_CREDENTIAL_ALREADY_IN_USE" ->
                "That sign-in credential is already linked to another account."
            "ERROR_REQUIRES_RECENT_LOGIN" ->
                "For your security, please sign out and log back in, then try again."
            "ERROR_APP_NOT_AUTHORIZED",
            "ERROR_MISSING_CLIENT_IDENTIFIER",
            "ERROR_INVALID_APP_CREDENTIAL",
            "ERROR_CAPTCHA_CHECK_FAILED",
            "ERROR_INTERNAL_ERROR" ->
                if (isSignUp) {
                    "Account service could not complete sign-up right now. Check your connection or try Google Sign-In, then retry."
                } else {
                    "Authentication service could not complete that request right now. Check your connection and try again."
                }
            else -> when {
                "email_exists" in msg || "email-already-in-use" in msg ->
                    "An account with this email already exists. Log in instead."
                "email_not_found" in msg || "user-not-found" in msg ->
                    "No account found for that email address. Double-check it or create a new account."
                "weak_password" in msg || "weak-password" in msg ->
                    "Password is too weak. Use at least 6 characters."
                "invalid-credential" in msg || "invalid_login_credentials" in msg || "supplied password is invalid" in msg ->
                    "Incorrect email or password. Double-check your details or tap Forgot Password."
                "developer_error" in msg || "10:" in msg || "12500" in msg ->
                    "Google sign-in needs an updated SHA-1 fingerprint in Firebase, or you can sign in with email and password."
                "canceled" in msg || "cancelled" in msg ->
                    "Sign-in was cancelled."
                "recaptcha" in msg || "captcha" in msg || "app check" in msg || "play integrity" in msg ->
                    "Verification service couldn't validate this device right now. Check your connection and try again."
                else -> sanitizeUserMessage(
                    rawMessage,
                    fallback = if (isSignUp) {
                        "Unable to create account right now. Please try again."
                    } else {
                        "Authentication failed. Please try again."
                    }
                )
            }
        }
    }

    fun mapVerificationError(
        error: Throwable? = null,
        errorCode: String? = null,
        rawMessage: String? = null
    ): String {
        if (error is TimeoutCancellationException || error is SocketTimeoutException) {
            return "Verification timed out. Check your connection, tap Retry, or choose Continue for now."
        }
        if (error != null && isNetworkThrowable(error)) {
            return "No internet connection. Check your network and try again."
        }
        val effectiveCode = errorCode
            ?: (error as? FirebaseAuthException)?.errorCode
        val effectiveRaw = rawMessage
            ?: error?.localizedMessage
            ?: error?.message

        val cleanCode = effectiveCode.orEmpty().trim().uppercase(Locale.ROOT)
        val msg = effectiveRaw.orEmpty().lowercase(Locale.ROOT)

        return when (cleanCode) {
            "ERROR_INVALID_PHONE_NUMBER" ->
                "Enter a valid phone number including your country code (for example +1 555 234 5678)."
            "ERROR_MISSING_PHONE_NUMBER" ->
                "Enter your phone number before requesting a code."
            "ERROR_INVALID_VERIFICATION_CODE" ->
                "That 6-digit code is incorrect. Check the SMS and try again."
            "ERROR_SESSION_EXPIRED" ->
                "Your verification code expired. Tap Resend Code for a fresh SMS."
            "ERROR_INVALID_ACTION_CODE", "ERROR_EXPIRED_ACTION_CODE" ->
                "That verification code or link has expired. Request a fresh one and try again."
            "ERROR_CREDENTIAL_ALREADY_IN_USE", "ERROR_PROVIDER_ALREADY_LINKED" ->
                "This phone number is already linked to an account. Try a different number or continue to Settings."
            "ERROR_TOO_MANY_REQUESTS", "ERROR_QUOTA_EXCEEDED" ->
                "Too many verification requests right now. Wait a moment before trying again, or continue for now."
            "ERROR_REQUIRES_RECENT_LOGIN" ->
                "For your security, sign out and log back in before linking a new phone number."
            "ERROR_APP_NOT_AUTHORIZED",
            "ERROR_CAPTCHA_CHECK_FAILED",
            "ERROR_MISSING_CLIENT_IDENTIFIER",
            "ERROR_INVALID_APP_CREDENTIAL",
            "ERROR_OPERATION_NOT_ALLOWED",
            "ERROR_INTERNAL_ERROR" ->
                "Verification couldn't complete with the security check right now. You can retry or continue for now and finish later in Settings."
            else -> when {
                "app check" in msg || "play integrity" in msg || "recaptcha" in msg || "captcha" in msg ->
                    "Device security check couldn't complete right now. Retry or continue for now and finish in Settings."
                "billing" in msg || "quota" in msg || "sms" in msg && "not enabled" in msg ->
                    "SMS verification is unavailable on this build right now. You can continue for now and verify later in Settings."
                "blocked all requests" in msg ->
                    "Too many requests from this device right now. Please try again later or continue for now."
                else -> sanitizeUserMessage(
                    effectiveRaw,
                    fallback = "Could not complete verification right now. Please try again or continue for now."
                )
            }
        }
    }

    fun mapFirestoreError(error: Throwable?, action: String = "sync workspace data"): String {
        if (error == null) return "Could not $action. Please try again."
        if (error is TimeoutCancellationException || error is SocketTimeoutException) {
            return "Sync timed out while trying to $action. Check your connection and try again."
        }
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError != null) {
            return when (fsError.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Workspace permissions need an update or fresh sign-in to $action. Check your connection or try signing back in."
                FirebaseFirestoreException.Code.NOT_FOUND ->
                    "Your workspace record is still initializing. Please retry in a moment."
                FirebaseFirestoreException.Code.UNAVAILABLE ->
                    "Cloud database is temporarily unreachable. Working offline where possible — retry when connected."
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    "Connection timed out while trying to $action. Please retry."
                FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    "Your session needs to be refreshed. Sign out and back in to $action."
                FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
                    "Usage limit reached temporarily. Please wait a moment and retry."
                else ->
                    "Could not $action right now. Please check your connection and retry."
            }
        }
        if (isNetworkThrowable(error)) {
            return "Offline or poor connection — could not $action right now."
        }
        return sanitizeUserMessage(
            error.localizedMessage ?: error.message,
            fallback = "Could not $action right now. Please try again."
        )
    }

    fun mapAiError(error: Throwable?): String {
        if (error == null) return "Cloud AI is temporarily unavailable; switched to local assistant."
        val msg = (error.localizedMessage ?: error.message).orEmpty().lowercase(Locale.ROOT)
        return when {
            error is TimeoutCancellationException || error is SocketTimeoutException || "timeout" in msg ->
                "Gemini took too long to respond; used local assistant instead."
            isNetworkThrowable(error) ->
                "Offline right now; used local assistant instead."
            "app check" in msg || "403" in msg || "api has not been used" in msg || "not enabled" in msg ->
                "Cloud AI is not enabled for this build yet; using local assistant."
            "429" in msg || "quota" in msg || "resource_exhausted" in msg ->
                "Cloud AI rate limit reached; using local assistant for now."
            "safety" in msg || "blocked" in msg || "candidate" in msg ->
                "Cloud AI declined that phrasing; used local assistant instead."
            else ->
                "Cloud AI is temporarily unavailable; used local assistant instead."
        }
    }

    fun mapGmailError(
        httpCode: Int? = null,
        error: Throwable? = null,
        rawBody: String? = null
    ): String {
        if (error is TimeoutCancellationException || error is SocketTimeoutException) {
            return "Gmail request timed out. Check your internet connection and retry."
        }
        if (error != null && isNetworkThrowable(error)) {
            return "No internet connection. Connect to the internet and retry."
        }
        val bodyLower = rawBody.orEmpty().lowercase(Locale.ROOT)
        val errMsg = (error?.localizedMessage ?: error?.message).orEmpty().lowercase(Locale.ROOT)
        val combined = "$bodyLower $errMsg"

        return when {
            httpCode == 401 || "401" in combined || "invalid credentials" in combined || "unauthenticated" in combined ->
                "Gmail authorization expired. Reconnect this account in Gmail Accounts."
            httpCode == 403 && ("insufficient" in combined || "scope" in combined || "permission" in combined) ->
                "Missing Gmail Modify permission for Archive or Mark Read/Unread. Reconnect this account in Gmail Accounts to grant full access."
            httpCode == 403 || "403" in combined || "access_denied" in combined ->
                "Google declined Gmail access. Check that Gmail API is enabled and this Gmail address is an approved test user."
            httpCode == 404 ->
                "That message or thread is no longer in Gmail."
            httpCode == 429 || "429" in combined || "quota" in combined || "rate limit" in combined ->
                "Gmail rate limit reached. Wait a few minutes or lower sending speed, then retry."
            httpCode != null && httpCode >= 500 ->
                "Gmail servers are temporarily busy. Please try again shortly."
            "canceled" in combined || "cancelled" in combined ->
                "Gmail authorization was cancelled before completing."
            "developer_error" in combined || "10:" in combined ->
                "Gmail OAuth configuration needs this build's SHA-1 registered in Google Cloud Console."
            else -> sanitizeUserMessage(
                error?.localizedMessage ?: error?.message ?: rawBody,
                fallback = "Could not complete the Gmail request. Check your connection and try again."
            )
        }
    }

    fun sanitizeUserMessage(
        raw: String?,
        fallback: String = DEFAULT_FALLBACK
    ): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return fallback
        val lower = trimmed.lowercase(Locale.ROOT)

        // Domain-specific friendly rewrites before technical dump detection
        when {
            "an internal error has occurred" in lower ||
                "internal error" in lower ||
                "error_internal_error" in lower ->
                return fallback
            "permission_denied" in lower || "missing or insufficient permissions" in lower ->
                return "Workspace access needs a refresh. Try signing out and back in, then retry."
            "not_found" in lower || "no document to update" in lower ->
                return "Your workspace record is still initializing. Please try again in a moment."
            "401" in lower || "unauthenticated" in lower || "invalid credentials" in lower ->
                return "Authorization expired. Please reconnect or sign in again."
            "403" in lower && ("insufficient" in lower || "scope" in lower) ->
                return "Extra permission is needed for that Gmail action. Reconnect your account in Gmail Accounts."
            "403" in lower ->
                return "Google blocked this request right now. Check account access and try again."
            "429" in lower || "quota" in lower || "rate limit" in lower || "resource_exhausted" in lower ->
                return "Too many requests right now. Please wait a minute and try again."
            "timeout" in lower || "timed out" in lower || "deadline_exceeded" in lower ->
                return "The connection timed out. Check your internet connection and try again."
            "unable to resolve host" in lower ||
                "unknownhost" in lower ||
                "failed to connect" in lower ||
                "network error" in lower ||
                "network_error" in lower ||
                "no address associated with hostname" in lower ->
                return "No internet connection or server unreachable. Check your connection and try again."
        }

        // Reject stack traces, Java/Kotlin exception names, raw HTTP/JSON dumps, or GMS status strings
        val looksTechnical =
            "exception" in lower ||
                "throwable" in lower ||
                "stacktrace" in lower ||
                "\tat " in lower ||
                "\n" in trimmed && trimmed.length > 180 ||
                "java." in lower ||
                "javax." in lower ||
                "kotlin." in lower ||
                "kotlinx." in lower ||
                "com.google." in lower ||
                "com.android." in lower ||
                "com.example." in lower ||
                "android.os." in lower ||
                "status{statuscode=" in lower ||
                "apiexception" in lower ||
                Regex("\\b(http|status)\\s*(code)?\\s*[:=]?\\s*[45]\\d\\d\\b").containsMatchIn(lower) ||
                (trimmed.startsWith("{") && trimmed.endsWith("}")) ||
                Regex("\\[\\s*internal\\b", RegexOption.IGNORE_CASE).containsMatchIn(trimmed) ||
                Regex("\\bstatus code\\s*:\\s*\\d+\\b", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)

        if (looksTechnical) return fallback

        val singleLine = trimmed.replace(Regex("\\s+"), " ").take(220)
        // Final belt-and-suspenders guard
        return if ("internal error" in singleLine.lowercase(Locale.ROOT)) fallback else singleLine
    }
}
