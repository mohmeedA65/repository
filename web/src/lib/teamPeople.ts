import type { Booking, DeviceLivePresenceStatus, StudioMember } from '../types/studio';
import { isSameLocalDay } from './studioLogic';

/** Everything the studio knows about one person right now, across all their phones. */
export interface TeamPerson {
  key: string;
  name: string;
  email: string;
  isMe: boolean;
  isOnline: boolean;
  lastSeenMillis: number;
  /** The phone that says where they are: on site first, then done today. */
  focus: DeviceLivePresenceStatus | null;
  /** Newest first. Empty for someone who was added but never opened the app. */
  devices: DeviceLivePresenceStatus[];
  /** Their own next shoot today, never someone else's. */
  nextToday: Booking | null;
}

const RANK = { ON_SITE_NOW: 0, COMPLETED_TODAY: 1, NOT_AT_VENUE_YET: 2 } as const;
const clean = (email: string) => email.trim().toLowerCase();

/** One row per person, however many phones they use. Same rules as TeamPeople.kt on Android. */
export function buildTeamPeople(
  statuses: DeviceLivePresenceStatus[],
  members: StudioMember[],
  bookings: Booking[],
  nowMillis: number
): TeamPerson[] {
  const memberByEmail = new Map(
    members.filter((m) => m.active && m.memberEmail.trim()).map((m) => [clean(m.memberEmail), m])
  );
  const byPerson = new Map<string, DeviceLivePresenceStatus[]>();
  for (const s of statuses) {
    const key = clean(s.userEmail) || `device:${s.deviceId}`;
    byPerson.set(key, [...(byPerson.get(key) ?? []), s]);
  }
  const today = bookings
    .filter((b) => b.status !== 'CANCELLED' && b.status !== 'COMPLETED' && isSameLocalDay(b.sessionDateMillis, nowMillis))
    .sort((a, b) => a.sessionDateMillis - b.sessionDateMillis);

  const people = [...new Set([...byPerson.keys(), ...memberByEmail.keys()])].map((key): TeamPerson => {
    const devices = [...(byPerson.get(key) ?? [])].sort(
      (a, b) =>
        Number(b.isThisDevice) - Number(a.isThisDevice) ||
        Number(b.isOnlineNow) - Number(a.isOnlineNow) ||
        b.lastSeenMillis - a.lastSeenMillis
    );
    const email = key.startsWith('device:') ? '' : key;
    return {
      key,
      name: memberByEmail.get(key)?.label.trim() || devices[0]?.photographerName || email.split('@')[0],
      email,
      isMe: devices.some((d) => d.isThisDevice),
      isOnline: devices.some((d) => d.isOnlineNow),
      lastSeenMillis: Math.max(0, ...devices.map((d) => d.lastSeenMillis)),
      focus: [...devices].sort((a, b) => RANK[a.presenceState] - RANK[b.presenceState])[0] ?? null,
      devices,
      nextToday: (email && today.find((b) => b.assignedEmails.some((e) => clean(e) === email))) || null,
    };
  });
  const rank = (p: TeamPerson) => RANK[p.focus?.presenceState ?? 'NOT_AT_VENUE_YET'];
  return people.sort(
    (a, b) =>
      rank(a) - rank(b) ||
      Number(b.isOnline) - Number(a.isOnline) ||
      Number(b.isMe) - Number(a.isMe) ||
      b.lastSeenMillis - a.lastSeenMillis ||
      a.name.localeCompare(b.name)
  );
}

/** One or two letters for the round badge. Joined Arabic letters read as a word, so Arabic gets one. */
export function initials(name: string): string {
  const words = name.trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return '؟';
  const first = [...words[0]][0];
  const second = words[1] ? [...words[1]][0] : '';
  const latin = (c: string) => c.charCodeAt(0) < 0x0590;
  return (first + (second && latin(first) && latin(second) ? second : '')).toUpperCase();
}
