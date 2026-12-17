import { describe, expect, it } from 'vitest';
import { buildCreateBookingPayload, buildUpdateBookingPayload } from '../studioLogic';
import { ASSIGNABLE_ROLES, permissionsFor, roleFromStored, stripBookingMoney } from '../roles';

describe('team roles (same split as the Android app and the Firestore rules)', () => {
  it('keeps members from before roles as full access', () => {
    expect(roleFromStored(undefined)).toBe('FULL_ACCESS');
    expect(roleFromStored('FULL_ACCESS')).toBe('FULL_ACCESS');
    expect(roleFromStored('OWNER')).toBe('FULL_ACCESS');
    expect(roleFromStored(' manager ')).toBe('MANAGER');
    expect(roleFromStored('PHOTOGRAPHER')).toBe('PHOTOGRAPHER');
    expect(ASSIGNABLE_ROLES).not.toContain('OWNER');
  });

  it('gives photographers only their assigned bookings and no money', () => {
    const p = permissionsFor('PHOTOGRAPHER');
    expect(p.seesOnlyAssignedBookings).toBe(true);
    expect(p.canSeeBookingMoney).toBe(false);
    expect(p.canCreateAndEditBookings).toBe(false);
    expect(p.canUseFollowUps).toBe(false);
    expect(p.canEditStudioSettings).toBe(false);
  });

  it('lets managers book and collect but not see profit, settings or delete', () => {
    const p = permissionsFor('MANAGER');
    expect(p.canSeeBookingMoney).toBe(true);
    expect(p.canCreateAndEditBookings).toBe(true);
    expect(p.canSeeProfitAndExpenses).toBe(false);
    expect(p.canDeleteBookings).toBe(false);
    expect(p.canEditStudioSettings).toBe(false);
    expect(p.canManageTeam).toBe(false);
  });

  it('only the owner manages the team', () => {
    expect(permissionsFor('OWNER').canManageTeam).toBe(true);
    expect(permissionsFor('FULL_ACCESS').canManageTeam).toBe(false);
  });

  it('strips every price from a photographer copy of a booking', () => {
    const stripped = stripBookingMoney({
      totalAmount: 5000,
      depositAmount: 1500,
      extrasSummary: 'Album|800',
      extrasTotal: 800,
      printCost: 500,
      photographerFee: 1000,
      paymentHistory: '1500|CASH',
      clientName: 'x',
    });
    expect(stripped).toEqual({
      totalAmount: 0,
      depositAmount: 0,
      extrasSummary: '',
      extrasTotal: 0,
      printCost: 0,
      photographerFee: 0,
      paymentHistory: '',
      clientName: 'x',
    });
  });

  it('writes a clean, capped team list on bookings', () => {
    const create = buildCreateBookingPayload(
      { clientName: 'x', assignedEmails: [' Bob@Gmail.com ', 'bob@gmail.com', 'not-an-email', 'c@d.co'] },
      'owner_1',
      'TS'
    );
    expect(create.assignedEmails).toEqual(['bob@gmail.com', 'c@d.co']);

    const noTeam = buildCreateBookingPayload({ clientName: 'x' }, 'owner_1', 'TS');
    expect('assignedEmails' in noTeam).toBe(false);

    const many = Array.from({ length: 15 }, (_, i) => `p${i}@gmail.com`);
    const update = buildUpdateBookingPayload(
      'CONFIRMED',
      { assignedEmails: many } as unknown as Parameters<typeof buildUpdateBookingPayload>[1],
      'TS'
    );
    expect((update.assignedEmails as string[]).length).toBe(10);
  });
});
