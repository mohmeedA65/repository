import { describe, expect, it } from 'vitest';
import fixture from '../../../../app/src/test/resources/order_text_cases.json';
import { readOrderText } from '../orderText';

interface Case {
  title: string; text: string; packages?: string[]; name?: string; phones?: string[]; date?: string; time?: string; package?: string;
  saved?: boolean; occasion?: string; location?: string; total?: number; deposit?: number; remaining?: number; payment?: string;
  packagePrices?: number[]; places?: string[]; orderPrices?: number[]; notes?: string[]; warnings?: string[];
}
const now = new Date(fixture.today[0], fixture.today[1] - 1, fixture.today[2], 10);
const two = (n: number) => String(n).padStart(2, '0');

describe('order text (same cases as Android)', () => {
  for (const c of fixture.cases as Case[]) {
    it(c.title, () => {
      const packages = (c.packages ?? []).map((name, i) => ({ name, price: c.packagePrices?.[i] ?? 0 }));
      const r = readOrderText(c.text, { packages, places: c.places, prices: c.orderPrices }, now);
      expect({
        name: r.clientName, phones: r.phones, package: r.packageName, saved: r.packageIsSaved, occasion: r.occasion, location: r.location,
        date: r.date ? `${r.date.year}-${two(r.date.month)}-${two(r.date.day)}` : '',
        time: r.time ? `${two(r.time.hour)}:${two(r.time.minute)}` : '',
        total: r.total, deposit: r.deposit, remaining: r.remaining, payment: r.payment, notes: r.notes, warnings: r.warnings,
      }).toEqual({
        name: c.name ?? '', phones: c.phones ?? [], package: c.package ?? '', saved: c.saved ?? false, occasion: c.occasion ?? '',
        location: c.location ?? '', date: c.date ?? '', time: c.time ?? '', total: c.total ?? null, deposit: c.deposit ?? null,
        remaining: c.remaining ?? null, payment: c.payment ?? null,
        notes: c.notes ?? [], warnings: c.warnings ?? [],
      });
    });
  }

  it('reads nothing from nothing', () => {
    expect(readOrderText('  \n ', {}, now)).toMatchObject({ clientName: '', phones: [], date: null, notes: [] });
  });
});
