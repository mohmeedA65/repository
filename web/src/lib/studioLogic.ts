import type {
  AppLanguage,
  Booking,
  BookingStatus,
  ClientProfileSummary,
  ConnectedDevice,
  DeviceLivePresenceStatus,
  DeviceVenuePresenceState,
  ExpenseCategory,
  FollowUpPriority,
  FollowUpStage,
  LocationSession,
  PaymentMethod,
  PaymentRecord,
  PaymentStatus,
  ReceiptExtra,
  ReceiptFinancials,
} from '../types/studio';

export const DEFAULT_STUDIO_NAME = 'استوديو فاروق';
export const DEFAULT_STUDIO_ENGLISH_NAME = 'Photography';
export const DEFAULT_STUDIO_PHONE_1 = '01113162053';
export const DEFAULT_STUDIO_PHONE_2 = '01096783469';
export const DEFAULT_STUDIO_QR_URL = 'https://www.facebook.com/profile.php?id=100071674834703';
export const DEFAULT_RECEIPT_TERMS =
  'لا يتم تأكيد الحجز إلا بدفع العربون.\n' +
  'العربون غير قابل للاسترجاع نهائيًا.\n' +
  'يُدفع المبلغ المتبقي بالكامل بعد انتهاء التصوير مباشرة.\n' +
  'أي تأخير سيتم احتساب 500 ج غرامة تأخير للساعة الواحده.';

export const ONLINE_THRESHOLD_MILLIS = 90_000;
export const DEFAULT_CONFLICT_WINDOW_MILLIS = 2 * 60 * 60 * 1000;

export function normalizeToLatin(raw: string): string {
  if (!raw) return raw;
  let out = '';
  for (let i = 0; i < raw.length; i += 1) {
    const ch = raw[i];
    const code = ch.charCodeAt(0);
    if (code >= 0x0660 && code <= 0x0669) {
      out += String.fromCharCode(0x0030 + (code - 0x0660));
    } else if (code >= 0x06f0 && code <= 0x06f9) {
      out += String.fromCharCode(0x0030 + (code - 0x06f0));
    } else if (ch === '٫') {
      out += '.';
    } else if (ch === '٬' || ch === '،') {
      out += ',';
    } else {
      out += ch;
    }
  }
  return out;
}

export function parseNumberOrZero(raw: unknown): number {
  if (raw === null || raw === undefined) return 0;
  if (typeof raw === 'number') {
    return Number.isFinite(raw) && raw > 0 ? raw : 0;
  }
  const cleaned = normalizeToLatin(String(raw)).replace(/,/g, '');
  const match = /-?\d+(?:\.\d+)?/.exec(cleaned);
  if (!match) return 0;
  const parsed = Number(match[0]);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : 0;
}

const DIACRITICS_REGEX = /[\u064B-\u065F\u0670\u0640]/g;

/** A line break between the fields: a query never holds one, so it can't match across two of them. */
export const searchWords = (fields: Array<string | undefined>) => fields.map((f) => normalizeArabicSearch(f)).join('\n');

/** Everything a booking can be found by. The Android app looks in the same fields (BookingSearchIndex). */
export const bookingSearchWords = (b: Booking) =>
  searchWords([b.clientName, b.clientPhone, b.clientPhone2, b.receiptNumber, b.packageName, b.occasionType, b.location, b.photographerName]);

export function normalizeArabicSearch(raw: string | null | undefined): string {
  if (!raw || !raw.trim()) return '';
  const latin = normalizeToLatin(raw);
  const noDiacritics = latin.replace(DIACRITICS_REGEX, '');
  let unified = '';
  for (let i = 0; i < noDiacritics.length; i += 1) {
    const ch = noDiacritics[i];
    switch (ch) {
      case 'أ':
      case 'إ':
      case 'آ':
      case 'ٱ':
        unified += 'ا';
        break;
      case 'ة':
        unified += 'ه';
        break;
      case 'ى':
      case 'ئ':
        unified += 'ي';
        break;
      case 'ؤ':
        unified += 'و';
        break;
      default:
        unified += ch;
        break;
    }
  }
  return unified.trim().replace(/\s+/g, ' ').toLowerCase();
}

export function containsArabicQuery(haystack: string | null | undefined, normalizedQuery: string): boolean {
  if (!normalizedQuery) return true;
  if (!haystack) return false;
  return normalizeArabicSearch(haystack).includes(normalizedQuery);
}

const BIDI_INVISIBLE_REGEX = /[\u200B-\u200F\u202A-\u202E\u2066-\u2069\uFEFF]/g;
const MULTI_PHONE_SPLIT_REGEX = /(?:\s*[/\\|,،;\n\r]+\s*|\s+-\s+)/;
const INVALID_PHONE_TOKENS = new Set([
  '#error!',
  '#n/a',
  '#ref!',
  '#value!',
  '#name?',
  '#div/0!',
  'nan',
  'null',
  'undefined',
  '-',
  '--',
  'لا يوجد',
  'لايوجد',
]);

export function cleanSinglePhone(raw: string): string {
  const noBidi = raw.replace(BIDI_INVISIBLE_REGEX, '');
  const cleaned = normalizeToLatin(noBidi).trim();
  if (!cleaned) return '';
  if (INVALID_PHONE_TOKENS.has(cleaned.toLowerCase()) || cleaned.startsWith('#')) return '';
  const hasPlus = cleaned.startsWith('+');
  const digits = cleaned.replace(/\D/g, '');
  if (digits.length < 6) return '';
  if (
    !hasPlus &&
    digits.length === 10 &&
    (digits.startsWith('10') || digits.startsWith('11') || digits.startsWith('12') || digits.startsWith('15'))
  ) {
    return `0${digits}`;
  }
  return hasPlus ? `+${digits}` : digits;
}

export function phoneComparisonKey(phone: string): string {
  const digits = normalizeToLatin(phone).replace(/\D/g, '');
  const noIntlZero = digits.startsWith('00') ? digits.slice(2) : digits;
  const localEgypt =
    noIntlZero.startsWith('20') && noIntlZero.length === 12
      ? `0${noIntlZero.slice(2)}`
      : noIntlZero;
  return localEgypt.length >= 10 ? localEgypt.slice(-10) : localEgypt;
}

export function extractPhones(phone1: string, phone2 = ''): string[] {
  const candidates = [phone1, phone2]
    .flatMap((raw) => {
      const noBidi = raw.replace(BIDI_INVISIBLE_REGEX, '');
      return noBidi.trim() ? noBidi.split(MULTI_PHONE_SPLIT_REGEX) : [];
    })
    .map((part) => cleanSinglePhone(part))
    .filter(Boolean);

  const seen = new Set<string>();
  const result: string[] = [];
  for (const phone of candidates) {
    const key = phoneComparisonKey(phone) || phone;
    if (!seen.has(key)) {
      seen.add(key);
      result.push(phone);
    }
  }
  return result;
}

export function splitBookingPhones(phone1: string, phone2 = ''): [string, string] {
  const phones = extractPhones(phone1, phone2);
  return [phones[0] ?? '', phones[1] ?? ''];
}

export function toWhatsAppDigits(rawPhone: string): string {
  const primary = extractPhones(rawPhone)[0] ?? '';
  if (!primary) return '';
  const digits = primary.replace(/\D/g, '');
  if (digits.startsWith('00')) return digits.slice(2);
  if (digits.startsWith('01') && digits.length === 11) return `2${digits}`;
  return digits;
}

export function parseExtras(raw: string): ReceiptExtra[] {
  if (!raw || !raw.trim()) return [];
  return raw
    .split('|')
    .map((seg) => seg.trim())
    .filter(Boolean)
    .map((trimmed) => {
      const idx = trimmed.lastIndexOf(':');
      if (idx <= 0) return { label: trimmed, price: 0 };
      const label = trimmed.slice(0, idx).trim();
      const price = parseNumberOrZero(trimmed.slice(idx + 1));
      return label ? { label, price } : null;
    })
    .filter((item): item is ReceiptExtra => item !== null);
}

export function serializeExtras(extras: ReceiptExtra[]): string {
  return extras
    .filter((e) => e.label.trim().length > 0)
    .map((e) => {
      const label = e.label.replace(/[|:]/g, ' ').trim();
      const price = Math.max(0, Number(e.price) || 0);
      const formatted = Number.isInteger(price) ? String(price) : String(price);
      return `${label}:${formatted}`;
    })
    .join('|')
    .slice(0, 1000);
}

export function sumExtras(extras: ReceiptExtra[]): number {
  return extras.reduce((acc, item) => acc + Math.max(0, Number(item.price) || 0), 0);
}

const VALID_METHODS: readonly PaymentMethod[] = [
  'CASH',
  'INSTAPAY',
  'VODAFONE_CASH',
  'BANK_TRANSFER',
  'CARD',
];

export function normalizePaymentMethod(raw: string | undefined | null): PaymentMethod {
  const upper = String(raw || 'CASH').trim().toUpperCase();
  return (VALID_METHODS.find((m) => m === upper) ?? 'CASH') as PaymentMethod;
}

const VALID_STATUSES: readonly BookingStatus[] = [
  'PENDING',
  'CONFIRMED',
  'IN_PROGRESS',
  'COMPLETED',
  'CANCELLED',
];

export function normalizeBookingStatus(raw: string | undefined | null): BookingStatus {
  const upper = String(raw || 'CONFIRMED').trim().toUpperCase();
  return (VALID_STATUSES.find((s) => s === upper) ?? 'CONFIRMED') as BookingStatus;
}

export function isBookingEditableStatus(status: BookingStatus): boolean {
  return status === 'PENDING' || status === 'CONFIRMED' || status === 'IN_PROGRESS';
}

export function parsePaymentHistory(raw: string): PaymentRecord[] {
  if (!raw || !raw.trim()) return [];
  return raw
    .split(';')
    .map((entry) => entry.trim())
    .filter(Boolean)
    .map((entry) => {
      const parts = entry.split('|');
      if (parts.length < 2) return null;
      const dateNum = Number(normalizeToLatin(parts[0]).trim());
      const dateMillis = Number.isFinite(dateNum) && dateNum > 0 ? Math.trunc(dateNum) : 0;
      const amount = parseNumberOrZero(parts[1]);
      if (amount <= 0) return null;
      const method = normalizePaymentMethod(parts[2]);
      const note = (parts[3] ?? '').trim();
      const id = (parts[4] ?? '').trim();
      return id ? { amount, method, dateMillis, note, id } : { amount, method, dateMillis, note };
    })
    .filter((rec): rec is PaymentRecord => rec !== null);
}

const MAX_PAYMENTS = 40;
const MAX_HISTORY = 4000;
const cents = (value: number) => Math.round(value * 100) / 100;

export function serializePaymentHistory(records: PaymentRecord[]): string {
  const clean = (text: string) => text.replace(/[;|]/g, ' ').trim();
  const write = (rec: PaymentRecord) =>
    [rec.dateMillis, rec.amount, normalizePaymentMethod(rec.method), clean(rec.note).slice(0, 80), ...(rec.id ? [clean(rec.id)] : [])].join('|');
  let kept = records.filter((rec) => rec.amount > 0);
  let text = kept.map(write).join(';');
  // Too long for the order: the two oldest become one, so the list still adds up to what was paid.
  while (kept.length > 1 && (kept.length > MAX_PAYMENTS || text.length > MAX_HISTORY)) {
    const [oldest, next, ...rest] = kept;
    kept = [{ ...oldest, amount: cents(oldest.amount + next.amount), note: 'دفعات قديمة مجمّعة', id: undefined }, ...rest];
    text = kept.map(write).join(';');
  }
  return text;
}

export function appendPaymentHistory(raw: string, record: PaymentRecord): string {
  if (record.amount <= 0) return raw;
  return serializePaymentHistory([...parsePaymentHistory(raw), record]);
}

/** Whether this payment is already in the order. An older app version may have dropped the id, so its moment counts too. */
export function hasPayment(raw: string, id: string, atMillis: number): boolean {
  return parsePaymentHistory(raw).some((p) => (p.id && id ? p.id === id : p.dateMillis === atMillis));
}

/** The amount a payment had before it was corrected by hand, so the change is not silent. */
function correctedNote(rec: PaymentRecord): string {
  const first = / \(كان ([\d.]+)\)/.exec(rec.note)?.[1] ?? String(rec.amount);
  return `${(rec.note.split(' (كان ')[0] || 'دفعة').slice(0, 50)} (كان ${first})`;
}

export interface AtomicPaymentMutation {
  newDepositAmount: number;
  newStatus: BookingStatus;
  effectiveMethod: PaymentMethod;
  updatedHistory: string;
}

export function applyPaymentDelta(params: {
  currentDeposit: number;
  totalAmount: number;
  currentStatus: BookingStatus;
  currentPaymentMethod: PaymentMethod;
  currentHistory: string;
  createdAtMillis: number;
  sessionDateMillis: number;
  addedAmount: number;
  paymentMethod?: PaymentMethod;
  note?: string;
  nowMillis?: number;
  paymentId?: string;
  lang?: AppLanguage;
}): AtomicPaymentMutation {
  const { addedAmount, currentStatus, totalAmount, currentHistory } = params;
  if (!Number.isFinite(addedAmount) || addedAmount <= 0) {
    throw new Error(params.lang === 'en' ? 'Payment amount must be greater than zero' : 'مبلغ الدفعة يجب أن يكون أكبر من صفر');
  }
  if (currentStatus === 'CANCELLED') {
    throw new Error(params.lang === 'en' ? 'Cannot record payment on a cancelled booking' : 'لا يمكن تسجيل دفعة على حجز ملغي');
  }
  const safeCurrent = Math.max(0, params.currentDeposit);
  const roundedAdded = Math.round(addedAmount * 100) / 100;
  const updatedDeposit = Math.min(100_000_000, Math.max(0, Math.round((safeCurrent + roundedAdded) * 100) / 100));
  const newStatus: BookingStatus =
    currentStatus === 'PENDING' && updatedDeposit > 0 ? 'CONFIRMED' : currentStatus;
  const effectiveMethod = normalizePaymentMethod(params.paymentMethod ?? params.currentPaymentMethod);
  const nowMillis = params.nowMillis ?? Date.now();
  const note =
    (params.note ?? '').trim() ||
    (totalAmount > 0 && updatedDeposit >= totalAmount
      ? params.lang === 'en'
        ? 'Remaining balance paid'
        : 'سداد المتبقي'
      : params.lang === 'en'
        ? 'New payment'
        : 'دفعة جديدة');

  const baseHistory =
    !currentHistory.trim() && safeCurrent > 0
      ? serializePaymentHistory([
          {
            amount: safeCurrent,
            method: normalizePaymentMethod(params.currentPaymentMethod),
            dateMillis: params.createdAtMillis > 0 ? params.createdAtMillis : params.sessionDateMillis,
            note: params.lang === 'en' ? 'Previous payment' : 'دفعة سابقة',
          },
        ])
      : currentHistory;

  const updatedHistory = appendPaymentHistory(baseHistory, {
    amount: roundedAdded,
    method: effectiveMethod,
    dateMillis: nowMillis,
    note,
    id: params.paymentId,
  });

  return {
    newDepositAmount: updatedDeposit,
    newStatus,
    effectiveMethod,
    updatedHistory,
  };
}

/** What the team costs on an order: each member's fee when set, otherwise the single photographer fee. */
export function crewCost(booking: { photographerFee: number; crewFees?: Record<string, number> }): number {
  const fees = Object.values(booking.crewFees ?? {}).reduce((sum, f) => sum + Math.max(0, Number(f) || 0), 0);
  return fees > 0 ? fees : Math.max(0, Number(booking.photographerFee) || 0);
}

/**
 * The payment log after the paid amount is typed over in the editor, so the log always adds up
 * to what was paid. Same rules as PaymentHistoryCodec.reconcileForDepositChange on Android.
 */
export function reconcilePaymentHistory(params: {
  history: string;
  newDeposit: number;
  method: PaymentMethod;
  totalAmount: number;
  nowMillis: number;
}): string {
  const target = Math.max(0, params.newDeposit);
  if (target <= 0) return '';
  const records = parsePaymentHistory(params.history);
  if (records.length === 0) {
    const note = params.totalAmount > 0 && target >= params.totalAmount ? 'سداد كامل' : 'عربون الحجز';
    return serializePaymentHistory([{ amount: target, method: params.method, dateMillis: params.nowMillis, note }]);
  }
  const delta = Math.round((target - records.reduce((sum, r) => sum + r.amount, 0)) * 100) / 100;
  if (Math.abs(delta) < 0.005) return params.history;
  if (records.length === 1) {
    return serializePaymentHistory([
      { ...records[0], amount: target, method: params.method, dateMillis: records[0].dateMillis || params.nowMillis, note: correctedNote(records[0]) },
    ]);
  }
  if (delta > 0) {
    return appendPaymentHistory(params.history, {
      amount: delta,
      method: params.method,
      dateMillis: params.nowMillis,
      note: 'تعديل الدفعة',
    });
  }
  // Paid less than the log says: take the difference off the newest payments first.
  let toDeduct = -delta;
  const kept = [...records];
  while (toDeduct > 0.005 && kept.length > 0) {
    const last = kept[kept.length - 1];
    if (last.amount <= toDeduct + 0.005) {
      toDeduct -= last.amount;
      kept.pop();
    } else {
      kept[kept.length - 1] = { ...last, amount: cents(last.amount - toDeduct), note: correctedNote(last) };
      toDeduct = 0;
    }
  }
  return serializePaymentHistory(kept);
}

const TWO_HOURS = 2 * 60 * 60 * 1000;

/** The next shoot: today's stay until their day ends when no hour is set or someone is on site. */
export function findNextSession(bookings: Booking[], nowMillis: number): Booking | null {
  const startOfToday = new Date(nowMillis).setHours(0, 0, 0, 0);
  const isAhead = (b: Booking) => {
    if (b.status === 'CANCELLED' || b.status === 'COMPLETED' || b.sessionDateMillis <= 0) return false;
    if (b.sessionDateMillis < startOfToday) return false;
    if (!b.hasExplicitTime || b.status === 'IN_PROGRESS') return true;
    if (Object.values(b.locationSessions ?? {}).some((s) => s.isOnSite)) return true;
    return b.sessionDateMillis >= nowMillis - TWO_HOURS;
  };
  return bookings.filter(isAhead).sort((a, b) => a.sessionDateMillis - b.sessionDateMillis)[0] ?? null;
}

export const DELIVERY_STAGES = ['NOT_STARTED', 'EDITING', 'PRINTING', 'READY', 'DELIVERED'] as const;
export type DeliveryStage = (typeof DELIVERY_STAGES)[number];

export function normalizeDeliveryStage(raw: string | undefined | null): DeliveryStage {
  return DELIVERY_STAGES.find((s) => s === String(raw ?? '').trim().toUpperCase()) ?? 'NOT_STARTED';
}

export function getDeliveryStageLabel(stage: DeliveryStage, lang: AppLanguage = 'ar'): string {
  const labels: Record<DeliveryStage, [string, string]> = {
    NOT_STARTED: ['لم يبدأ', 'Not started'],
    EDITING: ['فرز ومونتاج', 'Editing'],
    PRINTING: ['في المطبعة', 'Printing'],
    READY: ['جاهز للتسليم', 'Ready'],
    DELIVERED: ['تم التسليم', 'Delivered'],
  };
  return labels[stage][lang === 'en' ? 1 : 0];
}

/** Orders shot already and not handed to the client yet, oldest first. */
export function pendingDeliveries(bookings: Booking[], nowMillis: number): Booking[] {
  const startOfToday = new Date(nowMillis).setHours(0, 0, 0, 0);
  const recent = startOfToday - 60 * 86_400_000;
  return bookings
    .filter((b) => {
      if (b.status === 'CANCELLED' || b.sessionDateMillis <= 0) return false;
      if (b.sessionDateMillis >= startOfToday && b.status !== 'COMPLETED') return false;
      const stage = normalizeDeliveryStage(b.deliveryStage);
      if (stage === 'DELIVERED') return false;
      // Old orders from before anyone tracked delivery would otherwise fill the list.
      return stage !== 'NOT_STARTED' || b.sessionDateMillis >= recent;
    })
    .sort((a, b) => a.sessionDateMillis - b.sessionDateMillis);
}

export function calculateFinancials(booking: Pick<
  Booking,
  'totalAmount' | 'depositAmount' | 'extrasSummary' | 'extrasTotal' | 'printCost' | 'photographerFee'
> & { crewFees?: Record<string, number> }): ReceiptFinancials {
  const finalTotal = Math.max(0, Number(booking.totalAmount) || 0);
  const parsedExtras = sumExtras(parseExtras(booking.extrasSummary));
  const rawExtras = Math.max(0, Number(booking.extrasTotal) || 0) || parsedExtras;
  const extrasTotal = Math.min(finalTotal, rawExtras);
  const baseAmount = Math.max(0, finalTotal - extrasTotal);
  const depositAmount = Math.max(0, Number(booking.depositAmount) || 0);
  const remaining = Math.max(0, finalTotal - depositAmount);
  const printCost = Math.max(0, Number(booking.printCost) || 0);
  const photographerFee = crewCost(booking);
  const netProfit = finalTotal - printCost - photographerFee;
  const profitMarginPercent = finalTotal > 0 ? Math.round((netProfit / finalTotal) * 100) : 0;

  let paymentStatus: PaymentStatus = 'UNPAID';
  if (finalTotal > 0 && depositAmount > finalTotal) {
    paymentStatus = 'OVERPAID';
  } else if (finalTotal > 0 && depositAmount >= finalTotal) {
    paymentStatus = 'FULLY_PAID';
  } else if (depositAmount > 0) {
    paymentStatus = 'DEPOSIT_PAID';
  }

  return {
    baseAmount,
    extrasTotal,
    finalTotal,
    depositAmount,
    remaining,
    printCost,
    photographerFee,
    netProfit,
    profitMarginPercent,
    paymentStatus,
  };
}

export function generateReceiptNumber(existingNumbers: string[] = []): string {
  const yearShort = new Date().getFullYear() % 100;
  const used = new Set(existingNumbers.map((s) => normalizeToLatin(s).trim().toLowerCase()));
  for (let i = 0; i < 24; i += 1) {
    const suffix = Math.floor(100_000 + Math.random() * 900_000);
    const candidate = `FS-${yearShort}${suffix}`;
    if (!used.has(candidate.toLowerCase())) return candidate;
  }
  const tail = String(Date.now() % 1_000_000).padStart(6, '0');
  return `FS-${yearShort}${tail}`;
}

export function findBookingConflicts(
  targetSessionMillis: number,
  existingBookings: Booking[],
  excludeBookingId = '',
  targetHasExplicitTime = true,
  windowMillis = DEFAULT_CONFLICT_WINDOW_MILLIS
): Booking[] {
  if (targetSessionMillis <= 0 || !targetHasExplicitTime) return [];
  const safeWindow = Math.max(30 * 60 * 1000, windowMillis);
  return existingBookings
    .filter(
      (b) =>
        b.id !== excludeBookingId &&
        b.hasExplicitTime &&
        b.status !== 'CANCELLED' &&
        b.sessionDateMillis > 0 &&
        Math.abs(b.sessionDateMillis - targetSessionMillis) < safeWindow
    )
    .sort((a, b) => a.sessionDateMillis - b.sessionDateMillis);
}

export function findPhotographerConflicts(
  targetSessionMillis: number,
  photographerName: string,
  existingBookings: Booking[],
  excludeBookingId = '',
  targetHasExplicitTime = true,
  windowMillis = DEFAULT_CONFLICT_WINDOW_MILLIS
): Booking[] {
  const normPhoto = normalizeArabicSearch(photographerName);
  if (targetSessionMillis <= 0 || !normPhoto) return [];
  const safeWindow = Math.max(30 * 60 * 1000, windowMillis);
  const targetDate = new Date(targetSessionMillis);

  return existingBookings
    .filter((b) => {
      if (b.id === excludeBookingId || b.status === 'CANCELLED' || b.sessionDateMillis <= 0) return false;
      if (normalizeArabicSearch(b.photographerName) !== normPhoto) return false;
      if (targetHasExplicitTime && b.hasExplicitTime) {
        return Math.abs(b.sessionDateMillis - targetSessionMillis) < safeWindow;
      }
      const d = new Date(b.sessionDateMillis);
      return (
        d.getFullYear() === targetDate.getFullYear() &&
        d.getMonth() === targetDate.getMonth() &&
        d.getDate() === targetDate.getDate()
      );
    })
    .sort((a, b) => a.sessionDateMillis - b.sessionDateMillis);
}

export function aggregateClients(bookings: Booking[]): ClientProfileSummary[] {
  const map = new Map<string, ClientProfileSummary>();
  for (const b of bookings) {
    if (b.status === 'CANCELLED') continue;
    const phones = extractPhones(b.clientPhone, b.clientPhone2);
    const primary = phones[0] ?? '';
    const secondary = phones[1] ?? '';
    const phoneKey = primary ? phoneComparisonKey(primary) : '';
    const nameKey = normalizeArabicSearch(b.clientName);
    const groupKey = phoneKey ? `p_${phoneKey}` : nameKey ? `n_${nameKey}` : `id_${b.id}`;
    const existing = map.get(groupKey);
    const remaining = Math.max(0, b.totalAmount - b.depositAmount);
    if (!existing) {
      map.set(groupKey, {
        key: groupKey,
        name: b.clientName,
        primaryPhone: primary,
        secondaryPhone: secondary,
        bookingsCount: 1,
        totalSpent: b.totalAmount,
        totalPaid: b.depositAmount,
        remaining,
        lastSessionMillis: b.sessionDateMillis,
      });
    } else {
      existing.bookingsCount += 1;
      existing.totalSpent += b.totalAmount;
      existing.totalPaid += b.depositAmount;
      existing.remaining += remaining;
      if (b.sessionDateMillis > existing.lastSessionMillis) {
        existing.lastSessionMillis = b.sessionDateMillis;
      }
      if (!existing.primaryPhone && primary) existing.primaryPhone = primary;
      if (!existing.secondaryPhone && secondary) existing.secondaryPhone = secondary;
    }
  }
  return Array.from(map.values()).sort((a, b) => b.lastSessionMillis - a.lastSessionMillis);
}

export function sanitizeMemberKey(raw: string): string {
  const cleaned = raw
    .trim()
    .replace(/[^a-zA-Z0-9_-]/g, '_')
    .slice(0, 64);
  return cleaned || 'device';
}

export function computeLiveElapsedMillis(session: LocationSession | null | undefined, nowMillis = Date.now()): number {
  if (!session) return 0;
  const baseMillis = Math.max(0, session.totalMinutes || 0) * 60_000;
  if (!session.isOnSite) return baseMillis;
  const segStart = session.segmentStartMillis > 0 ? session.segmentStartMillis : session.checkInMillis;
  if (!segStart || segStart <= 0) return baseMillis;
  const delta = Math.max(0, Math.min(18 * 60 * 60 * 1000, nowMillis - segStart));
  return baseMillis + delta;
}

export function formatElapsedDuration(elapsedMillis: number, lang: AppLanguage = 'ar'): string {
  const totalSec = Math.max(0, Math.floor(elapsedMillis / 1000));
  const hrs = Math.floor(totalSec / 3600);
  const mins = Math.floor((totalSec % 3600) / 60);
  const secs = totalSec % 60;
  const pad = (n: number) => String(n).padStart(2, '0');
  if (hrs > 0) {
    return lang === 'en' ? `${hrs}h ${pad(mins)}m` : `${hrs} س ${pad(mins)} د`;
  }
  return `${pad(mins)}:${pad(secs)}`;
}

export function isSameLocalDay(aMillis: number, bMillis: number): boolean {
  if (aMillis <= 0 || bMillis <= 0) return false;
  const a = new Date(aMillis);
  const b = new Date(bMillis);
  return a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();
}

export function effectiveDeviceSeenMillis(device: Pick<ConnectedDevice, 'updatedAtMillis' | 'lastSeenAtMillis' | 'lastSyncedAtMillis'>): number {
  return Math.max(device.updatedAtMillis || 0, device.lastSeenAtMillis || 0, device.lastSyncedAtMillis || 0);
}

export function isDeviceOnlineNow(
  device: Pick<ConnectedDevice, 'updatedAtMillis' | 'lastSeenAtMillis' | 'lastSyncedAtMillis'>,
  nowMillis = Date.now()
): boolean {
  const lastSeen = effectiveDeviceSeenMillis(device);
  if (lastSeen <= 0) return false;
  return nowMillis - lastSeen <= ONLINE_THRESHOLD_MILLIS;
}

export function formatRelativeSeenLabel(lastSeenMillis: number, nowMillis = Date.now(), lang: AppLanguage = 'ar'): string {
  if (lastSeenMillis <= 0) {
    return lang === 'en' ? 'Connected' : 'متصل';
  }
  const diff = Math.max(0, nowMillis - lastSeenMillis);
  if (diff <= ONLINE_THRESHOLD_MILLIS) {
    return lang === 'en' ? 'Active now' : 'متصل الآن';
  }
  const mins = Math.floor(diff / 60_000);
  if (mins < 60) {
    return lang === 'en' ? `${mins}m ago` : `منذ ${mins} د`;
  }
  const hrs = Math.floor(mins / 60);
  if (hrs < 24) {
    return lang === 'en' ? `${hrs}h ago` : `منذ ${hrs} س`;
  }
  const days = Math.floor(hrs / 24);
  return lang === 'en' ? `${days}d ago` : `منذ ${days} يوم`;
}

export function resolveTeamPresenceStatuses(params: {
  connectedDevices: ConnectedDevice[];
  bookings: Booking[];
  localDeviceId: string;
  localMemberName: string;
  localUserEmail: string;
  localDeviceModelName: string;
  nowMillis?: number;
  includeLocalFallback?: boolean;
}): DeviceLivePresenceStatus[] {
  const nowMillis = params.nowMillis ?? Date.now();
  const deviceMap = new Map<string, ConnectedDevice>();
  for (const d of params.connectedDevices) {
    if (d.deviceId) {
      deviceMap.set(d.deviceId, d);
    }
  }
  if (params.includeLocalFallback && params.localDeviceId && !deviceMap.has(params.localDeviceId)) {
    deviceMap.set(params.localDeviceId, {
      id: params.localDeviceId,
      deviceId: params.localDeviceId,
      deviceName: params.localDeviceModelName || 'iPhone',
      memberName: params.localMemberName || params.localDeviceModelName || 'iPhone',
      userEmail: params.localUserEmail,
      appVersionName: 'iOS PWA',
      appVersionCode: 1,
      lastSyncedAtMillis: nowMillis,
      lastSeenAtMillis: nowMillis,
      autoTrackingEnabled: true,
      updatedAtMillis: nowMillis,
    });
  }

  const allSessionEntries: Array<{ booking: Booking; session: LocationSession }> = [];
  for (const booking of params.bookings) {
    if (booking.status === 'CANCELLED') continue;
    for (const session of Object.values(booking.locationSessions || {})) {
      allSessionEntries.push({ booking, session });
      const key = session.deviceId || sanitizeMemberKey(session.memberName);
      if (key && !deviceMap.has(key) && (session.isOnSite || isSameLocalDay(session.checkInMillis, nowMillis))) {
        deviceMap.set(key, {
          id: key,
          deviceId: key,
          deviceName: session.memberName || 'Photographer',
          memberName: session.memberName || '',
          userEmail: '',
          appVersionName: '',
          appVersionCode: 1,
          lastSyncedAtMillis: session.lastUpdatedMillis,
          lastSeenAtMillis: session.lastUpdatedMillis,
          autoTrackingEnabled: true,
          updatedAtMillis: session.lastUpdatedMillis,
        });
      }
    }
  }

  const results: DeviceLivePresenceStatus[] = [];
  for (const device of deviceMap.values()) {
    const isThisDevice = device.deviceId === params.localDeviceId;
    const isOnlineNow = isThisDevice ? true : isDeviceOnlineNow(device, nowMillis);
    const sessionsForDevice = allSessionEntries.filter(
      ({ session }) => session.deviceId === device.deviceId || sanitizeMemberKey(session.memberName) === device.deviceId
    );
    const activeEntry = sessionsForDevice
      .filter(({ session }) => session.isOnSite)
      .sort((a, b) => b.session.lastUpdatedMillis - a.session.lastUpdatedMillis)[0];
    const completedTodayEntry = sessionsForDevice
      .filter(({ session }) => !session.isOnSite && isSameLocalDay(session.checkInMillis, nowMillis))
      .sort((a, b) => b.session.checkOutMillis - a.session.checkOutMillis)[0];

    const todaySessions = sessionsForDevice.filter(
      ({ session }) => session.isOnSite || isSameLocalDay(session.checkInMillis, nowMillis)
    );
    const totalMinutesToday = todaySessions.reduce(
      (sum, { session }) => sum + Math.floor(computeLiveElapsedMillis(session, nowMillis) / 60_000),
      0
    );

    const chosen = activeEntry ?? completedTodayEntry ?? null;
    const presenceState: DeviceVenuePresenceState = activeEntry
      ? 'ON_SITE_NOW'
      : completedTodayEntry
        ? 'COMPLETED_TODAY'
        : 'NOT_AT_VENUE_YET';

    const resolvedName =
      device.memberName.trim() ||
      (isThisDevice ? params.localMemberName.trim() : '') ||
      device.deviceName.trim() ||
      (device.userEmail ? device.userEmail.split('@')[0] : '') ||
      'مصور الاستوديو';

    const lastSeenMillis = Math.max(
      effectiveDeviceSeenMillis(device),
      chosen?.session.lastUpdatedMillis ?? 0
    );

    results.push({
      deviceId: device.deviceId,
      deviceModelName: device.deviceName.trim(),
      userEmail: (isThisDevice ? params.localUserEmail : device.userEmail).trim(),
      photographerName: resolvedName,
      appVersionName: device.appVersionName.trim(),
      lastSeenMillis: isThisDevice ? Math.max(lastSeenMillis, nowMillis) : lastSeenMillis,
      isThisDevice,
      isOnlineNow,
      presenceState,
      activeBookingId: chosen ? chosen.booking.id : null,
      activeClientName: chosen ? chosen.booking.clientName : '',
      activeSession: chosen ? chosen.session : null,
      totalMinutesToday,
    });
  }

  const stateRank: Record<DeviceVenuePresenceState, number> = {
    ON_SITE_NOW: 0,
    COMPLETED_TODAY: 1,
    NOT_AT_VENUE_YET: 2,
  };

  return results.sort((a, b) => {
    const rankDiff = stateRank[a.presenceState] - stateRank[b.presenceState];
    if (rankDiff !== 0) return rankDiff;
    if (a.isOnlineNow !== b.isOnlineNow) return a.isOnlineNow ? -1 : 1;
    if (a.isThisDevice !== b.isThisDevice) return a.isThisDevice ? -1 : 1;
    return b.lastSeenMillis - a.lastSeenMillis;
  });
}

export function formatMoney(amount: number, currency = 'ج.م', lang: AppLanguage = 'ar'): string {
  // Half pounds are money too: rounding here showed the client a different total from the Android phone.
  const safe = Math.round((Number.isFinite(amount) ? amount : 0) * 100) / 100 || 0;
  const formatted = safe.toLocaleString('en-US', { maximumFractionDigits: 2 });
  const displayCurr = lang === 'en' && currency === 'ج.م' ? 'EGP' : currency || (lang === 'en' ? 'EGP' : 'ج.م');
  return `${formatted} ${displayCurr}`;
}

export function getBookingStatusLabel(status: BookingStatus, lang: AppLanguage = 'ar'): string {
  const labels: Record<BookingStatus, [string, string]> = {
    PENDING: ['بانتظار العربون', 'Pending Deposit'],
    CONFIRMED: ['مؤكد', 'Confirmed'],
    IN_PROGRESS: ['جاري التنفيذ', 'In Progress'],
    COMPLETED: ['مكتمل', 'Completed'],
    CANCELLED: ['ملغي', 'Cancelled'],
  };
  return labels[status]?.[lang === 'en' ? 1 : 0] ?? status;
}

export function getPaymentMethodLabel(method: PaymentMethod, lang: AppLanguage = 'ar'): string {
  const labels: Record<PaymentMethod, [string, string]> = {
    CASH: ['نقدي', 'Cash'],
    INSTAPAY: ['انستاباي', 'InstaPay'],
    VODAFONE_CASH: ['فودافون كاش', 'Vodafone Cash'],
    BANK_TRANSFER: ['تحويل بنكي', 'Bank Transfer'],
    CARD: ['بطاقة بنكية', 'Bank Card'],
  };
  return labels[method]?.[lang === 'en' ? 1 : 0] ?? method;
}

export function getFollowUpStageLabel(stage: FollowUpStage, lang: AppLanguage = 'ar'): string {
  const labels: Record<FollowUpStage, [string, string]> = {
    PRE_BOOKING: ['ما قبل الحجز', 'Pre-Booking'],
    DEPOSIT_REMINDER: ['تذكير بالعربون', 'Deposit Reminder'],
    BEFORE_EVENT: ['تأكيد قبل السيشن', 'Pre-Session'],
    POST_DELIVERY: ['ما بعد التسليم', 'Post-Delivery'],
  };
  return labels[stage]?.[lang === 'en' ? 1 : 0] ?? stage;
}

export function getFollowUpPriorityLabel(priority: FollowUpPriority, lang: AppLanguage = 'ar'): string {
  const labels: Record<FollowUpPriority, [string, string]> = {
    HIGH: ['عاجل', 'Urgent'],
    MEDIUM: ['متوسط', 'Medium'],
    LOW: ['عادي', 'Normal'],
  };
  return labels[priority]?.[lang === 'en' ? 1 : 0] ?? priority;
}

export function getExpenseCategoryLabel(cat: ExpenseCategory, lang: AppLanguage = 'ar'): string {
  const labels: Record<ExpenseCategory, [string, string]> = {
    RENT: ['إيجار', 'Rent'],
    EQUIPMENT: ['معدات', 'Equipment'],
    ADS: ['إعلانات', 'Ads'],
    PRINTING: ['طباعة', 'Printing'],
    TRANSPORT: ['مواصلات', 'Transport'],
    OTHER: ['أخرى', 'Other'],
  };
  return labels[cat]?.[lang === 'en' ? 1 : 0] ?? cat;
}

export const CONNECTED_DEVICE_KEYS = [
  'deviceId',
  'deviceName',
  'memberName',
  'userEmail',
  'appVersionName',
  'appVersionCode',
  'lastSyncedAtMillis',
  'lastSeenAtMillis',
  'autoTrackingEnabled',
  'updatedAt',
] as const;

export const BOOKING_COMPLETED_ACTION2_KEYS = [
  'depositAmount',
  'paymentMethod',
  'paymentHistory',
  'deliveryStage',
  'galleryLink',
  'photographerPaid',
  'venueLat',
  'venueLng',
  'venueRadiusMeters',
  'locationSessions',
  'followUpNote',
  'followUpDone',
  'pendingSync',
  'syncedToSheet',
  'updatedAt',
] as const;

export function sanitizeLocationSessionsForFirestore(
  sessions: Record<string, LocationSession> | undefined
): Record<string, Record<string, unknown>> {
  const out: Record<string, Record<string, unknown>> = {};
  if (!sessions) return out;
  for (const [k, s] of Object.entries(sessions).slice(0, 25)) {
    const cleanKey = sanitizeMemberKey(k);
    out[cleanKey] = {
      deviceId: String(s.deviceId || cleanKey).trim().slice(0, 64),
      memberName: String(s.memberName || '').trim().slice(0, 80),
      checkInMillis: Math.max(0, Math.trunc(s.checkInMillis || 0)),
      checkOutMillis: Math.max(0, Math.trunc(s.checkOutMillis || 0)),
      totalMinutes: Math.max(0, Math.trunc(s.totalMinutes || 0)),
      isOnSite: Boolean(s.isOnSite),
      segmentStartMillis: Math.max(0, Math.trunc(s.segmentStartMillis || 0)),
      lastUpdatedMillis: Math.max(0, Math.trunc(s.lastUpdatedMillis || 0)),
    };
  }
  return out;
}

/** Fees only for people on the order, keyed by normalized email. */
export function cleanCrewFees(fees: unknown, crew: string[]): Record<string, number> {
  const out: Record<string, number> = {};
  if (!fees || typeof fees !== 'object') return out;
  for (const [rawEmail, rawFee] of Object.entries(fees as Record<string, unknown>)) {
    const email = rawEmail.trim().toLowerCase();
    const fee = Number(rawFee);
    if (!crew.includes(email) || !Number.isFinite(fee) || fee <= 0) continue;
    out[email] = Math.min(100_000_000, fee);
  }
  return out;
}

export function cleanAssignedEmails(list: unknown): string[] {
  if (!Array.isArray(list)) return [];
  const seen = new Set<string>();
  for (const raw of list) {
    const email = String(raw ?? '').trim().toLowerCase();
    if (/^[^/\s@]+@[^/\s@]+\.[^/\s@]+$/.test(email) && email.length <= 160) seen.add(email);
    if (seen.size >= 10) break;
  }
  return Array.from(seen);
}

export function buildCreateBookingPayload(
  booking: Partial<Booking>,
  ownerUid: string,
  timestampToken: unknown
): Record<string, unknown> {
  const [phone1, phone2] = splitBookingPhones(booking.clientPhone ?? '', booking.clientPhone2 ?? '');
  const payload: Record<string, unknown> = {
    userId: ownerUid,
    receiptNumber: (booking.receiptNumber?.trim() || generateReceiptNumber()).slice(0, 40),
    clientName: (booking.clientName?.trim() || 'عميل').slice(0, 100),
    clientPhone: phone1.slice(0, 30),
    clientPhone2: phone2.slice(0, 30),
    occasionType: (booking.occasionType?.trim() || '').slice(0, 80),
    packageName: (booking.packageName?.trim() || 'سيشن تصوير').slice(0, 120),
    sessionDateMillis: Math.max(0, Math.trunc(booking.sessionDateMillis || 0)),
    hasExplicitTime: booking.hasExplicitTime ?? true,
    deliveryDate: (booking.deliveryDate?.trim() || '').slice(0, 40),
    location: (booking.location?.trim() || '').slice(0, 200),
    totalAmount: Math.min(100_000_000, Math.max(0, Number(booking.totalAmount) || 0)),
    depositAmount: Math.min(100_000_000, Math.max(0, Number(booking.depositAmount) || 0)),
    extrasSummary: (booking.extrasSummary?.trim() || '').slice(0, 1000),
    extrasTotal: Math.min(100_000_000, Math.max(0, Number(booking.extrasTotal) || 0)),
    photographerName: (booking.photographerName?.trim() || '').slice(0, 100),
    printCost: Math.min(100_000_000, Math.max(0, Number(booking.printCost) || 0)),
    photographerFee: Math.min(100_000_000, Math.max(0, Number(booking.photographerFee) || 0)),
    paymentMethod: normalizePaymentMethod(booking.paymentMethod),
    status: normalizeBookingStatus(booking.status),
    reminderMinutesBefore: Math.min(43_200, Math.max(0, Math.trunc(booking.reminderMinutesBefore ?? 1440))),
    notes: (booking.notes?.trim() || '').slice(0, 1000),
    followUpNote: (booking.followUpNote?.trim() || '').slice(0, 500),
    followUpDone: Boolean(booking.followUpDone),
    pendingSync: false,
    syncedToSheet: false,
    deliveryStage: booking.deliveryStage || 'NOT_STARTED',
    galleryLink: (booking.galleryLink?.trim() || '').slice(0, 500),
    paymentHistory: (booking.paymentHistory?.trim() || '').slice(0, 4000),
    photographerPaid: Boolean(booking.photographerPaid),
    createdAt: timestampToken,
    updatedAt: timestampToken,
  };
  if (
    typeof booking.venueLat === 'number' &&
    typeof booking.venueLng === 'number' &&
    !(booking.venueLat === 0 && booking.venueLng === 0)
  ) {
    payload.venueLat = Math.max(-90, Math.min(90, booking.venueLat));
    payload.venueLng = Math.max(-180, Math.min(180, booking.venueLng));
    payload.venueRadiusMeters = Math.max(50, Math.min(5000, Math.trunc(booking.venueRadiusMeters || 250)));
  }
  if (booking.locationSessions && Object.keys(booking.locationSessions).length > 0) {
    payload.locationSessions = sanitizeLocationSessionsForFirestore(booking.locationSessions);
  }
  const assigned = cleanAssignedEmails(booking.assignedEmails);
  if (assigned.length > 0) {
    payload.assignedEmails = assigned;
    const fees = cleanCrewFees(booking.crewFees, assigned);
    if (Object.keys(fees).length > 0) payload.crewFees = fees;
  }
  const crewNote = (booking.crewNote?.trim() || '').slice(0, 1000);
  if (crewNote) payload.crewNote = crewNote;
  return payload;
}

export function buildUpdateBookingPayload(
  existingStatus: BookingStatus,
  booking: Booking,
  timestampToken: unknown
): Record<string, unknown> {
  const nextStatus = normalizeBookingStatus(booking.status);
  if (existingStatus === 'COMPLETED') {
    if (nextStatus === 'IN_PROGRESS') {
      // Action 3: Reopening COMPLETED -> IN_PROGRESS
      return {
        status: 'IN_PROGRESS',
        pendingSync: false,
        syncedToSheet: false,
        updatedAt: timestampToken,
      };
    }
    // Action 2: Remaining balance collection, payout, follow-up, location check-out on COMPLETED
    return {
      depositAmount: Math.min(100_000_000, Math.max(0, Number(booking.depositAmount) || 0)),
      paymentMethod: normalizePaymentMethod(booking.paymentMethod),
      paymentHistory: (booking.paymentHistory?.trim() || '').slice(0, 4000),
      photographerPaid: Boolean(booking.photographerPaid),
      // locationSessions are written only by the check-in/out transaction, so a stale
      // copy held by an open editor can never wipe another device's live venue session.
      followUpNote: (booking.followUpNote?.trim() || '').slice(0, 500),
      followUpDone: Boolean(booking.followUpDone),
      pendingSync: false,
      syncedToSheet: false,
      updatedAt: timestampToken,
    };
  }
  if (existingStatus === 'CANCELLED') {
    // Action 4: Sync bookkeeping only
    return {
      pendingSync: false,
      syncedToSheet: false,
      updatedAt: timestampToken,
    };
  }
  // Action 1: Active editable booking (PENDING, CONFIRMED, IN_PROGRESS)
  const [phone1, phone2] = splitBookingPhones(booking.clientPhone ?? '', booking.clientPhone2 ?? '');
  const payload: Record<string, unknown> = {
    receiptNumber: (booking.receiptNumber?.trim() || generateReceiptNumber()).slice(0, 40),
    clientName: (booking.clientName?.trim() || 'عميل').slice(0, 100),
    clientPhone: phone1.slice(0, 30),
    clientPhone2: phone2.slice(0, 30),
    occasionType: (booking.occasionType?.trim() || '').slice(0, 80),
    packageName: (booking.packageName?.trim() || 'سيشن تصوير').slice(0, 120),
    sessionDateMillis: Math.max(0, Math.trunc(booking.sessionDateMillis || 0)),
    hasExplicitTime: booking.hasExplicitTime ?? true,
    deliveryDate: (booking.deliveryDate?.trim() || '').slice(0, 40),
    location: (booking.location?.trim() || '').slice(0, 200),
    totalAmount: Math.min(100_000_000, Math.max(0, Number(booking.totalAmount) || 0)),
    depositAmount: Math.min(100_000_000, Math.max(0, Number(booking.depositAmount) || 0)),
    extrasSummary: (booking.extrasSummary?.trim() || '').slice(0, 1000),
    extrasTotal: Math.min(100_000_000, Math.max(0, Number(booking.extrasTotal) || 0)),
    photographerName: (booking.photographerName?.trim() || '').slice(0, 100),
    printCost: Math.min(100_000_000, Math.max(0, Number(booking.printCost) || 0)),
    photographerFee: Math.min(100_000_000, Math.max(0, Number(booking.photographerFee) || 0)),
    paymentMethod: normalizePaymentMethod(booking.paymentMethod),
    status: nextStatus,
    reminderMinutesBefore: Math.min(43_200, Math.max(0, Math.trunc(booking.reminderMinutesBefore ?? 1440))),
    notes: (booking.notes?.trim() || '').slice(0, 1000),
    followUpNote: (booking.followUpNote?.trim() || '').slice(0, 500),
    followUpDone: Boolean(booking.followUpDone),
    pendingSync: false,
    syncedToSheet: false,
    photographerPaid: Boolean(booking.photographerPaid),
    // locationSessions intentionally omitted: owned by the check-in/out transaction.
    updatedAt: timestampToken,
  };
  if (Array.isArray(booking.assignedEmails)) {
    payload.assignedEmails = cleanAssignedEmails(booking.assignedEmails);
    payload.crewFees = cleanCrewFees(booking.crewFees, payload.assignedEmails as string[]);
    payload.crewNote = (booking.crewNote?.trim() || '').slice(0, 1000);
  }
  if (
    typeof booking.venueLat === 'number' &&
    typeof booking.venueLng === 'number' &&
    !(booking.venueLat === 0 && booking.venueLng === 0)
  ) {
    payload.venueLat = Math.max(-90, Math.min(90, booking.venueLat));
    payload.venueLng = Math.max(-180, Math.min(180, booking.venueLng));
    payload.venueRadiusMeters = Math.max(50, Math.min(5000, Math.trunc(booking.venueRadiusMeters || 250)));
  }
  return payload;
}

export function buildConnectedDevicePayload(params: {
  deviceId: string;
  deviceName: string;
  memberName: string;
  userEmail: string;
  appVersionName: string;
  appVersionCode: number;
  lastSyncedAtMillis: number;
  lastSeenAtMillis: number;
  autoTrackingEnabled?: boolean;
  updatedAtToken: unknown;
}): Record<string, unknown> {
  return {
    deviceId: params.deviceId.trim().slice(0, 128),
    deviceName: (params.deviceName.trim() || 'iPhone').slice(0, 120),
    memberName: params.memberName.trim().slice(0, 100),
    userEmail: params.userEmail.trim().toLowerCase().slice(0, 160),
    appVersionName: (params.appVersionName.trim() || 'iOS 1.0').slice(0, 40),
    appVersionCode: Math.max(1, Math.min(1_000_000, Math.trunc(params.appVersionCode || 1))),
    lastSyncedAtMillis: Math.max(0, Math.trunc(params.lastSyncedAtMillis || Date.now())),
    lastSeenAtMillis: Math.max(0, Math.trunc(params.lastSeenAtMillis || Date.now())),
    autoTrackingEnabled: params.autoTrackingEnabled ?? true,
    updatedAt: params.updatedAtToken,
  };
}

/**
 * Only what the editor changed. Another phone may have recorded a payment or moved the order on
 * while it was open, and sending every field back would undo that.
 */
export function buildEditedFieldsPayload(
  before: Booking,
  after: Booking,
  timestampToken: unknown
): Record<string, unknown> {
  const old = buildUpdateBookingPayload(before.status, { ...before, receiptNumber: before.receiptNumber || '-' }, null);
  const next = buildUpdateBookingPayload(before.status, after, null);
  const changed: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(next)) {
    if (JSON.stringify(value) !== JSON.stringify(old[key])) changed[key] = value;
  }
  return { ...changed, pendingSync: false, syncedToSheet: false, updatedAt: timestampToken };
}
