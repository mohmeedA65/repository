package com.example.location

import androidx.compose.runtime.Immutable
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.StudioMember

/** Everything the studio knows about one person right now, across all their phones. */
@Immutable
data class TeamPerson(
    val key: String,
    val name: String,
    val email: String,
    val isMe: Boolean,
    val isOnline: Boolean,
    val lastSeenMillis: Long,
    /** The phone that says where they are: on site first, then done today. */
    val focus: DeviceLivePresenceStatus?,
    /** Newest first. Empty for someone who was added but never opened the app. */
    val devices: List<DeviceLivePresenceStatus>,
    /** Their own next shoot today, never someone else's. */
    val nextToday: Booking?
) {
    val presence: DeviceVenuePresenceState get() = focus?.presenceState ?: DeviceVenuePresenceState.NOT_AT_VENUE_YET
}

object TeamPeople {
    fun build(
        statuses: List<DeviceLivePresenceStatus>,
        members: List<StudioMember>,
        bookings: List<Booking>,
        nowMillis: Long
    ): List<TeamPerson> {
        val membersByEmail = members
            .filter { it.active && it.memberEmail.isNotBlank() }
            .associateBy { it.memberEmail.trim().lowercase() }
        val byPerson = statuses.groupBy { status ->
            status.userEmail.trim().lowercase().ifBlank { "device:${status.deviceKey}" }
        }
        val today = bookings
            .filter {
                it.statusEnum().isEditable && it.sessionDateMillis > 0L &&
                    BookingAutoLifecycleLogic.isSameLocalDay(it.sessionDateMillis, nowMillis)
            }
            .sortedBy { it.sessionDateMillis }

        val people = (byPerson.keys + membersByEmail.keys).map { key ->
            val devices = byPerson[key].orEmpty()
                .sortedWith(
                    compareByDescending<DeviceLivePresenceStatus> { it.isThisDevice }
                        .thenByDescending { it.isOnlineNow }
                        .thenByDescending { it.lastSeenAtMillis }
                )
            val email = if (key.startsWith("device:")) "" else key
            TeamPerson(
                key = key,
                name = membersByEmail[key]?.label?.trim().orEmpty()
                    .ifBlank { devices.firstOrNull()?.photographerName.orEmpty() }
                    .ifBlank { email.substringBefore("@") },
                email = email,
                isMe = devices.any { it.isThisDevice },
                isOnline = devices.any { it.isOnlineNow },
                lastSeenMillis = devices.maxOfOrNull { it.lastSeenAtMillis } ?: 0L,
                focus = devices.minByOrNull { it.presenceState.ordinal },
                devices = devices,
                nextToday = if (email.isEmpty()) null else today.firstOrNull { booking ->
                    booking.assignedEmails.any { it.trim().lowercase() == email }
                }
            )
        }
        return people.sortedWith(
            compareBy<TeamPerson> { it.presence.ordinal }
                .thenByDescending { it.isOnline }
                .thenByDescending { it.isMe }
                .thenByDescending { it.lastSeenMillis }
                .thenBy { it.name }
        )
    }

    /** One or two letters for the round badge. */
    fun initials(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val first = words.firstOrNull()?.first() ?: return "؟"
        // Joined Arabic letters read as a word, so Arabic names get one letter
        val second = words.getOrNull(1)?.first()?.takeIf { it.code < 0x0590 && first.code < 0x0590 }
        return (first.toString() + (second ?: "")).uppercase()
    }
}
