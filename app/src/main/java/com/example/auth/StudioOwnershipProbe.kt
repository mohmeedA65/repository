package com.example.auth

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

enum class StudioOwnership { CHECKING, OWNER, NOT_OWNER }

/**
 * Tells the studio's admin apart from everyone else who signs in.
 *
 * The admin is the account whose own studio holds bookings. Anyone else who signs in (a new
 * photographer, someone removed from the team) gets the photographer app, never an empty admin
 * studio. This only picks the screen: the Firestore rules already keep the admin's data from
 * anyone who is not on the team.
 */
object StudioOwnershipProbe {
    private const val PREFS = "studio_ownership"
    private const val KEY_OWNER_PREFIX = "owner_"
    /** Offline with nothing cached: stop waiting and show the photographer app; it switches if bookings arrive. */
    private const val UNKNOWN_GRACE_MILLIS = 10_000L

    fun isKnownOwner(context: Context, uid: String): Boolean =
        uid.isNotBlank() && context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_OWNER_PREFIX + uid, false)

    private fun markOwner(context: Context, uid: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_OWNER_PREFIX + uid, true).apply()
    }

    fun initial(context: Context, uid: String): StudioOwnership =
        if (isKnownOwner(context, uid)) StudioOwnership.OWNER else StudioOwnership.CHECKING

    /** Once an account is seen to own the studio it stays the admin on this phone. */
    fun observe(context: Context, db: FirebaseFirestore, uid: String): Flow<StudioOwnership> {
        if (uid.isBlank()) return flowOf(StudioOwnership.NOT_OWNER)
        if (isKnownOwner(context, uid)) return flowOf(StudioOwnership.OWNER)
        return callbackFlow {
            var decided = false
            val registration = db.collection("users").document(uid).collection("bookings")
                .limit(1)
                .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                    when {
                        error != null -> {
                            decided = true
                            trySend(StudioOwnership.NOT_OWNER)
                        }
                        snapshot == null -> Unit
                        !snapshot.isEmpty -> {
                            decided = true
                            markOwner(context, uid)
                            trySend(StudioOwnership.OWNER)
                        }
                        // An empty answer only counts once the server confirmed it.
                        !snapshot.metadata.isFromCache -> {
                            decided = true
                            trySend(StudioOwnership.NOT_OWNER)
                        }
                    }
                }
            launch {
                delay(UNKNOWN_GRACE_MILLIS)
                if (!decided) trySend(StudioOwnership.NOT_OWNER)
            }
            awaitClose { registration.remove() }
        }.distinctUntilChanged()
    }
}
