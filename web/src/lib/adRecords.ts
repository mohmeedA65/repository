// One campaign's results in one month, kept as that month's advertising expense, so the cost of an ad is
// one number in one place and can never be counted twice. Same record as AdRecords on Android.
import type { AppLanguage, StudioExpense } from '../types/studio';
import { normalizeArabicSearch } from './studioLogic';

export interface AdSlot {
  /** Day of the month (1 to 31), or hour of the day (0 to 23). */
  at: number;
  spend: number;
  /** null: the report did not say. */
  messages: number | null;
}

export interface AdRecord {
  id: string;
  campaign: string;
  /** year * 12 + month, January is 0. */
  month: number;
  spend: number;
  messages: number | null;
  /** Clients who were really interested, counted by the studio. */
  interested: number | null;
  budget: number | null;
  budgetKind: '' | 'DAILY' | 'LIFETIME';
  /** Days of the month the report covers, one bit for each day. */
  covered: number;
  days: AdSlot[];
  hours: AdSlot[];
  hoursCovered: number;
  /** The studio already wrote this cost by hand, so it adds nothing to the expenses. */
  recordedByHand: boolean;
}

const MARK = 'ads1|';
const NOTE_START = 'من تقرير الإعلانات ';
const MAX_NOTE = 1000;

export const cents = (value: number): number => Math.round(value * 100) / 100;
const text = (value: number): string => String(cents(value));

export const campaignKey = (name: string): string => normalizeArabicSearch(name);

function hash(value: string, seed: number): string {
  let h = seed;
  for (let i = 0; i < value.length; i += 1) {
    const code = value.charCodeAt(i);
    h = Math.imul(h ^ (code & 0xff), 0x01000193);
    h = Math.imul(h ^ (code >> 8), 0x01000193);
  }
  return (h >>> 0).toString(36);
}

/** The same campaign and month always give the same document, so a report imported again replaces itself. */
export function adRecordId(month: number, campaign: string): string {
  const key = campaignKey(campaign);
  const when = `${Math.floor(month / 12)}${String((month % 12) + 1).padStart(2, '0')}`;
  return `ad_${when}_${hash(key, 0x811c9dc5)}${hash(key, 0x1234567)}`;
}

export const isAdRecord = (e: StudioExpense): boolean => e.category === 'ADS' && e.id.startsWith('ad_') && e.note.includes(MARK);

// --- The days a report covers ---

export const daysInMonth = (month: number): number => new Date(Math.floor(month / 12), (month % 12) + 1, 0).getDate();

export function daysMask(from: number, to: number): number {
  let mask = 0;
  for (let day = Math.max(1, from); day <= Math.min(31, to); day += 1) mask |= 1 << (day - 1);
  return mask >>> 0;
}

export const hasDay = (mask: number, day: number): boolean => ((mask >>> (day - 1)) & 1) === 1;
export const firstDay = (mask: number): number => [...Array(31).keys()].map((i) => i + 1).find((d) => hasDay(mask, d)) ?? 0;
export const lastDay = (mask: number): number => [...Array(31).keys()].map((i) => 31 - i).find((d) => hasDay(mask, d)) ?? 0;

function writeMask(mask: number): string {
  const parts: string[] = [];
  for (let day = 1; day <= 31; day += 1) {
    if (!hasDay(mask, day)) continue;
    const from = day;
    while (day < 31 && hasDay(mask, day + 1)) day += 1;
    parts.push(from === day ? String(day) : `${from}-${day}`);
  }
  return parts.join(',');
}

function readMask(raw: string): number {
  let mask = 0;
  for (const part of raw.split(',')) {
    const [from, to] = part.split('-').map((n) => Number.parseInt(n, 10));
    if (from >= 1) mask |= daysMask(from, Number.isFinite(to) ? to : from);
  }
  return mask >>> 0;
}

// --- Saved as text in the expense's note ---

const writeSlots = (slots: AdSlot[], short: boolean): string =>
  slots
    .map((s) => `${s.at}:${short ? Math.round(s.spend) : text(s.spend)}${s.messages === null ? '' : `:${Math.round(s.messages)}`}`)
    .join(',');

function readSlots(raw: string, min: number, max: number): AdSlot[] {
  const slots: AdSlot[] = [];
  for (const part of raw.split(',')) {
    const [at, spend, messages] = part.split(':').map(Number);
    if (Number.isInteger(at) && at >= min && at <= max && Number.isFinite(spend) && spend >= 0) {
      slots.push({ at, spend, messages: Number.isFinite(messages) && messages >= 0 ? messages : null });
    }
  }
  return slots.sort((a, b) => a.at - b.at);
}

export function adNote(r: AdRecord): string {
  const write = (short: boolean, withHours: boolean) => {
    const fields: string[] = [`s=${text(r.spend)}`];
    if (r.messages !== null) fields.push(`m=${Math.round(r.messages)}`);
    if (r.interested !== null) fields.push(`i=${Math.round(r.interested)}`);
    if (r.budget !== null) fields.push(`b=${text(r.budget)}${r.budgetKind ? `:${r.budgetKind[0]}` : ''}`);
    fields.push(`c=${writeMask(r.covered)}`);
    if (r.days.length > 0) fields.push(`d=${writeSlots(r.days, false)}`);
    if (withHours && r.hours.length > 0) fields.push(`h=${writeSlots(r.hours, short)}`, `hc=${writeMask(r.hoursCovered)}`);
    if (r.recordedByHand) fields.push('x=1');
    return NOTE_START + MARK + fields.join('|');
  };
  // The database keeps at most 1000 letters. The daily numbers matter most, so the hours give way first.
  return [write(false, true), write(true, true), write(true, false)].find((note) => note.length <= MAX_NOTE) ?? write(true, false).slice(0, MAX_NOTE);
}

const monthOf = (millis: number) => new Date(millis).getFullYear() * 12 + new Date(millis).getMonth();

/** The campaign behind an expense, or null when it is an ordinary expense. */
export function readAdRecord(e: StudioExpense): AdRecord | null {
  if (!isAdRecord(e) || e.dateMillis <= 0) return null;
  const fields = new Map(
    e.note
      .slice(e.note.indexOf(MARK) + MARK.length)
      .split('|')
      .map((f) => [f.slice(0, f.indexOf('=')), f.slice(f.indexOf('=') + 1).trim()] as const)
  );
  const number = (key: string): number | null => {
    const raw = fields.get(key);
    const value = raw ? Number(raw) : NaN;
    return Number.isFinite(value) && value >= 0 ? value : null;
  };
  const [budget, kind] = (fields.get('b') ?? '').split(':');
  const id = /^ad_(\d{4})(\d{2})_/.exec(e.id);
  const month = id && Number(id[2]) >= 1 && Number(id[2]) <= 12 ? Number(id[1]) * 12 + Number(id[2]) - 1 : monthOf(e.dateMillis);
  return {
    id: e.id,
    campaign: e.title,
    month,
    spend: number('s') ?? e.amount,
    messages: number('m'),
    interested: number('i'),
    budget: budget && Number.isFinite(Number(budget)) ? Number(budget) : null,
    budgetKind: kind === 'D' ? 'DAILY' : kind === 'L' ? 'LIFETIME' : '',
    covered: readMask(fields.get('c') ?? ''),
    days: readSlots(fields.get('d') ?? '', 1, 31),
    hours: readSlots(fields.get('h') ?? '', 0, 23),
    hoursCovered: readMask(fields.get('hc') ?? ''),
    recordedByHand: fields.get('x') === '1',
  };
}

export const adRecords = (expenses: StudioExpense[]): AdRecord[] => expenses.map(readAdRecord).filter((r): r is AdRecord => r !== null);

/** The expense that holds this record. */
export function adExpense(r: AdRecord): Pick<StudioExpense, 'id' | 'title' | 'category' | 'amount' | 'dateMillis' | 'note'> {
  const day = lastDay(r.covered) || 1;
  return {
    id: adRecordId(r.month, r.campaign),
    title: r.campaign.trim().slice(0, 160),
    category: 'ADS',
    amount: r.recordedByHand ? 0 : cents(r.spend),
    dateMillis: new Date(Math.floor(r.month / 12), r.month % 12, day, 12).getTime(),
    note: adNote(r),
  };
}

/** What an expense says about itself in a list: the note as typed, or a campaign's result in words. */
export function expenseNoteText(e: StudioExpense, lang: AppLanguage): string {
  const record = readAdRecord(e);
  if (!record) return e.note;
  const en = lang === 'en';
  const parts = [en ? 'From the ads report' : 'من تقرير الإعلانات'];
  if (record.messages !== null) parts.push(en ? `${record.messages} message(s)` : `${record.messages} رسالة`);
  if (record.recordedByHand) parts.push(en ? 'its cost is written separately' : 'مصروفه متسجل لوحده');
  return parts.join(en ? ', ' : '، ');
}

/** Campaign names to pick from, the newest first. */
export function campaignNames(expenses: StudioExpense[]): string[] {
  const newest = new Map<string, AdRecord>();
  for (const r of adRecords(expenses)) {
    const kept = newest.get(campaignKey(r.campaign));
    if (!kept || r.month > kept.month) newest.set(campaignKey(r.campaign), r);
  }
  return [...newest.values()].sort((a, b) => b.month - a.month || b.spend - a.spend).map((r) => r.campaign);
}

// --- A newer report over an older one ---

const sumSpend = (slots: AdSlot[]) => cents(slots.reduce((total, s) => total + s.spend, 0));
export function sumMessages(slots: AdSlot[]): number | null {
  const known = slots.filter((s) => s.messages !== null);
  return known.length > 0 ? known.reduce((total, s) => total + (s.messages ?? 0), 0) : null;
}
/** One unknown part makes the whole unknown: a cost per message must never count spend whose messages are missing. */
const plus = (a: number | null, b: number | null): number | null => (a === null || b === null ? null : a + b);
/** Every pound of the total is on a day. */
const fullyDaily = (r: AdRecord) => r.days.length > 0 && Math.abs(sumSpend(r.days) - r.spend) < 0.05;

/**
 * The record after a new report for the same campaign and month. A report for the same days replaces what
 * was there, one for other days is added to it. Returns null when both cover some of the same days and
 * nobody can tell how much belongs to which: the whole month has to be exported again.
 */
export function mergeAdRecord(old: AdRecord | null, fresh: AdRecord): AdRecord | null {
  if (!old) return fresh;
  const kept = {
    ...fresh,
    interested: fresh.interested ?? old.interested,
    budget: fresh.budget ?? old.budget,
    budgetKind: fresh.budget !== null ? fresh.budgetKind : old.budgetKind,
  };
  const oldOnly = (old.covered & ~fresh.covered) >>> 0;
  const both = (old.covered & fresh.covered) >>> 0;
  const freshOnly = (fresh.covered & ~old.covered) >>> 0;
  const covered = (old.covered | fresh.covered) >>> 0;

  let hours = fresh.hours;
  let hoursCovered = fresh.hoursCovered;
  if (old.hours.length > 0) {
    if (fresh.hours.length === 0) [hours, hoursCovered] = [old.hours, old.hoursCovered];
    else if ((old.hoursCovered & fresh.hoursCovered) === 0) {
      hoursCovered = (old.hoursCovered | fresh.hoursCovered) >>> 0;
      hours = [...Array(24).keys()].flatMap((at) => {
        const a = old.hours.find((h) => h.at === at);
        const b = fresh.hours.find((h) => h.at === at);
        if (!a || !b) return a ?? b ?? [];
        return [{ at, spend: cents(a.spend + b.spend), messages: plus(a.messages, b.messages) }];
      });
    }
  }

  if (oldOnly === 0) {
    // The new report covers everything the old one did. If it has no days of its own, the old days still help.
    const days = fresh.days.length > 0 ? fresh.days : old.days;
    return { ...kept, days, hours, hoursCovered, messages: fresh.messages ?? (freshOnly === 0 ? old.messages : null) };
  }
  if (both === 0) {
    return {
      ...kept,
      covered,
      spend: cents(old.spend + fresh.spend),
      messages: plus(old.messages, fresh.messages),
      days: [...old.days, ...fresh.days].sort((a, b) => a.at - b.at),
      hours,
      hoursCovered,
    };
  }
  if (fullyDaily(old) && fullyDaily(fresh)) {
    const days = [...old.days.filter((d) => !hasDay(fresh.covered, d.at)), ...fresh.days].sort((a, b) => a.at - b.at);
    return { ...kept, covered, days, spend: sumSpend(days), messages: sumMessages(days), hours, hoursCovered };
  }
  // A shorter report inside a longer one says nothing new about the total.
  if (freshOnly === 0) return { ...old, interested: kept.interested, budget: kept.budget, budgetKind: kept.budgetKind, hours, hoursCovered, recordedByHand: fresh.recordedByHand };
  return null;
}

// --- Never counting the same ads twice ---

const isTypedAd = (e: StudioExpense) => e.category === 'ADS' && !isAdRecord(e) && e.dateMillis > 0 && e.amount > 0;

/** Ads the studio wrote down itself in these months: a report may hold the same money. */
export function adsTypedByHand(months: ReadonlySet<number>, expenses: StudioExpense[]): StudioExpense[] {
  return expenses.filter((e) => isTypedAd(e) && months.has(monthOf(e.dateMillis)));
}

/** What the reports already count as ads in the month of this day. */
export function reportedAdsCost(dateMillis: number, expenses: StudioExpense[]): number {
  return cents(expenses.filter((e) => isAdRecord(e) && monthOf(e.dateMillis) === monthOf(dateMillis)).reduce((total, e) => total + e.amount, 0));
}

export interface AdImport {
  /** What to keep, each joined with what an older report said. */
  records: AdRecord[];
  /** Campaigns that share some days with an older report in a way nobody can take apart. */
  conflicts: string[];
  /** How many were there before. */
  updated: number;
}

/** [sameAds]: the ads typed by hand in these months are this report's campaigns, so only those are counted as cost. */
export function planAdImport(fresh: AdRecord[], expenses: StudioExpense[], sameAds: boolean): AdImport {
  const old = new Map(adRecords(expenses).map((r) => [r.id, r]));
  const typed = new Set(adsTypedByHand(new Set(fresh.map((r) => r.month)), expenses).map((e) => monthOf(e.dateMillis)));
  const plan: AdImport = { records: [], conflicts: [], updated: 0 };
  for (const r of fresh) {
    const before = old.get(r.id) ?? null;
    const next = mergeAdRecord(before, { ...r, recordedByHand: sameAds && typed.has(r.month) });
    if (next) plan.records.push(next);
    else plan.conflicts.push(r.campaign);
    if (next && before) plan.updated += 1;
  }
  return plan;
}

/** Campaigns whose cost was written by hand, in months where that expense is gone: their own cost counts again. */
export function costsToRestore(expenses: StudioExpense[]): AdRecord[] {
  const typed = new Set(expenses.filter(isTypedAd).map((e) => monthOf(e.dateMillis)));
  return adRecords(expenses)
    .filter((r) => r.recordedByHand && !typed.has(r.month))
    .map((r) => ({ ...r, recordedByHand: false }));
}
