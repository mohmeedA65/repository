// Each team member's copy of an order (users/{owner}/assignments/{id}).
// Mirrors app/.../data/CrewAssignments.kt: same ids, same fields, same rules, so the Android and
// iPhone apps keep the same copies in step whichever one the admin uses.
import type { Booking, BookingStatus, CrewAssignment, CrewAssignmentStatus } from '../types/studio';
import { splitBookingPhones } from './studioLogic';

export function fnv1a32Hex(text: string): string {
  let hash = 0x811c9dc5;
  for (const byte of new TextEncoder().encode(text)) {
    hash ^= byte;
    hash = Math.imul(hash, 0x01000193) >>> 0;
  }
  return hash.toString(16).padStart(8, '0');
}

/** `{bookingId}__{email letters}_{fnv32 of email}`, identical to the Android app. */
export function assignmentId(bookingId: string, memberEmail: string): string {
  const email = memberEmail.trim().toLowerCase();
  const readable = Array.from(email, (c) => (/[a-z0-9]/.test(c) ? c : '_')).join('').slice(0, 40);
  return `${bookingId.slice(0, 60)}__${readable}_${fnv1a32Hex(email)}`;
}

export function crewStatusLabel(status: CrewAssignmentStatus, lang: 'ar' | 'en'): string {
  if (status === 'DONE') return lang === 'en' ? 'Done' : 'خلّص التصوير';
  if (status === 'ACCEPTED') return lang === 'en' ? 'Sent to them' : 'اتبعتله الأوردر';
  return lang === 'en' ? 'New, not received yet' : 'جديد، لسه ما استلمش';
}

export function feeFor(booking: Booking, email: string, crewCount: number): number {
  const entry = Object.entries(booking.crewFees ?? {}).find(([k]) => k.toLowerCase() === email);
  const fee = entry ? Number(entry[1]) : crewCount === 1 ? booking.photographerFee : 0;
  return Math.min(100_000_000, Math.max(0, Number(fee) || 0));
}

/** The fields the admin owns on a member's copy (never status, check-ins or the paid flag). */
export function adminFields(
  ownerUid: string,
  booking: Booking,
  email: string,
  memberName: string,
  crewCount: number,
  collectsFromClient: boolean = crewCount === 1
): Record<string, unknown> {
  const due =
    collectsFromClient && booking.status !== 'CANCELLED'
      ? Math.min(100_000_000, Math.max(0, (booking.totalAmount || 0) - (booking.depositAmount || 0)))
      : 0;
  const [phone1, phone2] = splitBookingPhones(booking.clientPhone ?? '', booking.clientPhone2 ?? '');
  const hasVenue =
    typeof booking.venueLat === 'number' &&
    typeof booking.venueLng === 'number' &&
    !(booking.venueLat === 0 && booking.venueLng === 0);
  return {
    ownerUid,
    bookingId: booking.id,
    memberEmail: email,
    memberName: memberName.trim().slice(0, 100),
    receiptNumber: (booking.receiptNumber ?? '').trim().slice(0, 40),
    clientName: (booking.clientName ?? '').trim().slice(0, 100) || '-',
    clientPhone: phone1.slice(0, 30),
    clientPhone2: phone2.slice(0, 30),
    occasionType: (booking.occasionType ?? '').trim().slice(0, 80),
    packageName: (booking.packageName ?? '').trim().slice(0, 120),
    sessionDateMillis: Math.max(0, Math.trunc(booking.sessionDateMillis || 0)),
    hasExplicitTime: booking.hasExplicitTime ?? true,
    location: (booking.location ?? '').trim().slice(0, 200),
    venueLat: hasVenue ? booking.venueLat : null,
    venueLng: hasVenue ? booking.venueLng : null,
    venueRadiusMeters: Math.max(50, Math.min(5000, Math.trunc(booking.venueRadiusMeters || 250))),
    crewNote: (booking.crewNote ?? '').trim().slice(0, 1000),
    reminderMinutesBefore: Math.min(43_200, Math.max(0, Math.trunc(booking.reminderMinutesBefore ?? 1440))),
    bookingStatus: booking.status,
    fee: feeFor(booking, email, crewCount),
    clientDue: due,
    orderTotal: Math.min(100_000_000, Math.max(0, booking.totalAmount || 0)),
    orderPaid: Math.min(100_000_000, Math.max(0, booking.depositAmount || 0)),
    clientNotes: (booking.notes ?? '').trim().slice(0, 2000),
  };
}

export type CrewAssignmentOp =
  | { kind: 'create'; id: string; fields: Record<string, unknown> }
  | { kind: 'update'; id: string; changed: Record<string, unknown> }
  | { kind: 'delete'; id: string }
  /** The booking is missing from the list: delete only after the server confirms it is gone. */
  | { kind: 'deleteIfBookingGone'; id: string; bookingId: string };

function same(current: unknown, wanted: unknown): boolean {
  if (typeof current === 'number' && typeof wanted === 'number') return Math.abs(current - wanted) < 0.005;
  return (current ?? null) === (wanted ?? null);
}

/** Writes that make every member's copy match the bookings. */
export function planCrewAssignments(
  ownerUid: string,
  bookings: Booking[],
  existing: CrewAssignment[],
  memberNames: Record<string, string>
): CrewAssignmentOp[] {
  const ops: CrewAssignmentOp[] = [];
  const byId = new Map(existing.map((a) => [a.id, a]));
  const wanted = new Set<string>();
  const bookingIds = new Set(bookings.map((b) => b.id));
  for (const booking of bookings) {
    if (!booking.id) continue;
    const crew = Array.from(
      new Set((booking.assignedEmails ?? []).map((e) => e.trim().toLowerCase()).filter((e) => e.includes('@')))
    ).slice(0, 10);
    for (const email of crew) {
      const id = assignmentId(booking.id, email);
      wanted.add(id);
      const name = memberNames[email]?.trim() || email.split('@')[0];
      // The first person on the order collects what the client still owes.
      const fields = adminFields(ownerUid, booking, email, name, crew.length, email === crew[0]);
      const current = byId.get(id);
      if (!current) {
        ops.push({ kind: 'create', id, fields });
        continue;
      }
      const changed: Record<string, unknown> = {};
      for (const [key, value] of Object.entries(fields)) {
        if (!same((current as unknown as Record<string, unknown>)[key], value)) changed[key] = value;
      }
      if (Object.keys(changed).length > 0) ops.push({ kind: 'update', id, changed });
    }
  }
  for (const a of existing) {
    if (wanted.has(a.id)) continue;
    // Taken off the order while still holding the client's money: keep the copy until the admin
    // receives it, or the record of that cash would be lost. It no longer carries the client's
    // contact details or the venue, and reads as cancelled so the member's phone stops tracking it.
    if (bookingIds.has(a.bookingId) && !a.cashHandedOver && a.collectedAmount > 0) {
      const stripped: Record<string, unknown> = {
        bookingStatus: 'CANCELLED', clientPhone: '', clientPhone2: '', location: '',
        venueLat: null, venueLng: null, crewNote: '', clientNotes: '',
      };
      const changed: Record<string, unknown> = {};
      for (const [key, value] of Object.entries(stripped)) {
        if (!same((a as unknown as Record<string, unknown>)[key], value)) changed[key] = value;
      }
      if (Object.keys(changed).length > 0) ops.push({ kind: 'update', id: a.id, changed });
      continue;
    }
    ops.push(bookingIds.has(a.bookingId) ? { kind: 'delete', id: a.id } : { kind: 'deleteIfBookingGone', id: a.id, bookingId: a.bookingId });
  }
  return ops;
}

/**
 * A member's screens are built for bookings, so they see each copy as a booking that has no
 * client price at all: nothing to hide, because it was never sent to their phone.
 */
export function assignmentToMemberBooking(a: CrewAssignment): Booking {
  const cancelled = a.bookingStatus === 'CANCELLED';
  let status: BookingStatus = a.bookingStatus === 'COMPLETED' ? 'CONFIRMED' : a.bookingStatus;
  if (a.status === 'DONE') status = 'COMPLETED';
  if (cancelled) status = 'CANCELLED';
  return {
    id: a.bookingId,
    userId: a.ownerUid,
    receiptNumber: a.receiptNumber,
    clientName: a.clientName,
    clientPhone: a.clientPhone,
    clientPhone2: a.clientPhone2,
    occasionType: a.occasionType,
    packageName: a.packageName || a.occasionType,
    sessionDateMillis: a.sessionDateMillis,
    hasExplicitTime: a.hasExplicitTime,
    deliveryDate: '',
    location: a.location,
    totalAmount: a.orderTotal || 0,
    depositAmount: a.orderPaid || 0,
    extrasSummary: '',
    extrasTotal: 0,
    photographerName: a.memberName,
    printCost: 0,
    photographerFee: 0,
    paymentMethod: 'CASH',
    status,
    reminderMinutesBefore: a.reminderMinutesBefore,
    // The receipt prints this; what the studio asks of the member stays in crewNote.
    notes: a.clientNotes,
    followUpNote: '',
    followUpDone: false,
    pendingSync: false,
    syncedToSheet: false,
    deliveryStage: 'NOT_STARTED',
    galleryLink: '',
    paymentHistory: '',
    photographerPaid: false,
    venueLat: a.venueLat,
    venueLng: a.venueLng,
    venueRadiusMeters: a.venueRadiusMeters,
    locationSessions: a.locationSessions,
    assignedEmails: [a.memberEmail],
    crewFees: {},
    crewNote: a.crewNote,
    createdAtMillis: a.createdAtMillis,
    updatedAtMillis: a.updatedAtMillis,
  };
}

/** Money summary for a member's home screen. */
export function memberEarnings(assignments: CrewAssignment[]): { unpaid: number; paid: number; newCount: number } {
  const live = assignments.filter((a) => a.bookingStatus !== 'CANCELLED');
  return {
    unpaid: live.filter((a) => !a.feePaid).reduce((s, a) => s + a.fee, 0),
    paid: live.filter((a) => a.feePaid).reduce((s, a) => s + a.fee, 0),
    newCount: live.filter((a) => a.status === 'ASSIGNED').length,
  };
}
