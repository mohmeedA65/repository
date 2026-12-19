import { describe, expect, it } from 'vitest';
import { daysUntil, summarizePhotographerOrders } from '../photographerOrders';
import type { CrewAssignment } from '../../types/studio';

const at = (day: number, hour = 19) => new Date(2026, 11, day, hour, 0, 0).getTime();
const now = at(17, 15);

function order(id: string, date: number, o: Partial<CrewAssignment> = {}): CrewAssignment {
  return {
    id: `${id}__x`, ownerUid: 'o', bookingId: id, memberEmail: 'm@x.com', memberName: 'م', receiptNumber: '',
    clientName: id, clientPhone: '', clientPhone2: '', occasionType: '', packageName: '', sessionDateMillis: date,
    hasExplicitTime: true, location: '', venueLat: null, venueLng: null, venueRadiusMeters: 250, crewNote: '',
    reminderMinutesBefore: 1440, bookingStatus: 'CONFIRMED', fee: 1000, feePaid: false, status: 'ASSIGNED',
    acceptedAtMillis: 0, doneAtMillis: 0, locationSessions: {}, clientDue: 0, collectedAmount: 0, collectedAtMillis: 0,
    cashHandedOver: false, orderTotal: 0, orderPaid: 0, clientNotes: '', createdAtMillis: 0, updatedAtMillis: 0, ...o,
  };
}

describe('photographer orders', () => {
  it('cash held is what they collected and did not hand over yet', () => {
    const s = summarizePhotographerOrders(
      [
        order('a', at(10), { collectedAmount: 6000 }),
        order('b', at(11), { collectedAmount: 3000, cashHandedOver: true }),
        order('c', at(12), { clientDue: 4000 }),
      ],
      now
    );
    expect(s.cashHeld).toBe(6000);
  });

  it('owed counts unpaid live orders only', () => {
    const s = summarizePhotographerOrders(
      [
        order('a', at(18), { fee: 1500 }),
        order('b', at(10), { fee: 700, status: 'DONE' }),
        order('c', at(5), { fee: 650, feePaid: true, status: 'DONE' }),
        order('d', at(20), { fee: 900, bookingStatus: 'CANCELLED' }),
      ],
      now
    );
    expect(s.owed).toBe(2200);
    expect(s.paid).toBe(650);
    expect(s.newCount).toBe(1);
  });

  it('upcoming is soonest first from today on, and not finished', () => {
    const s = summarizePhotographerOrders(
      [
        order('later', at(25)),
        order('today', at(17, 9), { status: 'ACCEPTED' }),
        order('doneToday', at(17, 11), { status: 'DONE' }),
        order('yesterday', at(16)),
        order('tomorrow', at(18)),
      ],
      now
    );
    expect(s.upcoming.map((a) => a.bookingId)).toEqual(['today', 'tomorrow', 'later']);
    expect(s.past.map((a) => a.bookingId)).toEqual(['doneToday', 'yesterday']);
  });

  it('counts calendar days', () => {
    expect(daysUntil(at(17, 23), now)).toBe(0);
    expect(daysUntil(at(18, 1), now)).toBe(1);
    expect(daysUntil(at(16, 23), now)).toBe(-1);
  });
});
