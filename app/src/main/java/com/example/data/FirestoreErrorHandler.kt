package com.example.data

import android.util.Log
import com.example.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

/**
 * Sends failed Firestore calls to Crashlytics as non-fatal reports, so failures that the
 * app swallows (a save that never landed, a rules rejection) still reach the developer.
 * Connectivity blips are expected on phones at venues and are left out to keep the
 * dashboard readable. Only the operation, path and error code are attached: no emails.
 */
private fun reportFirestoreFailureToCrashlytics(
    rootError: Throwable,
    operationType: OperationType,
    path: String?
) {
    val code = (rootError as? FirebaseFirestoreException)?.code
    val isExpectedConnectivityIssue = code == FirebaseFirestoreException.Code.UNAVAILABLE ||
        code == FirebaseFirestoreException.Code.CANCELLED ||
        code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
    if (rootError is CancellationException || isExpectedConnectivityIssue) return
    runCatching {
        val crashlytics = FirebaseCrashlytics.getInstance()
        crashlytics.setCustomKey("firestore_operation", operationType.value)
        crashlytics.setCustomKey("firestore_path", path.orEmpty().take(200))
        crashlytics.setCustomKey("firestore_code", code?.name ?: "NONE")
        crashlytics.log("Firestore ${operationType.value} failed at $path: ${code?.name ?: rootError.javaClass.simpleName}")
        crashlytics.recordException(rootError)
    }
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val auth = FirebaseAuth.getInstance()
    val currentUser = auth.currentUser

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        if (BuildConfig.DEBUG) {
            val providerInfoList = currentUser?.providerData?.map { provider ->
                JSONObject().apply {
                    put("providerId", provider.providerId)
                    put("email", provider.email)
                }
            } ?: emptyList()
            put("email", currentUser?.email)
            put("emailVerified", currentUser?.isEmailVerified)
            put("tenantId", currentUser?.tenantId)
            put("providerInfo", JSONArray(providerInfoList))
        }
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    reportFirestoreFailureToCrashlytics(rootError, operationType, path)

    val jsonString = errorInfoJson.toString()
    if (BuildConfig.DEBUG) {
        Log.e("FirestoreError", "Firestore Error: $jsonString")
    } else {
        Log.e("FirestoreError", "Firestore ${operationType.value} error at $path")
    }
    return jsonString
}
