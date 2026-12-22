// Money totals for one month or for all time. Mirrors ExpenseAndTeamAnalytics on Android.
import type { Booking, StudioExpense } from '../types/studio';
import { calculateFinancials } from './studioLogic';

export interface FinancePeriod {
  year: number;
  /** 0 = January. */
  month: number;
}

export interface FinanceReport {
  bookingsCount: number;
  revenue: number;
  collected: number;
  remaining: number;
  printCosts: number;
  crewCosts: number;
  expenses: number;
  netProfit: number;
  /** How much of the revenue was collected, 0 to 100. */
  collectedPercent: number;
}

export function periodOf(millis: number): FinancePeriod {
  const d = new Date(millis);
  return { year: d.getFullYear(), month: d.getMonth() };
}

export function shiftPeriod(period: FinancePeriod, months: number): FinancePeriod {
  const d = new Date(period.year, period.month + months, 1);
  return { year: d.getFullYear(), month: d.getMonth() };
}

export function isInPeriod(millis: number, period: FinancePeriod | null): boolean {
  if (!period) return true;
  if (!millis) return false;
  const p = periodOf(millis);
  return p.year === period.year && p.month === period.month;
}

/** Totals for a month, or for everything when `period` is null. Cancelled orders never count. */
export function financeReport(
  bookings: Booking[],
  expenses: StudioExpense[],
  period: FinancePeriod | null
): FinanceReport {
  const report: FinanceReport = {
    bookingsCount: 0,
    revenue: 0,
    collected: 0,
    remaining: 0,
    printCosts: 0,
    crewCosts: 0,
    expenses: 0,
    netProfit: 0,
    collectedPercent: 0,
  };
  for (const b of bookings) {
    if (b.status === 'CANCELLED' || !isInPeriod(b.sessionDateMillis, period)) continue;
    const fin = calculateFinancials(b);
    report.bookingsCount += 1;
    report.revenue += fin.finalTotal;
    report.collected += fin.depositAmount;
    report.remaining += fin.remaining;
    report.printCosts += fin.printCost;
    report.crewCosts += fin.photographerFee;
  }
  for (const e of expenses) {
    if (isInPeriod(e.dateMillis, period)) report.expenses += Math.max(0, e.amount || 0);
  }
  report.netProfit = report.revenue - report.printCosts - report.crewCosts - report.expenses;
  report.collectedPercent =
    report.revenue > 0 ? Math.min(100, Math.max(0, Math.round((report.collected / report.revenue) * 100))) : 0;
  return report;
}
