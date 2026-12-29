// The invented studios of business_cases.json as the app's own records.
import studios from '../../../../app/src/test/resources/business_cases.json';
import type { Booking, CrewAssignment, StudioExpense } from '../../types/studio';
import { adExpense, daysMask, type AdRecord } from '../adRecords';
import { ALL_DAYS, businessFacts, dayMillis, dayOf, type Business, type DayRange } from '../business';
import { serializePaymentHistory } from '../studioLogic';

export { studios };
export type Json = Record<string, never>;
const parts = (text: string) => text.split(/[-T:]/).map(Number);
export const millis = (text: string, hour = 15) => {
  if (!text) return 0;
  const [y, m, d, h = hour, min = 0, s = 0] = parts(text);
  return new Date(y, m - 1, d, h, min, s).getTime();
};
export const day = (text: string) => dayOf(millis(text));
export const month = (text: string) => Number(text.slice(0, 4)) * 12 + Number(text.slice(5, 7)) - 1;
export const iso = (d: number) => {
  const date = new Date(dayMillis(d));
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
};
export const ym = (m: number) => `${Math.floor(m / 12)}-${String((m % 12) + 1).padStart(2, '0')}`;
const mask = (text: string) => text.split(',').filter(Boolean).reduce((all, p) => (all | daysMask(Number(p.split('-')[0]), Number(p.split('-')[1] ?? p))) >>> 0, 0);
export const range = (r: string[] | null): DayRange => (r ? { from: day(r[0]), to: day(r[1]) } : ALL_DAYS);

export function booking([id, shoot, created, status, price, paid, crew, printing, packageName, occasionType, payments, , crewPaid]: unknown[]): Booking {
  return {
    id, clientName: `عميل ${id}`, status, packageName, occasionType, totalAmount: price, depositAmount: paid, photographerFee: crew, printCost: printing, photographerPaid: crewPaid,
    sessionDateMillis: millis(shoot as string), createdAtMillis: millis(created as string), extrasSummary: '', extrasTotal: 0, crewFees: {},
    paymentHistory: serializePaymentHistory((payments as Array<[string, number, string]>).map(([at, amount, note]) => ({ dateMillis: millis(at), amount, note, method: 'CASH' }))),
  } as unknown as Booking;
}
export function expensesOf(s: (typeof studios)[number]): StudioExpense[] {
  const ads = (s.ads as unknown as Array<Json>).map((r) => {
    const slots = (list: unknown) => (list as Array<[number, number, number | null]>).map(([at, spend, messages]) => ({ at, spend, messages }));
    return { ...(r as unknown as AdRecord), month: month(r.month), covered: mask(r.covered), hoursCovered: mask(r.hoursCovered), days: slots(r.days), hours: slots(r.hours) };
  });
  return [
    ...(s.expenses as Array<Record<string, unknown>>).map((e, i) => ({ id: `e${i}`, title: 'x', note: '', category: e.category, amount: e.amount, dateMillis: millis(e.date as string) })),
    ...ads.map(adExpense),
  ] as StudioExpense[];
}
/** The same studio with this order alone. */
export const alone = (s: (typeof studios)[number], id: string) =>
  ({ ...s, orders: (s.orders as unknown[][]).filter((o) => o[0] === id), assignments: (s.assignments as Array<Record<string, unknown>>).filter((a) => a.order === id) }) as unknown as typeof s;
export function facts(s: (typeof studios)[number]): Business {
  const copies = (s.assignments as Array<Record<string, unknown>>).map((a) => ({ bookingId: a.order, fee: a.fee, feePaid: a.paid })) as CrewAssignment[];
  const sources = (s.orders as unknown[][]).flatMap((o) => {
    const source = o[11] as [string, string] | null;
    return source ? [{ bookingId: o[0] as string, kind: source[0] as 'AD', campaign: source[1], updatedAtMillis: 0 }] : [];
  });
  return businessFacts((s.orders as unknown[][]).map(booking), expensesOf(s), copies, sources, millis(s.today));
}
