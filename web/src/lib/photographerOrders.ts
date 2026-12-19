import type { CrewAssignment } from '../types/studio';

/** What a photographer's home shows: what they are owed, the orders ahead, and the ones behind. */
export interface PhotographerOrdersSummary {
  owed: number;
  paid: number;
  newCount: number;
  upcoming: CrewAssignment[];
  past: CrewAssignment[];
  /** Cash they took from clients and have not handed to the admin yet. */
  cashHeld: number;
}

/** Cash this member is holding for the studio: collected but not handed over yet. */
export const cashToHandOver = (a: CrewAssignment): number =>
  a.cashHandedOver ? 0 : Math.max(0, a.collectedAmount || 0);

const DAY = 86_400_000;

function startOfDay(millis: number): number {
  const d = new Date(millis);
  d.setHours(0, 0, 0, 0);
  return d.getTime();
}

const isCancelled = (a: CrewAssignment) => a.bookingStatus === 'CANCELLED';

export function summarizePhotographerOrders(list: CrewAssignment[], nowMillis: number): PhotographerOrdersSummary {
  const live = list.filter((a) => !isCancelled(a));
  const today = startOfDay(nowMillis);
  const isUpcoming = (a: CrewAssignment) =>
    !isCancelled(a) && a.status !== 'DONE' && (a.sessionDateMillis <= 0 || a.sessionDateMillis >= today);
  const dateKey = (a: CrewAssignment) => (a.sessionDateMillis <= 0 ? Number.MAX_SAFE_INTEGER : a.sessionDateMillis);
  return {
    owed: live.filter((a) => !a.feePaid).reduce((sum, a) => sum + a.fee, 0),
    paid: live.filter((a) => a.feePaid).reduce((sum, a) => sum + a.fee, 0),
    newCount: live.filter((a) => a.status === 'ASSIGNED').length,
    upcoming: list.filter(isUpcoming).sort((a, b) => dateKey(a) - dateKey(b) || a.bookingId.localeCompare(b.bookingId)),
    past: list
      .filter((a) => !isUpcoming(a))
      .sort((a, b) => b.sessionDateMillis - a.sessionDateMillis || a.bookingId.localeCompare(b.bookingId)),
    cashHeld: live.reduce((sum, a) => sum + cashToHandOver(a), 0),
  };
}

/** Calendar days from today to the shoot's day: 0 today, 1 tomorrow, negative when it passed. */
export function daysUntil(sessionMillis: number, nowMillis: number): number {
  return Math.round((startOfDay(sessionMillis) - startOfDay(nowMillis)) / DAY);
}
