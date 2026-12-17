package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LocalStudioPermissions
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.ConnectedDevice
import com.example.data.LocationSession
import com.example.data.StudioDigits
import com.example.location.DeviceVenuePresenceState
import com.example.location.GeofenceArmStatus
import com.example.location.GeofenceRuntimeSnapshot
import com.example.location.LocationSessionEngine
import com.example.location.TeamPresenceResolver
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioDarkEmerald
import kotlinx.coroutines.delay

/**
 * Compact live green status pill shown on Home/Bookings cards whenever any photographer
 * on any linked device is currently checked in at the booking's shoot venue.
 */
@Composable
fun LiveOnSiteBadge(
    booking: Booking,
    onDarkSurface: Boolean = false,
    modifier: Modifier = Modifier
) {
    val activeSessions = remember(booking.locationSessions) { booking.activeOnSiteSessions() }
    if (activeSessions.isEmpty()) return

    val emerald = if (onDarkSurface) StudioDarkEmerald else semanticEmeraldColor()
    val first = activeSessions.first()
    val others = activeSessions.size - 1
    val label = if (others > 0) {
        tr(
            "🟢 ${first.memberName} +$others في اللوكيشن الآن",
            "🟢 ${first.memberName} +$others on-site now"
        )
    } else {
        tr(
            "🟢 ${first.memberName} في اللوكيشن الآن",
            "🟢 ${first.memberName} on-site now"
        )
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = emerald.copy(alpha = if (onDarkSurface) 0.22f else 0.14f),
        border = BorderStroke(1.dp, emerald.copy(alpha = if (onDarkSurface) 0.7f else 0.45f)),
        modifier = modifier.testTag("live_onsite_badge_${booking.id}")
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (onDarkSurface) Color.White else emerald,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun LiveSessionTimerText(
    session: LocationSession,
    isEnglish: Boolean,
    color: Color,
    fontSize: TextUnit = 15.sp,
    modifier: Modifier = Modifier
) {
    var tickMillis by remember(session.deviceId, session.segmentStartMillis, session.isOnSite) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(session.isOnSite, session.deviceId, session.segmentStartMillis, session.totalMinutes) {
        tickMillis = System.currentTimeMillis()
        if (session.isOnSite) {
            while (true) {
                delay(1_000L)
                tickMillis = System.currentTimeMillis()
            }
        }
    }
    val text = if (session.isOnSite) {
        LocationSessionEngine.formatLiveTimerHms(
            LocationSessionEngine.computeLiveElapsedMillis(session, tickMillis)
        )
    } else {
        LocationSessionEngine.formatDurationLocalized(
            totalMinutes = session.totalMinutes,
            isEnglish = isEnglish
        )
    }
    Text(
        text = text,
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = fontSize,
        color = color,
        maxLines = 1,
        modifier = modifier
    )
}

/**
 * Home-dashboard real-time overview of every connected studio phone and photographer,
 * showing live venue arrival time + ticking HH:MM:SS timers for anyone on site,
 * completed shoots today, and devices that have not reached the venue yet.
 */
@Composable
fun LiveConnectedTeamCard(
    connectedDevices: List<ConnectedDevice>,
    bookings: List<Booking>,
    localDeviceId: String,
    localMemberName: String,
    cloudLocationRulesPending: Boolean,
    clockMillis: Long = System.currentTimeMillis(),
    localUserEmail: String = "",
    localDeviceModelName: String = "",
    isSharedWorkspace: Boolean = false,
    sharedOwnerEmail: String? = null,
    livePresenceError: String? = null,
    onOpenBooking: (Booking) -> Unit,
    onOpenTeamDevices: () -> Unit,
    onRetryCloudSync: () -> Unit = {},
    onPingLiveTeam: () -> Unit = onRetryCloudSync,
    modifier: Modifier = Modifier
) {
    val appLanguage = LocalAppLanguage.current
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val indigo = semanticIndigoColor()

    val statuses = remember(
        connectedDevices,
        bookings,
        localDeviceId,
        localMemberName,
        clockMillis,
        localUserEmail,
        localDeviceModelName
    ) {
        TeamPresenceResolver.buildDeviceStatuses(
            connectedDevices = connectedDevices,
            bookings = bookings,
            localDeviceId = localDeviceId,
            localMemberName = localMemberName,
            nowMillis = clockMillis,
            includeLocalFallback = true,
            localUserEmail = localUserEmail,
            localDeviceModelName = localDeviceModelName
        )
    }
    val onSiteCount = remember(statuses) {
        statuses.count { it.presenceState == DeviceVenuePresenceState.ON_SITE_NOW }
    }
    val onlineCount = remember(statuses) {
        statuses.count { it.isOnlineNow }
    }
    val connectedCount = maxOf(connectedDevices.size, statuses.size)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("management_live_team_card"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (onSiteCount > 0) emerald.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Devices,
                        contentDescription = null,
                        tint = if (onSiteCount > 0) emerald else studioTheme.accent,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = tr("الأجهزة المتصلة والمصورون", "Connected Devices & Team Live"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onSiteCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = emerald.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = tr("🟢 $onSiteCount بالداخل", "🟢 $onSiteCount live"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = emerald,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = studioTheme.accent.copy(alpha = 0.14f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onOpenTeamDevices)
                            .testTag("management_team_devices_pill")
                    ) {
                        Text(
                            text = if (connectedCount > 0) {
                                tr("$connectedCount جهاز", "$connectedCount dev")
                            } else {
                                tr("الأجهزة", "Devices")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = studioTheme.accent,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Live Server Status Bar (Real-time room indicator + 1-tap bidirectional ping)
            val cleanOwnerEmail = sharedOwnerEmail?.trim().orEmpty()
            val roomLabel = if (isSharedWorkspace && cleanOwnerEmail.isNotBlank()) {
                tr("غرفة الاستوديو: $cleanOwnerEmail", "Studio Room: $cleanOwnerEmail")
            } else if (isSharedWorkspace) {
                tr("غرفة الاستوديو المشتركة", "Shared Studio Room")
            } else {
                tr("غرفة الاستوديو السحابية", "Studio Cloud Room")
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (!cloudLocationRulesPending && livePresenceError == null) {
                    emerald.copy(alpha = 0.08f)
                } else {
                    amber.copy(alpha = 0.09f)
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (!cloudLocationRulesPending && livePresenceError == null) {
                        emerald.copy(alpha = 0.28f)
                    } else {
                        amber.copy(alpha = 0.35f)
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (!cloudLocationRulesPending && livePresenceError == null) {
                                tr("🟢 مباشر • $onlineCount أونلاين الآن", "🟢 Live • $onlineCount online now")
                            } else {
                                tr("⚠️ الاتصال اللحظي متوقف مؤقتاً", "⚠️ Live server paused")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (!cloudLocationRulesPending && livePresenceError == null) emerald else amber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = roomLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onPingLiveTeam,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("management_ping_live_team_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = tr("تحديث الاتصال اللحظي", "Ping Live Server"),
                            tint = if (!cloudLocationRulesPending && livePresenceError == null) emerald else amber,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (!cloudLocationRulesPending && !livePresenceError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = amber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudOff,
                            contentDescription = null,
                            tint = amber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = livePresenceError,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onPingLiveTeam,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text(
                                text = tr("إعادة المحاولة", "Retry"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = amber
                            )
                        }
                    }
                }
            }

            if (cloudLocationRulesPending) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = amber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudOff,
                                contentDescription = null,
                                tint = amber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = tr(
                                    "التسجيل يعمل حالياً على هذا الجهاز فقط لأن قاعدة بيانات Firebase ما زالت على القواعد القديمة — لمزامنة الأجهزة والوصول للجميع انشر firestore.rules في Firebase Console.",
                                    "Logs are local to this phone until updated firestore.rules are published in Firebase Console for full team sync."
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onRetryCloudSync,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, amber),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    tint = amber,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = tr("إعادة المحاولة", "Retry Sync"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = amber
                                )
                            }
                            TextButton(
                                onClick = onOpenTeamDevices,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text(
                                    text = tr("مركز الأجهزة", "Devices"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            if (statuses.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenTeamDevices)
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (cloudLocationRulesPending) {
                            tr(
                                "سيظهر كل مصور وجهازه وحالة وصوله للوكيشن هنا بمجرد تفعيل السحابة.",
                                "Team phones and live arrival status appear here once cloud rules are active."
                            )
                        } else {
                            tr(
                                "افتح التطبيق على هواتف المصورين بنفس الحساب أو بكود الفريق لتظهر حالتهم ووصولهم للوكيشن هنا لحظياً.",
                                "Open the app on team phones (same account or link code) to see their live arrival & timers here."
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onOpenTeamDevices) {
                        Text(tr("ربط جهاز", "Link Device"), fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                val visibleStatuses = statuses.take(12)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    visibleStatuses.forEach { status ->
                        val activeBooking = status.activeBooking
                        val activeSession = status.activeSession
                        val isOnSite = status.presenceState == DeviceVenuePresenceState.ON_SITE_NOW
                        val isDoneToday = status.presenceState == DeviceVenuePresenceState.COMPLETED_TODAY

                        Surface(
                            shape = RoundedCornerShape(13.dp),
                            color = when {
                                isOnSite -> emerald.copy(alpha = 0.09f)
                                isDoneToday -> indigo.copy(alpha = 0.07f)
                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = when {
                                    isOnSite -> emerald.copy(alpha = 0.45f)
                                    isDoneToday -> indigo.copy(alpha = 0.30f)
                                    status.isOnlineNow -> emerald.copy(alpha = 0.30f)
                                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .let { base ->
                                    if (activeBooking != null) {
                                        base.clip(RoundedCornerShape(13.dp)).clickable { onOpenBooking(activeBooking) }
                                    } else {
                                        base
                                    }
                                }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 11.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        val isNameSameAsDevice = status.deviceModelName.isNotBlank() &&
                                            status.deviceModelName.equals(status.photographerName, ignoreCase = true)
                                        val displayPrimaryName = if (isNameSameAsDevice) {
                                            "📱 ${status.photographerName}"
                                        } else {
                                            status.photographerName
                                        }
                                        Text(
                                            text = when (status.presenceState) {
                                                DeviceVenuePresenceState.ON_SITE_NOW -> "🟢 $displayPrimaryName"
                                                DeviceVenuePresenceState.COMPLETED_TODAY -> "✅ $displayPrimaryName"
                                                DeviceVenuePresenceState.NOT_AT_VENUE_YET -> "⚪ $displayPrimaryName"
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (status.isThisDevice) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = studioTheme.accent.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = tr("جهازك", "Your device"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = studioTheme.accent,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val seenLabel = TeamPresenceResolver.formatRelativeSeenLabel(
                                            lastSeenMillis = status.lastSeenAtMillis,
                                            nowMillis = clockMillis,
                                            isEnglish = appLanguage.isEnglish
                                        )
                                        val presencePillText = if (status.isOnlineNow) {
                                            tr("🟢 متصل الآن", "🟢 Online")
                                        } else {
                                            val suffix = seenLabel.ifBlank { tr("غير متصل", "Offline") }
                                            "⚫ $suffix"
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (status.isOnlineNow) {
                                                emerald.copy(alpha = 0.14f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                            }
                                        ) {
                                            Text(
                                                text = presencePillText,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (status.isOnlineNow) emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                        if (activeSession != null && (isOnSite || isDoneToday)) {
                                            LiveSessionTimerText(
                                                session = activeSession,
                                                isEnglish = appLanguage.isEnglish,
                                                fontSize = if (isOnSite) 14.sp else 12.sp,
                                                color = if (isOnSite) emerald else indigo
                                            )
                                        }
                                    }
                                }

                                if (status.deviceModelName.isNotBlank() &&
                                    !status.deviceModelName.equals(status.photographerName, ignoreCase = true)
                                ) {
                                    Text(
                                        text = "📱 ${status.deviceModelName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (status.userEmail.isNotBlank()) {
                                    Text(
                                        text = "✉️ ${status.userEmail}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (activeBooking != null && activeSession != null) {
                                    val arrivalClock = if (activeSession.checkInMillis > 0L) {
                                        formatLocalizedClock(activeSession.checkInMillis, appLanguage.isEnglish)
                                    } else {
                                        "—"
                                    }
                                    val placeText = activeBooking.location.trim()
                                        .ifBlank { activeBooking.clientName.trim() }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isOnSite) {
                                                tr("📍 في $placeText الآن", "📍 On-site at $placeText")
                                            } else {
                                                tr("✅ $placeText", "✅ $placeText")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isOnSite) emerald else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = tr("الوصول: $arrivalClock", "In: $arrivalClock"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    val nextPlace = status.nextTodayBooking?.location?.trim()
                                        ?.takeIf { it.isNotEmpty() }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = when {
                                                nextPlace != null -> tr(
                                                    "لم يصل للوكيشن بعد • $nextPlace",
                                                    "Not at venue yet • $nextPlace"
                                                )
                                                else -> tr(
                                                    "متصل • خارج اللوكيشن حالياً",
                                                    "Connected • Not on site right now"
                                                )
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (!status.autoTrackingEnabled) {
                                            Text(
                                                text = tr("GPS متوقف", "GPS Off"),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = amber
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (statuses.size <= 1 && !cloudLocationRulesPending) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onOpenTeamDevices)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr(
                                        "جهازك متصل بالسيرفر اللحظي ✓ — ليظهر جهاز المصور هنا (ويراك عنده لحظياً)، اربطه من «صلاحيات الأجهزة والفريق» ببريده الـ Gmail أو افتح نفس حساب Google على الهاتف الآخر.",
                                        "Your device is live ✓ — to see team phones mutually, link their Gmail in Devices & Team Access or sign in with the same Google account."
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onOpenTeamDevices,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = tr("ربط جهاز آخر", "Link Device"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    if (statuses.size > visibleStatuses.size) {
                        TextButton(
                            onClick = onOpenTeamDevices,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(
                                text = tr("عرض كل الأجهزة (${statuses.size})", "View all ${statuses.size} devices"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sleek zero-effort GPS Geofence attendance card for [BookingDetailScreen]:
 * - Displays real-time status & live HH:MM:SS ticking timer for all linked team devices
 * - Shows exact Arrival, Departure, and Total Duration
 * - Lists remaining connected devices that have not reached the venue yet
 * - Offers subtle optional Google Maps pin fallback & manual Start / Stop / Edit overrides
 */
@Composable
fun VenueLocationTrackingCard(
    booking: Booking,
    localMemberKey: String,
    isAutoTrackingEnabled: Boolean,
    hasForegroundLocationPermission: Boolean,
    hasBackgroundLocationPermission: Boolean,
    onRequestLocationPermissions: () -> Unit,
    onSaveVenueCoordinates: (Booking, String, Int) -> Unit,
    onManualCheckIn: (Booking) -> Unit,
    onManualCheckOut: (Booking) -> Unit,
    onEditManualSession: (Booking, Long, Long, Long, Boolean) -> Unit,
    isDeviceLocationEnabled: Boolean = true,
    onOpenLocationSettings: () -> Unit = {},
    onUseCurrentLocation: ((Booking, Int) -> Unit)? = null,
    geofenceRuntime: GeofenceRuntimeSnapshot = GeofenceRuntimeSnapshot(),
    isCheckingProximity: Boolean = false,
    onCheckProximityNow: ((Booking) -> Unit)? = null,
    connectedDevices: List<ConnectedDevice> = emptyList(),
    cloudLocationRulesPending: Boolean = false,
    onRetryCloudSync: () -> Unit = {},
    onOpenTeamDevices: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val appLanguage = LocalAppLanguage.current
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val indigo = semanticIndigoColor()

    val sessionsSorted = remember(booking.locationSessions) {
        booking.locationSessions.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, LocationSession>> { it.value.isOnSite }
                    .thenByDescending { it.value.lastUpdatedMillis }
                    .thenBy { it.value.memberName }
            )
    }
    val devicesByKey = remember(connectedDevices) {
        connectedDevices.associateBy { LocationSessionEngine.sanitizeMemberKey(it.deviceId) }
    }
    val notYetArrivedDevices = remember(booking.locationSessions, connectedDevices) {
        TeamPresenceResolver.notYetArrivedDevicesForBooking(booking, connectedDevices)
    }
    val hasAnyActive = sessionsSorted.any { it.value.isOnSite }
    val hasAnyCompleted = !hasAnyActive && sessionsSorted.any {
        it.value.totalMinutes > 0L || it.value.checkOutMillis > 0L
    }
    val localSession = booking.locationSessions[localMemberKey]

    val nowMillis = remember(booking.id, booking.venueLat, booking.venueLng, booking.locationSessions, connectedDevices) {
        System.currentTimeMillis()
    }

    var showPinDialog by rememberSaveable(booking.id) { mutableStateOf(false) }
    var showEditSessionDialog by rememberSaveable(booking.id) { mutableStateOf(false) }
    // Only people who edit bookings may move the venue pin; photographers only check in and out
    val canPinVenue = LocalStudioPermissions.current.canCreateAndEditBookings

    val statusColor = when {
        hasAnyActive -> emerald
        hasAnyCompleted -> indigo
        else -> studioTheme.accent
    }
    val statusLabel = when {
        hasAnyActive -> tr("بالداخل الآن 🟢", "On-Site 🟢")
        hasAnyCompleted -> tr("مكتمل ✅", "Done ✅")
        else -> tr("بانتظار الوصول", "Awaiting")
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("venue_location_tracking_card"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (hasAnyActive) emerald.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header + Status Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GpsFixed,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = tr("وقت اللوكيشن", "Venue Time"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            // Explicit Cloud vs Local-only visibility status strip
            if (cloudLocationRulesPending) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = amber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudOff,
                                contentDescription = null,
                                tint = amber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = tr(
                                    "التسجيل على هذا الجهاز فقط حالياً — لنشر العدادات لجميع الأجهزة المتصلة يجب نشر firestore.rules في Firebase Console.",
                                    "Recorded on this phone only for now — publish firestore.rules in Firebase Console so all connected devices see live timers."
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onRetryCloudSync,
                                shape = RoundedCornerShape(9.dp),
                                border = BorderStroke(1.dp, amber),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    tint = amber,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = tr("إعادة المحاولة", "Retry Sync"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = amber
                                )
                            }
                            TextButton(
                                onClick = onOpenTeamDevices,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text(
                                    text = tr("مركز الأجهزة", "Devices"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudDone,
                        contentDescription = null,
                        tint = emerald,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (connectedDevices.size > 1) {
                            tr(
                                "ظاهر لحظياً على جميع الأجهزة المتصلة (${connectedDevices.size} أجهزة)",
                                "Synced live across all ${connectedDevices.size} connected devices"
                            )
                        } else {
                            tr(
                                "متزامن سحابياً — يظهر على كل الأجهزة المتصلة بمجرد وصول أي مصور",
                                "Cloud synced — appears on all team devices as soon as anyone arrives"
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = emerald,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Auto-resolved geofence status OR subtle optional Google Maps pin button
            if (booking.hasResolvedVenueCoordinates()) {
                val isArmedNow = booking.id in geofenceRuntime.armedBookingIds &&
                    geofenceRuntime.status == GeofenceArmStatus.ARMED
                val isEligibleToday = LocationSessionEngine.isEligibleForTodayGeofence(booking, nowMillis)
                val statusTint = when {
                    isArmedNow -> emerald
                    !isAutoTrackingEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    geofenceRuntime.status == GeofenceArmStatus.ERROR && isEligibleToday -> amber
                    !isEligibleToday -> indigo
                    else -> studioTheme.accent
                }
                val venueSummaryText = when {
                    isArmedNow -> tr(
                        "التتبع التلقائي مُسلّح ونشط الآن (${booking.venueRadiusMeters}م) • ${booking.location.ifBlank { "اللوكيشن" }}",
                        "Geofence armed & active now (${booking.venueRadiusMeters}m) • ${booking.location.ifBlank { "Venue" }}"
                    )
                    !isAutoTrackingEnabled -> tr(
                        "التتبع التلقائي متوقف من الإعدادات (النطاق المحفوظ ${booking.venueRadiusMeters}م)",
                        "Auto-tracking is off in Settings (pin saved: ${booking.venueRadiusMeters}m)"
                    )
                    !isEligibleToday -> tr(
                        "الإحداثيات جاهزة (${booking.venueRadiusMeters}م) — سيُفعّل التتبع تلقائياً يوم التصوير",
                        "Pin ready (${booking.venueRadiusMeters}m) — auto-arms on shoot day"
                    )
                    hasForegroundLocationPermission && !hasBackgroundLocationPermission -> tr(
                        "نطاق GPS جاهز عند فتح التطبيق (${booking.venueRadiusMeters}م) • فعّل «السماح دائماً» للخلفية",
                        "GPS ready while app is open (${booking.venueRadiusMeters}m) • enable Always for background"
                    )
                    else -> tr(
                        "نطاق GPS محفوظ (${booking.venueRadiusMeters}م) • ${booking.location.ifBlank { "اللوكيشن" }}",
                        "GPS pin saved (${booking.venueRadiusMeters}m) • ${booking.location.ifBlank { "Venue" }}"
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = statusTint,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = venueSummaryText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (canPinVenue) IconButton(
                        onClick = { showPinDialog = true },
                        modifier = Modifier
                            .size(30.dp)
                            .testTag("venue_adjust_pin_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = tr("تعديل موقع الدبوس", "Adjust venue pin"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                if (isAutoTrackingEnabled &&
                    isEligibleToday &&
                    geofenceRuntime.status == GeofenceArmStatus.ERROR &&
                    geofenceRuntime.errorDetail.isNotBlank()
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = amber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = geofenceRuntime.errorDetail,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onOpenLocationSettings,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = tr("إعدادات الموقع", "Location"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = amber
                                )
                            }
                        }
                    }
                }

                if (onCheckProximityNow != null) {
                    OutlinedButton(
                        onClick = {
                            if (!hasForegroundLocationPermission) {
                                onRequestLocationPermissions()
                            } else if (!isDeviceLocationEnabled) {
                                onOpenLocationSettings()
                            } else {
                                onCheckProximityNow(booking)
                            }
                        },
                        enabled = !isCheckingProximity,
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, indigo.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .testTag("venue_check_gps_proximity_button")
                    ) {
                        if (isCheckingProximity) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = indigo,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.MyLocation,
                                contentDescription = null,
                                tint = indigo,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isCheckingProximity) {
                                tr("جاري فحص موقعك بالـ GPS...", "Checking GPS position...")
                            } else {
                                tr("فحص وجودي في اللوكيشن الآن (GPS)", "Check My GPS Arrival Now")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = indigo,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = amber.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, amber.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (booking.location.isNotBlank()) {
                                tr(
                                    "تعذر تحديد إحداثيات «${booking.location.trim()}» تلقائياً.",
                                    "Couldn't auto-resolve coordinates for \"${booking.location.trim()}\"."
                                )
                            } else {
                                tr(
                                    "حدّد موقع اللوكيشن (رابط خرائط أو موقعك الحالي) لتفعيل التتبع التلقائي.",
                                    "Pin the shoot venue (Maps link or Current GPS) to enable auto-tracking."
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (canPinVenue) TextButton(
                            onClick = { showPinDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("venue_set_pin_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                tint = amber,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = tr("تحديد الموقع", "Set Pin"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = amber
                            )
                        }
                    }
                }
            }

            // Alert if device GPS hardware/location switch is turned off
            if (isAutoTrackingEnabled && !isDeviceLocationEnabled) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = amber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LocationOff,
                            contentDescription = null,
                            tint = amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = tr(
                                "خدمة الموقع (GPS) مغلقة على الهاتف — شغّلها ليعمل التتبع التلقائي.",
                                "Device GPS location is turned off — turn it on for automatic tracking."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = onOpenLocationSettings,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = amber,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.testTag("venue_open_gps_settings_button")
                        ) {
                            Text(
                                text = tr("تشغيل GPS", "Turn On GPS"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // One-tap permission guidance strip only when auto-tracking is on and permissions are incomplete
            if (isAutoTrackingEnabled && (!hasForegroundLocationPermission || !hasBackgroundLocationPermission)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = studioTheme.accent.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (!hasForegroundLocationPermission) {
                                tr(
                                    "فعّل إذن الموقع ليبدأ حساب الوقت تلقائياً بمجرد الوصول للوكيشن.",
                                    "Enable location permission so arrival & departure time tracks automatically."
                                )
                            } else {
                                tr(
                                    "فعّل «السماح طوال الوقت» ليعمل التتبع التلقائي والهاتف في جيبك.",
                                    "Enable \"Allow all the time\" so geofencing works while the app is closed."
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = onRequestLocationPermissions,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = studioTheme.accent,
                                contentColor = studioTheme.onAccent
                            ),
                            modifier = Modifier.testTag("venue_enable_location_permission_button")
                        ) {
                            Text(
                                text = if (!hasForegroundLocationPermission) {
                                    tr("تفعيل", "Enable")
                                } else {
                                    tr("السماح دائماً", "Allow Always")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Real-time multi-device team sessions breakdown
            if (sessionsSorted.isEmpty()) {
                Text(
                    text = tr(
                        "بمجرد وصولك أو وصول أي مصور من الفريق إلى محيط ${booking.location.ifBlank { "اللوكيشن" }} سيبدأ العداد تلقائياً ويظهر هنا لحظياً.",
                        "As soon as you or any team photographer arrives near ${booking.location.ifBlank { "the venue" }}, the timer starts automatically and syncs here live."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    sessionsSorted.forEach { (key, session) ->
                        val isThisDevice = key == localMemberKey
                        val matchedDevice = devicesByKey[LocationSessionEngine.sanitizeMemberKey(key)]
                        val resolvedDisplayName = session.memberName.trim()
                            .ifBlank { matchedDevice?.memberName?.trim().orEmpty() }
                            .ifBlank { tr("مصور", "Photographer") }
                        val arrivalText = if (session.checkInMillis > 0L) {
                            formatLocalizedClock(session.checkInMillis, appLanguage.isEnglish)
                        } else {
                            "—"
                        }
                        val departureText = when {
                            session.isOnSite -> tr("الآن (جاري الحساب)", "Now (Live)")
                            session.checkOutMillis > 0L -> formatLocalizedClock(session.checkOutMillis, appLanguage.isEnglish)
                            else -> "—"
                        }

                        Surface(
                            shape = RoundedCornerShape(13.dp),
                            color = if (session.isOnSite) {
                                emerald.copy(alpha = 0.09f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (session.isOnSite) emerald.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = if (session.isOnSite) {
                                                "🟢 $resolvedDisplayName"
                                            } else {
                                                "✅ $resolvedDisplayName"
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (isThisDevice) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = studioTheme.accent.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = tr("جهازك", "Your device"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = studioTheme.accent,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    LiveSessionTimerText(
                                        session = session,
                                        isEnglish = appLanguage.isEnglish,
                                        fontSize = if (session.isOnSite) 15.sp else 13.sp,
                                        color = if (session.isOnSite) emerald else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (matchedDevice != null) {
                                    if (matchedDevice.deviceName.isNotBlank() &&
                                        !matchedDevice.deviceName.equals(resolvedDisplayName, ignoreCase = true)
                                    ) {
                                        Text(
                                            text = "📱 ${matchedDevice.deviceName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (matchedDevice.userEmail.isNotBlank()) {
                                        Text(
                                            text = "✉️ ${matchedDevice.userEmail}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("الوصول: $arrivalText", "Arrival: $arrivalText"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = tr("المغادرة: $departureText", "Departure: $departureText"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (session.isOnSite) emerald else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (notYetArrivedDevices.isNotEmpty() && booking.statusEnum() != BookingStatus.CANCELLED) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = tr(
                            "أجهزة متصلة لم تصل للوكيشن بعد (${notYetArrivedDevices.size})",
                            "Connected devices not at venue yet (${notYetArrivedDevices.size})"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    notYetArrivedDevices.forEach { device ->
                        val cleanMember = device.memberName.trim().ifBlank { device.deviceName.trim() }
                            .ifBlank { tr("مصور", "Photographer") }
                        val seenLabel = TeamPresenceResolver.formatRelativeSeenLabel(
                            lastSeenMillis = maxOf(device.lastSeenAtMillis, device.lastSyncedAtMillis),
                            nowMillis = nowMillis,
                            isEnglish = appLanguage.isEnglish
                        )
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "⚪ $cleanMember",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (device.deviceName.isNotBlank() &&
                                        !device.deviceName.equals(cleanMember, ignoreCase = true)
                                    ) {
                                        Text(
                                            text = "📱 ${device.deviceName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (device.userEmail.isNotBlank()) {
                                        Text(
                                            text = "✉️ ${device.userEmail}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = if (!device.autoTrackingEnabled) {
                                            tr("التتبع متوقف", "Tracking off")
                                        } else {
                                            tr("لم يصل بعد", "Not arrived")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (!device.autoTrackingEnabled) amber else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (seenLabel.isNotBlank()) {
                                        Text(
                                            text = seenLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            // Subtle optional manual override row (only if needed)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (localSession?.isOnSite == true) {
                    OutlinedButton(
                        onClick = { onManualCheckOut(booking) },
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, amber.copy(alpha = 0.7f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .testTag("venue_manual_checkout_button")
                    ) {
                        Icon(Icons.Outlined.StopCircle, contentDescription = null, tint = amber, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = tr("إيقاف / مغادرة", "Check Out"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = amber,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { onManualCheckIn(booking) },
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, emerald.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .testTag("venue_manual_checkin_button")
                    ) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = emerald, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = tr("تسجيل وصول يدوي", "Manual Check-In"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = emerald,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                TextButton(
                    onClick = { showEditSessionDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .height(38.dp)
                        .testTag("venue_manual_edit_button")
                ) {
                    Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = tr("تعديل المدة", "Edit Time"),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }

    if (showPinDialog) {
        VenuePinInputDialog(
            booking = booking,
            hasForegroundLocationPermission = hasForegroundLocationPermission,
            onRequestLocationPermissions = onRequestLocationPermissions,
            onUseCurrentLocation = onUseCurrentLocation,
            onDismiss = { showPinDialog = false },
            onSave = { rawInput, radius ->
                showPinDialog = false
                onSaveVenueCoordinates(booking, rawInput, radius)
            }
        )
    }

    if (showEditSessionDialog) {
        ManualLocationDurationDialog(
            existingSession = localSession,
            onDismiss = { showEditSessionDialog = false },
            onSave = { totalMinutes ->
                showEditSessionDialog = false
                val now = System.currentTimeMillis()
                val checkIn = localSession?.checkInMillis?.takeIf { it > 0L }
                    ?: (now - totalMinutes * 60_000L)
                val checkOut = if (localSession?.isOnSite == true) {
                    0L
                } else {
                    localSession?.checkOutMillis?.takeIf { it > 0L } ?: now
                }
                onEditManualSession(
                    booking,
                    totalMinutes,
                    checkIn,
                    checkOut,
                    localSession?.isOnSite == true
                )
            }
        )
    }
}

internal fun formatLocalizedClock(millis: Long, isEnglish: Boolean): String {
    val raw = ReceiptGenerator.formatSessionTime(millis)
    if (isEnglish) return raw
    return raw.replace("AM", "ص").replace("PM", "م")
}

@Composable
private fun VenuePinInputDialog(
    booking: Booking,
    hasForegroundLocationPermission: Boolean,
    onRequestLocationPermissions: () -> Unit,
    onUseCurrentLocation: ((Booking, Int) -> Unit)?,
    onDismiss: () -> Unit,
    onSave: (String, Int) -> Unit
) {
    val context = LocalContext.current
    val initialInput = remember(booking.id, booking.venueLat, booking.venueLng) {
        if (booking.hasResolvedVenueCoordinates()) {
            "${booking.venueLat}, ${booking.venueLng}"
        } else {
            ""
        }
    }
    var rawInput by rememberSaveable(booking.id) { mutableStateOf(initialInput) }
    var selectedRadius by rememberSaveable(booking.id) {
        mutableIntStateOf(if (booking.venueRadiusMeters >= 350) 400 else 250)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("تحديد موقع اللوكيشن للتتبع التلقائي", "Set Venue Pin for Auto Tracking")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = tr(
                        "الصق أي رابط Google Maps (المختصر maps.app.goo.gl أو الطويل) أو الإحداثيات أو اسم المكان، أو استخدم موقعك الحالي:",
                        "Paste any Google Maps link (short maps.app.goo.gl or full), coordinates, or venue name — or use your current GPS:"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onUseCurrentLocation != null) {
                        OutlinedButton(
                            onClick = {
                                if (!hasForegroundLocationPermission) {
                                    onDismiss()
                                    onRequestLocationPermissions()
                                } else {
                                    onDismiss()
                                    onUseCurrentLocation(booking, selectedRadius)
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("venue_use_current_gps_button")
                        ) {
                            Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = tr("موقعي الحالي", "Current GPS"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            if (booking.location.isNotBlank() || booking.hasResolvedVenueCoordinates()) {
                                ReceiptGenerator.openBookingLocationInGoogleMaps(context, booking)
                            } else {
                                ReceiptGenerator.openLocationInGoogleMaps(context, "30.0444,31.2357")
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("venue_open_maps_picker_button")
                    ) {
                        Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = tr("فتح الخريطة", "Open Maps"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                OutlinedTextField(
                    value = rawInput,
                    onValueChange = { rawInput = it.take(1000) },
                    label = { Text(tr("رابط Google Maps أو الإحداثيات", "Google Maps Link or Coordinates")) },
                    placeholder = { Text("https://maps.app.goo.gl/... أو 30.0290, 31.2599") },
                    singleLine = false,
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = tr("نطاق الدائرة الجغرافية (Geofence):", "Geofence Radius:"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedRadius == 250,
                        onClick = { selectedRadius = 250 },
                        label = { Text(tr("250م (قاعة / فندق)", "250m (Hall / Hotel)")) }
                    )
                    FilterChip(
                        selected = selectedRadius == 400,
                        onClick = { selectedRadius = 400 },
                        label = { Text(tr("400م (معلم / حديقة)", "400m (Landmark / Park)")) }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(rawInput.trim(), selectedRadius) },
                enabled = rawInput.isNotBlank()
            ) {
                Text(tr("حفظ وتفعيل التتبع", "Save & Arm"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("إلغاء", "Cancel"))
            }
        }
    )
}

@Composable
private fun ManualLocationDurationDialog(
    existingSession: LocationSession?,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit
) {
    val initialTotal = existingSession?.totalMinutes ?: 0L
    var hoursText by rememberSaveable { mutableStateOf((initialTotal / 60L).toString()) }
    var minutesText by rememberSaveable { mutableStateOf((initialTotal % 60L).toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("تعديل مدة التواجد يدوياً", "Edit On-Site Duration")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = tr(
                        "يمكنك تعديل إجمالي مدة التواجد المسجلة لهذا الجهاز عند الحاجة:",
                        "Adjust the recorded on-site duration for this device if needed:"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = hoursText,
                        onValueChange = { hoursText = it.take(3) },
                        label = { Text(tr("ساعات", "Hours")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = minutesText,
                        onValueChange = { minutesText = it.take(3) },
                        label = { Text(tr("دقائق", "Minutes")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val h = StudioDigits.parseNumberOrZero(hoursText).toLong().coerceIn(0L, 48L)
                    val m = StudioDigits.parseNumberOrZero(minutesText).toLong().coerceIn(0L, 59L)
                    onSave(h * 60L + m)
                }
            ) {
                Text(tr("حفظ المدة", "Save Duration"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("إلغاء", "Cancel"))
            }
        }
    )
}
