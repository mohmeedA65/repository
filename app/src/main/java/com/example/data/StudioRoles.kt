package com.example.data

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.ui.i18n.AppLocalization

/**
 * What a signed-in person is in the workspace they are looking at.
 *
 * The owner sets a member's role on `users/{owner}/members/{email}` (checked by the
 * Firestore rules) and mirrors it on `studio_access/{email}` (read by the member's app).
 * Members who joined before roles existed are FULL_ACCESS, so nothing changes for them
 * until the owner picks a narrower role.
 */
enum class StudioRole(val raw: String) {
    OWNER("OWNER"),
    FULL_ACCESS("FULL_ACCESS"),
    MANAGER("MANAGER"),
    PHOTOGRAPHER("PHOTOGRAPHER");

    val permissions: StudioPermissions
        get() = StudioPermissions.forRole(this)

    fun label(): String = when (this) {
        OWNER -> AppLocalization.tr("صاحب الاستوديو", "Studio owner")
        FULL_ACCESS -> AppLocalization.tr("صلاحية كاملة", "Full access")
        MANAGER -> AppLocalization.tr("مدير / سكرتارية", "Manager")
        PHOTOGRAPHER -> AppLocalization.tr("مصور", "Photographer")
    }

    fun description(): String = when (this) {
        OWNER -> AppLocalization.tr("كل حاجة، بما فيها إدارة الفريق.", "Everything, including the team.")
        FULL_ACCESS -> AppLocalization.tr(
            "كل حاجة ما عدا إدارة الفريق: الحجوزات والفلوس والمصاريف والتقارير والإعدادات.",
            "Everything except managing the team: bookings, money, expenses, reports and settings."
        )
        MANAGER -> AppLocalization.tr(
            "الحجوزات والعملاء والدفعات والمتابعات. من غير المصاريف والأرباح وحسابات المصورين والإعدادات، ومن غير مسح حجوزات.",
            "Bookings, clients, payments and follow-ups. No expenses, profit, photographer payouts or settings, and no deleting bookings."
        )
        PHOTOGRAPHER -> AppLocalization.tr(
            "الأوردرات اللي اتبعتت له بس: بيانات العميل والباقي عليه وأجره هو. مش بيشوف باقي الأوردرات ولا المصاريف ولا الأرباح.",
            "Only the orders sent to them, with the client's details, what is left to collect and their own fee. No other orders, expenses or profit."
        )
    }

    companion object {
        /** Roles the owner can give a member (the owner role itself is never stored). */
        val assignable: List<StudioRole> = listOf(FULL_ACCESS, MANAGER, PHOTOGRAPHER)

        fun fromStored(raw: String?): StudioRole = when (raw?.trim()?.uppercase()) {
            MANAGER.raw -> MANAGER
            PHOTOGRAPHER.raw -> PHOTOGRAPHER
            else -> FULL_ACCESS
        }
    }
}

@Immutable
data class StudioPermissions(
    val role: StudioRole,
    /** Booking prices, deposits, remaining balances, payments and receipts. */
    val canSeeBookingMoney: Boolean,
    /** Expenses, net profit, analytics and photographer payouts. */
    val canSeeProfitAndExpenses: Boolean,
    val canCreateAndEditBookings: Boolean,
    val canDeleteBookings: Boolean,
    val canUseFollowUps: Boolean,
    val canSeeClientsDirectory: Boolean,
    val canEditStudioSettings: Boolean,
    val canManageTeam: Boolean,
    /** Photographers only receive the bookings they are assigned to. */
    val seesOnlyAssignedBookings: Boolean
) {
    companion object {
        fun forRole(role: StudioRole): StudioPermissions = when (role) {
            StudioRole.OWNER -> StudioPermissions(
                role = role,
                canSeeBookingMoney = true,
                canSeeProfitAndExpenses = true,
                canCreateAndEditBookings = true,
                canDeleteBookings = true,
                canUseFollowUps = true,
                canSeeClientsDirectory = true,
                canEditStudioSettings = true,
                canManageTeam = true,
                seesOnlyAssignedBookings = false
            )
            StudioRole.FULL_ACCESS -> forRole(StudioRole.OWNER).copy(role = role, canManageTeam = false)
            StudioRole.MANAGER -> StudioPermissions(
                role = role,
                canSeeBookingMoney = true,
                canSeeProfitAndExpenses = false,
                canCreateAndEditBookings = true,
                canDeleteBookings = false,
                canUseFollowUps = true,
                canSeeClientsDirectory = true,
                canEditStudioSettings = false,
                canManageTeam = false,
                seesOnlyAssignedBookings = false
            )
            StudioRole.PHOTOGRAPHER -> StudioPermissions(
                role = role,
                canSeeBookingMoney = false,
                canSeeProfitAndExpenses = false,
                canCreateAndEditBookings = false,
                canDeleteBookings = false,
                canUseFollowUps = false,
                canSeeClientsDirectory = false,
                canEditStudioSettings = false,
                canManageTeam = false,
                seesOnlyAssignedBookings = true
            )
        }
    }
}

/** Provided once at the app shell so any screen can hide what the current role must not see. */
val LocalStudioPermissions = staticCompositionLocalOf { StudioPermissions.forRole(StudioRole.OWNER) }
