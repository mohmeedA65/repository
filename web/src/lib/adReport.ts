// Reads a campaign report exported from Meta Ads Manager. Same rules as AdReport on Android.
// Nothing is guessed: a column that is not recognised is chosen by the person, and a value or a period
// that can be read two ways stops the import instead of putting a wrong number in the profit.
import { cents, campaignKey, adRecordId, daysInMonth, daysMask, sumMessages, type AdRecord, type AdSlot } from './adRecords';
import { normalizeArabicSearch, normalizeToLatin } from './studioLogic';
import { dayOf } from './business';
import type { BusinessWords } from './businessWords';

export type AdColumn =
  | 'CAMPAIGN' | 'AD_SET' | 'DAY' | 'FROM' | 'TO' | 'HOUR' | 'SPEND' | 'MESSAGES' | 'RESULTS' | 'RESULT_KIND' | 'BUDGET' | 'BUDGET_KIND';
export type AdColumns = Partial<Record<AdColumn, number>>;

export interface AdSheet {
  headers: string[];
  /** [number] is the row as the file shows it. */
  rows: Array<{ number: number; cells: string[] }>;
}

export type AdProblem =
  | { code: 'NO_CAMPAIGN' | 'NO_SPEND' | 'NO_DATES' | 'NO_ROWS' }
  /** A total over more than one month: the report has to be split by day. */
  | { code: 'MANY_MONTHS'; from: string; to: string }
  | { code: 'BAD_DATE' | 'BAD_AMOUNT'; row: number; text: string }
  | { code: 'OVERLAP'; campaign: string };

export interface AdReport {
  records: AdRecord[];
  /** First and last day, "2026-12-01". */
  from: string;
  to: string;
  spend: number;
  messages: number | null;
  byDay: boolean;
  byHour: boolean;
  problems: AdProblem[];
}

/** "2026-12-01" as the number of its day. */
export function isoDay(iso: string): number {
  const [year, month, day] = iso.split('-').map(Number);
  return dayOf(new Date(year, month - 1, day, 12).getTime());
}

/** What stopped the import and what to do about it. */
export function adProblemText(p: AdProblem, words: BusinessWords): string {
  const t = (ar: string, en: string) => words.say(ar, en);
  switch (p.code) {
    case 'NO_CAMPAIGN':
      return t('مش لاقي عمود اسم الحملة. اختاره تحت.', 'The campaign name column was not found. Choose it below.');
    case 'NO_SPEND':
      return t('مش لاقي عمود المبلغ اللي اتصرف (Amount spent). اختاره تحت.', 'The amount spent column was not found. Choose it below.');
    case 'NO_DATES':
      return t('مش لاقي تاريخ في الملف. اختار عمود اليوم تحت، أو صدّر التقرير تاني مقسوم بالأيام.', 'The file has no dates. Choose the day column below, or export the report again split by day.');
    case 'NO_ROWS':
      return t('مفيش حملات صرفت فلوس في الملف ده.', 'No campaign in this file spent anything.');
    case 'MANY_MONTHS':
      return t(
        `الملف ده فيه مجموع أكتر من شهر (${words.period({ from: isoDay(p.from), to: isoDay(p.to) })})، فمش هعرف كل شهر صرف كام. صدّره تاني مقسوم بالأيام.`,
        `This file adds up more than one month (${words.period({ from: isoDay(p.from), to: isoDay(p.to) })}), so the cost of each month is not known. Export it again split by day.`
      );
    case 'BAD_DATE':
      return t(`صف ${p.row}: مش قادر أقرا التاريخ «${p.text}».`, `Row ${p.row}: the date "${p.text}" can't be read.`);
    case 'BAD_AMOUNT':
      return t(`صف ${p.row}: مش قادر أقرا الرقم «${p.text}».`, `Row ${p.row}: the number "${p.text}" can't be read.`);
    default:
      return t(`حملة «${p.campaign}» متكررة على نفس الأيام جوه الملف. صدّره تاني مقسوم بالأيام.`, `"${p.campaign}" appears twice for the same days in the file. Export it again split by day.`);
  }
}

/** The code of the studio's own currency: "ج.م" is EGP. Empty when it is written in a way that does not say. */
export function currencyCode(currency: string): string {
  const text = currency.trim().toUpperCase();
  if (/^[A-Z]{3}$/.test(text)) return text;
  const names: Record<string, string> = { 'ج.م': 'EGP', 'جم': 'EGP', 'جنيه': 'EGP', 'ر.س': 'SAR', 'ريال': 'SAR', 'د.إ': 'AED', 'درهم': 'AED', 'د.ك': 'KWD', 'ر.ق': 'QAR', $: 'USD', '€': 'EUR' };
  return names[text] ?? names[text.replace(/\.$/, '')] ?? '';
}

const headingKey = (raw: string): string =>
  normalizeArabicSearch(raw).replace(/[^\p{L}\p{N}]+/gu, ' ').trim();
const has = (key: string, ...words: string[]) => words.some((w) => key.includes(w));

/** What a heading means, in English or Arabic, or null. */
export function adColumnOf(heading: string): AdColumn | null {
  const key = headingKey(heading);
  if (['campaign name', 'campaign', 'اسم الحمله', 'الحمله', 'اسم الحمله الاعلانيه', 'الحمله الاعلانيه'].includes(key)) return 'CAMPAIGN';
  if (['ad set name', 'اسم المجموعه الاعلانيه', 'اسم مجموعه الاعلانات'].includes(key)) return 'AD_SET';
  if (has(key, 'budget type', 'نوع الميزانيه', 'نوع ميزانيه')) return 'BUDGET_KIND';
  if (['campaign budget', 'ad set budget', 'budget', 'الميزانيه', 'ميزانيه الحمله', 'ميزانيه المجموعه الاعلانيه'].includes(key)) return 'BUDGET';
  if (key.startsWith('time of day') || key === 'hour' || key === 'الساعه' || (has(key, 'وقت', 'توقيت') && has(key, 'اليوم'))) return 'HOUR';
  if (['day', 'date', 'week', 'month', 'اليوم', 'التاريخ', 'الاسبوع', 'الشهر'].includes(key)) return 'DAY';
  if (/^reporting starts?$/.test(key) || (has(key, 'بدء', 'بدايه') && has(key, 'تقرير', 'التقارير'))) return 'FROM';
  if (/^reporting ends?$/.test(key) || (has(key, 'نهايه', 'انتهاء') && has(key, 'تقرير', 'التقارير'))) return 'TO';
  if (/^(amount spent|spend)\b/.test(key) || (has(key, 'المبلغ') && has(key, 'انفاق', 'منفق', 'صرف'))) return 'SPEND';
  const isCost = key.startsWith('cost') || has(key, 'تكلفه');
  if (!isCost && (key.includes('messaging conversations started') || (has(key, 'محادث') && has(key, 'بدا', 'بدء', 'بدو')))) return 'MESSAGES';
  if (['results', 'النتايج'].includes(key)) return 'RESULTS';
  if (['result indicator', 'result type', 'نوع النتيجه', 'موشر النتيجه', 'موشر النتايج'].includes(key)) return 'RESULT_KIND';
  return null;
}

const isMessagingKind = (value: string): boolean =>
  /messaging[_ ]conversations?[_ ]started/i.test(value) || headingKey(value).includes('محادث');

/** The headings and the rows under them. Some files have a title above the headings. */
export function adSheetOf(grid: string[][]): AdSheet {
  const top = grid.slice(0, 15);
  let at = top.findIndex((row) => row.filter((c) => adColumnOf(c ?? '')).length >= 2);
  if (at < 0) at = Math.max(0, top.findIndex((row) => row.filter((c) => (c ?? '').trim()).length >= 3));
  return {
    headers: (grid[at] ?? []).map((c) => (c ?? '').trim()),
    rows: grid
      .map((cells, i) => ({ number: i + 1, cells: cells.map((c) => (c ?? '').trim()) }))
      .slice(at + 1)
      .filter((r) => r.cells.some(Boolean)),
  };
}

/** The columns this file names clearly. Messages come from "Results" only when the file says what a result is. */
export function guessAdColumns(sheet: AdSheet): AdColumns {
  const columns: AdColumns = {};
  sheet.headers.forEach((heading, i) => {
    const column = adColumnOf(heading);
    if (column && columns[column] === undefined) columns[column] = i;
  });
  if (columns.MESSAGES === undefined && columns.RESULTS !== undefined && columns.RESULT_KIND !== undefined) {
    const kind = columns.RESULT_KIND;
    if (sheet.rows.some((r) => isMessagingKind(r.cells[kind] ?? ''))) columns.MESSAGES = columns.RESULTS;
  }
  return columns;
}

/** "Amount spent (USD)" is USD. Empty when the heading does not say. */
export function adCurrency(heading: string): string {
  const code = /\(\s*([A-Za-z]{3})\s*\)/.exec(heading)?.[1]?.toUpperCase();
  if (code) return code;
  return /ج\s*\.?\s*م/.test(heading) ? 'EGP' : '';
}

interface Day { year: number; month: number; day: number }
const isReal = (d: Day) =>
  d.year >= 2004 && d.year <= 2100 && d.month >= 1 && d.month <= 12 && d.day >= 1 && d.day <= daysInMonth(d.year * 12 + d.month - 1);
const iso = (d: Day) => `${d.year}-${String(d.month).padStart(2, '0')}-${String(d.day).padStart(2, '0')}`;
const NUMERIC = /^(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{4})$/;

function readDay(raw: string, dayFirst: boolean | null): Day | null {
  const value = normalizeToLatin(raw).trim().replace(/[T ]\d{1,2}:\d{2}(:\d{2})?.*$/, '');
  const standard = /^(\d{4})[/.\-](\d{1,2})[/.\-](\d{1,2})$/.exec(value);
  let day: Day | null = null;
  if (standard) day = { year: Number(standard[1]), month: Number(standard[2]), day: Number(standard[3]) };
  const numeric = NUMERIC.exec(value);
  if (numeric) {
    const [a, b, year] = [Number(numeric[1]), Number(numeric[2]), Number(numeric[3])];
    const first = a > 12 ? true : b > 12 ? false : a === b ? true : dayFirst;
    if (first !== null) day = { year, month: first ? b : a, day: first ? a : b };
  }
  return day && isReal(day) ? day : null;
}

/** One day, or a week or month written as "2026-12-01 - 2026-12-31". */
function readSpan(raw: string, dayFirst: boolean | null): [Day, Day] | null {
  const parts = raw.split(/\s+(?:-|–|—|to|الى|إلى)\s+/);
  const from = readDay(parts[0], dayFirst);
  const to = parts.length === 2 ? readDay(parts[1], dayFirst) : from;
  return parts.length <= 2 && from && to && iso(from) <= iso(to) ? [from, to] : null;
}

/** 03/04/2026 can be March or April. The other dates in the same file usually prove which comes first. */
function dayComesFirst(values: string[]): boolean | null {
  let first = false;
  let second = false;
  for (const value of values) {
    for (const part of normalizeToLatin(value).split(/\s+(?:-|–|—|to|الى|إلى)\s+/)) {
      const m = NUMERIC.exec(part.trim());
      if (m && Number(m[1]) > 12) first = true;
      if (m && Number(m[2]) > 12) second = true;
    }
  }
  return first === second ? null : first;
}

/** A number as Ads Manager writes it: "1234.5", or "1,234.50" after someone saved the file in Excel. null: not a number. */
export function readAdNumber(raw: string): number | null {
  const value = normalizeToLatin(raw).replace(/[^\d.,\-]/g, '');
  if (!/\d/.test(value) || value.includes('-')) return null;
  let plain = value;
  if (/^\d{1,3}(,\d{3})+(\.\d+)?$/.test(value)) plain = value.replace(/,/g, '');
  else if (/^\d+,\d{1,2}$/.test(value)) plain = value.replace(',', '.');
  return /^\d*\.?\d+$/.test(plain) || /^\d+\.$/.test(plain) ? Number(plain) : null;
}

const isNothing = (raw: string) => ['', '-', '–', '—', 'n/a', 'null'].includes(raw.trim().toLowerCase());
const isTotal = (name: string): boolean => {
  const key = headingKey(name);
  return ['total', 'totals', 'grand total', 'الاجمالي', 'اجمالي', 'المجموع'].includes(key) || /^results from \d+/.test(key) || /^(ال)?نتايج من \d+/.test(key);
};
const readHour = (raw: string): number | null => {
  const m = /^(\d{1,2})\s*[:.]/.exec(normalizeToLatin(raw).trim());
  return m && Number(m[1]) <= 23 ? Number(m[1]) : null;
};

interface Row { name: string; adSet: string; from: Day; to: Day; hour: number | null; spend: number; messages: number | null; budget: number | null; budgetKind: AdRecord['budgetKind'] }

const add = (a: number | null, b: number | null) => (a === null || b === null ? null : a + b);

/**
 * The campaigns in the file, one record for each campaign and month. [rate] turns the account's currency
 * into the studio's. Days after [today] ("2026-12-29") are left out: they have no results yet.
 */
export function readAdReport(sheet: AdSheet, columns: AdColumns, rate: number, today: string): AdReport {
  const report: AdReport = { records: [], from: '', to: '', spend: 0, messages: null, byDay: false, byHour: false, problems: [] };
  const stop = (problem: AdProblem): AdReport => ({ ...report, problems: [...report.problems, problem] });
  if (columns.CAMPAIGN === undefined) return stop({ code: 'NO_CAMPAIGN' });
  if (columns.SPEND === undefined) return stop({ code: 'NO_SPEND' });
  if (columns.DAY === undefined && (columns.FROM === undefined || columns.TO === undefined)) return stop({ code: 'NO_DATES' });

  const cell = (cells: string[], column: AdColumn) => (columns[column] === undefined ? '' : cells[columns[column]!] ?? '');
  const named = sheet.rows.filter((r) => cell(r.cells, 'CAMPAIGN') && !isTotal(cell(r.cells, 'CAMPAIGN')));
  const dayFirst = dayComesFirst(named.flatMap((r) => [cell(r.cells, 'DAY'), cell(r.cells, 'FROM'), cell(r.cells, 'TO')]));
  // With a breakdown the file may also hold each campaign's own total: the row whose day or hour is empty.
  const splitByDay = named.some((r) => readSpan(cell(r.cells, 'DAY'), dayFirst));
  const splitByHour = named.some((r) => readHour(cell(r.cells, 'HOUR')) !== null);

  const rows: Row[] = [];
  let fileFrom = '';
  let fileTo = '';
  for (const { number, cells } of named) {
    const dayText = cell(cells, 'DAY');
    const hour = readHour(cell(cells, 'HOUR'));
    if (splitByDay && (isNothing(dayText) || /^(all|الكل)$/i.test(dayText))) continue;
    if (splitByHour && hour === null) continue;

    const whole: [string, string] = [cell(cells, 'FROM'), cell(cells, 'TO')];
    const wholeFrom = readDay(whole[0], dayFirst);
    const wholeTo = readDay(whole[1], dayFirst);
    const span = splitByDay ? readSpan(dayText, dayFirst) : wholeFrom && wholeTo && iso(wholeFrom) <= iso(wholeTo) ? ([wholeFrom, wholeTo] as [Day, Day]) : null;
    if (!span) {
      report.problems.push({ code: 'BAD_DATE', row: number, text: splitByDay || columns.FROM === undefined ? dayText : whole.join(' - ') });
      continue;
    }
    const spendText = cell(cells, 'SPEND');
    const spend = isNothing(spendText) ? 0 : readAdNumber(spendText);
    const kind = columns.RESULT_KIND !== undefined && columns.MESSAGES === columns.RESULTS ? cell(cells, 'RESULT_KIND') : '';
    const messagesText = cell(cells, 'MESSAGES');
    let messages: number | null = null;
    if (columns.MESSAGES !== undefined && (!kind || isMessagingKind(kind))) messages = isNothing(messagesText) ? 0 : readAdNumber(messagesText);
    if (spend === null || (columns.MESSAGES !== undefined && (!kind || isMessagingKind(kind)) && messages === null)) {
      report.problems.push({ code: 'BAD_AMOUNT', row: number, text: spend === null ? spendText : messagesText });
      continue;
    }
    const [from, to] = span;
    if (from.year !== to.year || from.month !== to.month) return stop({ code: 'MANY_MONTHS', from: iso(from), to: iso(to) });
    const budgetKind = headingKey(cell(cells, 'BUDGET_KIND'));
    rows.push({
      name: cell(cells, 'CAMPAIGN'), adSet: cell(cells, 'AD_SET'), from, to, hour, spend: spend * rate, messages,
      budget: readAdNumber(cell(cells, 'BUDGET')),
      budgetKind: has(budgetKind, 'daily', 'يومي') ? 'DAILY' : has(budgetKind, 'lifetime', 'مدي', 'كامل', 'اجمالي') ? 'LIFETIME' : '',
    });
    const starts = splitByDay && wholeFrom && iso(wholeFrom) < iso(from) ? iso(wholeFrom) : iso(from);
    const ends = splitByDay && wholeTo && iso(wholeTo) > iso(to) ? iso(wholeTo) : iso(to);
    if (!fileFrom || starts < fileFrom) fileFrom = starts;
    if (!fileTo || ends > fileTo) fileTo = ends;
  }
  if (report.problems.length > 0) return report;
  if (rows.length === 0) return stop({ code: 'NO_ROWS' });
  if (fileTo > today && fileFrom <= today) fileTo = today;

  /** The file's days that fall in this month. */
  const fileDays = (month: number): number => {
    const start = `${Math.floor(month / 12)}-${String((month % 12) + 1).padStart(2, '0')}-`;
    const first = fileFrom.startsWith(start) ? Number(fileFrom.slice(8)) : fileFrom < start ? 1 : 32;
    const last = fileTo.startsWith(start) ? Number(fileTo.slice(8)) : fileTo > start ? daysInMonth(month) : 0;
    return daysMask(first, last);
  };
  const budgetIsPerSet = has(headingKey(sheet.headers[columns.BUDGET ?? -1] ?? ''), 'ad set', 'مجموعه');

  const groups = new Map<string, Row[]>();
  for (const row of rows) {
    const key = `${row.from.year * 12 + row.from.month - 1}|${campaignKey(row.name)}`;
    groups.set(key, [...(groups.get(key) ?? []), row]);
  }
  for (const list of groups.values()) {
    const month = list[0].from.year * 12 + list[0].from.month - 1;
    const daily = list.every((r) => iso(r.from) === iso(r.to));
    const spans = [...new Set(list.map((r) => daysMask(r.from.day, r.to.day)))];
    let covered = 0;
    for (const mask of daily ? [] : spans) {
      if ((covered & mask) !== 0) return stop({ code: 'OVERLAP', campaign: list[0].name });
      covered = (covered | mask) >>> 0;
    }
    const slots = (keyOf: (r: Row) => number | null): AdSlot[] => {
      const byKey = new Map<number, AdSlot>();
      for (const r of list) {
        const at = keyOf(r);
        if (at === null) continue;
        const before = byKey.get(at) ?? { at, spend: 0, messages: 0 };
        byKey.set(at, { at, spend: before.spend + r.spend, messages: add(before.messages, r.messages) });
      }
      return [...byKey.values()].map((s) => ({ ...s, spend: cents(s.spend) })).filter((s) => s.spend > 0 || (s.messages ?? 0) > 0).sort((a, b) => a.at - b.at);
    };
    const days = daily ? slots((r) => r.from.day) : [];
    const hours = slots((r) => r.hour);
    const spend = cents(daily ? days.reduce((t, d) => t + d.spend, 0) : list.reduce((t, r) => t + r.spend, 0));
    const messages = daily ? (days.length > 0 && days.every((d) => d.messages !== null) ? sumMessages(days) : null) : list.reduce<number | null>((t, r) => add(t, r.messages), 0);
    if (spend <= 0 && !(messages && messages > 0)) continue;
    const budgets = new Map<string, number>();
    for (const r of list) if (r.budget !== null && r.budget > 0) budgets.set(budgetIsPerSet ? r.adSet : '', r.budget);
    if (daily) covered = fileDays(month);
    report.records.push({
      id: adRecordId(month, list[0].name),
      campaign: list[0].name.trim().slice(0, 160),
      month, spend, messages, interested: null,
      budget: budgets.size > 0 ? cents([...budgets.values()].reduce((a, b) => a + b, 0) * rate) : null,
      budgetKind: list.find((r) => r.budgetKind)?.budgetKind ?? '',
      covered, days, hours, hoursCovered: hours.length > 0 ? covered : 0,
      recordedByHand: false,
    });
    report.byDay ||= days.length > 0;
    report.byHour ||= hours.length > 0;
  }
  if (report.records.length === 0) return stop({ code: 'NO_ROWS' });
  report.records.sort((a, b) => a.month - b.month || b.spend - a.spend);
  return {
    ...report,
    from: fileFrom,
    to: fileTo,
    spend: cents(report.records.reduce((t, r) => t + r.spend, 0)),
    // Campaigns that are not after messages have none to show, and must not hide the others.
    messages: report.records.reduce<number | null>((t, r) => (r.messages === null ? t : (t ?? 0) + r.messages), null),
  };
}
