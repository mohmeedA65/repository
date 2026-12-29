// What to do about the numbers: the ads budget, why bookings fell, and where the profit can grow.
// Only numbers and choices; BusinessText puts them in words. Same rules as BusinessAdvice on Android.
import { daysInMonth, hasDay, type AdRecord } from './adRecords';
import {
  adDays, adsSummary, businessAlerts, campaignResults, dayOf, ENOUGH_ORDERS, firstDayOf, groupProfits, inRange, isBooking, lastDays, mean, monthOfDay, monthRange,
  profitReport, seasonReport, soldIn, sourcesKnown, sum, usualLeadDays, weekdayReport, type Business, type CampaignResult,
  type DayRange,
} from './business';

// --- The ads budget ---

export interface BudgetAdvice {
  range: DayRange;
  /** TAG: too few orders say where their client came from. FEW: too few bookings to judge by. */
  verdict: 'RAISE' | 'KEEP' | 'LOWER' | 'TAG' | 'FEW' | 'NO_ADS';
  spend: number;
  /** The bookings the spend is divided by: from ads only, or all of them when too few have a source. */
  bookings: number;
  onlyAds: boolean;
  cost: number | null;
  /** What one of those bookings leaves after the team and printing. */
  orderProfit: number;
  sold: number;
  withSource: number;
}
const ENOUGH_BOOKINGS = 10;

/**
 * Whether a booking from ads leaves more than it costs, over three months. When the sources are not known
 * the spend is spread over every booking, which is the least a booking can have cost.
 */
export function budgetAdvice(data: Business): BudgetAdvice {
  const range = monthRange(monthOfDay(data.today) - 2, 3);
  const s = adsSummary(data, range);
  const onlyAds = sourcesKnown(s);
  const sold = soldIn(data, range);
  const counted = sold.filter((o) => !onlyAds || o.source?.kind === 'AD');
  const cost = counted.length > 0 && s.spend > 0 ? s.spend / counted.length : null;
  const profits = (list: typeof sold) => list.filter((o) => o.price > 0).map((o) => o.profit);
  const orderProfit = mean(profits(counted).length > 0 ? profits(counted) : profits(sold));
  // The bookings it takes to win the spend back. Far fewer than that is a loss even when they are few.
  const needed = orderProfit > 0 ? s.spend / orderProfit : 0;
  const verdict =
    s.spend <= 0 ? 'NO_ADS'
    : counted.length < ENOUGH_BOOKINGS ? (onlyAds && needed > 0 && (needed - counted.length) / Math.sqrt(needed) >= 1.64 ? 'LOWER' : 'FEW')
    : onlyAds ? (cost! > orderProfit * 0.9 ? 'LOWER' : cost! <= orderProfit * 0.5 ? 'RAISE' : 'KEEP')
    : cost! > orderProfit ? 'LOWER' : 'TAG';
  return { range, verdict, spend: s.spend, bookings: counted.length, onlyAds, cost, orderProfit, sold: s.bookings, withSource: s.withSource };
}

export interface TestBudget {
  from: number;
  to: number;
  /** Days with spend among those 28. */
  days: number;
  weekly: number;
  suggested: number;
}

/** What to try next week: the usual week of the last 28 reported days, a fifth more or less at most. */
export function testBudget(data: Business): TestBudget | null {
  const days = adDays(data.ads).filter((d) => d.spend > 0);
  const to = days.length > 0 ? days[days.length - 1].day : 0;
  const recent = days.filter((d) => d.day > to - 28);
  if (to < data.today - 45 || recent.length < 14) return null;
  const weekly = sum(recent, (d) => d.spend) / 4;
  const { verdict } = budgetAdvice(data);
  const wanted = weekly * (verdict === 'RAISE' ? 1.2 : verdict === 'LOWER' ? 0.8 : 1);
  const step = weekly >= 200 ? 10 : 1;
  return { from: to - 27, to, days: recent.length, weekly, suggested: Math.round(wanted / step) * step };
}

/** Campaigns with plenty of messages and far fewer bookings out of them than the others get. None while the orders do not say where they came from. */
export function chattyCampaigns(data: Business, range: DayRange): CampaignResult[] {
  if (!sourcesKnown(adsSummary(data, range))) return [];
  const all = campaignResults(data, range).filter((c) => c.messages);
  const rate = all.length > 0 ? sum(all, (c) => c.bookings) / sum(all, (c) => c.messages!) : 0;
  if (rate === 0) return all.filter((c) => c.messages! >= 100);
  return all.filter((c) => {
    const expected = c.messages! * rate;
    return c.messages! >= 30 && c.bookings <= expected * 0.5 && (expected - c.bookings) / Math.sqrt(expected) >= 1.28;
  });
}

// --- Why bookings fell ---

export interface TrendReason {
  /**
   * SEASON: how busy the shoots people book now usually are. SPEND, MESSAGES: for 30 days of ads.
   * CONVERSION: bookings out of 100 messages. CANCELLED: bookings of the period that were called off.
   */
  type: 'SEASON' | 'SPEND' | 'MESSAGE_COST' | 'MESSAGES' | 'CONVERSION' | 'PRICE' | 'CANCELLED';
  now: number;
  usual: number;
}

export interface BookingsTrend {
  range: DayRange;
  before: DayRange;
  now: number;
  /** For 30 days, from the 90 before. */
  usual: number;
  change: 'DOWN' | 'UP' | 'SAME' | 'FEW';
  /** The difference is too big to be chance. */
  clear: boolean;
  /** What changed along with it. Only when bookings are down. */
  reasons: TrendReason[];
}

/**
 * What the ads did for each day the reports cover, or null when they cover too little of it.
 * A campaign reported without its days counts with its average day.
 */
function adsRate(data: Business, range: DayRange): { spend: number; messageSpend: number; messages: number; days: number } | null {
  const days = Array.from({ length: range.to - range.from + 1 }, (_, i) => range.from + i);
  const covers = (r: AdRecord, day: number) => r.month === monthOfDay(day) && hasDay(r.covered, day - firstDayOf(r.month) + 1);
  const covered = days.filter((day) => data.ads.some((r) => covers(r, day))).length;
  if (covered * 2 < days.length) return null;
  const rate = { spend: 0, messageSpend: 0, messages: 0, days: covered };
  const add = (spend: number, messages: number | null) => {
    rate.spend += spend / covered;
    if (messages === null) return;
    rate.messageSpend += spend / covered;
    rate.messages += messages / covered;
  };
  for (const r of data.ads) {
    const first = firstDayOf(r.month);
    if (r.days.length > 0) {
      for (const d of r.days) if (inRange(first + d.at - 1, range)) add(d.spend, r.messages === null ? null : d.messages);
    } else {
      const whole = Array.from({ length: daysInMonth(r.month) }, (_, i) => i + 1).filter((d) => hasDay(r.covered, d)).length;
      const share = days.filter((day) => covers(r, day)).length / Math.max(1, whole);
      if (share > 0) add(r.spend * share, r.messages === null ? null : r.messages * share);
    }
  }
  return rate;
}

/** New bookings of the last 30 days against the 90 before them, and what else changed at the same time. */
export function bookingsTrend(data: Business): BookingsTrend {
  const range = lastDays(data.today, 30);
  const before = lastDays(data.today, 90, 30);
  const sold = soldIn(data, range);
  const soldBefore = soldIn(data, before);
  const now = sold.length;
  const usual = soldBefore.length / 3;
  // Three whole stretches to compare with, or the studio is too new.
  const known = [30, 60, 90].every((n) => soldIn(data, lastDays(data.today, 30, n)).length > 0);
  const change = !known || usual < 3 ? 'FEW' : now <= usual * 0.85 ? 'DOWN' : now >= usual * 1.15 ? 'UP' : 'SAME';
  const clear = change !== 'FEW' && Math.abs(now - usual) / Math.sqrt((usual * 4) / 3) >= 1.28;
  const reasons: TrendReason[] = [];
  const add = (type: TrendReason['type'], a: number, b: number) => reasons.push({ type, now: a, usual: b });
  if (change === 'DOWN') {
    const season = seasonReport(data, 'ALL');
    const lead = usualLeadDays(data);
    if (season && lead !== null) {
      const busy = (r: DayRange) => mean(Array.from({ length: r.to - r.from + 1 }, (_, i) => season.index[monthOfDay(r.from + i + lead) % 12]));
      if (busy(range) <= busy(before) * 0.85) add('SEASON', busy(range), busy(before));
    }
    const a = adsRate(data, range);
    const b = adsRate(data, before);
    if (a && b) {
      const enough = a.messages * a.days >= 30 && b.messages * b.days >= 30;
      if (a.spend <= b.spend * 0.8) add('SPEND', a.spend * 30, b.spend * 30);
      if (enough && a.messageSpend / a.messages >= (b.messageSpend / b.messages) * 1.25) add('MESSAGE_COST', a.messageSpend / a.messages, b.messageSpend / b.messages);
      if (reasons.every((r) => r.type === 'SEASON') && b.messages * b.days >= 30 && a.messages <= b.messages * 0.8) add('MESSAGES', a.messages * 30, b.messages * 30);
      if (enough) {
        const each = (count: number, messages: number) => (count / (messages * 30)) * 100;
        if (each(now, a.messages) <= each(usual, b.messages) * 0.7) add('CONVERSION', each(now, a.messages), each(usual, b.messages));
      }
    }
    const prices = (list: typeof sold) => list.filter((o) => o.price > 0).map((o) => o.price);
    const [p, q] = [prices(sold), prices(soldBefore)];
    if (p.length >= 3 && q.length >= 10 && mean(p) >= mean(q) * 1.15) add('PRICE', mean(p), mean(q));
    const off = (r: DayRange) => data.orders.filter((o) => !o.live && o.booked !== null && inRange(o.booked, r)).length;
    if (off(range) >= 2 && off(range) >= (off(before) / 3) * 2) add('CANCELLED', off(range), off(before) / 3);
  }
  return { range, before, now, usual, change, clear, reasons };
}

// --- Where the profit can grow ---

export type ProfitStep =
  | { type: 'COLLECT'; count: number; total: number }
  /** What a booking from the ads costs (null when they brought none) against what it leaves. */
  | { type: 'ADS_BUDGET'; verdict: 'RAISE' | 'LOWER'; spend: number; cost: number | null; leaves: number }
  | { type: 'STOP_CAMPAIGN'; reason: 'NO_MESSAGES' | 'EXPENSIVE' | 'NO_BOOKINGS'; name: string; spend: number; now: number; usual: number }
  | { type: 'CUT_EXPENSES'; category: string; over: number }
  | { type: 'PUSH_PACKAGE'; name: string; profit: number; usual: number }
  /** Out of 100 of price, what the package leaves after the team and printing. */
  | { type: 'LOW_MARGIN'; name: string; keeps: number; usual: number }
  | { type: 'MOVE_DAYS'; good: number[]; weak: number[] }
  | { type: 'TAG_ORDERS'; count: number }
  | { type: 'ADD_PRICES'; count: number };

/** A year of work up to today. */
export const lastYear = (data: Business): DayRange => lastDays(data.today, 365);

/** Everything in the studio's own numbers that can add to the profit, money first. */
export function profitSteps(data: Business): ProfitStep[] {
  const steps: ProfitStep[] = [];
  const alerts = businessAlerts(data);
  for (const a of alerts) if (a.type === 'UNCOLLECTED') steps.push({ type: 'COLLECT', count: a.count, total: a.total });
  const advice = budgetAdvice(data);
  const budget = (verdict: 'RAISE' | 'LOWER') => {
    if (advice.verdict === verdict) steps.push({ type: 'ADS_BUDGET', verdict, spend: advice.spend, cost: advice.bookings > 0 ? advice.cost : null, leaves: advice.orderProfit });
  };
  budget('LOWER');
  const waste = alerts.flatMap((a) => (a.type === 'CAMPAIGN_WASTE' ? [a] : []));
  for (const a of waste.sort((x, y) => y.spend - x.spend).slice(0, 2)) {
    steps.push({ type: 'STOP_CAMPAIGN', reason: a.reason, name: a.name, spend: a.spend, now: a.now, usual: a.usual });
  }
  for (const a of alerts) {
    if (a.type === 'EXPENSES_UP' && a.category && a.category !== 'ADS') steps.push({ type: 'CUT_EXPENSES', category: a.category, over: a.now - a.usual });
  }

  const all = groupProfits(data, lastYear(data), 'PACKAGE');
  const known = all.filter((g) => g.orders >= ENOUGH_ORDERS);
  const usual = profitReport(data, lastYear(data)).averageProfit;
  const margin = sum(all, (g) => g.booked) > 0 ? sum(all, (g) => g.profit) / sum(all, (g) => g.booked) : 0;
  if (known.length >= 2) {
    const best = known.reduce((x, y) => (y.averageProfit > x.averageProfit ? y : x));
    if (usual > 0 && best.averageProfit >= usual * 1.2) steps.push({ type: 'PUSH_PACKAGE', name: best.ar, profit: best.averageProfit, usual });
    const worst = known.reduce((x, y) => (y.profit / y.booked < x.profit / x.booked ? y : x));
    if (margin > 0 && worst.profit / worst.booked <= margin * 0.6) {
      steps.push({ type: 'LOW_MARGIN', name: worst.ar, keeps: (worst.profit / worst.booked) * 100, usual: margin * 100 });
    }
  }

  budget('RAISE');
  const week = weekdayReport(data);
  const days = (verdict: string) => (week ? week.slots.filter((d) => d.verdict === verdict).map((d) => d.slot) : []);
  if (days('WEAK').length > 0) steps.push({ type: 'MOVE_DAYS', good: days('GOOD'), weak: days('WEAK') });
  const gaps = dataGaps(data);
  if (advice.spend > 0 && !advice.onlyAds && gaps.withoutSource > 0) steps.push({ type: 'TAG_ORDERS', count: gaps.withoutSource });
  if (gaps.withoutPrice > 0) steps.push({ type: 'ADD_PRICES', count: gaps.withoutPrice });
  return steps;
}

// --- What is missing ---

export interface DataGaps {
  /** Orders of the last year, and those to come, without a price. */
  withoutPrice: number;
  /** Already shot with a price but no team cost, so their profit may look too high. */
  withoutCrew: number;
  /** Orders whose booking day nobody recorded. */
  withoutBookedDay: number;
  /** Bookings of the last 90 days that do not say where the client came from, out of all of them. */
  withoutSource: number;
  bookings: number;
  /** The last day the ads reports cover. */
  adsUntil: number | null;
}

export function dataGaps(data: Business): DataGaps {
  const orders = data.orders.filter((o) => o.live && o.shoot !== null && o.shoot >= data.today - 364);
  const sold = soldIn(data, lastDays(data.today, 90));
  const covered = data.ads.flatMap((r) => Array.from({ length: 31 }, (_, i) => i + 1).filter((day) => hasDay(r.covered, day)).map((day) => firstDayOf(r.month) + day - 1));
  return {
    withoutPrice: orders.filter((o) => o.price <= 0).length,
    withoutCrew: orders.filter((o) => o.price > 0 && o.crew <= 0 && o.shoot! < data.today).length,
    withoutBookedDay: orders.filter((o) => o.booked === null).length,
    withoutSource: sold.filter((o) => o.source === null).length,
    bookings: sold.length,
    adsUntil: covered.length > 0 ? Math.max(...covered) : null,
  };
}

/** The newest bookings that do not say where the client came from. */
export const untagged = (data: Business) =>
  data.orders
    .filter((o) => isBooking(o) && o.source === null)
    .sort((a, b) => (b.booked ?? 0) - (a.booked ?? 0) || b.booking.createdAtMillis - a.booking.createdAtMillis)
    .filter((o) => (o.booked ?? dayOf(o.booking.createdAtMillis)) > data.today - 90);
