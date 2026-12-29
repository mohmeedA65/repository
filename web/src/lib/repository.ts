import {
  arrayUnion,
  collection,
  deleteDoc,
  doc,
  FieldPath,
  getDoc,
  getDocFromServer,
  limit,
  onSnapshot,
  query,
  runTransaction,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  where,
  writeBatch,
  type CollectionReference,
  type DocumentData,
  type Transaction,
  type Unsubscribe,
  type UpdateData,
  type WithFieldValue,
} from 'firebase/firestore';
import { auth, db } from '../firebase';
import { adExpense, type AdRecord } from './adRecords';
import { roleFromStored } from './roles';
import type { CrewAssignmentOp } from './crew';
import { readOrderSource, type OrderSource, type WaitingSource } from './orderSources';
import type {
  Booking,
  BookingStatus,
  ConnectedDevice,
  CrewAssignment,
  CrewAssignmentStatus,
  FollowUpTask,
  LocationSession,
  MemberRole,
  PaymentEntry,
  PaymentMethod,
  SharedWorkspaceAccess,
  StudioExpense,
  StudioMember,
  StudioPackage,
  StudioProfile,
  WorkspaceSyncState,
} from '../types/studio';
import {
  applyPaymentDelta,
  hasPayment,
  buildConnectedDevicePayload,
  buildCreateBookingPayload,
  buildEditedFieldsPayload,
  DEFAULT_RECEIPT_TERMS,
  DEFAULT_STUDIO_ENGLISH_NAME,
  DEFAULT_STUDIO_NAME,
  DEFAULT_STUDIO_PHONE_1,
  DEFAULT_STUDIO_PHONE_2,
  DEFAULT_STUDIO_QR_URL,
  effectiveDeviceSeenMillis,
  isBookingEditableStatus,
  normalizeBookingStatus,
  normalizePaymentMethod,
  normalizeToLatin,
  reconcilePaymentHistory,
  sanitizeLocationSessionsForFirestore,
  sanitizeMemberKey,
  type DeliveryStage,
} from './studioLogic';
import { keepListening, normalizeReceiptKey, requireInternet, saved, sheetDeletionId, StudioError } from './writes';

const DEVICE_ID_STORAGE_KEY = 'farouk_studio_ios_device_id';
const MEMBER_NAME_STORAGE_KEY = 'farouk_studio_member_name';

export function getOrCreateIosDeviceId(): string {
  try {
    const existing = localStorage.getItem(DEVICE_ID_STORAGE_KEY)?.trim();
    if (existing && /^[a-zA-Z0-9_-]{6,64}$/.test(existing)) {
      return existing;
    }
    const bytes = new Uint8Array(8);
    crypto.getRandomValues(bytes);
    const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
    const created = `ios_${hex}`;
    localStorage.setItem(DEVICE_ID_STORAGE_KEY, created);
    return created;
  } catch {
    return `ios_${Math.random().toString(16).slice(2, 14)}`;
  }
}

export function detectIosDeviceDisplayName(): string {
  if (typeof navigator === 'undefined') return 'iOS Web App';
  const ua = navigator.userAgent || '';
  if (/iPhone/i.test(ua)) return 'iPhone (Safari PWA)';
  if (/iPad/i.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1)) {
    return 'iPad (Safari PWA)';
  }
  if (/Macintosh|Mac OS X/i.test(ua)) return 'Mac (Web PWA)';
  if (/Android/i.test(ua)) return 'Android Browser';
  return 'Web Studio App';
}

export function getLocalMemberName(fallbackName: string): string {
  try {
    const saved = localStorage.getItem(MEMBER_NAME_STORAGE_KEY)?.trim();
    if (saved) return saved;
  } catch {
    // Ignore storage errors in private mode
  }
  const authName = auth.currentUser?.displayName?.trim();
  if (authName) return authName;
  const emailPrefix = auth.currentUser?.email?.split('@')[0]?.trim();
  return emailPrefix || fallbackName;
}

export function setLocalMemberName(name: string): void {
  try {
    const clean = name.trim().slice(0, 80);
    if (clean) {
      localStorage.setItem(MEMBER_NAME_STORAGE_KEY, clean);
    } else {
      localStorage.removeItem(MEMBER_NAME_STORAGE_KEY);
    }
  } catch {
    // Ignore
  }
}

function toMillis(val: unknown): number {
  if (!val) return 0;
  if (val instanceof Timestamp) return val.toMillis();
  if (typeof val === 'object' && val !== null && 'toMillis' in val && typeof (val as { toMillis: () => number }).toMillis === 'function') {
    return (val as { toMillis: () => number }).toMillis();
  }
  if (typeof val === 'number' && Number.isFinite(val)) return val;
  return 0;
}

function mapLocationSessions(raw: unknown): Record<string, LocationSession> {
  if (!raw || typeof raw !== 'object') return {};
  const result: Record<string, LocationSession> = {};
  for (const [k, v] of Object.entries(raw as Record<string, unknown>)) {
    if (!v || typeof v !== 'object') continue;
    const m = v as Record<string, unknown>;
    result[k] = {
      deviceId: String(m.deviceId ?? k),
      memberName: String(m.memberName ?? ''),
      checkInMillis: Number(m.checkInMillis ?? 0) || 0,
      checkOutMillis: Number(m.checkOutMillis ?? 0) || 0,
      totalMinutes: Number(m.totalMinutes ?? 0) || 0,
      isOnSite: Boolean(m.isOnSite),
      segmentStartMillis: Number(m.segmentStartMillis ?? 0) || 0,
      lastUpdatedMillis: Number(m.lastUpdatedMillis ?? 0) || 0,
    };
  }
  return result;
}

function mapBooking(id: string, d: Record<string, unknown>): Booking {
  return {
    id,
    userId: String(d.userId ?? ''),
    receiptNumber: String(d.receiptNumber ?? ''),
    clientName: String(d.clientName ?? ''),
    clientPhone: String(d.clientPhone ?? ''),
    clientPhone2: String(d.clientPhone2 ?? ''),
    occasionType: String(d.occasionType ?? ''),
    packageName: String(d.packageName ?? ''),
    sessionDateMillis: Number(d.sessionDateMillis ?? 0) || 0,
    hasExplicitTime: d.hasExplicitTime === undefined ? true : Boolean(d.hasExplicitTime),
    deliveryDate: String(d.deliveryDate ?? ''),
    location: String(d.location ?? ''),
    totalAmount: Number(d.totalAmount ?? 0) || 0,
    depositAmount: Number(d.depositAmount ?? 0) || 0,
    extrasSummary: String(d.extrasSummary ?? ''),
    extrasTotal: Number(d.extrasTotal ?? 0) || 0,
    photographerName: String(d.photographerName ?? ''),
    printCost: Number(d.printCost ?? 0) || 0,
    photographerFee: Number(d.photographerFee ?? 0) || 0,
    paymentMethod: normalizePaymentMethod(String(d.paymentMethod ?? 'CASH')),
    status: normalizeBookingStatus(String(d.status ?? 'CONFIRMED')),
    reminderMinutesBefore: Number(d.reminderMinutesBefore ?? 1440) || 0,
    notes: String(d.notes ?? ''),
    followUpNote: String(d.followUpNote ?? ''),
    followUpDone: Boolean(d.followUpDone),
    pendingSync: Boolean(d.pendingSync),
    syncedToSheet: Boolean(d.syncedToSheet),
    deliveryStage: String(d.deliveryStage ?? 'NOT_STARTED'),
    galleryLink: String(d.galleryLink ?? ''),
    paymentHistory: String(d.paymentHistory ?? ''),
    photographerPaid: Boolean(d.photographerPaid),
    venueLat: typeof d.venueLat === 'number' ? d.venueLat : null,
    venueLng: typeof d.venueLng === 'number' ? d.venueLng : null,
    venueRadiusMeters: Number(d.venueRadiusMeters ?? 250) || 250,
    locationSessions: mapLocationSessions(d.locationSessions),
    assignedEmails: Array.isArray(d.assignedEmails)
      ? d.assignedEmails.map((e) => String(e).trim().toLowerCase()).filter(Boolean)
      : [],
    crewFees: mapCrewFees(d.crewFees),
    crewNote: String(d.crewNote ?? ''),
    createdAtMillis: toMillis(d.createdAt),
    updatedAtMillis: toMillis(d.updatedAt),
  };
}

function mapCrewFees(raw: unknown): Record<string, number> {
  const out: Record<string, number> = {};
  if (!raw || typeof raw !== 'object') return out;
  for (const [k, v] of Object.entries(raw as Record<string, unknown>)) {
    const n = Number(v);
    if (Number.isFinite(n)) out[k.trim().toLowerCase()] = n;
  }
  return out;
}

function normalizeCrewStatus(raw: unknown): CrewAssignmentStatus {
  const s = String(raw ?? '').toUpperCase();
  // Sending the order is receiving it: orders sent before that change still say ASSIGNED.
  return s === 'DONE' ? 'DONE' : 'ACCEPTED';
}

function mapAssignment(id: string, d: Record<string, unknown>): CrewAssignment {
  return {
    id,
    ownerUid: String(d.ownerUid ?? ''),
    bookingId: String(d.bookingId ?? ''),
    memberEmail: String(d.memberEmail ?? '').toLowerCase(),
    memberName: String(d.memberName ?? ''),
    receiptNumber: String(d.receiptNumber ?? ''),
    clientName: String(d.clientName ?? ''),
    clientPhone: String(d.clientPhone ?? ''),
    clientPhone2: String(d.clientPhone2 ?? ''),
    occasionType: String(d.occasionType ?? ''),
    packageName: String(d.packageName ?? ''),
    sessionDateMillis: Number(d.sessionDateMillis ?? 0) || 0,
    hasExplicitTime: d.hasExplicitTime === undefined ? true : Boolean(d.hasExplicitTime),
    location: String(d.location ?? ''),
    venueLat: typeof d.venueLat === 'number' ? d.venueLat : null,
    venueLng: typeof d.venueLng === 'number' ? d.venueLng : null,
    venueRadiusMeters: Number(d.venueRadiusMeters ?? 250) || 250,
    crewNote: String(d.crewNote ?? ''),
    reminderMinutesBefore: Number(d.reminderMinutesBefore ?? 1440) || 0,
    bookingStatus: normalizeBookingStatus(String(d.bookingStatus ?? 'CONFIRMED')),
    fee: Number(d.fee ?? 0) || 0,
    feePaid: Boolean(d.feePaid),
    clientDue: Number(d.clientDue ?? 0) || 0,
    orderTotal: Number(d.orderTotal ?? 0) || 0,
    orderPaid: Number(d.orderPaid ?? 0) || 0,
    clientNotes: String(d.clientNotes ?? ''),
    collectedAmount: Number(d.collectedAmount ?? 0) || 0,
    collectedAtMillis: Number(d.collectedAtMillis ?? 0) || 0,
    cashHandedOver: Boolean(d.cashHandedOver),
    status: normalizeCrewStatus(d.status),
    acceptedAtMillis: Number(d.acceptedAtMillis ?? 0) || 0,
    doneAtMillis: Number(d.doneAtMillis ?? 0) || 0,
    locationSessions: mapLocationSessions(d.locationSessions),
    createdAtMillis: toMillis(d.createdAt),
    updatedAtMillis: toMillis(d.updatedAt),
  };
}

/** All copies (admin side) or only the member's own (the rules allow nothing else). */
export function observeCrewAssignments(
  ownerUid: string,
  onData: (list: CrewAssignment[]) => void,
  onlyForEmail?: string,
  onError?: (err: Error) => void
): Unsubscribe {
  const col = collection(db, 'users', ownerUid, 'assignments');
  const email = (onlyForEmail ?? '').trim().toLowerCase();
  return keepListening(
    (failed) =>
      onSnapshot(
        email ? query(col, where('memberEmail', '==', email)) : col,
        (snap) => {
          onData(
            snap.docs
              .map((docSnap) => mapAssignment(docSnap.id, docSnap.data()))
              .sort((a, b) => a.sessionDateMillis - b.sessionDateMillis)
          );
        },
        (err) => {
          // Suspended, or no longer on the team: what was on screen goes too.
          if ((err as { code?: string }).code === 'permission-denied') onData([]);
          failed(err);
        }
      ),
    onError
  );
}

/** Applies the planner's writes; returns how many documents changed. */
export async function applyCrewAssignmentOps(ownerUid: string, ops: CrewAssignmentOp[]): Promise<number> {
  let changed = 0;
  for (let i = 0; i < ops.length; i += 200) {
    const batch = writeBatch(db);
    let inBatch = 0;
    for (const op of ops.slice(i, i + 200)) {
      const ref = doc(db, 'users', ownerUid, 'assignments', op.id);
      if (op.kind === 'create') {
        batch.set(ref, {
          ...op.fields,
          // Sending the order to the photographer is receiving it.
          status: 'ACCEPTED',
          acceptedAtMillis: Date.now(),
          feePaid: false,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        });
        inBatch++;
      } else if (op.kind === 'update') {
        batch.update(ref, { ...op.changed, updatedAt: serverTimestamp() } as UpdateData<DocumentData>);
        inBatch++;
      } else if (op.kind === 'delete') {
        batch.delete(ref);
        inBatch++;
      } else {
        let gone = false;
        try {
          gone = !(await getDocFromServer(doc(db, 'users', ownerUid, 'bookings', op.bookingId))).exists();
        } catch {
          gone = false;
        }
        if (gone) {
          batch.delete(ref);
          inBatch++;
        }
      }
    }
    if (inBatch > 0) {
      await batch.commit();
      changed += inBatch;
    }
  }
  return changed;
}

/** A team member marks their own order as received or done. */
export async function updateMyCrewAssignmentStatus(
  ownerUid: string,
  id: string,
  status: CrewAssignmentStatus
): Promise<void> {
  const updates: Record<string, unknown> = { status, updatedAt: serverTimestamp() };
  if (status === 'ACCEPTED') updates.acceptedAtMillis = Date.now();
  if (status === 'DONE') updates.doneAtMillis = Date.now();
  await saved(updateDoc(doc(db, 'users', ownerUid, 'assignments', id), updates as UpdateData<DocumentData>));
}

/** A team member records what they took from the client for their order (0 clears it). */
export async function recordMyClientCollection(ownerUid: string, id: string, amount: number): Promise<void> {
  const clean = Math.min(100_000_000, Math.max(0, Number(amount) || 0));
  await saved(updateDoc(doc(db, 'users', ownerUid, 'assignments', id), {
    collectedAmount: clean,
    collectedAtMillis: clean > 0 ? Date.now() : 0,
    updatedAt: serverTimestamp(),
  }));
}

/** The member changed the amount after the admin saw it; show the new amount and ask again. */
export class CashAmountChangedError extends Error {
  constructor(readonly currentAmount: number) {
    super('Collected amount changed');
  }
}

/**
 * Admin: took the cash a member collected for one order. One transaction re-reads the member's
 * copy, takes the amount from there, adds it to the order as a cash payment and marks the copy
 * handed over, so a double tap or an edit in between can't record it twice or record the wrong
 * amount. Returns the amount recorded (0 when it was already recorded).
 */
export async function receiveCrewCash(params: {
  ownerUid: string;
  assignmentId: string;
  bookingId: string;
  /** The amount the admin saw on screen; the write is refused if the copy now says otherwise. */
  expectedAmount: number;
  note: (memberLabel: string) => string;
}): Promise<number> {
  requireInternet();
  const bookingRef = doc(db, 'users', params.ownerUid, 'bookings', params.bookingId);
  const assignmentRef = doc(db, 'users', params.ownerUid, 'assignments', params.assignmentId);
  const entryId = newPaymentId();
  const atMillis = Date.now();
  return withLedger(params.ownerUid, async (tx, ledger) => {
    const aSnap = await tx.get(assignmentRef);
    const bSnap = await tx.get(bookingRef);
    if (!aSnap.exists() || !bSnap.exists()) throw new Error('Order not found');
    const a = mapAssignment(aSnap.id, aSnap.data());
    if (a.bookingId !== params.bookingId) throw new Error('Order mismatch');
    const amount = a.cashHandedOver ? 0 : Math.max(0, a.collectedAmount);
    if (amount <= 0) return 0;
    if (Math.abs(amount - params.expectedAmount) >= 0.005) throw new CashAmountChangedError(amount);
    const cur = mapBooking(bSnap.id, bSnap.data());
    const mutation = applyPaymentDelta({
      currentDeposit: cur.depositAmount,
      totalAmount: cur.totalAmount,
      currentStatus: cur.status,
      currentPaymentMethod: cur.paymentMethod,
      currentHistory: cur.paymentHistory,
      createdAtMillis: cur.createdAtMillis,
      sessionDateMillis: cur.sessionDateMillis,
      addedAmount: amount,
      paymentMethod: 'CASH',
      note: params.note(a.memberName || a.memberEmail),
      nowMillis: atMillis,
      paymentId: entryId,
    });
    if (ledger) {
      tx.set(doc(ledger, entryId), ledgerFields(cur, mutation.newDepositAmount, {
        kind: 'CREW_CASH',
        method: 'CASH',
        note: params.note(a.memberName || a.memberEmail),
        atMillis,
      }));
    }
    const updates: Record<string, unknown> = {
      depositAmount: mutation.newDepositAmount,
      paymentMethod: mutation.effectiveMethod,
      paymentHistory: mutation.updatedHistory,
      // Tells the Android phone that the Google Sheet is behind, so the sheet cannot undo this payment.
      pendingSync: false,
      syncedToSheet: false,
      updatedAt: serverTimestamp(),
    };
    if (isBookingEditableStatus(cur.status) && mutation.newStatus !== cur.status) {
      updates.status = mutation.newStatus;
    }
    tx.update(bookingRef, updates as UpdateData<DocumentData>);
    tx.update(assignmentRef, { cashHandedOver: true, updatedAt: serverTimestamp() });
    return amount;
  });
}

/** Admin: a member's fee for one order paid or not. */
export async function setCrewAssignmentFeePaid(ownerUid: string, id: string, paid: boolean): Promise<void> {
  await saved(updateDoc(doc(db, 'users', ownerUid, 'assignments', id), { feePaid: paid, updatedAt: serverTimestamp() }));
}

/** Owner: suspend a member at once (the rules block all their access) or turn them back on. */
export async function setStudioMemberActive(memberEmailRaw: string, active: boolean): Promise<void> {
  const user = auth.currentUser;
  if (!user) throw new Error('يجب تسجيل الدخول أولاً');
  const cleanEmail = memberEmailRaw.trim().toLowerCase();
  const ownerEmail = (user.email ?? '').trim().toLowerCase();
  const batch = writeBatch(db);
  batch.update(doc(db, 'users', user.uid, 'members', cleanEmail), { active, updatedAt: serverTimestamp() });
  try {
    const accessSnap = await getDoc(doc(db, 'studio_access', cleanEmail));
    if (accessSnap.exists() && accessSnap.data()?.ownerUid === user.uid) {
      batch.update(doc(db, 'studio_access', cleanEmail), {
        active,
        ownerEmail: ownerEmail.slice(0, 160),
        updatedAt: serverTimestamp(),
      });
    }
  } catch {
    // No pointer doc: the members doc alone decides access
  }
  await batch.commit();
}

export function observeSharedWorkspaceAccess(
  memberEmail: string | null | undefined,
  onData: (access: SharedWorkspaceAccess | null) => void,
  onError?: (err: Error) => void
): Unsubscribe {
  const cleanEmail = (memberEmail ?? '').trim().toLowerCase();
  if (!cleanEmail || !/^[^/\s@]+@[^/\s@]+\.[^/\s@]+$/.test(cleanEmail)) {
    onData(null);
    return () => undefined;
  }
  const ref = doc(db, 'studio_access', cleanEmail);
  return onSnapshot(
    ref,
    (snap) => {
      if (!snap.exists()) {
        onData(null);
        return;
      }
      const d = snap.data();
      const signedInUid = auth.currentUser?.uid ?? '';
      // A suspended member (active = false) is passed on too, so the app can say so.
      if (!d.ownerUid || d.ownerUid === signedInUid) {
        onData(null);
        return;
      }
      onData({
        id: snap.id,
        ownerUid: String(d.ownerUid),
        ownerEmail: String(d.ownerEmail ?? ''),
        memberEmail: String(d.memberEmail ?? cleanEmail),
        studioName: String(d.studioName ?? DEFAULT_STUDIO_NAME),
        role: roleFromStored(d.role),
        active: Boolean(d.active),
        accepted: d.accepted === undefined ? null : Boolean(d.accepted),
      });
    },
    (err) => {
      onData(null);
      onError?.(err);
    }
  );
}

export async function acceptSharedWorkspaceInvite(memberEmail: string): Promise<void> {
  const clean = memberEmail.trim().toLowerCase();
  await updateDoc(doc(db, 'studio_access', clean), {
    accepted: true,
    updatedAt: serverTimestamp(),
  });
}

export async function leaveSharedWorkspace(memberEmail: string, ownerUid: string): Promise<void> {
  const clean = memberEmail.trim().toLowerCase();
  const signedInUid = auth.currentUser?.uid;
  if (ownerUid && ownerUid !== signedInUid) {
    try {
      await deleteDoc(doc(db, 'users', ownerUid, 'members', clean));
    } catch {
      // Ignore if already removed by owner
    }
  }
  try {
    await deleteDoc(doc(db, 'studio_access', clean));
  } catch {
    // Ignore
  }
}

export function observeBookings(
  ownerUid: string,
  onData: (list: Booking[]) => void,
  onError?: (err: Error) => void,
  /** For photographers: the rules only let them list bookings they are assigned to. */
  onlyAssignedToEmail?: string
): Unsubscribe {
  const col = collection(db, 'users', ownerUid, 'bookings');
  const assigned = (onlyAssignedToEmail ?? '').trim().toLowerCase();
  return keepListening(
    (failed) =>
      onSnapshot(
        assigned ? query(col, where('assignedEmails', 'array-contains', assigned)) : col,
        (snap) => {
          const list = snap.docs
            .map((docSnap) => mapBooking(docSnap.id, docSnap.data()))
            .sort((a, b) => a.sessionDateMillis - b.sessionDateMillis);
          onData(list);
        },
        failed
      ),
    onError
  );
}

export async function createBooking(ownerUid: string, draft: Partial<Booking>): Promise<string> {
  const colRef = collection(db, 'users', ownerUid, 'bookings');
  const newRef = doc(colRef);
  const payload = buildCreateBookingPayload(draft, ownerUid, serverTimestamp());
  try {
    await saved(setDoc(newRef, payload));
  } catch (err) {
    if ((err as { code?: string })?.code !== 'permission-denied' || !('assignedEmails' in payload || 'crewNote' in payload)) throw err;
    const { assignedEmails: _dropped, crewFees: _fees, crewNote: _note, ...legacy } = payload;
    await saved(setDoc(newRef, legacy));
  }
  const order = mapBooking(newRef.id, payload);
  if (order.depositAmount > 0 && ledgerKnown) {
    // The order is already saved, so nothing waits for this.
    void setDoc(
      doc(db, 'users', ownerUid, 'payments', `open_${newRef.id}`),
      ledgerFields({ ...order, depositAmount: 0 }, order.depositAmount, { kind: 'OPENING', method: order.paymentMethod, note: '', atMillis: Date.now() })
    ).catch(() => undefined);
  }
  return newRef.id;
}

/** Moves an order on. Only the status is written, so a payment made on another phone meanwhile stays. */
export async function changeBookingStatus(ownerUid: string, bookingId: string, status: BookingStatus): Promise<void> {
  await saved(
    updateDoc(doc(db, 'users', ownerUid, 'bookings', bookingId), {
      status,
      pendingSync: false,
      syncedToSheet: false,
      updatedAt: serverTimestamp(),
    })
  );
}

export const newPaymentId = () =>
  `p_${Array.from(crypto.getRandomValues(new Uint8Array(16)), (n) => n.toString(16).padStart(2, '0')).join('')}`;

/** The same record PaymentLedger writes on Android. The rules let nobody change or delete it afterwards. */
function ledgerFields(order: Booking, after: number, entry: Pick<PaymentEntry, 'kind' | 'method' | 'note' | 'atMillis'>) {
  const before = order.depositAmount;
  return {
    bookingId: order.id,
    receiptNumber: order.receiptNumber.trim().slice(0, 40),
    clientName: order.clientName.trim().slice(0, 100),
    ...entry,
    note: entry.note.trim().slice(0, 200),
    amount: Math.round((after - before) * 100) / 100,
    before,
    after,
    source: 'IPHONE',
    device: /iPhone|iPad|Android|Windows|Macintosh/.exec(navigator.userAgent)?.[0] ?? '',
    byUid: auth.currentUser?.uid ?? '',
    byEmail: (auth.currentUser?.email ?? '').slice(0, 160),
    createdAt: serverTimestamp(),
  };
}

/**
 * Runs a money transaction with the payment ledger next to the orders. A database whose rules do not know
 * the ledger yet refuses the whole step, so it is then done without one: the payment itself always counts.
 */
let ledgerKnown = true;
async function withLedger<T>(ownerUid: string, run: (tx: Transaction, ledger: CollectionReference | null) => Promise<T>): Promise<T> {
  if (ledgerKnown) {
    try {
      return await runTransaction(db, (tx) => run(tx, collection(db, 'users', ownerUid, 'payments')));
    } catch (err) {
      if ((err as { code?: string })?.code !== 'permission-denied') throw err;
    }
  }
  const result = await runTransaction(db, (tx) => run(tx, null));
  ledgerKnown = false;
  return result;
}

/** Every recorded change to what this order's client paid, newest first; empty while there is no ledger. */
export function observePaymentEntries(ownerUid: string, bookingId: string, onData: (list: PaymentEntry[]) => void): Unsubscribe {
  return onSnapshot(
    query(collection(db, 'users', ownerUid, 'payments'), where('bookingId', '==', bookingId)),
    (snap) =>
      onData(
        snap.docs
          .map((d) => ({ ...(d.data() as PaymentEntry), id: d.id }))
          .sort((a, b) => b.atMillis - a.atMillis)
      ),
    () => onData([])
  );
}

/**
 * Saves the editor: only the fields that changed. A typed-over paid amount is saved only if the order still
 * says what the person saw; otherwise nothing is saved and they are asked, so no payment is covered up.
 */
export async function saveEditedBooking(ownerUid: string, before: Booking, after: Booking): Promise<void> {
  const ref = doc(db, 'users', ownerUid, 'bookings', before.id);
  const { paymentHistory: _log, ...updates } = buildEditedFieldsPayload(before, after, serverTimestamp());
  if (!('depositAmount' in updates)) {
    await saved(updateDoc(ref, updates as UpdateData<DocumentData>));
    return;
  }
  requireInternet();
  const { depositAmount, ...others } = updates;
  const wanted = Number(depositAmount) || 0;
  const entryId = newPaymentId();
  const atMillis = Date.now();
  await withLedger(ownerUid, async (tx, ledger) => {
    const snap = await tx.get(ref);
    if (!snap.exists()) throw new StudioError('order-gone', 'Booking not found');
    const live = mapBooking(snap.id, snap.data());
    // Already there: an earlier try whose answer got lost.
    if (Math.abs(live.depositAmount - wanted) < 0.005) {
      tx.update(ref, others as UpdateData<DocumentData>);
      return;
    }
    if (Math.abs(live.depositAmount - before.depositAmount) >= 0.005) {
      throw new StudioError('paid-changed', 'The paid amount changed on another phone', live.depositAmount);
    }
    const paymentHistory = reconcilePaymentHistory({
      history: live.paymentHistory,
      newDeposit: wanted,
      method: after.paymentMethod,
      totalAmount: after.totalAmount,
      nowMillis: atMillis,
    });
    tx.update(ref, { ...others, depositAmount: wanted, paymentHistory } as UpdateData<DocumentData>);
    if (ledger) tx.set(doc(ledger, entryId), ledgerFields(live, wanted, { kind: 'CORRECTION', method: after.paymentMethod, note: '', atMillis }));
  });
}

/**
 * Admin: one member's fee for one order. The rules lock a finished order's fees, but let it be
 * reopened, so there the fee goes in between a reopen and a finish. Both writes are queued
 * together, so they arrive in order and no screen shows the order open.
 */
export async function setCrewFee(ownerUid: string, booking: Booking, memberEmail: string, fee: number): Promise<void> {
  if (booking.status === 'CANCELLED') throw new Error('Cancelled order');
  const ref = doc(db, 'users', ownerUid, 'bookings', booking.id);
  const email = memberEmail.trim().toLowerCase();
  const amount = Math.min(100_000_000, Math.max(0, fee));
  const feePath = new FieldPath('crewFees', email);
  if (booking.status !== 'COMPLETED') {
    await saved(updateDoc(ref, feePath, amount, 'syncedToSheet', false, 'updatedAt', serverTimestamp()));
    return;
  }
  const reopen = updateDoc(ref, { status: 'IN_PROGRESS', updatedAt: serverTimestamp() });
  const finish = updateDoc(ref, feePath, amount, 'status', 'COMPLETED', 'syncedToSheet', false, 'updatedAt', serverTimestamp());
  await saved(Promise.all([reopen, finish]).then(() => undefined));
}

/** Where the client's photos are, and the link to them. Allowed on finished orders too. */
export async function updateBookingDelivery(
  ownerUid: string,
  bookingId: string,
  stage: DeliveryStage,
  galleryLink: string
): Promise<void> {
  await saved(updateDoc(doc(db, 'users', ownerUid, 'bookings', bookingId), {
    deliveryStage: stage,
    galleryLink: galleryLink.trim().slice(0, 500),
    updatedAt: serverTimestamp(),
  }));
}

/**
 * Deletes an order with its follow-ups, all or nothing. The receipt number is remembered too: without it
 * the next Google Sheets sync on the Android phone would bring the order back from its row.
 */
export async function deleteBooking(ownerUid: string, booking: Booking, linkedFollowUpIds: string[], profile: StudioProfile): Promise<void> {
  const batch = writeBatch(db);
  batch.delete(doc(db, 'users', ownerUid, 'bookings', booking.id));
  [...new Set(linkedFollowUpIds)].slice(0, 400).forEach((id) => batch.delete(doc(db, 'users', ownerUid, 'followups', id)));
  const receipt = normalizeReceiptKey(booking.receiptNumber ?? '', normalizeToLatin);
  if (receipt && profile.createdAtMillis > 0) {
    const known = profile.deletedReceiptNumbers;
    batch.update(doc(db, 'users', ownerUid, 'settings', 'studio'), {
      deletedReceiptNumbers: known.length >= 490 ? [...new Set([...known, receipt])].slice(-500) : arrayUnion(receipt),
      updatedAt: serverTimestamp(),
    });
  }
  if (receipt && profile.googleSheetsUrl.trim()) {
    batch.set(doc(db, 'users', ownerUid, 'sheet_outbox', sheetDeletionId(receipt)), {
      receiptNumber: booking.receiptNumber.trim().slice(0, 40),
      clientName: (booking.clientName ?? '').trim().slice(0, 100),
      occasionType: (booking.occasionType ?? '').trim().slice(0, 80),
      sessionDateMillis: Math.max(0, Math.trunc(booking.sessionDateMillis || 0)),
      createdAt: serverTimestamp(),
    });
  }
  await saved(batch.commit());
}

export async function recordBookingPayment(params: {
  ownerUid: string;
  bookingId: string;
  addedAmount: number;
  paymentMethod: PaymentMethod;
  note?: string;
  /** The same for every try of one payment, so a try whose answer got lost is not recorded again. */
  atMillis: number;
  paymentId: string;
}): Promise<void> {
  requireInternet();
  const ref = doc(db, 'users', params.ownerUid, 'bookings', params.bookingId);
  await withLedger(params.ownerUid, async (tx, ledger) => {
    const snap = await tx.get(ref);
    if (!snap.exists()) throw new StudioError('order-gone', 'Booking not found');
    const cur = mapBooking(snap.id, snap.data());
    const entryRef = ledger && doc(ledger, params.paymentId);
    if (hasPayment(cur.paymentHistory, params.paymentId, params.atMillis)) return;
    if (entryRef && (await tx.get(entryRef)).exists()) return;
    const mutation = applyPaymentDelta({
      currentDeposit: cur.depositAmount,
      totalAmount: cur.totalAmount,
      currentStatus: cur.status,
      currentPaymentMethod: cur.paymentMethod,
      currentHistory: cur.paymentHistory,
      createdAtMillis: cur.createdAtMillis,
      sessionDateMillis: cur.sessionDateMillis,
      addedAmount: params.addedAmount,
      paymentMethod: params.paymentMethod,
      note: params.note,
      nowMillis: params.atMillis,
      paymentId: params.paymentId,
    });
    if (entryRef) {
      tx.set(entryRef, ledgerFields(cur, mutation.newDepositAmount, {
        kind: 'PAYMENT',
        method: mutation.effectiveMethod,
        note: params.note ?? '',
        atMillis: params.atMillis,
      }));
    }
    const updates: Record<string, unknown> = {
      depositAmount: mutation.newDepositAmount,
      paymentMethod: mutation.effectiveMethod,
      paymentHistory: mutation.updatedHistory,
      // Tells the Android phone that the Google Sheet is behind, so the sheet cannot undo this payment.
      pendingSync: false,
      syncedToSheet: false,
      updatedAt: serverTimestamp(),
    };
    // Only transition status on active (Action 1) bookings; COMPLETED (Action 2) forbids changing status to COMPLETED/etc. unless already in Action 2 keys
    if (isBookingEditableStatus(cur.status) && mutation.newStatus !== cur.status) {
      updates.status = mutation.newStatus;
    }
    tx.update(ref, updates as UpdateData<DocumentData>);
  });
}

function nextVenueSession(
  existing: LocationSession | undefined,
  deviceId: string,
  memberName: string,
  now: number
): { session: LocationSession; checkedIn: boolean } {
  if (existing && existing.isOnSite) {
    const segStart = existing.segmentStartMillis > 0 ? existing.segmentStartMillis : existing.checkInMillis;
    const segMinutes = segStart > 0 ? Math.max(1, Math.round((now - segStart) / 60_000)) : 0;
    return {
      checkedIn: false,
      session: {
        ...existing,
        memberName: memberName.trim().slice(0, 80) || existing.memberName,
        checkOutMillis: now,
        totalMinutes: Math.max(0, (existing.totalMinutes || 0) + segMinutes),
        isOnSite: false,
        segmentStartMillis: 0,
        lastUpdatedMillis: now,
      },
    };
  }
  return {
    checkedIn: true,
    session: {
      deviceId: deviceId.trim().slice(0, 64),
      memberName: memberName.trim().slice(0, 80) || 'مصور',
      checkInMillis: existing?.checkInMillis && existing.checkInMillis > 0 ? existing.checkInMillis : now,
      checkOutMillis: 0,
      totalMinutes: existing?.totalMinutes ?? 0,
      isOnSite: true,
      segmentStartMillis: now,
      lastUpdatedMillis: now,
    },
  };
}

export async function toggleVenueCheckInOut(params: {
  ownerUid: string;
  bookingId: string;
  deviceId: string;
  memberName: string;
  /** Photographers may only write their check-in; the booking status stays as it is. */
  canChangeStatus?: boolean;
  /**
   * A team member cannot read the booking (it holds the client's price): their session is read
   * from their own copy of the order and written to both, the booking with a blind field update.
   */
  memberAssignmentId?: string;
}): Promise<boolean> {
  const ref = doc(db, 'users', params.ownerUid, 'bookings', params.bookingId);
  const memberKey = sanitizeMemberKey(params.deviceId);

  if (params.memberAssignmentId) {
    const assignmentRef = doc(db, 'users', params.ownerUid, 'assignments', params.memberAssignmentId);
    const snap = await getDoc(assignmentRef);
    if (!snap.exists()) throw new Error('Order not found');
    const current = mapAssignment(snap.id, snap.data()).locationSessions[memberKey];
    const { session, checkedIn } = nextVenueSession(current, params.deviceId, params.memberName, Date.now());
    const clean = sanitizeLocationSessionsForFirestore({ [memberKey]: session })[memberKey];
    const batch = writeBatch(db);
    batch.update(ref, { [`locationSessions.${memberKey}`]: clean, updatedAt: serverTimestamp() } as UpdateData<DocumentData>);
    batch.update(assignmentRef, { [`locationSessions.${memberKey}`]: clean, updatedAt: serverTimestamp() } as UpdateData<DocumentData>);
    await batch.commit();
    return checkedIn;
  }

  requireInternet();
  let checkedInNow = false;
  await runTransaction(db, async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists()) throw new StudioError('order-gone', 'Booking not found');
    const cur = mapBooking(snap.id, snap.data());
    const sessions = { ...cur.locationSessions };
    const { session, checkedIn } = nextVenueSession(sessions[memberKey], params.deviceId, params.memberName, Date.now());
    sessions[memberKey] = session;
    checkedInNow = checkedIn;

    const updates: Record<string, unknown> = {
      locationSessions: sanitizeLocationSessionsForFirestore(sessions),
      updatedAt: serverTimestamp(),
    };
    if (params.canChangeStatus !== false && checkedInNow && (cur.status === 'PENDING' || cur.status === 'CONFIRMED')) {
      updates.status = 'IN_PROGRESS';
    }
    tx.update(ref, updates as UpdateData<DocumentData>);
  });

  return checkedInNow;
}

export function observeFollowUps(
  ownerUid: string,
  onData: (list: FollowUpTask[]) => void,
  onError?: (err: Error) => void
): Unsubscribe {
  return keepListening(
    (failed) =>
      onSnapshot(
        collection(db, 'users', ownerUid, 'followups'),
        (snap) => {
          const list: FollowUpTask[] = snap.docs
            .map((docSnap) => {
              const d = docSnap.data();
              return {
                id: docSnap.id,
                userId: String(d.userId ?? ownerUid),
                bookingId: String(d.bookingId ?? ''),
                clientName: String(d.clientName ?? ''),
                clientPhone: String(d.clientPhone ?? ''),
                dueDateMillis: Number(d.dueDateMillis ?? 0) || 0,
                stage: (String(d.stage ?? 'BEFORE_EVENT').toUpperCase() as FollowUpTask['stage']) || 'BEFORE_EVENT',
                priority: (String(d.priority ?? 'MEDIUM').toUpperCase() as FollowUpTask['priority']) || 'MEDIUM',
                done: Boolean(d.done),
                note: String(d.note ?? ''),
                createdAtMillis: toMillis(d.createdAt),
                updatedAtMillis: toMillis(d.updatedAt),
              };
            })
            .sort((a, b) => Number(a.done) - Number(b.done) || a.dueDateMillis - b.dueDateMillis);
          onData(list);
        },
        failed
      ),
    onError
  );
}

export async function saveFollowUp(ownerUid: string, task: Partial<FollowUpTask>): Promise<void> {
  const payload = {
    bookingId: (task.bookingId ?? '').trim().slice(0, 128),
    clientName: (task.clientName?.trim() || 'متابعة').slice(0, 100),
    clientPhone: (task.clientPhone?.trim() || '').slice(0, 30),
    dueDateMillis: Math.max(0, Math.trunc(task.dueDateMillis || Date.now())),
    stage: task.stage ?? 'BEFORE_EVENT',
    priority: task.priority ?? 'MEDIUM',
    done: Boolean(task.done),
    note: (task.note?.trim() || '').slice(0, 500),
    updatedAt: serverTimestamp(),
  };
  if (task.id) {
    await saved(updateDoc(doc(db, 'users', ownerUid, 'followups', task.id), payload));
  } else {
    const newRef = doc(collection(db, 'users', ownerUid, 'followups'));
    await saved(setDoc(newRef, {
      ...payload,
      userId: ownerUid,
      createdAt: serverTimestamp(),
    }));
  }
}

export async function toggleFollowUpDone(ownerUid: string, taskId: string, done: boolean): Promise<void> {
  await saved(updateDoc(doc(db, 'users', ownerUid, 'followups', taskId), {
    done,
    updatedAt: serverTimestamp(),
  }));
}

export async function deleteFollowUp(ownerUid: string, taskId: string): Promise<void> {
  await saved(deleteDoc(doc(db, 'users', ownerUid, 'followups', taskId)));
}

export function observePackages(
  ownerUid: string,
  onData: (list: StudioPackage[]) => void,
  onError?: (err: Error) => void
): Unsubscribe {
  return keepListening(
    (failed) =>
      onSnapshot(
        collection(db, 'users', ownerUid, 'packages'),
        (snap) => {
          const list: StudioPackage[] = snap.docs
            .map((docSnap) => {
              const d = docSnap.data();
              return {
                id: docSnap.id,
                userId: String(d.userId ?? ownerUid),
                name: String(d.name ?? ''),
                category: String(d.category ?? ''),
                price: Number(d.price ?? 0) || 0,
                defaultPrintCost: Number(d.defaultPrintCost ?? 0) || 0,
                deliveryDays: Number(d.deliveryDays ?? 14) || 0,
                durationHours: Number(d.durationHours ?? 2) || 0,
                deliverables: String(d.deliverables ?? ''),
                createdAtMillis: toMillis(d.createdAt),
                updatedAtMillis: toMillis(d.updatedAt),
              };
            })
            .sort((a, b) => a.price - b.price);
          onData(list);
        },
        failed
      ),
    onError
  );
}

export async function savePackage(ownerUid: string, pkg: Partial<StudioPackage>): Promise<void> {
  const payload = {
    name: (pkg.name?.trim() || 'باقة تصوير').slice(0, 100),
    category: (pkg.category?.trim() || '').slice(0, 60),
    price: Math.min(100_000_000, Math.max(0, Number(pkg.price) || 0)),
    defaultPrintCost: Math.min(100_000_000, Math.max(0, Number(pkg.defaultPrintCost) || 0)),
    deliveryDays: Math.min(365, Math.max(0, Math.trunc(Number(pkg.deliveryDays ?? 14) || 0))),
    durationHours: Math.min(720, Math.max(0, Number(pkg.durationHours ?? 2) || 0)),
    deliverables: (pkg.deliverables?.trim() || '').slice(0, 500),
    updatedAt: serverTimestamp(),
  };
  if (pkg.id) {
    await saved(updateDoc(doc(db, 'users', ownerUid, 'packages', pkg.id), payload));
  } else {
    const newRef = doc(collection(db, 'users', ownerUid, 'packages'));
    await saved(setDoc(newRef, {
      ...payload,
      userId: ownerUid,
      createdAt: serverTimestamp(),
    }));
  }
}

export async function deletePackage(ownerUid: string, packageId: string): Promise<void> {
  await saved(deleteDoc(doc(db, 'users', ownerUid, 'packages', packageId)));
}

export function observeExpenses(
  ownerUid: string,
  onData: (list: StudioExpense[]) => void,
  onError?: (err: Error) => void
): Unsubscribe {
  return keepListening(
    (failed) =>
      onSnapshot(
        collection(db, 'users', ownerUid, 'expenses'),
        (snap) => {
          const list: StudioExpense[] = snap.docs
            .map((docSnap) => {
              const d = docSnap.data();
              return {
                id: docSnap.id,
                userId: String(d.userId ?? ownerUid),
                title: String(d.title ?? ''),
                category: (String(d.category ?? 'OTHER').toUpperCase() as StudioExpense['category']) || 'OTHER',
                amount: Number(d.amount ?? 0) || 0,
                dateMillis: Number(d.dateMillis ?? 0) || 0,
                note: String(d.note ?? ''),
                createdAtMillis: toMillis(d.createdAt),
                updatedAtMillis: toMillis(d.updatedAt),
              };
            })
            .sort((a, b) => b.dateMillis - a.dateMillis);
          onData(list);
        },
        failed
      ),
    onError
  );
}

export async function saveExpense(ownerUid: string, expense: Partial<StudioExpense>): Promise<void> {
  const payload = {
    title: (expense.title?.trim() || 'مصروف').slice(0, 160),
    category: expense.category ?? 'OTHER',
    amount: Math.min(100_000_000, Math.max(0, Number(expense.amount) || 0)),
    dateMillis: Math.max(0, Math.trunc(expense.dateMillis || Date.now())),
    note: (expense.note?.trim() || '').slice(0, 1000),
    updatedAt: serverTimestamp(),
  };
  if (expense.id) {
    await saved(updateDoc(doc(db, 'users', ownerUid, 'expenses', expense.id), payload));
  } else {
    const newRef = doc(collection(db, 'users', ownerUid, 'expenses'));
    await saved(setDoc(newRef, {
      ...payload,
      userId: ownerUid,
      createdAt: serverTimestamp(),
    }));
  }
}

export async function deleteExpense(ownerUid: string, expenseId: string): Promise<void> {
  await saved(deleteDoc(doc(db, 'users', ownerUid, 'expenses', expenseId)));
}

/** Keeps campaign reports with the expenses, one for each campaign and month. [known] are the ids already there. */
export async function saveAdRecords(ownerUid: string, records: AdRecord[], known: ReadonlySet<string>): Promise<void> {
  for (let i = 0; i < records.length; i += 400) {
    const batch = writeBatch(db);
    for (const record of records.slice(i, i + 400)) {
      const { id, ...fields } = adExpense(record);
      const ref = doc(db, 'users', ownerUid, 'expenses', id);
      const payload = { ...fields, updatedAt: serverTimestamp() };
      if (known.has(id)) batch.update(ref, payload);
      else batch.set(ref, { ...payload, userId: ownerUid, createdAt: serverTimestamp() });
    }
    await saved(batch.commit());
  }
}

/**
 * Where the clients came from. [fromServer] is false while only this phone's own copy is known.
 * The database refuses this list until its rules know it; then [onRefused] is told once and nothing is asked again.
 */
export function observeOrderSources(ownerUid: string, onData: (list: OrderSource[], fromServer: boolean) => void, onRefused: () => void): Unsubscribe {
  return keepListening((failed) =>
    onSnapshot(
      collection(db, 'users', ownerUid, 'order_sources'),
      { includeMetadataChanges: true },
      (snap) => {
        const list = snap.docs.map((d) => {
          const data = d.data({ serverTimestamps: 'estimate' });
          return readOrderSource(d.id, { ...data, updatedAtMillis: toMillis(data.updatedAt) });
        });
        onData(list.filter((s): s is OrderSource => s !== null), !snap.metadata.fromCache);
      },
      (err) => (err.code === 'permission-denied' ? onRefused() : failed(err))
    )
  );
}

/** An empty kind takes the answer away. The rules accept exactly these four fields. */
export async function saveOrderSource(ownerUid: string, source: WaitingSource): Promise<void> {
  const ref = doc(db, 'users', ownerUid, 'order_sources', source.bookingId);
  if (source.kind === '') await deleteDoc(ref);
  else await setDoc(ref, { userId: ownerUid, kind: source.kind, campaign: source.campaign, updatedAt: serverTimestamp() });
}

export function defaultStudioProfile(ownerUid: string): StudioProfile {
  return {
    id: 'studio',
    userId: ownerUid,
    studioName: DEFAULT_STUDIO_NAME,
    studioEnglishName: DEFAULT_STUDIO_ENGLISH_NAME,
    studioPhone: DEFAULT_STUDIO_PHONE_1,
    studioPhone2: DEFAULT_STUDIO_PHONE_2,
    studioAddress: '',
    qrUrl: DEFAULT_STUDIO_QR_URL,
    googleSheetsUrl: '',
    deletedReceiptNumbers: [],
    receiptTheme: 'CLASSIC',
    currency: 'ج.م',
    receiptTerms: DEFAULT_RECEIPT_TERMS,
    defaultReminderMinutes: 1440,
    createdAtMillis: 0,
    updatedAtMillis: 0,
  };
}

export function observeStudioProfile(
  ownerUid: string,
  onData: (profile: StudioProfile) => void,
  onError?: (err: Error) => void
): Unsubscribe {
  return keepListening(
    (failed) =>
      onSnapshot(
        doc(db, 'users', ownerUid, 'settings', 'studio'),
        (snap) => {
          if (!snap.exists()) {
            onData(defaultStudioProfile(ownerUid));
            return;
          }
          const d = snap.data();
          onData({
            id: snap.id,
            userId: String(d.userId ?? ownerUid),
            studioName: String(d.studioName ?? DEFAULT_STUDIO_NAME) || DEFAULT_STUDIO_NAME,
            studioEnglishName: String(d.studioEnglishName ?? DEFAULT_STUDIO_ENGLISH_NAME),
            studioPhone: String(d.studioPhone ?? DEFAULT_STUDIO_PHONE_1),
            studioPhone2: String(d.studioPhone2 ?? ''),
            studioAddress: String(d.studioAddress ?? ''),
            qrUrl: String(d.qrUrl ?? DEFAULT_STUDIO_QR_URL),
            googleSheetsUrl: String(d.googleSheetsUrl ?? ''),
            deletedReceiptNumbers: Array.isArray(d.deletedReceiptNumbers) ? d.deletedReceiptNumbers.map(String) : [],
            receiptTheme: d.receiptTheme === 'EDITORIAL' ? 'EDITORIAL' : 'CLASSIC',
            currency: String(d.currency ?? 'ج.م') || 'ج.م',
            receiptTerms: String(d.receiptTerms ?? DEFAULT_RECEIPT_TERMS),
            defaultReminderMinutes: Number(d.defaultReminderMinutes ?? 1440) || 0,
            createdAtMillis: toMillis(d.createdAt),
            updatedAtMillis: toMillis(d.updatedAt),
          });
        },
        failed
      ),
    onError
  );
}

function studioProfileFields(profile: StudioProfile): Record<string, unknown> {
  return {
    studioName: (profile.studioName.trim() || DEFAULT_STUDIO_NAME).slice(0, 100),
    studioEnglishName: profile.studioEnglishName.trim().slice(0, 100),
    studioPhone: profile.studioPhone.trim().slice(0, 30),
    studioPhone2: profile.studioPhone2.trim().slice(0, 30),
    studioAddress: profile.studioAddress.trim().slice(0, 200),
    qrUrl: profile.qrUrl.trim().slice(0, 300),
    receiptTheme: profile.receiptTheme === 'EDITORIAL' ? 'EDITORIAL' : 'CLASSIC',
    currency: (profile.currency.trim() || 'ج.م').slice(0, 15),
    receiptTerms: profile.receiptTerms.trim().slice(0, 1000),
    defaultReminderMinutes: Number.isFinite(profile.defaultReminderMinutes)
      ? Math.min(43_200, Math.max(0, Math.trunc(profile.defaultReminderMinutes)))
      : 1440,
  };
}

/** Saves what the person changed on this screen, and leaves the rest as another phone may have set it. */
export async function saveStudioProfile(ownerUid: string, before: StudioProfile, profile: StudioProfile): Promise<void> {
  const ref = doc(db, 'users', ownerUid, 'settings', 'studio');
  const existing = await getDoc(ref);
  const fields = studioProfileFields(profile);
  if (existing.exists()) {
    const old = studioProfileFields(before);
    const changed = Object.fromEntries(Object.entries(fields).filter(([key, value]) => value !== old[key]));
    if (Object.keys(changed).length === 0) return;
    const baseUpdates = { ...changed, updatedAt: serverTimestamp() };
    await saved(updateDoc(ref, baseUpdates as UpdateData<DocumentData>));
  } else {
    await saved(setDoc(ref, {
      ...fields,
      updatedAt: serverTimestamp(),
      userId: ownerUid,
      googleSheetsUrl: profile.googleSheetsUrl.trim().slice(0, 500),
      deletedReceiptNumbers: profile.deletedReceiptNumbers.slice(0, 500),
      createdAt: serverTimestamp(),
    } as WithFieldValue<DocumentData>));
  }
}

export function observeStudioMembers(
  ownerUid: string,
  onData: (members: StudioMember[]) => void,
  /** Managers read the team list to assign photographers to bookings. */
  readableByMember = false
): Unsubscribe {
  if (auth.currentUser?.uid !== ownerUid && !readableByMember) {
    onData([]);
    return () => undefined;
  }
  return onSnapshot(
    collection(db, 'users', ownerUid, 'members'),
    (snap) => {
      const members: StudioMember[] = snap.docs
        .map((docSnap) => {
          const d = docSnap.data();
          return {
            id: docSnap.id,
            ownerUid: String(d.ownerUid ?? ownerUid),
            ownerEmail: String(d.ownerEmail ?? ''),
            memberEmail: String(d.memberEmail ?? docSnap.id),
            label: String(d.label ?? ''),
            role: roleFromStored(d.role),
            active: Boolean(d.active),
            createdAtMillis: toMillis(d.createdAt),
            updatedAtMillis: toMillis(d.updatedAt),
          };
        })
        .sort((a, b) => a.memberEmail.localeCompare(b.memberEmail));
      onData(members);
    },
    () => onData([])
  );
}

export async function grantStudioMemberAccess(
  memberEmailRaw: string,
  label: string,
  studioName: string
): Promise<MemberRole> {
  const user = auth.currentUser;
  if (!user) throw new Error('يجب تسجيل الدخول أولاً');
  const cleanEmail = memberEmailRaw.trim().toLowerCase();
  if (!/^[^/\s@]+@[^/\s@]+\.[^/\s@]+$/.test(cleanEmail)) {
    throw new Error('يرجى إدخال بريد Gmail صحيح');
  }
  const ownerEmail = (user.email ?? '').trim().toLowerCase();
  if (cleanEmail === ownerEmail) {
    throw new Error('هذا هو حسابك الحالي بالفعل');
  }
  const ownerUid = user.uid;
  const memberRef = doc(db, 'users', ownerUid, 'members', cleanEmail);
  const accessRef = doc(db, 'studio_access', cleanEmail);

  const [existingMember, existingAccess] = await Promise.all([
    getDoc(memberRef).catch(() => null),
    getDoc(accessRef).catch(() => null),
  ]);

  const existingMemberCreatedAt = existingMember?.exists() ? existingMember.data()?.createdAt : null;
  const existingAccessCreatedAt =
    existingAccess?.exists() && existingAccess.data()?.ownerUid === ownerUid
      ? existingAccess.data()?.createdAt
      : null;
  // The button says "as photographer", so re-adding someone never brings back a wider role.
  const role: MemberRole = 'PHOTOGRAPHER';

  const writeGrant = async (grantRole: MemberRole) => {
    const batch = writeBatch(db);
    batch.set(memberRef, {
      ownerUid,
      ownerEmail: ownerEmail.slice(0, 160),
      memberEmail: cleanEmail,
      label: label.trim().slice(0, 80),
      role: grantRole,
      active: true,
      createdAt: existingMemberCreatedAt ?? serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    batch.set(accessRef, {
      ownerUid,
      ownerEmail: ownerEmail.slice(0, 160),
      memberEmail: cleanEmail,
      studioName: (studioName.trim() || DEFAULT_STUDIO_NAME).slice(0, 100),
      role: grantRole,
      active: true,
      createdAt: existingAccessCreatedAt ?? serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    await batch.commit();
  };
  await writeGrant(role);
  return role;
}

/** Owner only: change what a team member can see and do, on both of their access docs. */
export async function updateStudioMemberRole(memberEmailRaw: string, role: MemberRole): Promise<void> {
  const user = auth.currentUser;
  if (!user) throw new Error('يجب تسجيل الدخول أولاً');
  const cleanEmail = memberEmailRaw.trim().toLowerCase();
  const ownerEmail = (user.email ?? '').trim().toLowerCase();
  const batch = writeBatch(db);
  batch.update(doc(db, 'users', user.uid, 'members', cleanEmail), {
    role,
    updatedAt: serverTimestamp(),
  });
  batch.update(doc(db, 'studio_access', cleanEmail), {
    role,
    ownerEmail: ownerEmail.slice(0, 160),
    updatedAt: serverTimestamp(),
  });
  await batch.commit();
}

export async function revokeStudioMemberAccess(memberEmailRaw: string): Promise<void> {
  const user = auth.currentUser;
  if (!user) throw new Error('يجب تسجيل الدخول أولاً');
  const cleanEmail = memberEmailRaw.trim().toLowerCase();
  const newToken = Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, '0')).join('');
  // The member and the join token go together or not at all, so a removed member cannot re-join with the old Team Link Code.
  await runTransaction(db, async (tx) => {
    const hidden = await tx.get(doc(db, 'users', user.uid, 'settings', 'private'));
    const holder = hidden.exists() ? hidden : await tx.get(doc(db, 'users', user.uid, 'settings', 'studio'));
    // No studio profile yet means there is no token to change.
    if (holder.exists()) tx.update(holder.ref, { teamLinkToken: newToken, updatedAt: serverTimestamp() });
    tx.delete(doc(db, 'users', user.uid, 'members', cleanEmail));
  });
  try {
    const accessSnap = await getDoc(doc(db, 'studio_access', cleanEmail));
    if (accessSnap.exists() && accessSnap.data()?.ownerUid === user.uid) {
      await deleteDoc(doc(db, 'studio_access', cleanEmail));
    }
  } catch {
    // Ignore if already absent
  }
}

export function observeConnectedDevices(
  ownerUid: string,
  onData: (devices: ConnectedDevice[]) => void,
  onError?: (err: Error) => void
): Unsubscribe {
  return onSnapshot(
    collection(db, 'users', ownerUid, 'devices'),
    (snap) => {
      const devices: ConnectedDevice[] = snap.docs
        .map((docSnap) => {
          const d = docSnap.data();
          return {
            id: docSnap.id,
            deviceId: String(d.deviceId ?? docSnap.id),
            deviceName: String(d.deviceName ?? ''),
            memberName: String(d.memberName ?? ''),
            userEmail: String(d.userEmail ?? ''),
            appVersionName: String(d.appVersionName ?? ''),
            appVersionCode: Number(d.appVersionCode ?? 1) || 1,
            lastSyncedAtMillis: Number(d.lastSyncedAtMillis ?? 0) || 0,
            lastSeenAtMillis: Number(d.lastSeenAtMillis ?? 0) || 0,
            autoTrackingEnabled: d.autoTrackingEnabled === undefined ? true : Boolean(d.autoTrackingEnabled),
            updatedAtMillis: toMillis(d.updatedAt),
          };
        })
        .sort((a, b) => effectiveDeviceSeenMillis(b) - effectiveDeviceSeenMillis(a));
      onData(devices);
    },
    (err) => {
      onError?.(err);
    }
  );
}

export async function upsertDeviceHeartbeat(params: {
  ownerUid: string;
  deviceId: string;
  deviceName: string;
  memberName: string;
}): Promise<void> {
  const user = auth.currentUser;
  if (!user || !params.deviceId) return;
  const now = Date.now();
  const payload = buildConnectedDevicePayload({
    deviceId: params.deviceId,
    deviceName: params.deviceName,
    memberName: params.memberName,
    userEmail: user.email ?? '',
    appVersionName: 'iOS PWA 1.0',
    appVersionCode: 1,
    lastSyncedAtMillis: now,
    lastSeenAtMillis: now,
    autoTrackingEnabled: true,
    updatedAtToken: serverTimestamp(),
  });
  await setDoc(doc(db, 'users', params.ownerUid, 'devices', params.deviceId), payload as WithFieldValue<DocumentData>);
}

export async function removeConnectedDevice(ownerUid: string, deviceId: string): Promise<void> {
  await saved(deleteDoc(doc(db, 'users', ownerUid, 'devices', deviceId)));
}

export function observeWorkspaceSyncState(
  ownerUid: string,
  onData: (state: WorkspaceSyncState | null) => void
): Unsubscribe {
  return onSnapshot(
    doc(db, 'users', ownerUid, 'sync_state', 'live'),
    (snap) => {
      if (!snap.exists()) {
        onData(null);
        return;
      }
      const d = snap.data();
      onData({
        syncNonce: Number(d.syncNonce ?? 0) || 0,
        triggeredByDeviceId: String(d.triggeredByDeviceId ?? ''),
        triggeredByDeviceName: String(d.triggeredByDeviceName ?? ''),
        lastSyncAtMillis: Number(d.lastSyncAtMillis ?? 0) || 0,
        latestAppVersionCode: Number(d.latestAppVersionCode ?? 0) || 0,
        latestAppVersionName: String(d.latestAppVersionName ?? ''),
        latestApkUrl: String(d.latestApkUrl ?? ''),
        updateNotes: String(d.updateNotes ?? ''),
        updatedAtMillis: toMillis(d.updatedAt),
      });
    },
    () => onData(null)
  );
}

export type StudioOwnership = 'CHECKING' | 'OWNER' | 'NOT_OWNER';
const OWNER_KEY_PREFIX = 'farouk_studio_owner_';

export function isKnownStudioOwner(uid: string): boolean {
  try {
    return Boolean(uid) && localStorage.getItem(OWNER_KEY_PREFIX + uid) === '1';
  } catch {
    return false;
  }
}

/**
 * The studio's admin is the account whose own studio holds bookings. Anyone else who signs in
 * gets the photographer app. This only picks the screen: the rules guard the data.
 */
export function observeStudioOwnership(uid: string, onData: (o: StudioOwnership) => void): Unsubscribe {
  if (!uid) {
    onData('NOT_OWNER');
    return () => undefined;
  }
  if (isKnownStudioOwner(uid)) {
    onData('OWNER');
    return () => undefined;
  }
  let decided = false;
  const timer = setTimeout(() => {
    if (!decided) onData('NOT_OWNER');
  }, 10_000);
  const unsub = onSnapshot(
    query(collection(db, 'users', uid, 'bookings'), limit(1)),
    { includeMetadataChanges: true },
    (snap) => {
      if (!snap.empty) {
        decided = true;
        try {
          localStorage.setItem(OWNER_KEY_PREFIX + uid, '1');
        } catch {
          /* private mode */
        }
        onData('OWNER');
      } else if (!snap.metadata.fromCache) {
        decided = true;
        onData('NOT_OWNER');
      }
    },
    () => {
      decided = true;
      onData('NOT_OWNER');
    }
  );
  return () => {
    clearTimeout(timer);
    unsub();
  };
}
