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
import androidx.credentials.exceptions.NoCredentialException
import com.example.ui.i18n.AppLocalization
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@SuppressLint("DiscouragedApi")
private fun resolveDefaultWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    if (resId == 0) return null
    return runCatching { context.getString(resId).trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
}

private fun friendlyAuthErrorMessage(e: Exception): String {
    val raw = e.message.orEmpty()
    return when {
        e is NoCredentialException || raw.contains("Cannot find a matching credential", ignoreCase = true) ->
            AppLocalization.tr(
                "لم يتم العثور على حساب Google على هذا الجهاز. أضف حساب Google من إعدادات الهاتف ثم حاول مجدداً.",
                "No Google account was found on this device. Add a Google account in device Settings and try again."
            )
        raw.contains("28444") || raw.contains("Developer console", ignoreCase = true) || raw.contains("SHA", ignoreCase = true) ->
            AppLocalization.tr(
                "تعذر التحقق من توقيع التطبيق مع Google. تأكد من تثبيت أحدث إصدار رسمي.",
                "Unable to verify app signature with Google. Please install the latest official build."
            )
        raw.contains("network", ignoreCase = true) || raw.contains("Unable to resolve host", ignoreCase = true) ->
            AppLocalization.tr(
                "تعذر الاتصال بالإنترنت لإتمام تسجيل الدخول.",
                "Unable to connect to the internet to complete sign-in."
            )
        else ->
            AppLocalization.tr(
                "تعذر تسجيل الدخول بحساب Google، يرجى المحاولة مجدداً.",
                "Google Sign-In failed. Please try again."
            )
    }
}

private const val AUTH_PREFS = "farouk_auth_prefs"
private const val KEY_SIGNED_OUT_ON_PURPOSE = "signed_out_on_purpose"

/**
 * After the user signs out, the sign-in screen must not sign them straight back in: the silent
 * auto sign-in ran before the credential state was cleared and picked the same account again.
 * Stays set until the user signs in with the button.
 */
fun markSignedOutOnPurpose(context: Context, signedOut: Boolean) {
    context.applicationContext.getSharedPreferences(AUTH_PREFS, Context.MODE_PRIVATE)
        .edit().putBoolean(KEY_SIGNED_OUT_ON_PURPOSE, signedOut).apply()
}

private fun wasSignedOutOnPurpose(context: Context): Boolean =
    context.applicationContext.getSharedPreferences(AUTH_PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_SIGNED_OUT_ON_PURPOSE, false)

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
    if (wasSignedOutOnPurpose(context)) {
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
        .setNonce(UUID.randomUUID().toString())
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val activity = context.findActivity() ?: run {
                onUnauthenticated()
                return@launch
            }
            val signedIn = withTimeoutOrNull(8_000L) {
                val cred = credentialManager.getCredential(activity, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    Firebase.auth.signInWithCredential(
                        GoogleAuthProvider.getCredential(token, null)
                    ).await()
                    true
                } else {
                    false
                }
            } == true
            if (signedIn) {
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d("Auth", "Silent auto sign-in unavailable: ${e.message}")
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
    val clientId = resolveDefaultWebClientId(context) ?: run {
        onAuthError(AppLocalization.tr("إعدادات تسجيل الدخول بحساب Google غير مكتملة.", "Google Sign-In configuration is incomplete."))
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId)
        .setNonce(UUID.randomUUID().toString())
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val activity = context.findActivity() ?: run {
                onAuthError(AppLocalization.tr("تعذر الوصول إلى نافذة تسجيل الدخول.", "Unable to open the sign-in window."))
                return@launch
            }
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                markSignedOutOnPurpose(context, false)
                onAuthSuccess()
            } else {
                onAuthError(AppLocalization.tr("نوع بيانات الاعتماد غير مدعوم.", "Unsupported credential type."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(friendlyAuthErrorMessage(e))
        }
    }
}

fun signOutGoogle(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    markSignedOutOnPurpose(context, true)
    // Detach Firebase Auth synchronously first so live Firestore listeners stop immediately
    Firebase.auth.signOut()
    scope.launch {
        withContext(NonCancellable) {
            try {
                withTimeoutOrNull(4_000L) {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                }
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                onSignOutComplete()
            }
        }
    }
}
