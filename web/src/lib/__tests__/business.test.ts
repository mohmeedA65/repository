import { describe, expect, it } from 'vitest';
import studios from '../../../../app/src/test/resources/business_cases.json';
import type { Booking, CrewAssignment, StudioExpense } from '../../types/studio';
import { adExpense, daysMask, type AdRecord } from '../adRecords';
import {
  adsSummary, ALL_DAYS, bookingDays, businessAlerts, businessFacts, campaignResults, compareMonths, compareYears, dayMillis, dayOf, forecastNextMonth,
  groupProfits, hourReport, monthOfDay, monthResults, occasionOf, profitReport, seasonReport, usualLeadDays, weekdayReport, type Business, type DayRange,
} from '../business';
import { bookingsTrend, budgetAdvice, dataGaps, profitSteps, testBudget } from '../businessAdvice';
import { financeReport } from '../finance';
import { serializePaymentHistory } from '../studioLogic';

// Invented studios. The expected numbers come from a separate calculation, not from this code.
type Json = Record<string, never>;
const parts = (text: string) => text.split(/[-T:]/).map(Number);
const millis = (text: string, hour = 15) => {
  if (!text) return 0;
  const [y, m, d, h = hour, min = 0, s = 0] = parts(text);
  return new Date(y, m - 1, d, h, min, s).getTime();
};
const day = (text: string) => dayOf(millis(text));
const month = (text: string) => Number(text.slice(0, 4)) * 12 + Number(text.slice(5, 7)) - 1;
const iso = (d: number) => {
  const date = new Date(dayMillis(d));
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
};
const ym = (m: number) => `${Math.floor(m / 12)}-${String((m % 12) + 1).padStart(2, '0')}`;
const mask = (text: string) => text.split(',').filter(Boolean).reduce((all, p) => (all | daysMask(Number(p.split('-')[0]), Number(p.split('-')[1] ?? p))) >>> 0, 0);
const range = (r: string[] | null): DayRange => (r ? { from: day(r[0]), to: day(r[1]) } : ALL_DAYS);

function booking([id, shoot, created, status, price, paid, crew, printing, packageName, occasionType, payments, , crewPaid]: unknown[]): Booking {
  return {
    id, status, packageName, occasionType, totalAmount: price, depositAmount: paid, photographerFee: crew, printCost: printing, photographerPaid: crewPaid,
    sessionDateMillis: millis(shoot as string), createdAtMillis: millis(created as string), extrasSummary: '', extrasTotal: 0, crewFees: {},
    paymentHistory: serializePaymentHistory((payments as Array<[string, number, string]>).map(([at, amount, note]) => ({ dateMillis: millis(at), amount, note, method: 'CASH' }))),
  } as unknown as Booking;
}
function expensesOf(s: (typeof studios)[number]): StudioExpense[] {
  const ads = (s.ads as unknown as Array<Json>).map((r) => {
    const slots = (list: unknown) => (list as Array<[number, number, number | null]>).map(([at, spend, messages]) => ({ at, spend, messages }));
    return { ...(r as unknown as AdRecord), month: month(r.month), covered: mask(r.covered), hoursCovered: mask(r.hoursCovered), days: slots(r.days), hours: slots(r.hours) };
  });
  return [
    ...(s.expenses as Array<Record<string, unknown>>).map((e, i) => ({ id: `e${i}`, title: 'x', note: '', category: e.category, amount: e.amount, dateMillis: millis(e.date as string) })),
    ...ads.map(adExpense),
  ] as StudioExpense[];
}
function facts(s: (typeof studios)[number]): Business {
  const copies = (s.assignments as Array<Record<string, unknown>>).map((a) => ({ bookingId: a.order, fee: a.fee, feePaid: a.paid })) as CrewAssignment[];
  const sources = (s.orders as unknown[][]).flatMap((o) => {
    const source = o[11] as [string, string] | null;
    return source ? [{ bookingId: o[0] as string, kind: source[0] as 'AD', campaign: source[1], updatedAtMillis: 0 }] : [];
  });
  return businessFacts((s.orders as unknown[][]).map(booking), expensesOf(s), copies, sources, millis(s.today));
}

/** The same shape as the expected answers, with numbers rounded so 0.1 + 0.2 is 0.3. */
function plain(value: unknown): unknown {
  if (typeof value === 'number') return Number(value.toFixed(6)) + 0;
  if (Array.isArray(value)) return value.map(plain);
  if (value && typeof value === 'object') return Object.fromEntries(Object.entries(value).map(([k, v]) => [k, plain(v)]));
  return value;
}
/** The separate calculation names a package or a campaign by its search form. */
const folded = (name: string) => name.toLowerCase().replace(/[أإ]/g, 'ا').replace(/ة/g, 'ه').replace(/ى/g, 'ي');
const span = (r: DayRange) => [iso(r.from), iso(r.to)];
const without = (o: object, ...keys: string[]) => Object.fromEntries(Object.entries(o).filter(([k]) => !keys.includes(k)));

for (const s of studios) {
  describe(s.title, () => {
    const data = facts(s);
    const e = s.expected as unknown as Record<string, Array<Json> & Json>;
    const same = (actual: unknown, expected: unknown) => expect(plain(actual)).toEqual(plain(expected));
    const comparison = (c: ReturnType<typeof compareYears>) => c && { range: span(c.range), before: span(c.before), now: c.now, then: c.then };
    const dated = (r: { from: number; to: number } | null) => r && { ...r, from: iso(r.from), to: iso(r.to) };

    it('profit', () => {
      for (const p of e.profit) same(profitReport(data, range(p.range)), without(p, 'range'));
      same(monthResults(data, monthOfDay(data.today), 12).map((m) => ({ ...m, month: ym(m.month) })), e.months);
      for (const c of e.compareMonths) same(comparison(compareMonths(data, month(c.month), month(c.other))), c.result);
      for (const c of e.compareYears) same(comparison(compareYears(data, c.year)), c.result);
    });
    it('says the same as the finance screen', () => {
      const all = (s.orders as unknown[][]).map(booking);
      for (const m of monthResults(data, monthOfDay(data.today), 24)) {
        const finance = financeReport(all, expensesOf(s), { year: Math.floor(m.month / 12), month: m.month % 12 });
        same([m.orders, m.booked, m.netProfit], [finance.bookingsCount, finance.revenue, finance.netProfit]);
      }
    });
    it('packages and occasions', () => {
      for (const g of e.packages) same(groupProfits(data, range(g.range), 'PACKAGE').map((r) => without(r, 'ar', 'en')), g.result);
      for (const g of e.occasions) same(groupProfits(data, range(g.range), 'OCCASION').map((r) => without(r, 'ar', 'en')), g.result);
    });
    it('ads', () => {
      for (const c of e.campaigns) {
        same(campaignResults(data, range(c.range)).map((r) => ({ ...without(r, 'name'), from: r.from && iso(r.from), to: r.to && iso(r.to) })), c.result);
      }
      for (const c of e.summaries) same(adsSummary(data, range(c.range)), without(c, 'range'));
      same(dated(weekdayReport(data)), e.weekdays);
      same(dated(hourReport(data)), e.hours);
      same(dated(bookingDays(data)), e.bookingDays);
    });
    it('seasons and next month', () => {
      const kinds = ['ALL', 'WEDDING', 'ENGAGEMENT'] as const;
      same(kinds.map((k) => seasonReport(data, k)).map((r) => r && { ...r, from: ym(r.from), to: ym(r.to) }), e.seasons);
      same(kinds.map((k) => usualLeadDays(data, k)), e.leads);
      const f = forecastNextMonth(data);
      same(f && { ...f, month: ym(f.month), tests: f.tests.map((t) => [ym(t.month), t.expected, t.actual]) }, e.forecast);
    });
    it('advice', () => {
      const budget = budgetAdvice(data);
      same({ ...budget, range: span(budget.range) }, e.budget);
      same(dated(testBudget(data)), e.testBudget);
      const trend = bookingsTrend(data);
      same({ ...trend, range: span(trend.range), before: span(trend.before) }, e.trend);
      same(profitSteps(data).map((p) => ({ ...p, ...('name' in p && { name: folded(p.name) }) })), e.steps);
      const gaps = dataGaps(data);
      same({ ...gaps, adsUntil: gaps.adsUntil === null ? null : iso(gaps.adsUntil) }, e.gaps);
    });
    it('alerts', () => {
      const shown = businessAlerts(data).map((a) => ({
        ...a,
        ...('oldest' in a && { oldest: iso(a.oldest) }),
        ...('from' in a && { from: iso(a.from), to: iso(a.to) }),
        ...('month' in a && { month: ym(a.month) }),
        ...('name' in a && { name: folded(a.name) }),
      }));
      same(shown, e.alerts);
    });
  });
}

describe('kinds of occasions', () => {
  it('joins different words for the same work, never two kinds', () => {
    const key = (text: string) => occasionOf(text)?.key ?? null;
    expect(['فرح', 'حفل الزفاف', 'Wedding', 'خطوبة ومها', 'كتب الكتاب', ''].map(key)).toEqual(['WEDDING', 'WEDDING', 'WEDDING', 'ENGAGEMENT', 'KETAB', null]);
    expect(occasionOf('فرح وحنة')).toMatchObject({ key: 'فرح وحنه' });
    expect(occasionOf(' فرح وخطوبة ')).toEqual({ key: 'فرح وخطوبه', ar: 'فرح وخطوبة', en: 'فرح وخطوبة' });
    expect(key('عيد زواج')).toBe('عيد زواج');
    expect(key('حفلة شركة')).toBe('حفله شركه');
  });
});
