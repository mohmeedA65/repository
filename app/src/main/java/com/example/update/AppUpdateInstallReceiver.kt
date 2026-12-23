package com.example.update

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.example.R
import com.example.ui.i18n.AppLocalization
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface AppUpdateInstallEvent {
    data class ConfirmationRequired(
        val sessionId: Int,
        val confirmIntent: Intent
    ) : AppUpdateInstallEvent

    data class InstallSucceeded(
        val sessionId: Int
    ) : AppUpdateInstallEvent

    data class InstallFailed(
        val sessionId: Int,
        val status: Int,
        val statusMessage: String,
        val isConflict: Boolean,
        val isAborted: Boolean,
        val isStorage: Boolean
    ) : AppUpdateInstallEvent
}

object AppUpdateInstallBus {
    private val _events = MutableSharedFlow<AppUpdateInstallEvent>(
        replay = 0,
        extraBufferCapacity = 8
    )
    val events: SharedFlow<AppUpdateInstallEvent> = _events.asSharedFlow()

    @Volatile
    var isForegroundActivityActive: Boolean = false

    fun emit(event: AppUpdateInstallEvent): Boolean = _events.tryEmit(event)
}

internal fun isSignatureOrConflictFailure(status: Int, statusMessage: String): Boolean {
    if (status == PackageInstaller.STATUS_FAILURE_CONFLICT) return true
    val msg = statusMessage.uppercase()
    return msg.contains("UPDATE_INCOMPATIBLE") ||
        msg.contains("SIGNATURES") ||
        msg.contains("INCONSISTENT_CERTIFICATES") ||
        msg.contains("CONFLICTING_PROVIDER")
}

internal fun formatInstallFailureMessage(status: Int, statusMessage: String): String {
    val cleanRaw = statusMessage.trim()
    val upper = cleanRaw.uppercase()
    return when {
        upper.contains("VERSION_DOWNGRADE") -> AppLocalization.tr(
            "الإصدار الذي تم تحميله أقدم من أو يطابق الإصدار المثبت حالياً على الهاتف.",
            "The downloaded APK is older than or matches the version already installed."
        )
        status == PackageInstaller.STATUS_FAILURE_ABORTED -> AppLocalization.tr(
            "تم إلغاء تثبيت التحديث؛ يمكنك المحاولة مجدداً.",
            "Update installation was cancelled; you can try again."
        )
        isSignatureOrConflictFailure(status, cleanRaw) -> AppLocalization.tr(
            "تعارض توقيع مع النسخة المثبتة حالياً؛ يلزم حذف النسخة القديمة مرة واحدة فقط.",
            "Signature mismatch with the installed copy; uninstall the old version once to switch to official updates."
        )
        status == PackageInstaller.STATUS_FAILURE_STORAGE -> AppLocalization.tr(
            "مساحة التخزين على الهاتف غير كافية لإتمام تثبيت التحديث.",
            "Not enough free storage on the device to complete installing the update."
        )
        status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> AppLocalization.tr(
            "حزمة التحديث غير متوافقة مع هذا الهاتف.",
            "This update package is incompatible with this device."
        )
        status == PackageInstaller.STATUS_FAILURE_INVALID -> AppLocalization.tr(
            "ملف التحديث غير مكتمل أو تالف؛ جرّب إعادة التحميل مجدداً.",
            "The downloaded update package is incomplete or invalid; please re-download."
        )
        status == PackageInstaller.STATUS_FAILURE_BLOCKED -> AppLocalization.tr(
            "حظر النظام أو حماية الهاتف تثبيت التحديث. تأكد من تفعيل السماح بالتثبيت من هذا التطبيق.",
            "System security blocked installing the update. Ensure 'Install unknown apps' is allowed for this app."
        )
        else -> {
            val detail = cleanRaw.lineSequence().firstOrNull()?.take(90).orEmpty()
            if (detail.isNotBlank()) {
                AppLocalization.tr(
                    "تعذر تثبيت التحديث ($detail). يمكنك المحاولة عبر المثبّت البديل.",
                    "Could not install update ($detail). You can try the alternative installer."
                )
            } else {
                AppLocalization.tr(
                    "تعذر إتمام تثبيت التحديث. يمكنك المحاولة عبر المثبّت البديل.",
                    "Could not complete update installation. You can try the alternative installer."
                )
            }
        }
    }
}

class AppUpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_INSTALL_SESSION_STATUS) return
        val appCtx = context.applicationContext ?: context
        if (!StudioDeviceIdentity.isValidInternalIntentToken(
                appCtx,
                intent.getStringExtra(EXTRA_INSTALL_INTERNAL_TOKEN)
            )
        ) {
            return
        }

        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val sessionId = intent.getIntExtra(
            PackageInstaller.EXTRA_SESSION_ID,
            intent.getIntExtra(EXTRA_INSTALL_SESSION_ID, -1)
        )
        val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty().trim()

        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            AppUpdateManager.installGate.onSessionFinished(sessionId)
        }
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val rawConfirmIntent = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_INTENT,
                    Intent::class.java
                ) ?: return

                if (AppUpdateInstallBus.isForegroundActivityActive) {
                    AppUpdateInstallBus.emit(
                        AppUpdateInstallEvent.ConfirmationRequired(
                            sessionId = sessionId,
                            confirmIntent = Intent(rawConfirmIntent)
                        )
                    )
                } else {
                    val launchIntent = Intent(rawConfirmIntent).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { appCtx.startActivity(launchIntent) }
                    postConfirmUpdateNotification(appCtx, sessionId, launchIntent)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                StudioDeviceIdentity.clearPendingDownloadedApk(appCtx)
                runCatching { NotificationManagerCompat.from(appCtx).cancel(CONFIRM_NOTIFICATION_ID) }
                AppUpdateInstallBus.emit(AppUpdateInstallEvent.InstallSucceeded(sessionId = sessionId))
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                AppUpdateInstallBus.emit(
                    AppUpdateInstallEvent.InstallFailed(
                        sessionId = sessionId,
                        status = status,
                        statusMessage = statusMessage,
                        isConflict = false,
                        isAborted = true,
                        isStorage = false
                    )
                )
            }
            else -> {
                Log.w(TAG, "PackageInstaller session $sessionId failed (status=$status): $statusMessage")
                AppUpdateInstallBus.emit(
                    AppUpdateInstallEvent.InstallFailed(
                        sessionId = sessionId,
                        status = status,
                        statusMessage = statusMessage,
                        isConflict = isSignatureOrConflictFailure(status, statusMessage),
                        isAborted = false,
                        isStorage = status == PackageInstaller.STATUS_FAILURE_STORAGE
                    )
                )
            }
        }
    }

    private fun postConfirmUpdateNotification(
        context: Context,
        sessionId: Int,
        confirmIntent: Intent
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        AppUpdateManager.ensureUpdateNotificationChannel(context)
        val pi = PendingIntent.getActivity(
            context,
            sessionId.takeIf { it > 0 } ?: CONFIRM_NOTIFICATION_ID,
            confirmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = AppLocalization.tr("تأكيد تثبيت التحديث", "Confirm Update Install")
        val text = AppLocalization.tr(
            "اضغط لإكمال تثبيت أحدث إصدار من استوديو فاروق",
            "Tap to finish installing the latest Farouk Studio update"
        )
        val notification = NotificationCompat.Builder(context, AppUpdateManager.UPDATE_NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_studio_reminder)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(CONFIRM_NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val TAG = "AppUpdateInstallRx"
        const val ACTION_INSTALL_SESSION_STATUS = "com.example.update.ACTION_INSTALL_SESSION_STATUS"
        const val EXTRA_INSTALL_SESSION_ID = "extra_install_session_id"
        const val EXTRA_INSTALL_INTERNAL_TOKEN = "extra_install_internal_token"
        const val CONFIRM_NOTIFICATION_ID = 9953
    }
}
