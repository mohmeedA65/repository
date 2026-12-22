import { describe, expect, it } from 'vitest';
import type { Booking, DeviceLivePresenceStatus, StudioMember } from '../../types/studio';
import { buildTeamPeople, initials } from '../teamPeople';

const now = new Date(2026, 11, 22, 12).getTime();
const device = (deviceId: string, userEmail: string, photographerName: string, over = {}) =>
  ({
    deviceId, userEmail, photographerName, deviceModelName: deviceId, appVersionName: '', lastSeenMillis: now - 900_000,
    isThisDevice: false, isOnlineNow: false, presenceState: 'NOT_AT_VENUE_YET', activeBookingId: null,
    activeClientName: '', activeSession: null, totalMinutesToday: 0, ...over,
  }) as DeviceLivePresenceStatus;
const member = (memberEmail: string, label: string, active = true) => ({ memberEmail, label, active }) as StudioMember;

describe('team people', () => {
  it('shows each person once, with only their own shoot', () => {
    const people = buildTeamPeople(
      [
        device('a2', 'owner@test.com', 'Mohamed'),
        device('a1', 'owner@test.com', 'Mohamed', { isThisDevice: true, isOnlineNow: true, lastSeenMillis: now }),
        device('k1', 'karim@test.com', 'K'),
      ],
      [member('karim@test.com', 'Karim Samy'), member('sara@test.com', 'Sara Ali'), member('old@test.com', 'Old', false)],
      [{ id: 'b1', status: 'CONFIRMED', sessionDateMillis: now + 60_000, assignedEmails: ['Karim@test.com'] } as Booking],
      now
    );
    expect(people.map((p) => p.name)).toEqual(['Mohamed', 'Karim Samy', 'Sara Ali']);
    expect(people.map((p) => p.devices.length)).toEqual([2, 1, 0]);
    expect(people.map((p) => p.nextToday?.id)).toEqual([undefined, 'b1', undefined]);
    expect(people[0].devices[0].deviceId).toBe('a1');
  });

  it('gives Arabic names one letter and Latin names two', () => {
    expect(initials('كريم سامي')).toBe('ك');
    expect(initials('karim samy')).toBe('KS');
    expect(initials('')).toBe('؟');
  });
});
