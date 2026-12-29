import { describe, expect, it } from 'vitest';
import fixture from '../../../../app/src/test/resources/ad_report_cases.json';
import type { StudioExpense } from '../../types/studio';
import { adExpense, adNote, adRecordId, daysMask, mergeAdRecord, readAdRecord, type AdRecord, type AdSlot } from '../adRecords';
import { adCurrency, adSheetOf, guessAdColumns, readAdNumber, readAdReport, type AdColumns } from '../adReport';

interface CaseRecord {
  id: string; campaign: string; month: string; spend: number; messages: number | null; interested: number | null; budget: number | null; budgetKind: string;
  covered: string; days: Array<[number, number, number | null]>; hours: Array<[number, number, number | null]>; hoursCovered: string; recordedByHand: boolean;
}
const mask = (text: string) => text.split(',').filter(Boolean).reduce((all, part) => {
  const [from, to] = part.split('-').map(Number);
  return (all | daysMask(from, to ?? from)) >>> 0;
}, 0);
const month = (text: string) => Number(text.slice(0, 4)) * 12 + Number(text.slice(5)) - 1;
const slots = (list: Array<[number, number, number | null]>): AdSlot[] => list.map(([at, spend, messages]) => ({ at, spend, messages }));
const record = (c: CaseRecord): AdRecord => ({
  id: c.id, campaign: c.campaign, month: month(c.month), spend: c.spend, messages: c.messages, interested: c.interested, budget: c.budget,
  budgetKind: c.budgetKind as AdRecord['budgetKind'], covered: mask(c.covered), days: slots(c.days), hours: slots(c.hours),
  hoursCovered: mask(c.hoursCovered), recordedByHand: c.recordedByHand,
});

describe('ads reports (same cases as Android)', () => {
  for (const c of fixture.reports as unknown as Array<Record<string, unknown> & { title: string; grid: string[][]; rate: number; today: string; choose?: AdColumns; records?: CaseRecord[]; problems?: unknown[] }>) {
    it(c.title, () => {
      const sheet = adSheetOf(c.grid);
      const columns = { ...guessAdColumns(sheet), ...c.choose };
      const report = readAdReport(sheet, columns, c.rate, c.today);
      expect(report.problems).toEqual(c.problems ?? []);
      if (c.problems) return;
      expect(report.records).toEqual(c.records!.map(record));
      expect({ currency: adCurrency(sheet.headers[columns.SPEND!]), from: report.from, to: report.to, spend: report.spend, messages: report.messages, byDay: report.byDay, byHour: report.byHour })
        .toEqual({ currency: c.currency, from: c.from, to: c.to, spend: c.spend, messages: c.messages, byDay: c.byDay, byHour: c.byHour });
    });
  }
  for (const c of fixture.merges as unknown as Array<{ title: string; old: CaseRecord | null; fresh: CaseRecord; expected: CaseRecord | null }>) {
    it(c.title, () => expect(mergeAdRecord(c.old && record(c.old), record(c.fresh))).toEqual(c.expected && record(c.expected)));
  }
  it('is written as an expense and read back the same', () => {
    for (const c of fixture.notes as unknown as Array<{ record: CaseRecord; note: string; amount: number; day: number }>) {
      const r = record(c.record);
      const e = adExpense(r) as StudioExpense;
      expect({ id: e.id, note: e.note, amount: e.amount, day: new Date(e.dateMillis).getDate() }).toEqual({ id: c.record.id, note: c.note, amount: c.amount, day: c.day });
      expect(readAdRecord(e)).toEqual(r);
    }
  });
  it('fits a full month into the note', () => {
    const days = Array.from({ length: 31 }, (_, i) => ({ at: i + 1, spend: 1234.56, messages: 123 }));
    const hours = Array.from({ length: 24 }, (_, i) => ({ at: i, spend: 1234.56, messages: 123 }));
    const full = { ...record((fixture.notes[0] as unknown as { record: CaseRecord }).record), month: 2026 * 12 + 11, days, hours, covered: daysMask(1, 31), hoursCovered: daysMask(1, 31), interested: 99, budget: 5000.5, budgetKind: 'DAILY' as const };
    const note = adNote(full);
    expect(note.length).toBeLessThanOrEqual(1000);
    expect(readAdRecord({ ...adExpense(full), userId: '', createdAtMillis: 0, updatedAtMillis: 0 })?.days).toEqual(days);
  });
  it('reads numbers', () => {
    for (const [text, value] of fixture.numbers as Array<[string, number | null]>) expect([text, readAdNumber(text)]).toEqual([text, value]);
  });
  it('gives each campaign and month its own id', () => {
    expect(adRecordId(month('2026-12'), ' أفراح  الشتا ')).toBe(adRecordId(month('2026-12'), 'افراح الشتا'));
    expect(adRecordId(month('2026-11'), 'أفراح الشتا')).not.toBe(adRecordId(month('2026-12'), 'أفراح الشتا'));
  });
});
