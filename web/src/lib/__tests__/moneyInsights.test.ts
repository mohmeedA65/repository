import { describe, expect, it } from 'vitest';
import type { Booking, CrewAssignment, ExpenseCategory, StudioExpense } from '../../types/studio';
import { arabicCount, lateClientBalances, missingRecurringExpenses, moneyTips, monthlyIncome, monthOutlook, topPlaces } from '../moneyInsights';

const at = (y: number, m: number, d: number, h = 18) => new Date(y, m - 1, d, h).getTime();
const now = at(2026, 12, 23, 14);

const shoot = (id: string, sessionDateMillis: number, over: Partial<Booking> = {}): Booking =>
  ({
    id, clientName: `عميل ${id}`, clientPhone: '', packageName: '', sessionDateMillis, location: '', totalAmount: 5000,
    depositAmount: over.totalAmount ?? 5000, extrasSummary: '', extrasTotal: 0, printCost: 0, photographerFee: 0, crewFees: {},
    status: 'CONFIRMED', venueLat: null, venueLng: null, locationSessions: {}, ...over,
  }) as Booking;

const cost = (title: string, amount: number, dateMillis: number, category: ExpenseCategory = 'RENT'): StudioExpense =>
  ({ id: title + dateMillis, title, amount, dateMillis, category }) as StudioExpense;

describe('places', () => {
  it('ranks by visits and joins spelling differences', () => {
    const places = topPlaces(
      [
        shoot('1', at(2026, 5, 1), { location: 'قاعة الماسة', totalAmount: 4000 }),
        shoot('2', at(2026, 6, 1), { location: 'الماسه', totalAmount: 6000 }),
        shoot('3', at(2026, 7, 1), { location: 'قاعة الماسة https://maps.app.goo.gl/abc', totalAmount: 8000 }),
        shoot('4', at(2026, 8, 1), { location: 'حديقة الأزهر', totalAmount: 30000 }),
        shoot('5', at(2026, 9, 1)),
        shoot('coming', at(2026, 12, 30), { location: 'حديقة الأزهر' }),
        shoot('off', at(2026, 9, 1), { location: 'حديقة الأزهر', status: 'CANCELLED' }),
      ],
      now,
      'ar'
    );
    expect(places.map((p) => [p.name, p.visits, p.income])).toEqual([['قاعة الماسة', 3, 18000], ['حديقة الأزهر', 1, 30000]]);
  });

  it('joins a pin-only order to the named place there, but never two names', () => {
    const pin = { venueLat: 30.05, venueLng: 31.23 };
    const places = topPlaces(
      [
        shoot('1', at(2026, 5, 1), { location: 'قاعة النيل', ...pin }),
        shoot('2', at(2026, 6, 1), { location: 'https://maps.app.goo.gl/xyz', venueLat: 30.0505, venueLng: 31.2303 }),
        shoot('3', at(2026, 7, 1), { location: 'قاعة الماسة', ...pin }),
        shoot('4', at(2026, 7, 1), { venueLat: 30.2, venueLng: 31.5 }),
      ],
      now,
      'ar'
    );
    expect(places.map((p) => p.visits).sort()).toEqual([1, 1, 2]);
    expect(places).toHaveLength(3);
    expect(places.some((p) => p.name === 'مكان على الخريطة')).toBe(true);
  });
});

describe('this month', () => {
  it('expects a bill that came in the last two months', () => {
    const bills = missingRecurringExpenses(
      [
        cost('إيجار شهر 10', 3000, at(2026, 10, 1)), cost('ايجار نوفمبر', 3500, at(2026, 11, 1)), cost('كهرباء', 400, at(2026, 11, 5)),
        cost('إنترنت', 300, at(2026, 10, 3)), cost('إنترنت', 300, at(2026, 11, 3)), cost('إنترنت', 300, at(2026, 12, 3)),
        ...[1, 2, 3].flatMap((d) => [cost('بنزين', 100, at(2026, 10, d)), cost('بنزين', 100, at(2026, 11, d))]),
      ],
      now
    );
    expect(bills.map((b) => [b.title, b.amount])).toEqual([['ايجار', 3500]]);
  });

  it('knows a bill typed another way', () => {
    const rent = [cost('إيجار شهر 10', 4000, at(2026, 10, 3)), cost('إيجار الاستوديو', 4000, at(2026, 11, 3))];
    expect(missingRecurringExpenses(rent, now).map((b) => b.title)).toEqual(['إيجار الاستوديو']);
    const ads = [cost('إعلان فيسبوك', 600, at(2026, 10, 2), 'ADS'), cost('إعلان فيسبوك', 600, at(2026, 11, 2), 'ADS')];
    expect(missingRecurringExpenses([...ads, cost('إعلان ممول', 900, at(2026, 12, 2), 'ADS')], now)).toEqual([]);
    const bills = [10, 11].flatMap((m) => [cost('فاتورة الكهرباء', 300, at(2026, m, 5)), cost('فاتورة النت', 200, at(2026, m, 6))]);
    expect(missingRecurringExpenses(bills, now)).toHaveLength(2);
  });

  it('takes those bills off and compares with the usual profit', () => {
    const outlook = monthOutlook(
      [
        shoot('oct', at(2026, 10, 10), { totalAmount: 13000 }), shoot('nov', at(2026, 11, 10), { totalAmount: 13000 }),
        shoot('dec', at(2026, 12, 10), { totalAmount: 10000 }), shoot('soon', at(2026, 12, 28), { totalAmount: 8000 }),
      ],
      [cost('إيجار', 3000, at(2026, 10, 1)), cost('إيجار', 3000, at(2026, 11, 1))],
      now
    );
    expect(outlook).toMatchObject({ expectedProfit: 15000, missingTotal: 3000, upcomingShoots: 1, differencePercent: 50 });
  });

  it('lists finished shoots with money left, oldest first', () => {
    const late = lateClientBalances(
      [
        shoot('new', at(2026, 12, 20), { depositAmount: 1000 }), shoot('old', at(2026, 3, 1), { depositAmount: 0 }),
        shoot('today', at(2026, 12, 23, 10), { depositAmount: 0 }), shoot('settled', at(2026, 5, 1)),
      ],
      now
    );
    expect(late.map((b) => b.id)).toEqual(['old', 'new']);
  });

  it('gives six months of income ending with this one', () => {
    const months = monthlyIncome([shoot('a', at(2026, 12, 1)), shoot('b', at(2026, 7, 1)), shoot('c', at(2026, 6, 1))], now);
    expect(months.map((m) => m.income)).toEqual([5000, 0, 0, 0, 0, 5000]);
  });
});

describe('suggestions', () => {
  it('needs enough orders before saying anything', () => {
    expect(moneyTips([shoot('1', at(2026, 12, 1), { location: 'المعادي' })], [], [], 'ج.م', now, 'ar')).toEqual([]);
  });

  it('come from the real numbers', () => {
    const fridays = Array.from({ length: 14 }, (_, i) =>
      shoot(`f${i}`, at(2026, 9, 4) - i * 7 * 86_400_000, {
        location: 'قاعة الماسة', totalAmount: i % 2 === 0 ? 12000 : 4000, packageName: i % 2 === 0 ? 'زفاف كامل' : 'سيشن',
      })
    );
    const tips = moneyTips(
      [...fridays, shoot('thin', at(2026, 12, 26), { totalAmount: 2000, photographerFee: 1800 })],
      [
        cost('إيجار', 3000, at(2026, 10, 1)), cost('إيجار', 3000, at(2026, 11, 1)),
        cost('إعلان', 500, at(2026, 10, 2), 'ADS'), cost('إعلان', 700, at(2026, 11, 2), 'ADS'), cost('إعلان', 2000, at(2026, 12, 2), 'ADS'),
      ],
      [{ bookingId: 'f0', memberName: 'كريم', memberEmail: 'k@x.com', collectedAmount: 900, cashHandedOver: false } as CrewAssignment],
      'ج.م',
      now,
      'ar'
    );
    expect(tips.map((t) => t.id)).toEqual([
      'cash_with_team', 'recurring_إيجار', 'low_margin', 'expense_jump', 'busy_day', 'best_package', 'partner_place',
    ]);
    expect(tips.find((t) => t.id === 'busy_day')!.title).toContain('الجمعة');
    expect(tips.find((t) => t.id === 'partner_place')!.title).toContain('14 مرة');
  });
});

it('counts in Egyptian Arabic', () => {
  expect([1, 2, 4, 12].map((n) => arabicCount(n, 'مرة', 'مرتين', 'مرات'))).toEqual(['مرة', 'مرتين', '4 مرات', '12 مرة']);
  expect(arabicCount(25, 'تصوير واحد', 'تصويرين', 'تصويرات')).toBe('25 تصوير');
});
