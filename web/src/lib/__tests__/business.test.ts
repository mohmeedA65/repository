import { describe, expect, it } from 'vitest';
import {
  adsSummary, adWeekdays, bookingDays, businessAlerts, campaignResults, compareMonths, compareYears, expensesByCategory, forecastNextMonth,
  groupProfits, hourReport, monthOfDay, monthResults, occasionOf, profitReport, seasonReport, sourceMix, usualLeadDays, weekdayReport, type DayRange,
} from '../business';
import { bookingsTrend, budgetAdvice, chattyCampaigns, dataGaps, profitSteps, testBudget } from '../businessAdvice';
import { financeReport } from '../finance';
import { booking, expensesOf, facts, iso, month, range, studios, ym, type Json } from './studios';

// The expected numbers of the invented studios come from a separate calculation, not from this code.

/** The expected answer, with every number that is only a rounding step away replaced by the one we got. */
function near(actual: unknown, expected: unknown): unknown {
  if (typeof actual === 'number' && typeof expected === 'number') return Math.abs(actual - expected) <= 1e-6 * Math.max(1, Math.abs(expected)) ? actual : expected;
  if (Array.isArray(actual) && Array.isArray(expected)) return expected.map((e, i) => near(actual[i], e));
  if (actual && expected && typeof actual === 'object' && typeof expected === 'object') {
    return Object.fromEntries(Object.entries(expected).map(([k, v]) => [k, near((actual as Record<string, unknown>)[k], v)]));
  }
  return expected;
}
/** The separate calculation names a package or a campaign by its search form. */
const folded = (name: string) => name.toLowerCase().replace(/[أإ]/g, 'ا').replace(/ة/g, 'ه').replace(/ى/g, 'ي');
const span = (r: DayRange) => [iso(r.from), iso(r.to)];
const without = (o: object, ...keys: string[]) => Object.fromEntries(Object.entries(o).filter(([k]) => !keys.includes(k)));

for (const s of studios) {
  describe(s.title, () => {
    const data = facts(s);
    const e = s.expected as unknown as Record<string, Array<Json> & Json>;
    const same = (actual: unknown, expected: unknown) => expect(actual).toEqual(near(actual, expected));
    const comparison = (c: ReturnType<typeof compareYears>) => c && { range: span(c.range), before: span(c.before), now: c.now, then: c.then };
    const dated = (r: { from: number; to: number } | null) => r && { ...r, from: iso(r.from), to: iso(r.to) };

    it('profit', () => {
      for (const p of e.profit) same(profitReport(data, range(p.range)), without(p, 'range'));
      same(monthResults(data, monthOfDay(data.today), 12).map((m) => ({ ...m, month: ym(m.month) })), e.months);
      for (const c of e.spent) same(expensesByCategory(data, range(c.range)), c.result);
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
      for (const c of e.mix) same(sourceMix(data, range(c.range)), c.result);
      for (const c of e.chatty) same(chattyCampaigns(data, range(c.range)).map((r) => r.key), c.result);
      same(dated(weekdayReport(data)), e.weekdays);
      same(dated(hourReport(data)), e.hours);
      same(dated(bookingDays(data)), e.bookingDays);
      same(adWeekdays(data), e.adWeekdays);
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
