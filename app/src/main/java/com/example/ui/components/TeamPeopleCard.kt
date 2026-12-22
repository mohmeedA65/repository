package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PhoneIphone
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppInviteText
import com.example.data.Booking
import com.example.data.ConnectedDevice
import com.example.data.StudioMember
import com.example.location.DeviceLivePresenceStatus
import com.example.location.DeviceVenuePresenceState
import com.example.location.TeamPeople
import com.example.location.TeamPerson
import com.example.location.TeamPresenceResolver
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioDarkEmerald

/** A person's initials, with a green light while they have the app open. */
@Composable
fun PersonBadge(name: String, online: Boolean, modifier: Modifier = Modifier, size: Dp = 46.dp, onDark: Boolean = false) {
    val theme = LocalStudioTheme.current
    Box(modifier.size(size)) {
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(if (onDark) theme.heroAccent else theme.accentContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                TeamPeople.initials(name),
                color = if (onDark) Color(0xFF17171A) else theme.onAccentContainer,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
        if (online) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(14.dp)
                    .border(2.5.dp, if (onDark) theme.heroStart else MaterialTheme.colorScheme.surface, CircleShape)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF22A06B))
            )
        }
    }
}

/**
 * The studio's people and their phones. One row per person however many phones they use; tapping
 * it shows the phones. Whoever is at a shoot right now comes first, with the time running.
 */
@Composable
fun TeamPeopleCard(
    connectedDevices: List<ConnectedDevice>,
    members: List<StudioMember>,
    bookings: List<Booking>,
    localDeviceId: String,
    localMemberName: String,
    localUserEmail: String,
    localDeviceModelName: String,
    clockMillis: Long,
    connectionPaused: Boolean,
    connectionProblem: String?,
    onOpenBooking: (Booking) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    latestVersionCode: Int = 0,
    onManageTeam: (() -> Unit)? = null,
    onRemoveDevice: ((String) -> Unit)? = null
) {
    val people = remember(
        connectedDevices, members, bookings, localDeviceId, localMemberName,
        localUserEmail, localDeviceModelName, clockMillis
    ) {
        TeamPeople.build(
            statuses = TeamPresenceResolver.buildDeviceStatuses(
                connectedDevices = connectedDevices,
                bookings = bookings,
                localDeviceId = localDeviceId,
                localMemberName = localMemberName,
                nowMillis = clockMillis,
                includeLocalFallback = true,
                localUserEmail = localUserEmail,
                localDeviceModelName = localDeviceModelName
            ),
            members = members,
            bookings = bookings,
            nowMillis = clockMillis
        )
    }
    val (onSite, others) = people.partition { it.presence == DeviceVenuePresenceState.ON_SITE_NOW }
    val online = people.count { it.isOnline }
    val paused = connectionPaused || !connectionProblem.isNullOrBlank()
    val amber = semanticAmberColor()
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }

    Column(modifier.fillMaxWidth().testTag("team_people_card"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                StudioSectionHeader(title = tr("الفريق والأجهزة", "Team and phones"))
                Text(
                    tr("التطبيق مفتوح دلوقتي عند $online من ${people.size}", "$online of ${people.size} have the app open now"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRefresh, modifier = Modifier.testTag("team_people_refresh")) {
                Icon(Icons.Outlined.Refresh, contentDescription = tr("تحديث", "Refresh"))
            }
        }

        if (paused) {
            Surface(shape = RoundedCornerShape(16.dp), color = amber.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        connectionProblem?.takeIf { it.isNotBlank() } ?: tr(
                            "حالة الفريق مش بتتحدث دلوقتي. اللي ظاهر هو آخر حاجة وصلت.",
                            "Team status is not updating right now. This is the last one received."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onRefresh) {
                        Text(tr("جرّب تاني", "Try again"), color = amber, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        onSite.forEach { OnSitePanel(it, onOpenBooking) }

        if (others.isNotEmpty() || onManageTeam != null) {
            Surface(
                shape = RoundedCornerShape(StudioDesignTokens.CardRadius),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    others.forEachIndexed { index, person ->
                        if (index > 0) RowDivider()
                        PersonRow(
                            person = person,
                            open = openKey == person.key,
                            onToggle = { openKey = if (openKey == person.key) null else person.key },
                            clockMillis = clockMillis,
                            latestVersionCode = latestVersionCode,
                            onOpenBooking = onOpenBooking,
                            onRemoveDevice = onRemoveDevice
                        )
                    }
                    if (onManageTeam != null) {
                        if (others.isNotEmpty()) RowDivider()
                        TextButton(
                            onClick = onManageTeam,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("management_team_devices_pill")
                        ) {
                            Text(tr("إدارة الفريق وإضافة مصور", "Manage the team or add a photographer"), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowDivider() = HorizontalDivider(
    modifier = Modifier.padding(horizontal = 16.dp),
    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
)

/** Someone at a shoot this minute. */
@Composable
private fun OnSitePanel(person: TeamPerson, onOpenBooking: (Booking) -> Unit) {
    val theme = LocalStudioTheme.current
    val english = LocalAppLanguage.current.isEnglish
    val booking = person.focus?.activeBooking ?: return
    val session = person.focus.activeSession ?: return
    val place = booking.location.trim().ifBlank { booking.clientName }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(StudioDesignTokens.CardRadius))
            .background(Brush.linearGradient(listOf(theme.heroStart, theme.heroEnd)))
            .clickable { onOpenBooking(booking) }
            .testTag("team_on_site_${person.key}")
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        PersonBadge(person.name, online = person.isOnline, onDark = true)
        Column(Modifier.weight(1f)) {
            Text(person.name, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                tr("في التصوير: $place", "Shooting at $place"),
                color = Color.White.copy(alpha = 0.82f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (session.checkInMillis > 0L) {
                val clock = formatLocalizedClock(session.checkInMillis, english)
                Text(tr("الوصول $clock", "Arrived $clock"), color = Color.White.copy(alpha = 0.82f), style = MaterialTheme.typography.bodySmall)
            }
        }
        LiveSessionTimerText(session = session, isEnglish = english, color = StudioDarkEmerald, fontSize = 18.sp)
    }
}

@Composable
private fun PersonRow(
    person: TeamPerson,
    open: Boolean,
    onToggle: () -> Unit,
    clockMillis: Long,
    latestVersionCode: Int,
    onOpenBooking: (Booking) -> Unit,
    onRemoveDevice: ((String) -> Unit)?
) {
    val context = LocalContext.current
    val english = LocalAppLanguage.current.isEnglish
    val emerald = semanticEmeraldColor()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val neverOpened = person.devices.isEmpty()
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "person_row_arrow")
    val seen = TeamPresenceResolver.formatRelativeSeenLabel(person.lastSeenMillis, clockMillis, english)

    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .then(if (neverOpened) Modifier else Modifier.clickable(onClick = onToggle))
                .testTag("team_person_${person.key}")
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            PersonBadge(person.name, online = person.isOnline)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    if (person.isMe) tr("${person.name} (إنت)", "${person.name} (you)") else person.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    when {
                        neverOpened -> tr("التطبيق لسه ما اتفتحش", "Has not opened the app yet")
                        person.isOnline -> tr("التطبيق مفتوح دلوقتي", "Has the app open")
                        else -> tr("آخر ظهور $seen", "Last seen $seen")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (person.isOnline) FontWeight.Bold else FontWeight.Normal,
                    color = if (person.isOnline) emerald else muted
                )
                val done = person.focus?.takeIf { it.presenceState == DeviceVenuePresenceState.COMPLETED_TODAY }?.activeBooking
                val next = person.nextToday
                if (done != null || next != null) {
                    Text(
                        if (next != null && next.id != done?.id) {
                            val at = ReceiptGenerator.formatSessionTime(next.sessionDateMillis)
                            tr("تصوير النهارده $at، ${next.clientName}", "Shoot today $at, ${next.clientName}")
                        } else {
                            tr("تصوير ${done?.clientName} خلص النهارده", "Finished ${done?.clientName} today")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (neverOpened) {
                TextButton(onClick = { shareStudioText(context, AppInviteText.build(person.email)) }) {
                    Text(tr("ابعت التطبيق", "Send the app"), fontWeight = FontWeight.Bold)
                }
            } else {
                if (person.devices.size > 1) {
                    Text(
                        tr("${person.devices.size} أجهزة", "${person.devices.size} phones"),
                        style = MaterialTheme.typography.labelMedium,
                        color = muted
                    )
                }
                Icon(
                    Icons.Outlined.ExpandMore,
                    contentDescription = if (open) tr("اخفي الأجهزة", "Hide phones") else tr("اعرض الأجهزة", "Show phones"),
                    tint = muted,
                    modifier = Modifier.rotate(turn)
                )
            }
        }
        AnimatedVisibility(visible = open && !neverOpened) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 12.dp)) {
                person.nextToday?.let { next ->
                    TextButton(onClick = { onOpenBooking(next) }) {
                        Text(tr("افتح حجز ${next.clientName}", "Open ${next.clientName}'s booking"), fontWeight = FontWeight.Bold)
                    }
                }
                person.devices.forEach { DeviceLine(it, clockMillis, latestVersionCode, onRemoveDevice) }
            }
        }
    }
}

@Composable
private fun DeviceLine(
    device: DeviceLivePresenceStatus,
    clockMillis: Long,
    latestVersionCode: Int,
    onRemoveDevice: ((String) -> Unit)?
) {
    val english = LocalAppLanguage.current.isEnglish
    val web = device.appVersionName.contains("PWA", ignoreCase = true)
    val needsUpdate = !web && device.appVersionCode > 0 && device.appVersionCode < latestVersionCode
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
            Icon(if (web) Icons.Outlined.PhoneIphone else Icons.Outlined.PhoneAndroid, contentDescription = null, tint = muted)
        }
        Column(Modifier.weight(1f)) {
            Text(
                device.deviceModelName.ifBlank { tr("موبايل", "Phone") },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val state = when {
                device.isThisDevice -> tr("الموبايل ده", "This phone")
                device.isOnlineNow -> tr("شغال دلوقتي", "On now")
                else -> TeamPresenceResolver.formatRelativeSeenLabel(device.lastSeenAtMillis, clockMillis, english)
                    .ifBlank { tr("مش متصل", "Offline") }
            }
            Text(state, style = MaterialTheme.typography.bodySmall, color = muted)
            if (needsUpdate) {
                Text(tr("محتاج يحدّث التطبيق", "Needs the app update"), style = MaterialTheme.typography.bodySmall, color = semanticAmberColor(), fontWeight = FontWeight.Bold)
            }
            if (!device.autoTrackingEnabled) {
                Text(tr("تسجيل الوصول مقفول عليه", "Arrival tracking is off on it"), style = MaterialTheme.typography.bodySmall, color = semanticAmberColor())
            }
        }
        if (onRemoveDevice != null && !device.isThisDevice) {
            IconButton(onClick = { onRemoveDevice(device.deviceId) }) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = tr("شيل ${device.deviceModelName}", "Remove ${device.deviceModelName}"), tint = semanticCrimsonColor())
            }
        }
    }
}
