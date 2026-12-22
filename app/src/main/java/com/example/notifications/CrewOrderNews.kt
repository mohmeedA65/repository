package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.AppLocalization

enum class CrewOrderChange { NEW, MOVED, GONE }

/** Tells a photographer, with the app closed, what the admin changed in their upcoming orders. */
object CrewOrderNews {
    private const val CHANNEL_ID = "farouk_studio_crew_orders"
    private const val NOTIFICATION_ID_BASE = 500_000

    /**
     * @param before the orders this phone knew about, null when it knew none yet (then nothing is news)
     * @param after the photographer's active orders now, and those of [before] that the admin finished since
     */
    fun changes(before: List<Booking>?, after: List<Booking>, nowMillis: Long): List<Pair<CrewOrderChange, Booking>> {
        if (before == null) return emptyList()
        val today = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        fun Booking.isAhead() = sessionDateMillis <= 0L || sessionDateMillis >= today
        val known = before.associateBy { it.id }
        val nowIds = after.mapTo(HashSet()) { it.id }
        return buildList {
            after.filter { it.isAhead() && it.statusEnum().isEditable }.forEach { order ->
                val old = known[order.id]
                when {
                    old == null -> add(CrewOrderChange.NEW to order)
                    old.sessionDateMillis != order.sessionDateMillis ||
                        old.hasExplicitTime != order.hasExplicitTime ||
                        old.location.trim() != order.location.trim() -> add(CrewOrderChange.MOVED to order)
                }
            }
            before.filter { it.id !in nowIds && it.statusEnum().isEditable && it.sessionDateMillis >= today }
                .forEach { add(CrewOrderChange.GONE to it) }
        }
    }

    fun notify(context: Context, changes: List<Pair<CrewOrderChange, Booking>>) {
        if (changes.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)
        for ((change, order) in changes) {
            val name = order.clientName.ifBlank { AppLocalization.tr("عميل", "Client") }
            val title = when (change) {
                CrewOrderChange.NEW -> AppLocalization.tr("أوردر جديد: $name", "New order: $name")
                CrewOrderChange.MOVED -> AppLocalization.tr("اتغيّر معاد أو مكان أوردر $name", "$name: time or place changed")
                CrewOrderChange.GONE -> AppLocalization.tr("أوردر $name اتلغى أو اتشال من عندك", "$name's order was cancelled or taken off your list")
            }
            val date = when {
                order.sessionDateMillis <= 0L -> AppLocalization.tr("لسه الميعاد ما اتحددش", "Date not set yet")
                order.hasExplicitTime ->
                    "${ReceiptGenerator.formatSessionShortDate(order.sessionDateMillis)} • ${ReceiptGenerator.formatSessionTime(order.sessionDateMillis)}"
                else -> ReceiptGenerator.formatSessionShortDate(order.sessionDateMillis)
            }
            val body = listOf(date, order.location.trim()).filter { it.isNotBlank() }.joinToString("\n")
            val id = NOTIFICATION_ID_BASE + (order.id.hashCode() and 0x000FFFFF)
            val open = PendingIntent.getActivity(
                context,
                id,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    if (change != CrewOrderChange.GONE) putExtra(SessionReminderScheduler.EXTRA_BOOKING_ID, order.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_studio_reminder)
                .setContentTitle(title)
                .setContentText(body.replace("\n", " • "))
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
            runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                AppLocalization.tr("أوردراتي", "My orders"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = AppLocalization.tr(
                    "أوردر جديد اتبعتلك، أو أوردر معاده اتغيّر أو اتلغى",
                    "A new order for you, or one that moved or was cancelled"
                )
            }
        )
    }
}
