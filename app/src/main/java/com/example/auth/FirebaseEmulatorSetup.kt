package com.example.auth

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Only in a local test build (`-PuseFirebaseEmulator=true`): sends Auth and Firestore to the
 * emulators on the development PC (10.0.2.2 from the Android emulator), so team accounts and
 * orders can be tried without touching real data. Does nothing in the normal APK.
 */
object FirebaseEmulatorSetup {
    private const val HOST = "10.0.2.2"
    private val done = AtomicBoolean(false)

    val isEnabled: Boolean get() = BuildConfig.USE_FIREBASE_EMULATOR

    fun ensure(context: Context) {
        if (!isEnabled || !done.compareAndSet(false, true)) return
        runCatching { Firebase.auth.useEmulator(HOST, 9099) }
            .onFailure { Log.w("FirebaseEmulator", "auth emulator", it) }
        runCatching {
            FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id)).useEmulator(HOST, 8085)
        }.onFailure { Log.w("FirebaseEmulator", "firestore emulator", it) }
    }
}
