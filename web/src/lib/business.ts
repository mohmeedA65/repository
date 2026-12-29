// What the studio's own orders, expenses and ads reports say about its profit, its ads and next month.
// Only numbers here; BusinessText puts them in words. Same rules as BusinessInsights on Android, and both
// are tested on the same made-up studio (business_cases.json).
//
// An order's price counts once, on the day of the shoot. What was collected is counted apart from it.
import type { Booking, CrewAssignment, StudioExpense } from '../types/studio';
import { adRecords, campaignKey, daysInMonth, hasDay, readAdRecord, type AdRecord } from './adRecords';
import type { OrderSource, SourceKind } from './orderSources';
import { calculateFinancials, normalizeArabicSearch, parsePaymentHistory } from './studioLogic';

const DAY = 86_400_000;

// --- Days ---

/** Days since 1 January 1970 on the phone's own calendar. */
export function dayOf(millis: number): number {
  const d = new Date(millis);
  return Math.round(Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / DAY);
}
/** Noon of that day, for showing its date. */
export function dayMillis(day: number): number {
  const d = new Date(day * DAY);
  return new Date(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate(), 12).getTime();
}
/** 0 is Sunday. */
export const weekdayOf = (day: number): number => (((day + 4) % 7) + 7) % 7;
/** year * 12 + month, January is 0. */
export function monthOfDay(day: number): number {
  const d = new Date(day * DAY);
  return d.getUTCFullYear() * 12 + d.getUTCMonth();
}
export const firstDayOf = (month: number): number => Math.round(Date.UTC(Math.floor(month / 12), month % 12, 1) / DAY);

/** Both days included. */
export interface DayRange {
  from: number;
  to: number;
}
export const ALL_DAYS: DayRange = { from: -1_000_000, to: 1_000_000 };
export const monthRange = (month: number, count = 1): DayRange => ({ from: firstDayOf(month), to: firstDayOf(month + count) - 1 });
/** The last [days] days with today, or the same stretch ending [before] days ago. */
export const lastDays = (today: number, days: number, before = 0): DayRange => ({ from: today - before - days + 1, to: today - before });
const isAll = (r: DayRange) => r.from === ALL_DAYS.from && r.to === ALL_DAYS.to;
export const inRange = (day: number | null, r: DayRange) => (day === null ? isAll(r) : day >= r.from && day <= r.to);

export const sum = <T>(list: T[], of: (item: T) => number): number => list.reduce((total, item) => total + of(item), 0);
export const mean = (list: number[]): number => (list.length > 0 ? sum(list, (n) => n) / list.length : 0);
function median(list: number[]): number {
  const sorted = [...list].sort((a, b) => a - b);
  const half = Math.floor(sorted.length / 2);
  return sorted.length % 2 === 1 ? sorted[half] : (sorted[half - 1] + sorted[half]) / 2;
}
function groupBy<T, K>(list: T[], keyOf: (item: T) => K): Map<K, T[]> {
  const groups = new Map<K, T[]>();
  for (const item of list) {
    const key = keyOf(item);
    const group = groups.get(key);
    if (group) group.push(item);
    else groups.set(key, [item]);
  }
  return groups;
}

// --- The facts, worked out once ---

export interface OrderFacts {
  booking: Booking;
  shoot: number | null;
  /** The day the client booked, or null when nobody recorded it (old orders brought in from a sheet). */
  booked: number | null;
  live: boolean;
  price: number;
  paid: number;
  left: number;
  crew: number;
  printing: number;
  /** Price less the team and printing, before the studio's general expenses. */
  profit: number;
  /** Payments whose day is known. */
  payments: Array<{ day: number; amount: number }>;
  source: OrderSource | null;
}

interface CostFacts {
  day: number | null;
  amount: number;
  category: string;
  record: AdRecord | null;
}

export interface Business {
  today: number;
  orders: OrderFacts[];
  costs: CostFacts[];
  ads: AdRecord[];
  /** What was really paid to the team, by order id. */
  crewPaid: Map<string, number>;
}

/** Written by an import or when an old total was split: their date is not the day the client paid. */
const IMPORTED_NOTE = 'مدفوع قبل الاستيراد من Excel';
const UNDATED_NOTES = new Set([IMPORTED_NOTE, 'دفعة سابقة', 'Previous payment']);
const BULK_ORDERS = 5;
const BULK_MILLIS = 60_000;

/** Orders saved together in one go came from a file or a sheet. */
function savedInBulk(bookings: Booking[]): Set<string> {
  const saved = bookings.filter((b) => b.createdAtMillis > 0).sort((a, b) => a.createdAtMillis - b.createdAtMillis);
  const bulk = new Set<string>();
  for (let i = BULK_ORDERS - 1; i < saved.length; i += 1) {
    if (saved[i].createdAtMillis - saved[i - BULK_ORDERS + 1].createdAtMillis > BULK_MILLIS) continue;
    for (let j = i - BULK_ORDERS + 1; j <= i; j += 1) bulk.add(saved[j].id);
  }
  return bulk;
}

function bookedDay(b: Booking, shoot: number | null, payments: OrderFacts['payments'], bulk: Set<string>): number | null {
  const imported = b.id.startsWith('sheet_') || bulk.has(b.id) || b.paymentHistory.includes(IMPORTED_NOTE);
  if (b.createdAtMillis > 0 && !imported) {
    const created = dayOf(b.createdAtMillis);
    // An order written down after its shoot was booked some other day.
    if (shoot === null || created <= shoot + 1) return created;
  }
  const first = payments.length > 0 ? Math.min(...payments.map((p) => p.day)) : null;
  return first !== null && (shoot === null || first <= shoot) ? first : null;
}

/** What was really paid to the team for one order. Same rule as ExpenseAndTeamAnalytics.paidCrewCost. */
function paidCrewCost(b: Booking, copies: CrewAssignment[]): number {
  const withFee = copies.filter((a) => a.fee > 0);
  if (withFee.length === 0) return b.photographerPaid ? Math.max(0, b.photographerFee || 0) : 0;
  const paidOnOrder = b.photographerPaid && !Object.values(b.crewFees ?? {}).some((f) => f > 0);
  return sum(withFee.filter((a) => a.feePaid || paidOnOrder), (a) => a.fee);
}

export function businessFacts(
  bookings: Booking[],
  expenses: StudioExpense[],
  assignments: CrewAssignment[],
  sources: OrderSource[],
  nowMillis: number
): Business {
  const bulk = savedInBulk(bookings);
  const sourceOf = new Map(sources.map((s) => [s.bookingId, s]));
  const copies = groupBy(assignments, (a) => a.bookingId);
  return {
    today: dayOf(nowMillis),
    orders: bookings.map((b) => {
      const money = calculateFinancials(b);
      const shoot = b.sessionDateMillis > 0 ? dayOf(b.sessionDateMillis) : null;
      const payments = parsePaymentHistory(b.paymentHistory)
        .filter((p) => p.dateMillis > 0 && !UNDATED_NOTES.has(p.note))
        .map((p) => ({ day: dayOf(p.dateMillis), amount: p.amount }));
      return {
        booking: b,
        shoot,
        booked: bookedDay(b, shoot, payments, bulk),
        live: b.status !== 'CANCELLED',
        price: money.finalTotal,
        paid: money.depositAmount,
        left: money.remaining,
        crew: money.photographerFee,
        printing: money.printCost,
        profit: money.netProfit,
        payments,
        source: sourceOf.get(b.id) ?? null,
      };
    }),
    costs: expenses.map((e) => ({
      day: e.dateMillis > 0 ? dayOf(e.dateMillis) : null,
      amount: Math.max(0, e.amount || 0),
      category: e.category,
      record: readAdRecord(e),
    })),
    ads: adRecords(expenses),
    crewPaid: new Map(bookings.map((b) => [b.id, paidCrewCost(b, copies.get(b.id) ?? [])])),
  };
}

// --- Profit ---

export interface ProfitReport {
  orders: number;
  cancelled: number;
  /** Paid on orders that were cancelled. It is in none of the other numbers. */
  cancelledPaid: number;
  /** The price of the orders. */
  booked: number;
  /** What their clients paid so far. */
  collected: number;
  remaining: number;
  crew: number;
  printing: number;
  ads: number;
  otherExpenses: number;
  netProfit: number;
  /** Collected money less what was really paid out. */
  cashProfit: number;
  /** Payments dated inside the period, whatever the day of the shoot. */
  received: number;
  averageOrder: number;
  averageProfit: number;
  withoutPrice: number;
  /** Orders already shot that have a price but no team cost: their profit may look too high. */
  withoutCrew: number;
}

/** The part of a campaign's month that falls in the range: by its own days when the report has them. */
function shareOfRecord(r: AdRecord, range: DayRange): number {
  const first = firstDayOf(r.month);
  const inside = (day: number) => inRange(first + day - 1, range);
  const daily = sum(r.days, (d) => d.spend);
  if (daily > 0 && Math.abs(daily - r.spend) < 0.05) return sum(r.days.filter((d) => inside(d.at)), (d) => d.spend) / daily;
  const days = Array.from({ length: daysInMonth(r.month) }, (_, i) => i + 1).filter((day) => hasDay(r.covered, day));
  return days.length > 0 ? days.filter(inside).length / days.length : 0;
}

function costIn(c: CostFacts, range: DayRange): number {
  if (isAll(range) || !c.record) return inRange(c.day, range) ? c.amount : 0;
  // A campaign's month is one expense. A range that cuts the month takes only its own days of it.
  const month = monthRange(c.record.month);
  if (month.from >= range.from && month.to <= range.to) return c.amount;
  return month.to < range.from || month.from > range.to ? 0 : c.amount * shareOfRecord(c.record, range);
}

export function profitReport(data: Business, range: DayRange): ProfitReport {
  const inPeriod = data.orders.filter((o) => inRange(o.shoot, range));
  const live = inPeriod.filter((o) => o.live);
  const off = inPeriod.filter((o) => !o.live);
  const priced = live.filter((o) => o.price > 0);
  const booked = sum(live, (o) => o.price);
  const collected = sum(live, (o) => o.paid);
  const crew = sum(live, (o) => o.crew);
  const printing = sum(live, (o) => o.printing);
  const ads = sum(data.costs.filter((c) => c.category === 'ADS'), (c) => costIn(c, range));
  const otherExpenses = sum(data.costs.filter((c) => c.category !== 'ADS'), (c) => costIn(c, range));
  return {
    orders: live.length,
    cancelled: off.length,
    cancelledPaid: sum(off, (o) => o.paid),
    booked,
    collected,
    remaining: sum(live, (o) => o.left),
    crew,
    printing,
    ads,
    otherExpenses,
    netProfit: booked - crew - printing - ads - otherExpenses,
    cashProfit: collected - printing - sum(live, (o) => data.crewPaid.get(o.booking.id) ?? 0) - ads - otherExpenses,
    received: sum(data.orders.filter((o) => o.live), (o) => sum(o.payments.filter((p) => inRange(p.day, range)), (p) => p.amount)),
    averageOrder: priced.length > 0 ? sum(priced, (o) => o.price) / priced.length : 0,
    averageProfit: priced.length > 0 ? sum(priced, (o) => o.profit) / priced.length : 0,
    withoutPrice: live.length - priced.length,
    withoutCrew: priced.filter((o) => o.crew <= 0 && o.shoot !== null && o.shoot < data.today).length,
  };
}

/** What was spent in the period by category, the biggest first. Team and printing costs are on the orders. */
export function expensesByCategory(data: Business, range: DayRange): Array<{ category: string; amount: number }> {
  return [...groupBy(data.costs, (c) => c.category).entries()]
    .map(([category, list]) => ({ category, amount: sum(list, (c) => costIn(c, range)) }))
    .filter((c) => c.amount > 0)
    .sort((a, b) => b.amount - a.amount || (a.category < b.category ? -1 : 1));
}

export interface Comparison {
  range: DayRange;
  before: DayRange;
  now: ProfitReport;
  then: ProfitReport;
}

function compare(data: Business, range: DayRange, before: DayRange): Comparison | null {
  const then = profitReport(data, before);
  return then.orders > 0 ? { range, before, now: profitReport(data, range), then } : null;
}

/** The first [days] days of a month, or all of a shorter one. */
const startOfMonth = (month: number, days: number): DayRange => {
  const whole = monthRange(month);
  return { from: whole.from, to: Math.min(whole.to, whole.from + days - 1) };
};

/** A month against another one. The current month is compared up to the same day. */
export function compareMonths(data: Business, month: number, other: number): Comparison | null {
  const current = monthOfDay(data.today);
  if (month > current) return null;
  const days = month === current ? data.today - firstDayOf(month) + 1 : 31;
  return compare(data, startOfMonth(month, days), startOfMonth(other, days));
}

/** A year against the one before, up to the same day, and only from the first whole month both years have. */
export function compareYears(data: Business, year: number): Comparison | null {
  const current = monthOfDay(data.today);
  if (year * 12 > current) return null;
  const months = data.orders.filter((o) => o.live && o.shoot !== null).map((o) => monthOfDay(o.shoot!));
  if (months.length === 0) return null;
  // The month the studio started in is rarely a whole one, so the comparison begins after it.
  const skip = Math.max(0, Math.min(...months) + 1 - (year - 1) * 12);
  if (skip >= 12) return null;
  const last = Math.min(year * 12 + 11, current);
  if (year * 12 + skip > last) return null;
  const days = last === current ? data.today - firstDayOf(current) + 1 : 31;
  return compare(
    data,
    { from: firstDayOf(year * 12 + skip), to: startOfMonth(last, days).to },
    { from: firstDayOf((year - 1) * 12 + skip), to: startOfMonth(last - 12, days).to }
  );
}

export interface MonthResult {
  month: number;
  orders: number;
  booked: number;
  received: number;
  netProfit: number;
}

/** [count] months ending with [last], oldest first. */
export function monthResults(data: Business, last: number, count: number): MonthResult[] {
  return Array.from({ length: count }, (_, i) => {
    const month = last - count + 1 + i;
    const r = profitReport(data, monthRange(month));
    return { month, orders: r.orders, booked: r.booked, received: r.received, netProfit: r.netProfit };
  });
}

// --- Packages and occasions ---

export interface Occasion {
  key: string;
  ar: string;
  en: string;
}
const OCCASIONS: Array<Occasion & { words: string[] }> = [
  { key: 'WEDDING', ar: 'فرح', en: 'Wedding', words: ['فرح', 'افراح', 'زفاف', 'زواج', 'عرس', 'wedding', 'weddings'] },
  { key: 'ANNIVERSARY', ar: 'عيد زواج', en: 'Anniversary', words: ['عيد زواج', 'anniversary'] },
  { key: 'ENGAGEMENT', ar: 'خطوبة', en: 'Engagement', words: ['خطوبه', 'خطبه', 'engagement'] },
  { key: 'KETAB', ar: 'كتب كتاب', en: 'Katb ketab', words: ['كتب كتاب', 'عقد قران', 'katb ketab'] },
  { key: 'HENNA', ar: 'حنة', en: 'Henna', words: ['حنه', 'henna'] },
  { key: 'BIRTHDAY', ar: 'عيد ميلاد', en: 'Birthday', words: ['عيد ميلاد', 'birthday'] },
  { key: 'GRADUATION', ar: 'تخرج', en: 'Graduation', words: ['تخرج', 'graduation'] },
  { key: 'SEBOU', ar: 'سبوع', en: 'Sebou', words: ['سبوع', 'sebou'] },
  { key: 'SESSION', ar: 'سيشن', en: 'Session', words: ['سيشن', 'session', 'photosession'] },
];

/** "حفل زفاف" and "Wedding" are the same kind of work. Only for counting: the order keeps its own words. */
export function occasionOf(typed: string): Occasion | null {
  const plain = normalizeArabicSearch(typed);
  if (!plain) return null;
  // "والحنة" is "حنة" with "and the" written onto it.
  const bare = (w: string) => (w.length > 3 ? w.replace(/^و/, '') : w).replace(/^ال(?=...)/, '');
  const words = ` ${plain.split(/[^\p{L}\p{N}]+/u).map(bare).join(' ')} `;
  const known = OCCASIONS.filter((o) => o.words.some((w) => words.includes(` ${w} `)));
  // "فرح وحنة" is neither of the two alone.
  return known.length === 1 ? known[0] : { key: plain, ar: typed.trim(), en: typed.trim() };
}

export interface GroupProfit {
  key: string;
  ar: string;
  en: string;
  orders: number;
  booked: number;
  profit: number;
  averageOrder: number;
  averageProfit: number;
}
/** Fewer orders than this say too little about a package. */
export const ENOUGH_ORDERS = 3;

/** Priced orders grouped by package or by occasion, the biggest profit first. Before the general expenses. */
export function groupProfits(data: Business, range: DayRange, by: 'PACKAGE' | 'OCCASION'): GroupProfit[] {
  const named = data.orders
    .filter((o) => o.live && o.price > 0 && inRange(o.shoot, range))
    .flatMap((o) => {
      const line = o.booking.packageName.trim().split('\n')[0].trim();
      const name = by === 'OCCASION' ? occasionOf(o.booking.occasionType) : line ? { key: normalizeArabicSearch(line), ar: line, en: line } : null;
      return name ? [{ o, name }] : [];
    });
  return [...groupBy(named, (n) => n.name.key).values()]
    .map((list) => {
      const booked = sum(list, (n) => n.o.price);
      const profit = sum(list, (n) => n.o.profit);
      const { key, ar, en } = list[0].name;
      return { key, ar, en, orders: list.length, booked, profit, averageOrder: booked / list.length, averageProfit: profit / list.length };
    })
    .sort((a, b) => b.profit - a.profit || (a.key < b.key ? -1 : 1));
}

// --- Campaigns ---

export interface CampaignResult {
  key: string;
  name: string;
  /** The days its reports cover, null when it only has orders in this period. */
  from: number | null;
  to: number | null;
  spend: number;
  budget: number | null;
  budgetKind: AdRecord['budgetKind'];
  /** null when the reports did not say. */
  messages: number | null;
  interested: number | null;
  /** Orders whose client came from it, cancelled ones left out. */
  orders: number;
  /** Those that paid a deposit: only these count as bookings. */
  bookings: number;
  value: number;
  collected: number;
  /** What those bookings leave after the team, printing and the campaign itself. */
  profit: number;
}

export const costPerMessage = (c: { spend: number; messages: number | null }): number | null => (c.messages && c.spend > 0 ? c.spend / c.messages : null);
export const costPerBooking = (c: { spend: number; bookings: number }): number | null => (c.bookings > 0 && c.spend > 0 ? c.spend / c.bookings : null);
/** How many of a hundred messages became a paid booking. */
export const conversion = (c: { messages: number | null; bookings: number }): number | null => (c.messages ? (c.bookings / c.messages) * 100 : null);
/** The price of its bookings for each pound spent. */
export const roas = (c: { spend: number; value: number }): number | null => (c.spend > 0 ? c.value / c.spend : null);

/** A client who really paid a deposit, not just asked. */
export const isBooking = (o: OrderFacts) => o.live && o.paid > 0;
/** The bookings made in a period. */
export const soldIn = (data: Business, range: DayRange): OrderFacts[] => data.orders.filter((o) => isBooking(o) && o.booked !== null && inRange(o.booked, range));
/** The day an order counts as sold. An ad brought it, so the day it was written down is close enough. */
const soldDay = (o: OrderFacts): number | null => o.booked ?? (o.booking.createdAtMillis > 0 ? dayOf(o.booking.createdAtMillis) : null);
export const recordRange = (r: AdRecord): DayRange => {
  const days = Array.from({ length: daysInMonth(r.month) }, (_, i) => i + 1).filter((day) => hasDay(r.covered, day));
  const first = firstDayOf(r.month);
  return days.length > 0 ? { from: first + days[0] - 1, to: first + days[days.length - 1] - 1 } : monthRange(r.month);
};
const addKnown = (list: Array<number | null>): number | null => (list.some((n) => n !== null) ? sum(list, (n) => n ?? 0) : null);

/** Every campaign of the period with what it really brought, the biggest spend first. Whole months only. */
export function campaignResults(data: Business, range: DayRange): CampaignResult[] {
  const records = groupBy(data.ads.filter((r) => inRange(firstDayOf(r.month), range)), (r) => campaignKey(r.campaign));
  const orders = groupBy(
    data.orders.filter((o) => o.live && o.source?.kind === 'AD' && o.source.campaign && inRange(soldDay(o), range)),
    (o) => campaignKey(o.source!.campaign)
  );
  return [...new Set([...records.keys(), ...orders.keys()])]
    .map((key) => {
      const months = (records.get(key) ?? []).sort((a, b) => a.month - b.month);
      const from = orders.get(key) ?? [];
      const paid = from.filter(isBooking);
      const spend = sum(months, (r) => r.spend);
      const budgeted = [...months].reverse().find((r) => r.budget !== null);
      const spans = months.map(recordRange);
      return {
        key,
        name: months.length > 0 ? months[months.length - 1].campaign : from[0].source!.campaign,
        from: spans.length > 0 ? Math.min(...spans.map((s) => s.from)) : null,
        to: spans.length > 0 ? Math.max(...spans.map((s) => s.to)) : null,
        spend,
        budget: budgeted?.budget ?? null,
        budgetKind: budgeted?.budgetKind ?? '',
        // A month that did not report its messages would make each one look too expensive.
        messages: months.length > 0 && months.every((r) => r.messages !== null) ? sum(months, (r) => r.messages ?? 0) : null,
        interested: addKnown(months.map((r) => r.interested)),
        orders: from.length,
        bookings: paid.length,
        value: sum(paid, (o) => o.price),
        collected: sum(paid, (o) => o.paid),
        profit: sum(paid, (o) => o.profit) - spend,
      };
    })
    .sort((a, b) => b.spend - a.spend || (a.key < b.key ? -1 : 1));
}

/** The days of a month that the ads reports cover, all campaigns together. */
export function reportedDays(data: Business, month: number): number {
  const covered = data.ads.filter((r) => r.month === month).reduce((all, r) => (all | r.covered) >>> 0, 0);
  return Array.from({ length: daysInMonth(month) }, (_, i) => i + 1).filter((day) => hasDay(covered, day)).length;
}

export interface AdsSummary {
  /** Everything recorded as advertising in the period, from reports or by hand. */
  spend: number;
  /** The part that has a report behind it. */
  reported: number;
  /** Messages, and the spend of the campaigns that reported them. */
  messages: number | null;
  messagesSpend: number;
  interested: number | null;
  /** New bookings of the period: any order with a deposit, whoever brought it. */
  bookings: number;
  bookingsValue: number;
  /** How many of them say where the client came from, and how many say an ad. */
  withSource: number;
  fromAds: number;
  /** From an ad, but nobody chose which campaign. */
  withoutCampaign: number;
  fromAdsValue: number;
  fromAdsProfit: number;
}

export function adsSummary(data: Business, range: DayRange): AdsSummary {
  const records = data.ads.filter((r) => inRange(firstDayOf(r.month), range));
  const known = records.filter((r) => r.messages !== null);
  const sold = data.orders.filter((o) => isBooking(o) && inRange(o.booked, range));
  const fromAds = sold.filter((o) => o.source?.kind === 'AD');
  return {
    spend: sum(data.costs.filter((c) => c.category === 'ADS'), (c) => costIn(c, range)),
    reported: sum(records, (r) => r.spend),
    messages: known.length > 0 ? sum(known, (r) => r.messages!) : null,
    messagesSpend: sum(known, (r) => r.spend),
    interested: addKnown(records.map((r) => r.interested)),
    bookings: sold.length,
    bookingsValue: sum(sold, (o) => o.price),
    withSource: sold.filter((o) => o.source !== null).length,
    fromAds: fromAds.length,
    withoutCampaign: fromAds.filter((o) => !o.source!.campaign).length,
    fromAdsValue: sum(fromAds, (o) => o.price),
    fromAdsProfit: sum(fromAds, (o) => o.profit),
  };
}
/** Where the clients who booked came from, the most first. An empty kind: nobody wrote it down. */
export function sourceMix(data: Business, range: DayRange): Array<{ kind: SourceKind | ''; bookings: number; value: number }> {
  const sold = data.orders.filter((o) => isBooking(o) && inRange(o.booked, range));
  return [...groupBy(sold, (o): SourceKind | '' => o.source?.kind ?? '').entries()]
    .map(([kind, list]) => ({ kind, bookings: list.length, value: sum(list, (o) => o.price) }))
    .sort((a, b) => b.bookings - a.bookings || (a.kind < b.kind ? -1 : 1));
}

/** Below this share of orders with a known source, what an ad brought is not known either. */
export const ENOUGH_SOURCES = 0.6;
export const sourcesKnown = (s: AdsSummary): boolean => s.bookings > 0 && s.withSource / s.bookings >= ENOUGH_SOURCES;

// --- Which days and hours bring more ---

export type Verdict = 'GOOD' | 'NORMAL' | 'WEAK' | 'TEST';
export type Confidence = 'HIGH' | 'MEDIUM' | 'LOW';

export interface SlotResult {
  /** The weekday (0 is Sunday), or the four-hour part of the day (0 is midnight to 4). */
  slot: number;
  /** How many days, or hours, it was tried. */
  times: number;
  spend: number;
  messages: number;
  /** Messages for the same money against the other slots: 1.3 is 30% more. null when it can't be told. */
  ratio: number | null;
  verdict: Verdict;
  confidence: Confidence | null;
}

export interface SlotReport {
  from: number;
  to: number;
  /** Days with spend and a known number of messages. */
  days: number;
  spend: number;
  messages: number;
  enough: boolean;
  slots: SlotResult[];
}

const ADS_WINDOW = 180;
const MIN_AD_DAYS = 21;
const MIN_MESSAGES = 60;
const MIN_HOUR_MESSAGES = 100;
const MIN_TRIES = 4;
/** One month can be an unusual one: no high confidence before about two months of the same weekday. */
const SURE_TRIES = 8;
const MIN_EXPECTED = 10;

interface Cell {
  slot: number;
  spend: number;
  messages: number;
}

/**
 * Compares what each slot brings for the same money with all the others together. A difference counts
 * only when it is big enough to matter and too big to be chance, allowing for how much days really vary.
 */
function judge(cells: Cell[], slots: number, enough: boolean): SlotResult[] {
  const of = (slot: number) => cells.filter((c) => c.slot === slot);
  const totals = Array.from({ length: slots }, (_, slot) => ({
    slot, times: of(slot).length, spend: sum(of(slot), (c) => c.spend), messages: sum(of(slot), (c) => c.messages),
  }));
  const spend = sum(totals, (t) => t.spend);
  const messages = sum(totals, (t) => t.messages);
  const chi = sum(cells, (c) => {
    const expected = (totals[c.slot].messages / totals[c.slot].spend) * c.spend;
    return expected > 0 ? (c.messages - expected) ** 2 / expected : 0;
  });
  const freedom = cells.length - totals.filter((t) => t.times > 0).length;
  const spread = freedom > 0 ? Math.max(1, chi / freedom) : 1;
  return totals.map((t) => {
    const restSpend = spend - t.spend;
    if (!enough || t.times < MIN_TRIES || restSpend <= 0 || (messages * t.spend) / spend < MIN_EXPECTED) {
      return { ...t, ratio: null, verdict: 'TEST' as const, confidence: null };
    }
    const own = t.messages + 0.5;
    const rest = messages - t.messages + 0.5;
    const ratio = own / t.spend / (rest / restSpend);
    const z = Math.log(ratio) / Math.sqrt(spread * (1 / own + 1 / rest));
    const verdict: Verdict = ratio >= 1.15 && z >= 2.33 ? 'GOOD' : ratio <= 0.87 && z <= -2.33 ? 'WEAK' : 'NORMAL';
    return { ...t, ratio, verdict, confidence: verdict === 'NORMAL' ? null : Math.abs(z) >= 2.97 && t.times >= SURE_TRIES ? ('HIGH' as const) : ('MEDIUM' as const) };
  });
}

export interface AdDay {
  day: number;
  spend: number;
  messages: number | null;
}

/** All campaigns together, day by day. A day whose messages are not known for some campaign has none. */
export function adDays(ads: AdRecord[]): AdDay[] {
  const all = ads.flatMap((r) => r.days.map((d) => ({ day: firstDayOf(r.month) + d.at - 1, spend: d.spend, messages: d.messages })));
  return [...groupBy(all, (d) => d.day).entries()]
    .map(([day, list]) => ({
      day,
      spend: sum(list, (d) => d.spend),
      messages: list.every((d) => d.messages !== null) ? sum(list, (d) => d.messages!) : null,
    }))
    .sort((a, b) => a.day - b.day);
}

/** The days of the week, by the messages they bring for the same money. */
export function weekdayReport(data: Business): SlotReport | null {
  const days = adDays(data.ads.filter((r) => r.messages !== null)).filter((d) => d.spend > 0 && d.messages !== null);
  if (days.length === 0) return null;
  const to = days[days.length - 1].day;
  const recent = days.filter((d) => d.day > to - ADS_WINDOW);
  const messages = sum(recent, (d) => d.messages!);
  const enough = recent.length >= MIN_AD_DAYS && messages >= MIN_MESSAGES;
  return {
    from: recent[0].day, to, days: recent.length, spend: sum(recent, (d) => d.spend), messages, enough,
    slots: judge(recent.map((d) => ({ slot: weekdayOf(d.day), spend: d.spend, messages: d.messages! })), 7, enough),
  };
}

/** The same for six parts of the day, from reports split by hour. */
export function hourReport(data: Business): SlotReport | null {
  const records = data.ads.filter((r) => r.hours.some((h) => h.messages !== null && h.spend > 0));
  if (records.length === 0) return null;
  const last = Math.max(...records.map((r) => r.month));
  const recent = records.filter((r) => r.month > last - 6);
  const cells = recent.flatMap((r) =>
    r.hours.filter((h) => h.messages !== null && h.spend > 0).map((h) => ({ slot: Math.floor(h.at / 4), spend: h.spend, messages: h.messages! }))
  );
  const messages = sum(cells, (c) => c.messages);
  const enough = messages >= MIN_HOUR_MESSAGES;
  const spans = recent.map(recordRange);
  return {
    from: Math.min(...spans.map((s) => s.from)), to: Math.max(...spans.map((s) => s.to)), days: 0,
    spend: sum(cells, (c) => c.spend), messages, enough, slots: judge(cells, 6, enough),
  };
}

export interface BookingDays {
  from: number;
  to: number;
  total: number;
  /** Bookings made on each weekday, 0 is Sunday. */
  counts: number[];
  /** The weekday that is clearly ahead of the others, or null when the difference can be chance. */
  best: number | null;
  /** From ads only, inside the days the ads reports cover. */
  adCounts: number[];
  adValues: number[];
  adTotal: number;
}
const MIN_BOOKINGS = 35;

/** The days clients really book on, over the last year. */
export function bookingDays(data: Business): BookingDays {
  const range = { from: data.today - 364, to: data.today };
  const sold = data.orders.filter((o) => isBooking(o) && o.booked !== null && inRange(o.booked, range));
  const count = (list: OrderFacts[], of: (o: OrderFacts) => number) =>
    Array.from({ length: 7 }, (_, d) => sum(list.filter((o) => weekdayOf(o.booked!) === d), of));
  const counts = count(sold, () => 1);
  const top = counts.indexOf(Math.max(...counts));
  const expected = sold.length / 7;
  const z = sold.length > 0 ? (counts[top] - expected) / Math.sqrt((sold.length * 6) / 49) : 0;
  const week = weekdayReport(data);
  const fromAds = week ? sold.filter((o) => o.source?.kind === 'AD' && inRange(o.booked, week)) : [];
  return {
    ...range, total: sold.length, counts, best: sold.length >= MIN_BOOKINGS && z >= 2.33 ? top : null,
    adCounts: count(fromAds, () => 1), adValues: count(fromAds, (o) => o.price), adTotal: fromAds.length,
  };
}

export interface AdWeekday {
  slot: number;
  spend: number;
  bookings: number;
  value: number;
}
/** Bookings from ads needed before the weekdays are compared by what they brought back. */
export const ENOUGH_AD_BOOKINGS = MIN_BOOKINGS;

/** What each weekday's ads money brought back. Null with too few bookings, or when much of the money is not split by day: its bookings would look free. */
export function adWeekdays(data: Business): AdWeekday[] | null {
  const week = weekdayReport(data);
  const days = bookingDays(data);
  if (!week || days.adTotal < ENOUGH_AD_BOOKINGS || week.spend < 0.8 * adsSummary(data, week).spend) return null;
  return week.slots.map(({ slot, spend }) => ({ slot, spend, bookings: days.adCounts[slot], value: days.adValues[slot] }));
}

// --- Seasons ---

export interface SeasonReport {
  kind: 'ALL' | 'WEDDING' | 'ENGAGEMENT';
  /** The months it was worked out from. */
  from: number;
  to: number;
  orders: number;
  years: number;
  /** For January to December: how its orders compare with an average month. 1.4 is 40% more. */
  index: number[];
  high: number[];
  low: number[];
}

/** The first month of steady work: walking back from now, before any three empty months in a row. */
function historyStart(counts: Map<number, number>, last: number): number | null {
  let start: number | null = null;
  let empty = 0;
  for (let month = last; month > last - 60 && empty < 3; month -= 1) {
    if (counts.get(month)) {
      start = month;
      empty = 0;
    } else empty += 1;
  }
  // The month the studio started in is rarely a whole one.
  return start === null ? null : start + 1;
}

const monthCounts = (orders: OrderFacts[]): Map<number, number> => {
  const counts = new Map<number, number>();
  for (const o of orders) if (o.live && o.shoot !== null) counts.set(monthOfDay(o.shoot), (counts.get(monthOfDay(o.shoot)) ?? 0) + 1);
  return counts;
};

/** Which months are busier, from at least one whole year. Weddings and engagements are looked at alone too. */
export function seasonReport(data: Business, kind: SeasonReport['kind']): SeasonReport | null {
  const to = monthOfDay(data.today) - 1;
  const start = historyStart(monthCounts(data.orders), to);
  if (start === null) return null;
  const years = Math.min(3, Math.floor((to - start + 1) / 12));
  if (years < 1) return null;
  const from = to - years * 12 + 1;
  const chosen = data.orders.filter(
    (o) => o.live && o.shoot !== null && inRange(o.shoot, monthRange(from, years * 12)) && (kind === 'ALL' || occasionOf(o.booking.occasionType)?.key === kind)
  );
  if (chosen.length < (kind === 'ALL' ? 24 : 20)) return null;
  const counts = monthCounts(chosen);
  const usual = chosen.length / 12;
  const totals = Array.from({ length: 12 }, (_, m) => sum([...counts.entries()].filter(([month]) => month % 12 === m), ([, n]) => n));
  const z = totals.map((n) => (n - usual) / Math.sqrt(usual));
  const months = [...Array(12).keys()];
  return {
    kind, from, to, orders: chosen.length, years,
    index: totals.map((n) => n / usual),
    high: months.filter((m) => totals[m] / usual >= 1.3 && z[m] >= 1.64),
    low: months.filter((m) => totals[m] / usual <= 0.7 && z[m] <= -1.64),
  };
}

/** How many days before the shoot a client usually books: the middle one of the last two years. */
export function usualLeadDays(data: Business, kind: SeasonReport['kind'] = 'ALL'): number | null {
  const leads = data.orders
    .filter((o) => o.live && o.shoot !== null && o.booked !== null && o.shoot > data.today - 730 && o.shoot >= o.booked)
    .filter((o) => kind === 'ALL' || occasionOf(o.booking.occasionType)?.key === kind)
    .map((o) => o.shoot! - o.booked!);
  return leads.length >= 10 ? Math.round(median(leads)) : null;
}

// --- Next month ---

export interface ForecastTest {
  month: number;
  expected: number;
  actual: number;
}

export interface Forecast {
  month: number;
  /** Orders already booked for it, and their price. */
  bookedOrders: number;
  bookedValue: number;
  /** Orders expected in all, with the likely lowest and highest. */
  orders: number;
  low: number;
  high: number;
  revenue: number;
  revenueLow: number;
  revenueHigh: number;
  profit: number;
  profitLow: number;
  profitHigh: number;
  /** What it is worked out from: orders that usually still come in this late, or an average month. */
  method: 'PACE' | 'AVERAGE';
  basedOn: number;
  /** The same way tried on months that already passed, oldest first. */
  tests: ForecastTest[];
  /** How far those were from the truth on average, 0.2 is 20%. null with too few of them. */
  error: number | null;
  confidence: Confidence;
  averageOrders: number;
  averagePrice: number;
  /** Team and printing out of each pound of price. */
  directShare: number;
  monthlyExpenses: number;
  /** HIGH: even the best likely result is below an average month. */
  decline: Confidence;
}

const PACE_MONTHS = 6;

interface PastMonth {
  month: number;
  total: number;
  /** The part of its orders that was booked by the same point before it started, null when too few dates are known. */
  early: number | null;
}

function pastMonth(orders: OrderFacts[], month: number, daysBefore: number): PastMonth {
  const list = orders.filter((o) => o.live && o.shoot !== null && monthOfDay(o.shoot) === month);
  const dated = list.filter((o) => o.booked !== null);
  const cutoff = firstDayOf(month) - daysBefore;
  return {
    month,
    total: list.length,
    early: list.length > 0 && dated.length / list.length >= 0.7 ? dated.filter((o) => o.booked! <= cutoff).length / dated.length : null,
  };
}

/** Orders that usually still come in after this point, from the months before. */
const latePace = (months: PastMonth[]): number => mean(months.map((m) => m.total * (1 - m.early!)));

/** Next month, from what is already booked and what usually still comes. null when there is too little to go on. */
export function forecastNextMonth(data: Business): Forecast | null {
  const current = monthOfDay(data.today);
  const month = current + 1;
  const daysBefore = firstDayOf(month) - data.today;
  const start = historyStart(monthCounts(data.orders), current - 1);
  if (start === null) return null;
  const history = Array.from({ length: Math.max(0, Math.min(24, current - start)) }, (_, i) => pastMonth(data.orders, current - Math.min(24, current - start) + i, daysBefore));
  if (history.length < 3) return null;

  const coming = data.orders.filter((o) => o.live && o.shoot !== null && monthOfDay(o.shoot) === month);
  const paced = history.filter((m) => m.early !== null);
  const usePace = paced.length >= 3 && history.slice(-3).every((m) => m.early !== null);
  const season = seasonReport(data, 'ALL');
  /** An average month, moved up or down when a whole year says that month is different. */
  const average = (before: PastMonth[], target: number, withSeason: boolean) => {
    const used = before.slice(-PACE_MONTHS);
    const usual = mean(used.map((m) => m.total));
    const usedIndex = season ? mean(used.map((m) => season.index[m.month % 12])) : 0;
    return withSeason && season && usedIndex > 0 ? (usual * season.index[target % 12]) / usedIndex : usual;
  };
  const from = usePace ? paced : history;
  const predict = (before: PastMonth[], target: PastMonth) =>
    usePace ? target.total * target.early! + latePace(before.slice(-PACE_MONTHS)) : average(before, target.month, false);
  const tests = from.map((m, i) => ({ m, before: from.slice(0, i) })).filter(({ before }) => before.length >= 3).slice(-PACE_MONTHS)
    .map(({ m, before }) => ({ month: m.month, expected: predict(before, m), actual: m.total }));

  const late = usePace ? latePace(paced.slice(-PACE_MONTHS)) : 0;
  const orders = usePace ? coming.length + late : Math.max(coming.length, average(history, month, true));
  const spread = tests.length >= 3 ? Math.sqrt(mean(tests.map((t) => (t.expected - t.actual) ** 2))) : Math.sqrt(Math.max(1, orders - coming.length));
  const margin = Math.max(1, 1.28 * spread);
  const low = Math.max(coming.length, orders - margin);
  const high = orders + margin;

  const recent = monthRange(current - 6, 6);
  const priced = data.orders.filter((o) => o.live && o.price > 0 && inRange(o.shoot, recent));
  const averagePrice = priced.length > 0 ? sum(priced, (o) => o.price) / priced.length : 0;
  const directShare = priced.length > 0 ? sum(priced, (o) => o.crew + o.printing) / sum(priced, (o) => o.price) : 0;
  const expenses = Array.from({ length: 3 }, (_, i) => profitReport(data, monthRange(current - 3 + i)));
  const monthlyExpenses = mean(expenses.map((r) => r.ads + r.otherExpenses));
  const bookedValue = sum(coming, (o) => o.price);
  const unpriced = coming.filter((o) => o.price <= 0).length;
  const revenueOf = (count: number) => bookedValue + (count - coming.length + unpriced) * averagePrice;
  const profitOf = (count: number) => revenueOf(count) * (1 - directShare) - monthlyExpenses;

  const actual = sum(tests, (t) => t.actual);
  const error = tests.length >= 3 && actual > 0 ? sum(tests, (t) => Math.abs(t.expected - t.actual)) / actual : null;
  const averageOrders = mean(history.slice(-PACE_MONTHS).map((m) => m.total));
  return {
    month, bookedOrders: coming.length, bookedValue, orders, low, high,
    revenue: revenueOf(orders), revenueLow: revenueOf(low), revenueHigh: revenueOf(high),
    profit: profitOf(orders), profitLow: profitOf(low), profitHigh: profitOf(high),
    method: usePace ? 'PACE' : 'AVERAGE',
    basedOn: Math.min(PACE_MONTHS, from.length),
    tests, error,
    // Past months that came out close are not enough: a wide guess for this one is not a sure one.
    confidence: error === null || error > 0.35 ? 'LOW' : error <= 0.2 && tests.length >= 5 && high - low <= orders * 0.6 ? 'HIGH' : 'MEDIUM',
    averageOrders, averagePrice, directShare, monthlyExpenses,
    decline: high < averageOrders ? 'HIGH' : orders < averageOrders * 0.85 ? 'MEDIUM' : 'LOW',
  };
}

// --- What needs a look ---

export type BusinessAlert =
  | { type: 'EXPENSES_UP'; category: string | null; now: number; usual: number }
  | { type: 'BOOKINGS_DOWN'; now: number; usual: number }
  | { type: 'MESSAGE_COST_UP'; now: number; usual: number; from: number; to: number }
  | { type: 'CONVERSION_DOWN'; now: number; usual: number; onlyAds: boolean; month: number }
  | { type: 'PACKAGE_DOWN'; name: string; now: number; usual: number }
  | { type: 'CANCELLED_UP'; count: number; now: number; usual: number }
  | { type: 'UNCOLLECTED'; count: number; total: number; oldest: number }
  | { type: 'CAMPAIGN_WASTE'; reason: 'NO_MESSAGES' | 'EXPENSIVE' | 'NO_BOOKINGS'; name: string; spend: number; messages: number; now: number; usual: number };

/** Things that got clearly worse, from enough numbers to say so. */
export function businessAlerts(data: Business): BusinessAlert[] {
  const alerts: BusinessAlert[] = [];
  const { today } = data;
  const current = monthOfDay(today);
  const past = [1, 2, 3].map((n) => current - n);

  // Money clients still owe after their shoot.
  const late = data.orders.filter((o) => o.live && o.left > 0 && o.shoot !== null && o.shoot < today);
  if (late.length > 0) alerts.push({ type: 'UNCOLLECTED', count: late.length, total: sum(late, (o) => o.left), oldest: Math.min(...late.map((o) => o.shoot!)) });

  // This month's expenses, even before it ends, against whole months.
  const spentIn = (month: number, category: string | null) => sum(data.costs.filter((c) => category === null || c.category === category), (c) => costIn(c, monthRange(month)));
  const usualSpend = (category: string | null) => {
    const months = past.map((m) => spentIn(m, category)).filter((n) => n > 0);
    return months.length >= 2 ? mean(months) : 0;
  };
  const allUsual = usualSpend(null);
  const allNow = spentIn(current, null);
  const jump = [...new Set(data.costs.map((c) => c.category))]
    .map((category) => ({ category, now: spentIn(current, category), usual: usualSpend(category) }))
    .filter((c) => c.usual > 0 && c.now >= c.usual * 1.5 && c.now - c.usual >= allUsual * 0.1)
    .sort((a, b) => b.now - b.usual - (a.now - a.usual))[0];
  // One category that explains most of the rise says it better than the total.
  const explained = jump ? jump.now - jump.usual : 0;
  if (allUsual > 0 && allNow >= allUsual * 1.3 && explained < (allNow - allUsual) * 0.7) alerts.push({ type: 'EXPENSES_UP', category: null, now: allNow, usual: allUsual });
  if (jump) alerts.push({ type: 'EXPENSES_UP', ...jump });

  // New bookings of the last 30 days against the three times 30 days before them.
  const earlier = [30, 60, 90].map((n) => soldIn(data, lastDays(today, 30, n)).length);
  const usualSold = mean(earlier);
  const sold = soldIn(data, lastDays(today, 30)).length;
  if (earlier.every((n) => n > 0) && usualSold >= 3 && sold <= usualSold * 0.7 && (usualSold - sold) / Math.sqrt(usualSold + usualSold / 3) >= 1.28) {
    alerts.push({ type: 'BOOKINGS_DOWN', now: sold, usual: usualSold });
  }

  // The price of a message in the last 14 days of the reports against the 42 before them.
  const days = adDays(data.ads.filter((r) => r.messages !== null)).filter((d) => d.messages !== null);
  const end = days.length > 0 ? days[days.length - 1].day : 0;
  const total = (r: DayRange) => {
    const inside = days.filter((d) => inRange(d.day, r));
    return { spend: sum(inside, (d) => d.spend), messages: sum(inside, (d) => d.messages!) };
  };
  if (end >= today - 45) {
    const now = total({ from: end - 13, to: end });
    const before = total({ from: end - 55, to: end - 14 });
    if (now.messages >= 30 && before.messages >= 30) {
      const cost = now.spend / now.messages;
      const usual = before.spend / before.messages;
      const z = Math.log(cost / usual) / Math.sqrt(2 * (1 / now.messages + 1 / before.messages));
      if (cost >= usual * 1.25 && z >= 1.64) alerts.push({ type: 'MESSAGE_COST_UP', now: cost, usual, from: end - 13, to: end });
    }
  }

  // Messages that became bookings: the last month the reports cover whole against the two before it.
  const monthly = [...new Set(data.ads.filter((r) => r.month < current && r.messages !== null).map((r) => r.month))]
    .filter((m) => reportedDays(data, m) >= daysInMonth(m) * 0.9)
    .sort((a, b) => b - a);
  if (monthly.length >= 2 && monthly[0] >= current - 2) {
    const summaries = monthly.filter((m) => m >= monthly[0] - 2).map((m) => adsSummary(data, monthRange(m)));
    const onlyAds = summaries.every(sourcesKnown);
    const count = (s: AdsSummary) => (onlyAds ? s.fromAds : s.bookings);
    const [last, ...before] = summaries;
    const messagesBefore = sum(before, (s) => s.messages ?? 0);
    const soldBefore = sum(before, count);
    if ((last.messages ?? 0) >= 100 && messagesBefore >= 100 && soldBefore > 0) {
      const now = count(last) / last.messages!;
      const usual = soldBefore / messagesBefore;
      const expected = usual * last.messages!;
      if (now <= usual * 0.7 && (expected - count(last)) / Math.sqrt(expected) >= 1.28) {
        alerts.push({ type: 'CONVERSION_DOWN', now: now * 100, usual: usual * 100, onlyAds, month: monthly[0] });
      }
    }
  }

  // A package that earns less for each order than it did.
  const recent = groupProfits(data, { from: today - 89, to: today }, 'PACKAGE');
  const older = new Map(groupProfits(data, { from: today - 269, to: today - 90 }, 'PACKAGE').map((g) => [g.key, g]));
  const down = recent
    .flatMap((g) => {
      const before = older.get(g.key);
      return before && g.orders >= ENOUGH_ORDERS && before.orders >= ENOUGH_ORDERS && before.averageProfit > 0 && g.averageProfit <= before.averageProfit * 0.85
        ? [{ type: 'PACKAGE_DOWN' as const, name: g.ar, now: g.averageProfit, usual: before.averageProfit }]
        : [];
    })
    .sort((a, b) => a.now / a.usual - b.now / b.usual)[0];
  if (down) alerts.push(down);

  // Orders of this month that were cancelled, against the three months before.
  const share = (list: ProfitReport[]) => {
    const off = sum(list, (r) => r.cancelled);
    const all = off + sum(list, (r) => r.orders);
    return all > 0 ? off / all : 0;
  };
  const thisMonth = profitReport(data, monthRange(current));
  const before = past.map((m) => profitReport(data, monthRange(m)));
  if (thisMonth.cancelled >= 3 && sum(before, (r) => r.orders) >= 6 && share([thisMonth]) >= share(before) * 2) {
    alerts.push({ type: 'CANCELLED_UP', count: thisMonth.cancelled, now: share([thisMonth]) * 100, usual: share(before) * 100 });
  }

  // Campaigns of the last two months that cost far more than they bring.
  const range = monthRange(current - 1, 2);
  const campaigns = campaignResults(data, range).filter((c) => c.spend > 0);
  const withMessages = campaigns.filter((c) => c.messages !== null);
  const summary = adsSummary(data, range);
  const named = sourcesKnown(summary) && summary.withoutCampaign <= summary.fromAds * 0.2;
  const perBooking = summary.fromAds >= 3 ? summary.reported / summary.fromAds : 0;
  const waste = campaigns.flatMap((c) => {
    const others = withMessages.filter((o) => o.key !== c.key);
    const otherMessages = sum(others, (o) => o.messages!);
    const usual = otherMessages >= 30 ? sum(others, (o) => o.spend) / otherMessages : 0;
    const alert = (reason: 'NO_MESSAGES' | 'EXPENSIVE' | 'NO_BOOKINGS', now: number, than: number) =>
      [{ type: 'CAMPAIGN_WASTE' as const, reason, name: c.name, spend: c.spend, messages: c.messages ?? 0, now, usual: than }];
    // Dear messages are no waste when they turn into bookings at a normal price.
    const paysOff = named && c.bookings > 0 && (perBooking === 0 || c.spend / c.bookings <= perBooking * 1.5);
    if (c.messages !== null && usual > 0 && !paysOff) {
      const expected = c.spend / usual;
      if (c.messages === 0 && expected >= 5) return alert('NO_MESSAGES', c.spend, usual);
      if (c.messages > 0 && c.spend / c.messages >= usual * 1.5 && (expected - c.messages) / Math.sqrt(expected) >= 2.33) return alert('EXPENSIVE', c.spend / c.messages, usual);
    }
    if (named && c.bookings === 0 && perBooking > 0 && c.spend >= perBooking * 3) return alert('NO_BOOKINGS', c.spend, perBooking);
    return [];
  });
  alerts.push(...waste);
  return alerts;
}
