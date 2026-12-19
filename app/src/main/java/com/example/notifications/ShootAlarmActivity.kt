package com.example.notifications

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.FaroukStudioTheme
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioThemePrefs
import kotlinx.coroutines.delay

/**
 * Full-screen incoming-call style shoot reminder alert that wakes over the lock screen,
 * plays a gentle ringtone/vibration (auto-silencing after 45s), and lets the user
 * acknowledge ("تمام، عارف ✓"), dismiss ("إغلاق"), snooze for 1 hour, call the client,
 * or jump straight to the order inside [MainActivity].
 */
class ShootAlarmActivity : ComponentActivity() {

    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var notificationId: Int = 0
    /** The alert for the current intent already rang; coming back to the screen must not ring again. */
    private var alertedForCurrentIntent = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        renderFromIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val sameAlert = intent.getStringExtra(SessionReminderScheduler.EXTRA_BOOKING_ID) ==
            this.intent?.getStringExtra(SessionReminderScheduler.EXTRA_BOOKING_ID)
        setIntent(intent)
        renderFromIntent(intent)
        // The same order's alert arriving again (tapping the notification) must not ring again.
        if (!sameAlert) {
            stopAlertSoundAndVibration()
            alertedForCurrentIntent = false
            alertOnce()
        }
    }

    private fun renderFromIntent(intent: Intent?) {
        AppLocalization.load(this)
        val appLanguage = AppLocalization.currentLanguage
        val themeStyle = StudioThemePrefs.loadStyle(this)
        val themeMode = StudioThemePrefs.loadMode(this)

        val bookingId = intent?.getStringExtra(SessionReminderScheduler.EXTRA_BOOKING_ID).orEmpty()
        val clientName = intent?.getStringExtra(SessionReminderScheduler.EXTRA_CLIENT_NAME).orEmpty()
        val clientPhone = intent?.getStringExtra(SessionReminderScheduler.EXTRA_CLIENT_PHONE).orEmpty()
        val packageName = intent?.getStringExtra(SessionReminderScheduler.EXTRA_PACKAGE_NAME).orEmpty()
        val sessionTimeText = intent?.getStringExtra(SessionReminderScheduler.EXTRA_SESSION_TIME_TEXT).orEmpty()
        val location = intent?.getStringExtra(SessionReminderScheduler.EXTRA_LOCATION).orEmpty()
        val remainingText = intent?.getStringExtra(SessionReminderScheduler.EXTRA_REMAINING_TEXT).orEmpty()
        val sessionDateMillis = intent?.getLongExtra(SessionReminderScheduler.EXTRA_SESSION_DATE_MILLIS, 0L) ?: 0L
        val isTestAlert = intent?.getBooleanExtra(SessionReminderScheduler.EXTRA_IS_TEST_ALERT, false) == true
        notificationId = intent?.getIntExtra(SessionReminderScheduler.EXTRA_NOTIFICATION_ID, 0) ?: 0
        val urgencyHeadline = intent?.getStringExtra(SessionReminderScheduler.EXTRA_URGENCY_HEADLINE)
            ?.takeIf { it.isNotBlank() }
            ?: SessionReminderScheduler.computeOrderUrgencyHeadline(
                sessionDateMillis = sessionDateMillis,
                isEnglish = appLanguage.isEnglish
            )

        setContent {
            FaroukStudioTheme(themeStyle = themeStyle, themeMode = themeMode) {
                val layoutDir = if (appLanguage.isEnglish) LayoutDirection.Ltr else LayoutDirection.Rtl
                CompositionLocalProvider(
                    LocalAppLanguage provides appLanguage,
                    LocalLayoutDirection provides layoutDir
                ) {
                    LaunchedEffect(bookingId, isTestAlert) {
                        delay(AUTO_SILENCE_MILLIS)
                        stopAlertSoundAndVibration()
                    }

                    ShootAlarmScreen(
                        urgencyHeadline = urgencyHeadline,
                        clientName = clientName,
                        packageName = packageName,
                        sessionTimeText = sessionTimeText,
                        location = location,
                        remainingText = remainingText,
                        hasPhone = clientPhone.isNotBlank(),
                        canOpenOrder = !isTestAlert && bookingId.isNotBlank(),
                        isTestAlert = isTestAlert,
                        onAcknowledge = {
                            stopAlertSoundAndVibration()
                            dismissNotification()
                            if (!isTestAlert && bookingId.isNotBlank() && sessionDateMillis > 0L) {
                                SessionReminderScheduler.markReminderAcknowledged(
                                    context = this@ShootAlarmActivity,
                                    bookingId = bookingId,
                                    sessionDateMillis = sessionDateMillis
                                )
                            }
                            Toast.makeText(
                                this@ShootAlarmActivity,
                                AppLocalization.tr("تم تأكيد العلم بالأوردر ✓", "Order alert acknowledged ✓"),
                                Toast.LENGTH_SHORT
                            ).show()
                            finish()
                        },
                        onDismiss = {
                            stopAlertSoundAndVibration()
                            dismissNotification()
                            finish()
                        },
                        onSnoozeOneHour = {
                            stopAlertSoundAndVibration()
                            dismissNotification()
                            if (!isTestAlert && bookingId.isNotBlank()) {
                                SessionReminderScheduler.scheduleSnoozeReminder(
                                    context = this@ShootAlarmActivity,
                                    bookingId = bookingId,
                                    clientName = clientName,
                                    clientPhone = clientPhone,
                                    packageName = packageName,
                                    sessionTimeText = sessionTimeText,
                                    location = location,
                                    remainingText = remainingText,
                                    sessionDateMillis = sessionDateMillis,
                                    snoozeMinutes = 60L
                                )
                            }
                            Toast.makeText(
                                this@ShootAlarmActivity,
                                AppLocalization.tr("سيتم تذكيرك مرة أخرى بعد ساعة ⏰", "Snoozed for 1 hour ⏰"),
                                Toast.LENGTH_SHORT
                            ).show()
                            finish()
                        },
                        onOpenOrder = {
                            stopAlertSoundAndVibration()
                            dismissNotification()
                            if (!isTestAlert && bookingId.isNotBlank() && sessionDateMillis > 0L) {
                                SessionReminderScheduler.markReminderAcknowledged(
                                    context = this@ShootAlarmActivity,
                                    bookingId = bookingId,
                                    sessionDateMillis = sessionDateMillis
                                )
                            }
                            startActivity(
                                Intent(this@ShootAlarmActivity, MainActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                                    putExtra(SessionReminderScheduler.EXTRA_BOOKING_ID, bookingId)
                                }
                            )
                            finish()
                        },
                        onCallClient = {
                            stopAlertSoundAndVibration()
                            dismissNotification()
                            ReceiptGenerator.dialClient(this@ShootAlarmActivity, clientPhone)
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        alertOnce()
    }

    /**
     * The real reminder already rings through its notification, so this screen adds no second tone:
     * it only vibrates. Only the settings test, which posts no notification, rings here. Either way
     * it alerts once per alert, not each time the screen comes back.
     */
    private fun alertOnce() {
        if (alertedForCurrentIntent) return
        alertedForCurrentIntent = true
        val isTest = intent?.getBooleanExtra(SessionReminderScheduler.EXTRA_IS_TEST_ALERT, false) == true
        startAlertSoundAndVibration(playRingtone = isTest)
    }

    override fun onStop() {
        super.onStop()
        stopAlertSoundAndVibration()
    }

    override fun onDestroy() {
        stopAlertSoundAndVibration()
        super.onDestroy()
    }

    private fun dismissNotification() {
        if (notificationId != 0) {
            runCatching {
                NotificationManagerCompat.from(this).cancel(notificationId)
            }
        }
    }

    private fun startAlertSoundAndVibration(playRingtone: Boolean) {
        stopAlertSoundAndVibration()
        if (playRingtone) runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            if (uri != null) {
                val player = RingtoneManager.getRingtone(applicationContext, uri)
                if (player != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        player.isLooping = true
                    }
                    player.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    ringtone = player
                    player.play()
                }
            }
        }

        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator = vib
            val pattern = longArrayOf(0L, 450L, 750L)
            if (vib != null && vib.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    vib.vibrate(pattern, 0)
                }
            }
        }
    }

    private fun stopAlertSoundAndVibration() {
        runCatching {
            ringtone?.stop()
        }
        ringtone = null
        runCatching {
            vibrator?.cancel()
        }
        vibrator = null
    }

    private companion object {
        const val AUTO_SILENCE_MILLIS = 45_000L
    }
}

@Composable
private fun ShootAlarmScreen(
    urgencyHeadline: String,
    clientName: String,
    packageName: String,
    sessionTimeText: String,
    location: String,
    remainingText: String,
    hasPhone: Boolean,
    canOpenOrder: Boolean,
    isTestAlert: Boolean,
    onAcknowledge: () -> Unit,
    onDismiss: () -> Unit,
    onSnoozeOneHour: () -> Unit,
    onOpenOrder: () -> Unit,
    onCallClient: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "incoming_call_pulse")
    val outerPulseState = infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "outer_pulse"
    )
    val goldAccent = Color(0xFFF59E0B)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A0D18),
                        Color(0xFF131A2E),
                        Color(0xFF0B0E17)
                    )
                )
            )
            .systemBarsPadding()
            .padding(horizontal = 22.dp, vertical = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top call-style badge & pulsing ring
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(top = 12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = goldAccent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, goldAccent.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = if (isTestAlert) {
                            tr("📞 تجربة تنبيه الأوردر المنبثق", "📞 Test Call-Style Shoot Alert")
                        } else {
                            tr("📞 تنبيه أوردر قادم", "📞 Incoming Shoot Alert")
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = goldAccent,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(120.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(104.dp)
                            .graphicsLayer {
                                val pulseScale = outerPulseState.value
                                scaleX = pulseScale
                                scaleY = pulseScale
                            }
                            .clip(CircleShape)
                            .background(goldAccent.copy(alpha = 0.16f))
                    )
                    Surface(
                        shape = CircleShape,
                        color = goldAccent.copy(alpha = 0.26f),
                        border = BorderStroke(2.dp, goldAccent),
                        modifier = Modifier.size(82.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = goldAccent,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }
                }

                Text(
                    text = urgencyHeadline,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
            }

            // Glass order summary card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.White.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = clientName.ifBlank { tr("عميل الاستوديو", "Studio Client") },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (packageName.isNotBlank()) {
                        Text(
                            text = packageName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = goldAccent,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (sessionTimeText.isNotBlank()) {
                        AlarmDetailRow(
                            icon = Icons.Outlined.Schedule,
                            label = tr("الموعد", "Time"),
                            value = sessionTimeText,
                            useMono = true
                        )
                    }
                    if (location.isNotBlank()) {
                        AlarmDetailRow(
                            icon = Icons.Outlined.LocationOn,
                            label = tr("المكان", "Venue"),
                            value = location
                        )
                    }
                    if (remainingText.isNotBlank()) {
                        AlarmDetailRow(
                            icon = Icons.Outlined.Payments,
                            label = tr("المتبقي", "Balance"),
                            value = remainingText,
                            valueColor = Color(0xFF34D399),
                            useMono = true
                        )
                    }
                }
            }

            // Incoming-Call Action Controls (Green Acknowledge + Red Dismiss + Secondary Actions)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Red Dismiss ("إغلاق")
                    CallCircleActionButton(
                        icon = Icons.Filled.Close,
                        label = tr("إغلاق", "Dismiss"),
                        containerColor = StudioCrimson,
                        onClick = onDismiss
                    )

                    // Green Acknowledge ("تمام، عارف ✓")
                    CallCircleActionButton(
                        icon = Icons.Filled.Check,
                        label = tr("تمام، عارف ✓", "Got It ✓"),
                        containerColor = StudioEmerald,
                        onClick = onAcknowledge
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onSnoozeOneHour,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Snooze,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = tr("غفوة ساعة", "Snooze 1h"),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    if (canOpenOrder) {
                        OutlinedButton(
                            onClick = onOpenOrder,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, goldAccent.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.EventAvailable,
                                contentDescription = null,
                                tint = goldAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = tr("فتح الحجز", "Open Order"),
                                color = goldAccent,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (hasPhone) {
                        OutlinedButton(
                            onClick = onCallClient,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Call,
                                contentDescription = null,
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = tr("اتصال", "Call"),
                                color = Color(0xFF34D399),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlarmDetailRow(
    icon: ImageVector,
    label: String,
    value: String,
    valueColor: Color = Color.White,
    useMono: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.72f),
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.62f)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = if (useMono) JetBrainsMonoFontFamily else null,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CallCircleActionButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            shadowElevation = 6.dp,
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}
