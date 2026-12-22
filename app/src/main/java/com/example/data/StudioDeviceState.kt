package com.example.data

import android.content.Context
import com.example.location.LocationGeofenceManager
import com.example.location.LocationTrackingPrefs
import com.example.location.ShootPresenceRecorder
import com.example.notifications.SessionReminderScheduler
import com.example.sync.GoogleSheetsSyncScheduler
import com.example.update.AppUpdateCheckScheduler
import com.example.widget.NextSessionWidgetUpdater

/**
 * Removes everything the studio left on this phone: saved orders, reminders, venue alerts, open
 * check-ins and the widget. The one way to do it, for signing out, a suspended member and a
 * member removed while the app was closed.
 */
suspend fun clearStudioStateOnDevice(context: Context) {
    val appCtx = context.applicationContext ?: context
    // First, because the clean-up below cancels the background run that may be calling this.
    runCatching { StudioLocalSnapshotCache.clearAll(appCtx) }
    runCatching { LocationTrackingPrefs.clearOnSignOut(appCtx) }
    // After the check-ins are gone, so the on-site service finds none and stops.
    runCatching { ShootPresenceRecorder.clearAll(appCtx) }
    runCatching { SessionReminderScheduler.cancelAllScheduledReminders(appCtx) }
    runCatching { GoogleSheetsSyncScheduler.cancelPeriodicSync(appCtx) }
    runCatching { AppUpdateCheckScheduler.cancel(appCtx) }
    runCatching { LocationGeofenceManager.disarmAllGeofences(appCtx) }
    runCatching { NextSessionWidgetUpdater.clearOnSignOut(appCtx) }
}

/** What a member's phone has to do after the server refused one of its reads. */
enum class StudioAccessChange {
    NONE,

    /** Suspended, removed, or moved to another studio. */
    REMOVED,

    /** Still on the team with another role: what the old role could see must not stay on the phone. */
    ROLE_CHANGED;

    companion object {
        /** @param onServer the member's access as the server has it now, or null when there is none. */
        fun of(savedRole: String?, onServer: SharedWorkspaceAccess?, workspaceOwnerId: String): StudioAccessChange = when {
            onServer == null || !onServer.active || onServer.ownerUid != workspaceOwnerId -> REMOVED
            savedRole == null || StudioRole.fromStored(savedRole) != StudioRole.fromStored(onServer.role) -> ROLE_CHANGED
            else -> NONE
        }
    }
}
