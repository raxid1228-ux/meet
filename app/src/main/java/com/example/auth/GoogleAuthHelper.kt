package com.example.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.util.LocalSecurityLogger
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "Auth"

@SuppressLint("DiscouragedApi")
private fun resolveDefaultWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier(
        "default_web_client_id",
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId) }.getOrNull()?.takeIf { it.isNotBlank() }
}

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun isFirebaseConfigured(context: Context): Boolean =
    runCatching { FirebaseApp.getApps(context.applicationContext).isNotEmpty() }
        .getOrDefault(false)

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
    if (!isFirebaseConfigured(context)) {
        onUnauthenticated()
        return
    }
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = resolveDefaultWebClientId(context) ?: run {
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
            val credential = credentialManager.getCredential(activity, request).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                LocalSecurityLogger.logEvent(context, "INFO", TAG, "Silent Google auto sign-in succeeded")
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
    if (!isFirebaseConfigured(context)) {
        onAuthError("Firebase سەپلىمىسى (google-services.json) بۇ نەشرىگە قوشۇلمىغان. GitHub Secrets قىسمىغا GOOGLE_SERVICES_JSON_BASE64 نى قوشۇپ قايتا قۇرۇڭ.")
        return
    }
    val activity = context.findActivity() ?: run {
        onAuthError("پائالىيەت مۇھىتى تېپىلمىدى. ئەپنى قايتا قوزغىتىڭ.")
        return
    }
    val clientId = resolveDefaultWebClientId(context) ?: run {
        onAuthError("گىمەئىل كىرىش سەپلىمىسى (google-services.json) تېپىلمىدى.")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val credential = try {
                credentialManager.getCredential(activity, request).credential
            } catch (primaryErr: GetCredentialException) {
                if (primaryErr is GetCredentialCancellationException) throw primaryErr
                val fallbackOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(fallbackOption)
                    .build()
                credentialManager.getCredential(activity, fallbackRequest).credential
            }

            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                LocalSecurityLogger.logEvent(context, "INFO", TAG, "Interactive Google sign-in succeeded")
                onAuthSuccess()
            } else {
                onAuthError("كىملىك تىپى ماس كەلمىدى. قايتا سىناڭ.")
            }
        } catch (e: GetCredentialCancellationException) {
            val rawMsg = e.message.orEmpty()
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: $rawMsg", e)
            LocalSecurityLogger.logEvent(context, "WARN", TAG, "Google Sign-In cancelled: $rawMsg")
            val isPlatformFailure = rawMsg.contains("16") ||
                rawMsg.contains("10") ||
                rawMsg.contains("Caller", ignoreCase = true) ||
                rawMsg.contains("Developer", ignoreCase = true) ||
                rawMsg.contains("verified", ignoreCase = true) ||
                rawMsg.contains("reauth", ignoreCase = true) ||
                rawMsg.contains("matching credential", ignoreCase = true)
            if (isPlatformFailure) {
                onAuthError("Google كىرىش دەلىللىشى رەت قىلىندى (ئىمزا SHA-1 ياكى Play مۇلازىمىتى ماس كەلمىدى).")
            } else {
                onAuthCancelled()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credentials found on device", e)
            LocalSecurityLogger.logEvent(context, "WARN", TAG, "NoCredentialException")
            onAuthError("بۇ تېلېفوندا ئىشلىتىشكە بولىدىغان Google (Gmail) ھېساباتى تېپىلمىدى ياكى Play مۇلازىمىتى چەكلەنگەن.")
        } catch (e: GetCredentialUnsupportedException) {
            Log.e(TAG, "Credential Manager unsupported on device", e)
            LocalSecurityLogger.logEvent(context, "ERROR", TAG, "GetCredentialUnsupportedException")
            onAuthError("بۇ يانفوندا Google Credential Manager / Play مۇلازىمىتى قوللانمىدى.")
        } catch (e: GetCredentialProviderConfigurationException) {
            Log.e(TAG, "Google provider configuration mismatch", e)
            LocalSecurityLogger.logEvent(context, "ERROR", TAG, "GetCredentialProviderConfigurationException")
            onAuthError("Google مۇلازىمەت سەپلىمىسى ياكى APK ئىمزا بارمىقى (SHA-1) ماس كەلمىدى.")
        } catch (e: FirebaseNetworkException) {
            Log.e(TAG, "Firebase network error during sign-in", e)
            LocalSecurityLogger.logEvent(context, "ERROR", TAG, "FirebaseNetworkException")
            onAuthError("Google ۋە Firebase مۇلازىمىتىگە ئۇلىنالمىدى. تور ياكى VPN ئۇلىنىشىنى تەكشۈرۈڭ.")
        } catch (e: FirebaseAuthException) {
            Log.e(TAG, "FirebaseAuthException during sign-in: ${e.errorCode}", e)
            LocalSecurityLogger.logEvent(context, "ERROR", TAG, "FirebaseAuthException:${e.errorCode}")
            onAuthError("Firebase كىملىك دەلىللەش مەغلۇپ بولدى (${e.errorCode}).")
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed", e)
            LocalSecurityLogger.logEvent(context, "ERROR", TAG, "Google Sign-In failed: ${e.javaClass.simpleName}")
            onAuthError("گىمەئىل بىلەن كىرىش مەغلۇپ بولدى (${e.javaClass.simpleName}). تور ۋە Google Play مۇلازىمىتىنى تەكشۈرۈڭ.")
        }
    }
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
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                runCatching { Firebase.auth.signOut() }
                onSignOutComplete()
            }
        }
    }
}
