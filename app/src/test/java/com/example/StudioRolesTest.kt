package com.example

import com.example.data.StudioAccessChange
import com.example.data.SharedWorkspaceAccess
import com.example.data.StudioPermissions
import com.example.data.StudioRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioRolesTest {

    @Test
    fun storedRole_unknownOrMissing_keepsLegacyFullAccess() {
        assertEquals(StudioRole.FULL_ACCESS, StudioRole.fromStored(null))
        assertEquals(StudioRole.FULL_ACCESS, StudioRole.fromStored(""))
        assertEquals(StudioRole.FULL_ACCESS, StudioRole.fromStored("FULL_ACCESS"))
        assertEquals(StudioRole.FULL_ACCESS, StudioRole.fromStored("OWNER"))
        assertEquals(StudioRole.MANAGER, StudioRole.fromStored(" manager "))
        assertEquals(StudioRole.PHOTOGRAPHER, StudioRole.fromStored("PHOTOGRAPHER"))
    }

    @Test
    fun ownerRole_isNeverAssignable() {
        assertFalse(StudioRole.OWNER in StudioRole.assignable)
        assertEquals(
            listOf(StudioRole.FULL_ACCESS, StudioRole.MANAGER, StudioRole.PHOTOGRAPHER),
            StudioRole.assignable
        )
    }

    @Test
    fun photographer_seesNoMoneyAndOnlyAssignedBookings() {
        val p = StudioPermissions.forRole(StudioRole.PHOTOGRAPHER)
        assertTrue(p.seesOnlyAssignedBookings)
        assertFalse(p.canSeeBookingMoney)
        assertFalse(p.canSeeProfitAndExpenses)
        assertFalse(p.canCreateAndEditBookings)
        assertFalse(p.canDeleteBookings)
        assertFalse(p.canUseFollowUps)
        assertFalse(p.canSeeClientsDirectory)
        assertFalse(p.canEditStudioSettings)
        assertFalse(p.canManageTeam)
    }

    @Test
    fun manager_booksAndCollects_butNoProfitSettingsOrDelete() {
        val p = StudioPermissions.forRole(StudioRole.MANAGER)
        assertTrue(p.canSeeBookingMoney)
        assertTrue(p.canCreateAndEditBookings)
        assertTrue(p.canUseFollowUps)
        assertTrue(p.canSeeClientsDirectory)
        assertFalse(p.canSeeProfitAndExpenses)
        assertFalse(p.canDeleteBookings)
        assertFalse(p.canEditStudioSettings)
        assertFalse(p.canManageTeam)
        assertFalse(p.seesOnlyAssignedBookings)
    }

    @Test
    fun fullAccess_isOwnerMinusTeamManagement() {
        val owner = StudioPermissions.forRole(StudioRole.OWNER)
        val full = StudioPermissions.forRole(StudioRole.FULL_ACCESS)
        assertTrue(owner.canManageTeam)
        assertFalse(full.canManageTeam)
        assertEquals(owner.copy(role = StudioRole.FULL_ACCESS, canManageTeam = false), full)
    }

    @Test
    fun `a refused read tells a removed member from a changed role and from a read that was never allowed`() {
        fun access(role: String, active: Boolean = true, owner: String = "owner1") =
            SharedWorkspaceAccess(ownerUid = owner, role = role, active = active)

        assertEquals(StudioAccessChange.REMOVED, StudioAccessChange.of("PHOTOGRAPHER", null, "owner1"))
        assertEquals(StudioAccessChange.REMOVED, StudioAccessChange.of("PHOTOGRAPHER", access("PHOTOGRAPHER", active = false), "owner1"))
        assertEquals(StudioAccessChange.REMOVED, StudioAccessChange.of("MANAGER", access("MANAGER", owner = "owner2"), "owner1"))
        assertEquals(StudioAccessChange.ROLE_CHANGED, StudioAccessChange.of("MANAGER", access("PHOTOGRAPHER"), "owner1"))
        assertEquals(StudioAccessChange.ROLE_CHANGED, StudioAccessChange.of(null, access("PHOTOGRAPHER"), "owner1"))
        assertEquals(StudioAccessChange.NONE, StudioAccessChange.of("PHOTOGRAPHER", access("PHOTOGRAPHER"), "owner1"))
    }
}
