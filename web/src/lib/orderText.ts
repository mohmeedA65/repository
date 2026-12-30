import { cleanSinglePhone, normalizeToLatin, phoneComparisonKey } from './studioLogic';
import {
  AFTER_NOT_MONEY, AREA_PAIRS, AREAS, BEFORE_NOT_MONEY, CASH, COUNTED, FILLERS, FIRST_NAMES, GREETINGS, HUNDRED_WORDS, LANDMARKS, MONEY_GAP, MONEY_LABELS,
  MONEY_TYPOS, NAME_OCCASIONS, NOT_NAMES, NUMBER_WORDS, OCCASIONS, PACKAGE_LEAD, PACKAGE_MORE, PACKAGE_START, PAYMENTS, PHONE_WORDS, PLACE_LEAD, PLACE_TITLES,
  PLACE_TYPES, SESSION_WORDS, STOPS, THOUSAND_WORDS, words, type MoneyKind,
} from './orderWords';
import type { PaymentMethod } from '../types/studio';

/*
 * Sorts a client's details, written in any order, into the fields of an order. It runs on the phone:
 * nothing the client wrote is sent anywhere.
 *
 * app/src/main/java/com/example/data/OrderTextReader.kt is the same reader for Android. Both are
 * tested with order_text_cases.json, so change them together.
 *
 * First every line gives up what has a shape of its own: links, dates, phones, times. Then the amounts
 * of the whole message are matched with their names (price, deposit, remaining). What is left is words.
 */

/** Something the person should look at before saving, in the order they are shown. */
const WARNING_ORDER = [
  'NO_NAME', 'NO_PHONE', 'BAD_PHONE', 'NO_DATE', 'BAD_DATE', 'PAST_DATE', 'YEAR_GUESSED', 'DAY_GUESSED', 'WEEKDAY_MISMATCH', 'SECOND_DATE',
  'TIME_UNCLEAR', 'SEVERAL_PACKAGES', 'MONEY_GUESSED', 'MONEY_MISMATCH', 'MONEY_UNCLEAR',
] as const;
export type OrderTextWarning = (typeof WARNING_ORDER)[number];

/** What the studio already knows, so its own packages, places and prices are recognised. */
export interface OrderTextMemory {
  packages?: { name: string; price: number }[];
  places?: string[];
  clientNames?: string[];
  /** Prices of earlier orders: one amount far below all of them is a deposit. */
  prices?: number[];
}

export interface OrderTextResult {
  clientName: string;
  phones: string[];
  date: { year: number; month: number; day: number } | null;
  time: { hour: number; minute: number } | null;
  packageName: string;
  /** True when packageName is exactly one of the studio's saved packages. */
  packageIsSaved: boolean;
  occasion: string;
  location: string;
  total: number | null;
  deposit: number | null;
  /** What is left to pay, as written or worked out from the other two. */
  remaining: number | null;
  payment: PaymentMethod | null;
  /** Everything that has no field of its own. Nothing the client wrote is dropped silently. */
  notes: string[];
  warnings: OrderTextWarning[];
}

type Kind = 'NAME' | 'PHONE' | 'DATE' | 'SHOOT' | 'VENUE' | 'ADDRESS' | 'PLACE' | 'PACKAGE' | 'OCCASION' | 'NOTE';
interface Label { kind: Kind; anywhere: boolean; words: string }
interface Found { kind: Kind; start: number; end: number }
interface Place { kind: Kind; text: string; tail: string }
interface Contact { phone: string; who: string }
interface Line { text: string; hasDate: boolean; phones: Contact[] }
/** A note, or a name that becomes one when another is chosen. */
interface Note { text: string; isName: boolean }
interface Run { type: 'FREE' | 'PLACE' | 'PACKAGE' | 'OCCASION'; text: string; tail: string }
type Day = [year: number, month: number, day: number];

const PHONE = '\u0001';
const SOFT = '\u0002';
/** Each place the studio knows is one character while the text is read, so its words are never taken for something else. */
const KNOWN = 0xe000;
const KNOWN_END = 0xf8ff;
const isKnown = (ch: string | undefined) => ch !== undefined && ch.charCodeAt(0) >= KNOWN && ch.charCodeAt(0) <= KNOWN_END;

const DROPPED = new RegExp('[\\u0001\\u0002\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF\\uE000-\\uF8FF\\u0640\\u064B-\\u065F\\u0670*]', 'g');
/** The star in an album of 30*80, not the ones around bold text. */
const SIZE = /(\d)[*xX](?=\d{1,3}(?!\d))/g;
const tidy = (raw: string) => normalizeToLatin(raw).replace(SIZE, '$1×').replace(DROPPED, '').replace(/[ \t\u00A0\u202F\u2007]+/g, ' ').trim();

const FOLDED: Record<string, string> = { أ: 'ا', إ: 'ا', آ: 'ا', ٱ: 'ا', ة: 'ه', ى: 'ي', ئ: 'ي', ؤ: 'و' };
/** For comparing only. One character in, one character out, so positions stay the same. */
const fold = (text: string) => text.replace(/[أإآٱةىئؤA-Z]/g, (ch) => FOLDED[ch] ?? ch.toLowerCase());

const EDGES = ' :;,.-–—_/\\|()[]=•\u0001\u0002';
function trimEdges(text: string): string {
  let start = 0;
  let end = text.length;
  while (start < end && EDGES.includes(text[start])) start += 1;
  while (end > start && EDGES.includes(text[end - 1])) end -= 1;
  return text.slice(start, end);
}
const isDigit = (ch: string | undefined) => ch !== undefined && ch >= '0' && ch <= '9';
const isLetter = (ch: string | undefined) => ch !== undefined && /\p{L}/u.test(ch);
function hasWords(text: string, phrase: string): boolean {
  for (let i = text.indexOf(phrase); i >= 0; i = text.indexOf(phrase, i + 1)) {
    if (!isLetter(text[i - 1]) && !isLetter(text[i + phrase.length])) return true;
  }
  return false;
}

const CHAT_PREFIX = /^\[[^\]]*\d{1,2}:\d{2}[^\]]*\]\s*[^:]{1,40}:\s*/;
const LINK = /(?:https?:\/\/|maps\.app\.goo\.gl\/)\S+/i;
/** Not the comma inside 3,000. */
const PIECES = /,(?!\d{3}(?!\d))|[;|]| - /;
const LONG_NUMBER = /\d(?:[ -]?\d){6,}/;
const PHONE_SHAPE = /(?:(?:\+|00)?20[ -]?)?0?1[0125](?:[ -]?\d){8}|(?:\+|00)\d(?:[ -]?\d){7,13}|0[2-9]\d?[ -]?\d{7,8}/g;

const MONTHS: [string, number][] = [
  ['يناير', 1], ['فبراير', 2], ['مارس', 3], ['ابريل', 4], ['مايو', 5], ['يونيو', 6], ['يونيه', 6], ['يوليو', 7], ['يوليه', 7],
  ['اغسطس', 8], ['سبتمبر', 9], ['اكتوبر', 10], ['نوفمبر', 11], ['ديسمبر', 12],
  ['january', 1], ['february', 2], ['march', 3], ['april', 4], ['june', 6], ['july', 7], ['august', 8], ['september', 9],
  ['october', 10], ['november', 11], ['december', 12], ['jan', 1], ['feb', 2], ['mar', 3], ['apr', 4], ['may', 5], ['jun', 6],
  ['jul', 7], ['aug', 8], ['sept', 9], ['sep', 9], ['oct', 10], ['nov', 11], ['dec', 12],
];
const monthNumber = (word: string) => MONTHS.find(([w]) => w === word)?.[1] ?? 0;
const MONTH = MONTHS.map(([w]) => w).join('|');
const NOT_LETTER = '(?![a-z\\u0621-\\u064a])';
const SEP = String.raw`\s*[/\-.\\]\s*`;
const all = (source: string) => new RegExp(source, 'g');
const DATE_SHAPES = [
  all(String.raw`(\d{4})${SEP}(\d{1,2})${SEP}(\d{1,2})`),
  all(String.raw`(\d{1,2})${SEP}(\d{1,2})${SEP}(\d{4}|\d{2})`),
  all(String.raw`(\d{1,2})\s*(?:من\s+)?(?:شهر\s+)?(${MONTH})${NOT_LETTER}(?:[\s,]*(\d{4}))?`),
  all(String.raw`(${MONTH})\s*(\d{1,2})(?:[\s,]+(\d{4}))?`),
  all(String.raw`(\d{1,2}) (\d{1,2}) (20\d{2})`),
  all(String.raw`(\d{1,2})\s*(?:من\s+)?شهر\s*(\d{1,2})`),
  all(String.raw`(\d{1,2})\s*/\s*(\d{1,2})`),
  all(String.raw`(?:يوم|بتاريخ|التاريخ|تاريخ|date)\s*:?\s*(\d{1,2})[-.](\d{1,2})`),
];
const DAY_WORD_NEXT = /^\s*(?:يوم|day)/;
/** The city called 6th of October is not a date. */
const OCTOBER_CITY = /(?:مدينه|حدايق|كمبوند)\s*$/;
const WEEKDAYS: [string, number][] = [
  ['الاحد', 0], ['الاثنين', 1], ['الاتنين', 1], ['الثلاثاء', 2], ['التلات', 2], ['الاربعاء', 3], ['الاربع', 3], ['الخميس', 4],
  ['الجمعه', 5], ['السبت', 6], ['sunday', 0], ['monday', 1], ['tuesday', 2], ['wednesday', 3], ['thursday', 4], ['friday', 5],
  ['saturday', 6],
];
const WEEKDAY = WEEKDAYS.map(([w]) => w).join('|');
const START = '(?<![a-z\\u0621-\\u064a])';
const NEXT_WEEKDAY = new RegExp(String.raw`${START}(?:يوم\s+)?(${WEEKDAY})\s+(?:الجايه|الجاي|اللي جاي|اللي جايه|القادمه|القادم|دي|ده)${NOT_LETTER}|${START}(?:next|this)\s+(${WEEKDAY})${NOT_LETTER}`);
const NEAR_DAY = new RegExp(`${START}(بعد بكره|بعد بكرا|بكره|بكرا|النهارده|انهارده|tomorrow|today)${NOT_LETTER}`);
const DAY_ONLY = new RegExp(String.raw`${START}(?:يوم|بتاريخ)\s+(\d{1,2})(?![\d/:.%-])(?!\s*(?:${MONTH}|شهر|ساعه|ساعات|يوم))(?:\s+(?:الشهر\s+)?(الجاي|القادم))?`);

const MORNING = new Set(['ص', 'صباحا', 'الصبح', 'am']);
const NOON = new Set(['الظهر', 'ظهرا']);
const NIGHT = new Set(['بالليل', 'بليل', 'ليلا']);
const MARKER = 'صباحا|الصبح|ص|مساءا|مساء|الظهر|ظهرا|العصر|عصرا|المغرب|بالليل|بليل|ليلا|م|am|pm';
const CLOCK_WORD = '(?:الساعه|ساعه|time)';
const CLOCK = String.raw`(\d{1,2})(?::(\d{2}))?`;
const PART_HOUR = String.raw`(?:\s*و\s*(نص|نصف|ربع|تلت)${NOT_LETTER})?`;
const TIME_RANGE = all(
  String.raw`(?:من\s*)?(?:${CLOCK_WORD}\s*)?${CLOCK}(?:\s*(${MARKER})${NOT_LETTER})?\s*(?:-|الي|لحد|حتي|لـ|ل|to)\s*(?:${CLOCK_WORD}\s*)?${CLOCK}\s*(${MARKER})${NOT_LETTER}`
);
const TIME_SHAPES = [
  all(String.raw`${CLOCK_WORD}\s*:?\s*${CLOCK}${PART_HOUR}(?:\s*(${MARKER})${NOT_LETTER})?`),
  all(String.raw`${CLOCK}${PART_HOUR}\s*(${MARKER})${NOT_LETTER}`),
  all(String.raw`(\d{1,2}):(\d{2})()()`),
];
const NUMBER_WORD = Object.keys(NUMBER_WORDS).join('|');
const HUNDRED_WORD = Object.keys(HUNDRED_WORDS).join('|');
const THOUSAND_WORD = Object.keys(THOUSAND_WORDS).join('|');
/** An hour written in words, next to something that says it is an hour. */
const HOUR_WORD = new RegExp(
  String.raw`${START}(?:(${CLOCK_WORD}\s+)(${NUMBER_WORD})${NOT_LETTER}|(${NUMBER_WORD})(?=${PART_HOUR}\s+(?:الصبح|صباحا|مساء|مساءا|الظهر|العصر|المغرب|بالليل)${NOT_LETTER}))`
);

/** Said somewhere else in the line than beside the hour. */
const PART_OF_DAY = new RegExp(`${START}(الصبح|صباحا|الظهر|العصر|المغرب|مساء|مساءا|بالليل)${NOT_LETTER}(?!\\s*(?:الخير|النور|الفل))`);
/** "The bride Nora and the groom Karim". */
const AND_SPOUSE = /\s+و(?:العريس|العروس[ةه])\s+(?=\p{L})/u;

const label = (kind: Kind, anywhere: boolean, ...list: string[]): Label[] => list.map((w) => ({ kind, anywhere, words: w }));
const LABELS: Label[] = [
  ...label('NAME', true, 'الاسم', 'اسم العميل', 'اسم العميله', 'اسم العروسه', 'اسم العريس', 'حجز باسم', 'client name', 'العروسه', 'العريس'),
  ...label('NAME', false, 'العميل', 'العميله', 'name', 'اسم', 'باسم'),
  ...label(
    'PHONE', false, 'رقم التليفون', 'رقم الموبايل', 'رقم الواتساب', 'رقم الواتس', 'ارقام التليفون', 'رقم تاني', 'رقم اخر', 'الرقم', 'رقم',
    'الموبايل', 'موبايل', 'التليفون', 'تليفون', 'الواتساب', 'الواتس', 'واتساب', 'واتس', 'phone', 'mobile', 'whatsapp', 'tel'
  ),
  ...label('DATE', true, 'التاريخ', 'تاريخ التصوير', 'ميعاد التصوير', 'بتاريخ', 'date'),
  ...label('DATE', false, 'تاريخ', 'يوم التصوير', 'الميعاد', 'ميعاد', 'الموعد', 'موعد'),
  ...label(
    'SHOOT', true, 'مكان التصوير', 'مكان السيشن', 'مكان الفوتوسيشن', 'لوكيشن التصوير', 'لوكيشن السيشن', 'اللوكيشن', 'لوكيشن', 'location'
  ),
  ...label('SHOOT', true, 'التصوير في', 'السيشن في', 'هنتصور في'),
  ...label(
    'VENUE', true, 'مكان القاعه', 'اسم القاعه', 'عنوان القاعه', 'مكان الفرح', 'مكان الزفاف', 'مكان الخطوبه', 'مكان الحفله', 'venue'
  ),
  ...label('VENUE', false, 'القاعه', 'الفرح في', 'الخطوبه في', 'الحفله في'),
  ...label('ADDRESS', true, 'العنوان', 'address'),
  ...label('ADDRESS', false, 'عنوان'),
  ...label('PLACE', true, 'المكان'),
  ...label('PLACE', false, 'مكان'),
  ...label(
    'PACKAGE', true, 'هحجز', 'هنحجز', 'عايز احجز', 'عايزه احجز', 'عاوز احجز', 'عاوزه احجز', 'حابه احجز', 'حابب احجز', 'نوع الحجز',
    'نوع الباقه', 'اسم الباقه', 'الباقه', 'الباكدج', 'package'
  ),
  ...label('PACKAGE', false, 'الحجز', 'حجز', 'باقه', 'باكدج', 'العرض'),
  ...label('OCCASION', true, 'نوع المناسبه', 'المناسبه', 'occasion'),
  ...label('NOTE', true, 'ملاحظات', 'ملاحظه', 'ملحوظه', 'notes'),
].sort((a, b) => b.words.length - a.words.length);
/** A line that starts like this carries on the address above it. */
const ADDRESS_STARTS = words('شارع حي مدينه ميدان كورنيش عماره منطقه طريق برج street');
/** The bride and groom are also spoken about ("the groom's number"), so these need a name after them. */
const SPOKEN_OF = words('العروسه العريس');

/** A name that is also an occasion only counts when it stands alone. */
function occasionOf(text: string): string {
  const f = fold(text);
  return (
    OCCASIONS.find(([w]) => (NAME_OCCASIONS.has(w) ? f === w || f === `ال${w}` : hasWords(f, w) || hasWords(f, `ال${w}`)))?.[1] ?? ''
  );
}

const HALF = String.raw`(?:half|هاف|نصف|نص)\s*-?\s*(?:day|داي|يوم)${NOT_LETTER}`;
const FULL = String.raw`(?:full|فول)\s*-?\s*(?:day|داي|يوم)${NOT_LETTER}|يوم كامل|اليوم كامل`;
const DAY_LENGTH_HERE = new RegExp(`^(?:${HALF}|${FULL})`);
const packageKey = (text: string) =>
  fold(tidy(text)).replace(all(HALF), ' halfday ').replace(all(FULL), ' fullday ').replace(/[^a-z0-9\u0621-\u064a]+/g, ' ').trim();

const bare = (w: string) => fold(trimEdges(w));
const noArticle = (f: string) => f.replace(/^ال/, '');
const isPlaceType = (f: string) => PLACE_TYPES.has(f) || PLACE_TYPES.has(noArticle(f));
const isArea = (f: string) => AREAS.has(f) || AREAS.has(noArticle(f));

function real(year: number, month: number, day: number): Day | null {
  if (year < 2000 || year > 2100 || month < 1 || month > 12 || day < 1) return null;
  return day <= new Date(Date.UTC(year, month, 0)).getUTCDate() ? [year, month, day] : null;
}
const dayNumber = ([y, m, d]: Day) => y * 10_000 + m * 100 + d;
const weekdayOf = ([y, m, d]: Day) => new Date(Date.UTC(y, m - 1, d)).getUTCDay();
const plusDays = ([y, m, d]: Day, days: number): Day => {
  const at = new Date(Date.UTC(y, m - 1, d + days));
  return [at.getUTCFullYear(), at.getUTCMonth() + 1, at.getUTCDate()];
};

/** Null when it could be morning or evening: twelve hours wrong is worse than a field left to fill in. */
function clock(hour: number, minute: number, marker: string): { hour: number; minute: number } | null {
  if (minute > 59) return null;
  if (hour === 0 || hour > 12) return { hour, minute };
  if (!marker) return hour === 12 ? { hour, minute } : null;
  if (MORNING.has(marker)) return { hour: hour === 12 ? 0 : hour, minute };
  if (NOON.has(marker) && (hour === 10 || hour === 11)) return { hour, minute };
  if (NIGHT.has(marker) && (hour === 12 || hour < 5)) return null;
  return { hour: hour === 12 ? 12 : hour + 12, minute };
}

function labelsIn(text: string): Found[] {
  const found: Found[] = [];
  const firstWord = text.search(/[\p{L}\p{N}]/u);
  let i = 0;
  while (i < text.length) {
    const at = i;
    const hit = isLetter(text[i - 1])
      ? undefined
      : LABELS.find((l) => {
          const end = at + l.words.length;
          if (!(l.anywhere || at === firstWord) || !text.startsWith(l.words, at) || isLetter(text[end])) return false;
          const before = text.slice(0, at).trimEnd().split(' ').pop() ?? '';
          // "level location nasr city" is the name of a place; "location: ..." is a label.
          if (l.words === 'لوكيشن' && isLetter(before[0]) && text[end] !== ':') return false;
          if (SPOKEN_OF.has(l.words) && at !== firstWord) return !PHONE_WORDS.has(before) && /^\s*:?\s*\p{L}/u.test(text.slice(end));
          return true;
        });
    if (!hit) {
      i += 1;
      continue;
    }
    found.push({ kind: hit.kind, start: i, end: i + hit.words.length });
    if (hit.kind === 'NOTE') break;
    i += hit.words.length;
  }
  return found;
}

// ---- money ----

interface MoneyItem {
  /** Null for an amount. */
  label: MoneyKind | null;
  value: number;
  isPercent: boolean;
  /** Looks like money without a name beside it. */
  isMoney: boolean;
  line: number;
  start: number;
  end: number;
  colon: boolean;
  /** Between the item before and this one. */
  gapWords: number;
  gapBreaks: number;
  gapIsPlain: boolean;
}
interface MoneyPlan {
  total: number | null;
  deposit: number | null;
  remaining: number | null;
  used: Set<number>;
  guessed: boolean;
  unclear: boolean;
  score: number;
}

const NUMBER = String.raw`(?:\d{1,3}(?:,\d{3})+(?!\d)|\d{1,3}\.000(?!\d)|\d+(?:\.\d+)?)`;
const THOUSAND = '(?:الاف|تلاف|الف|k)';
const AND_PART = String.raw`(?:\s*و\s*(?:(${HUNDRED_WORD}|نص|نصف|ربع)|(\d{3}))(?![\da-z\u0621-\u064a]))?`;
const AMOUNT_HERE = new RegExp(
  String.raw`(?:(${NUMBER})(?:\s*(${THOUSAND})${NOT_LETTER}${AND_PART})?|(${NUMBER_WORD})\s+(?:الاف|تلاف|الف)${NOT_LETTER}${AND_PART}` +
    String.raw`|(${THOUSAND_WORD})${NOT_LETTER}(?!\s*(?:مبروك|شكر|سلامه|هنا))${AND_PART}|(${HUNDRED_WORD})${NOT_LETTER})(\s*(?:جنيها|جنيه|جم|ج\.م|ج|egp|le|l\.e)${NOT_LETTER}|\s*%)?`,
  'y'
);
/** Digits joined by a slash, colon or dash are a date, a time or a code. */
const JOINED_DIGITS = /\d{1,4}(?:\s?[/:.×\\]\s?\d{1,4})+|\d{1,2}-\d{1,2}(?!\d)/y;
const HALF_OF_IT = /(?:نص|نصف)\s+(?:المبلغ|السعر|الحساب|التمن)|(?:المبلغ|الحساب|السعر)\s+(?:كله|كامل|بالكامل)|كل\s+(?:المبلغ|الحساب)|كامل\s+(?:المبلغ|الحساب)|بالكامل/y;

function partOf(word: string | undefined, digits: string | undefined): number {
  if (digits) return Number(digits);
  if (!word) return 0;
  return word === 'ربع' ? 250 : (HUNDRED_WORDS[word] ?? 500);
}

function amountOf(m: RegExpExecArray): number {
  if (m[1]) {
    // Some write five thousand as 5.000.
    if (/^\d{1,3}\.000$/.test(m[1])) return Number(m[1].replace('.', ''));
    return Number(m[1].replace(/,/g, '')) * (m[2] ? 1000 : 1) + partOf(m[3], m[4]);
  }
  if (m[5]) return NUMBER_WORDS[m[5]] * 1000 + partOf(m[6], m[7]);
  if (m[8]) return THOUSAND_WORDS[m[8]] + partOf(m[9], m[10]);
  return HUNDRED_WORDS[m[11]];
}

/** One letter wrong, missing, added, or two swapped. */
function almost(a: string, b: string): boolean {
  if (Math.abs(a.length - b.length) > 1) return false;
  let i = 0;
  while (i < a.length && i < b.length && a[i] === b[i]) i += 1;
  if (a.length === b.length) {
    return a.slice(i + 1) === b.slice(i + 1) || (a[i] === b[i + 1] && a[i + 1] === b[i] && a.slice(i + 2) === b.slice(i + 2));
  }
  return a.length > b.length ? a.slice(i + 1) === b.slice(i) : a.slice(i) === b.slice(i + 1);
}

function moneyLabelAt(text: string, at: number): { kind: MoneyKind; end: number } | null {
  // "and the rest": the و is joined to the word.
  for (const start of text[at] === 'و' ? [at, at + 1] : [at]) {
    let best: { kind: MoneyKind; end: number } | null = null;
    for (const [kind, list] of MONEY_LABELS) {
      for (const w of list) {
        const end = start + w.length;
        if (text.startsWith(w, start) && !isLetter(text[end]) && end > (best?.end ?? 0)) best = { kind, end };
      }
    }
    if (best) return best;
    let end = start;
    while (isLetter(text[end])) end += 1;
    // A letter held down on the keyboard counts once.
    const word = text.slice(start, end).replace(/(.)\1{2,}/g, '$1');
    for (const [kind, list] of MONEY_TYPOS) {
      for (const w of list) if (word.length >= 5 && almost(word, w)) return { kind, end };
    }
  }
  return null;
}

function moneyItemsOf(lines: string[]): MoneyItem[] {
  const items: MoneyItem[] = [];
  let gapWords = 0;
  let gapBreaks = 0;
  let gapIsPlain = true;
  let lastWord = '';
  let isCounted = false;
  const put = (item: Omit<MoneyItem, 'gapWords' | 'gapBreaks' | 'gapIsPlain'>) => {
    const last = items[items.length - 1];
    if (item.label && last?.label === item.label && gapIsPlain && gapBreaks === 0 && last.line === item.line) {
      // "I paid a deposit of": two words for one thing.
      last.end = item.end;
      last.colon = item.colon;
    } else items.push({ ...item, gapWords, gapBreaks, gapIsPlain });
    gapWords = 0;
    gapBreaks = 0;
    gapIsPlain = true;
    lastWord = '';
  };
  lines.forEach((text, line) => {
    let i = 0;
    while (i < text.length) {
      const ch = text[i];
      const startsWord = !isLetter(text[i - 1]);
      if (startsWord && (isLetter(ch) || isDigit(ch))) {
        JOINED_DIGITS.lastIndex = i;
        const joined = isDigit(ch) ? JOINED_DIGITS.exec(text) : null;
        AMOUNT_HERE.lastIndex = i;
        const m = AMOUNT_HERE.exec(text);
        if (joined && !(m && m[0].trim().length >= joined[0].length)) {
          i += joined[0].length;
          gapWords += 1;
          gapIsPlain = false;
          lastWord = '';
          continue;
        }
        HALF_OF_IT.lastIndex = i;
        const share = HALF_OF_IT.exec(text);
        const previous = items[items.length - 1];
        if (share && previous?.label === 'DEPOSIT' && gapIsPlain && !isLetter(text[i + share[0].length])) {
          put({
            label: null, value: share[0].startsWith('نص') ? 50 : 100, isPercent: true, isMoney: false, line, start: i, end: i + share[0].length,
            colon: false,
          });
          i += share[0].length;
          continue;
        }
        if (m && !isDigit(text[i + m[0].length]) && (isDigit(ch) || !isLetter(text[i + m[0].length]))) {
          const end = i + m[0].length;
          const value = amountOf(m);
          const isPercent = m[12]?.trim() === '%';
          const said = Boolean(m[12]) || Boolean(m[2]) || !m[1];
          const next = /^\s*(\p{L}+)/u.exec(text.slice(end))?.[1] ?? '';
          const isCode = Boolean(m[1]) && (/^0\d/.test(m[1]) || m[1].length > 9);
          if (isCode || (BEFORE_NOT_MONEY.has(lastWord) && !isCounted) || AFTER_NOT_MONEY.has(next) || (value < 20 && !said)) {
            gapWords += 1;
            gapIsPlain = false;
            lastWord = 'NUMBER';
          } else {
            put({
              label: null, value, isPercent, line, start: i, end, colon: false,
              isMoney: !isPercent && (said || (value >= 100 && value % 50 === 0)) && value <= 1_000_000,
            });
          }
          i = end;
          continue;
        }
        const hit = isLetter(ch) ? moneyLabelAt(text, i) : null;
        if (hit) {
          put({
            label: hit.kind, value: 0, isPercent: false, isMoney: false, line, start: i, end: hit.end, colon: /^\s*[:=]/.test(text.slice(hit.end)),
          });
          i = hit.end;
          continue;
        }
        let end = i;
        while (end < text.length && (isLetter(text[end]) || isDigit(text[end]))) end += 1;
        const word = text.slice(i, end).replace(/^\d+/, '');
        isCounted = COUNTED.has(word) && (lastWord === 'NUMBER' || isDigit(ch));
        lastWord = word;
        if (!MONEY_GAP.has(lastWord)) {
          gapWords += 1;
          gapIsPlain = false;
        }
        i = end;
        continue;
      }
      if (ch === PHONE || ch === SOFT || ',;|+'.includes(ch) || (ch === '-' && text[i - 1] === ' ')) gapBreaks += 1;
      i += 1;
    }
    gapBreaks += 2;
  });
  return items;
}

/** Gives the amounts that have no name a place beside those that have one. */
function settle(
  named: Partial<Record<MoneyKind, number>>,
  percent: number | null,
  loose: number[],
  isUsuallyDeposit: (amount: number) => boolean
): Omit<MoneyPlan, 'used' | 'score'> & { taken: Set<number> } {
  let total = named.TOTAL ?? null;
  let deposit = named.DEPOSIT ?? null;
  let remaining = named.REMAINING ?? null;
  const allNamed = total !== null && deposit !== null && remaining !== null;
  let guessed = false;
  let unclear = false;
  const known = () => [total, deposit, remaining];
  const left = [...new Set(loose)].filter((v) => !known().includes(v)).sort((a, b) => b - a);
  const taken = new Set(loose.filter((v) => known().includes(v)));
  const take = (...list: number[]) => list.forEach((v) => taken.add(v));
  const [a, b, c] = left;

  if (left.length > 0) {
    if (total === null && deposit === null && remaining === null) {
      guessed = percent === null || left.length > 1;
      if (left.length === 1 && percent === null && isUsuallyDeposit(a)) deposit = a;
      else total = a;
      take(a);
      if (left.length === 2) {
        // Two amounts: the price, and a deposit - or, when it is more than half, what is left.
        if (b > a / 2) remaining = b;
        else deposit = b;
        take(b);
      } else if (left.length === 3 && a === b + c) {
        deposit = c;
        take(b, c);
      } else if (left.length > 2) unclear = true;
    } else if (total !== null && deposit === null && remaining === null) {
      if (left.length === 1 && a < total) {
        if (a > total / 2) remaining = a;
        else deposit = a;
        guessed = true;
        take(a);
      } else if (left.length === 2 && a + b === total) {
        deposit = b;
        guessed = true;
        take(a, b);
      } else unclear = true;
    } else if (deposit !== null && total === null && remaining === null) {
      const paid = deposit;
      const whole = left.find((v) => left.includes(v - paid));
      if (whole !== undefined) {
        total = whole;
        take(whole, whole - paid);
      } else if (a > paid) {
        total = a;
        take(a);
      }
    } else if (remaining !== null && total === null && deposit === null) {
      const rest = remaining;
      const whole = left.find((v) => left.includes(v - rest));
      if (whole !== undefined) {
        total = whole;
        take(whole, whole - rest);
      } else if (a > rest) {
        total = a;
        take(a);
      } else {
        deposit = a;
        take(a);
      }
    }
  }
  if (percent !== null && deposit === null && total !== null) deposit = Math.round((total * percent) / 100);
  if (total === null && deposit !== null && remaining !== null) total = deposit + remaining;
  else if (deposit === null && total !== null && remaining !== null && total > remaining) deposit = total - remaining;
  else if (remaining === null && total !== null && deposit !== null && total >= deposit) remaining = total - deposit;
  take(...loose.filter((v) => known().includes(v)));
  if (loose.some((v) => !taken.has(v))) unclear = true;
  if (allNamed && total !== (deposit ?? 0) + (remaining ?? 0)) unclear = true;
  return { total, deposit, remaining, guessed, unclear, taken };
}

/** Tries every way of putting the names beside the amounts and keeps the one whose sums make the most sense. */
function planMoney(items: MoneyItem[], isUsuallyDeposit: (amount: number) => boolean): MoneyPlan {
  const labels = items.map((_, i) => i).filter((i) => items[i].label).slice(0, 6);
  let best: MoneyPlan | null = null;

  const options = (at: number): [index: number, score: number][] => {
    const found: [number, number][] = [];
    const add = (index: number, score: number, gap: MoneyItem) => {
      const amount = items[index];
      if (!amount || amount.label || gap.gapWords > 4 || (amount.isPercent && items[at].label !== 'DEPOSIT')) return;
      found.push([index, score - gap.gapWords * 2 - gap.gapBreaks * 1.5 - (amount.isMoney || amount.isPercent ? 0 : 5)]);
    };
    if (items[at + 1]) add(at + 1, items[at].colon ? 13 : 10, items[at + 1]);
    add(at - 1, items[at].colon ? 5 : 9, items[at]);
    // "price and deposit: 5000 and 1000", and the other way round.
    let from = at;
    let to = at;
    while (items[from - 1]?.label) from -= 1;
    while (items[to + 1]?.label) to += 1;
    const size = to - from + 1;
    if (size > 1) {
      const after = Array.from({ length: size }, (_, k) => items[to + 1 + k]);
      const before = Array.from({ length: size }, (_, k) => items[from - size + k]);
      if (after.every((x) => x && !x.label)) add(to + 1 + at - from, 9, items[to + 1]);
      if (before.every((x) => x && !x.label)) add(at - size, 8, items[from]);
    }
    return found;
  };

  const tryFrom = (k: number, chosen: [number, number][], score: number) => {
    if (k < labels.length) {
      tryFrom(k + 1, chosen, score);
      for (const [index, points] of options(labels[k])) {
        const kind = items[labels[k]].label;
        const clash = chosen.some(
          ([l, a]) => a === index || (items[l].label === kind && (items[a].value !== items[index].value || items[a].isPercent !== items[index].isPercent))
        );
        if (!clash) tryFrom(k + 1, [...chosen, [labels[k], index]], score + points);
      }
      return;
    }
    const named: Partial<Record<MoneyKind, number>> = {};
    let percent: number | null = null;
    for (const [l, a] of chosen) {
      if (items[a].isPercent) percent = items[a].value;
      else named[items[l].label as MoneyKind] = items[a].value;
    }
    const taken = new Set(chosen.flat());
    const looseAt = items.map((_, i) => i).filter((i) => !taken.has(i) && items[i].isMoney);
    const result = settle(named, percent, looseAt.map((i) => items[i].value), isUsuallyDeposit);
    const { total, deposit, remaining } = result;
    let points = score;
    if (total !== null && ((deposit ?? 0) > total || (remaining ?? 0) > total)) points -= 20;
    if (named.TOTAL !== undefined && named.DEPOSIT !== undefined && named.REMAINING !== undefined) {
      points += named.TOTAL === named.DEPOSIT + named.REMAINING ? 8 : -6;
    }
    if (total !== null && deposit !== null && deposit > total * 0.6) points -= 1;
    if (result.guessed) points -= 1;
    looseAt.forEach((i) => {
      if (result.taken.has(items[i].value)) taken.add(i);
      else points -= 3;
    });
    if (!best || points > best.score) best = { ...result, used: taken, score: points };
  };
  tryFrom(0, [], 0);
  return best!;
}

const INSTA = 'انستا';
const AMOUNT_BY_INSTA = /\d (?:جنيه |ج )?انستا(?!\p{L})/u;

export function readOrderText(raw: string, memory: OrderTextMemory = {}, now: Date = new Date()): OrderTextResult {
  const savedPackages = (memory.packages ?? []).filter((p) => p.name.trim());
  const today: Day = [now.getFullYear(), now.getMonth() + 1, now.getDate()];
  const isBeforeToday = (d: Day) => dayNumber(d) < dayNumber(today);

  const names = new Set(FIRST_NAMES);
  for (const client of memory.clientNames ?? []) {
    for (const w of fold(tidy(client)).split(' ').slice(0, 2)) {
      if (w.length >= 3 && /^\p{L}+$/u.test(w) && ![NOT_NAMES, SESSION_WORDS, STOPS].some((s) => s.has(w)) && !isPlaceType(w) && !isArea(w)) names.add(w);
    }
  }
  const isNameWord = (f: string) => names.has(f) || (f.length > 3 && f[0] === 'و' && names.has(f.slice(1)));

  const knownPlaces = [
    ...(memory.places ?? []).map((p) => trimEdges(fold(tidy(p)))).filter((p) => {
      const list = p.split(' ');
      if (list.length > 6 || !/^[\p{L} ]+$/u.test(p) || list.every((w) => isNameWord(w) || STOPS.has(w) || NOT_NAMES.has(w))) return false;
      return list.length > 1 || (p.length >= 4 && !SESSION_WORDS.has(p) && !occasionOf(p) && (!isPlaceType(p) || isArea(p)));
    }),
    ...LANDMARKS,
  ].sort((a, b) => b.length - a.length);
  /** What each one-character place stands for, as the client wrote it. */
  const known: string[] = [];
  const expand = (text: string) => text.replace(/[\uE000-\uF8FF]/g, (ch) => known[ch.charCodeAt(0) - KNOWN] ?? '');

  let name = '';
  const contacts: Contact[] = [];
  // Held in one object: the steps below are closures, and these change inside them.
  const got: { date: Day | null; time: OrderTextResult['time']; payment: PaymentMethod | null; weekday: number | null } = {
    date: null, time: null, payment: null, weekday: null,
  };
  let packageText = '';
  let occasion = '';
  const places: Place[] = [];
  const links: string[] = [];
  const notes: Note[] = [];
  const warnings = new Set<OrderTextWarning>();
  /** A label alone on its line names the line after it. */
  let pending: { kind: Kind; said: string } | null = null;
  let openPlace: Place | null = null;
  let line = '';
  let folded = '';
  let lineHasDate = false;

  const note = (text: string) => notes.push({ text, isName: false });
  const setLine = (text: string) => {
    line = text;
    folded = fold(text);
  };
  const cut = (start: number, end: number, mark: string) => setLine(`${line.slice(0, start)} ${mark} ${line.slice(end)}`);

  const clearOfDigits = (start: number, end: number) => {
    const before = folded[start - 1];
    const after = folded[end];
    const beforeOk =
      before === undefined || (isDigit(folded[start]) ? !isDigit(before) && !'/.:-+'.includes(before) : !isLetter(before));
    const afterOk = after === undefined || !(isDigit(after) || ('/:'.includes(after) && isDigit(folded[end + 1])));
    return beforeOk && afterOk;
  };

  /** A day without a year is the next one coming. */
  const upcoming = (day: number, month: number): Day | null => {
    const thisYear = real(today[0], month, day);
    if (thisYear && !isBeforeToday(thisYear)) return thisYear;
    return real(today[0] + 1, month, day);
  };

  const takeDate = () => {
    for (let shape = 0; shape < DATE_SHAPES.length; shape += 1) {
      for (const m of [...folded.matchAll(DATE_SHAPES[shape])]) {
        const start = m.index;
        const end = start + m[0].length;
        if (!clearOfDigits(start, end)) continue;
        const guessed = shape >= 5 || ((shape === 2 || shape === 3) && !m[3]);
        const [a, b, c] = [Number(m[1]), Number(m[2]), Number(m[3])];
        let found: Day | null;
        if (shape === 0) found = real(a, b, c);
        else if (shape === 1) {
          const y = m[3].length === 2 ? 2000 + c : c;
          found = b > 12 ? real(y, a, b) : real(y, b, a);
        } else if (shape === 2) {
          if (guessed && a === 6 && m[2] === 'اكتوبر' && OCTOBER_CITY.test(folded.slice(0, start))) continue;
          found = guessed ? upcoming(a, monthNumber(m[2])) : real(c, monthNumber(m[2]), a);
        } else if (shape === 3) found = guessed ? upcoming(b, monthNumber(m[1])) : real(c, monthNumber(m[1]), b);
        else if (shape === 4) found = b > 12 ? real(c, a, b) : real(c, b, a);
        else if (shape === 6) {
          if (DAY_WORD_NEXT.test(folded.slice(end))) continue;
          found = upcoming(a, b) ?? upcoming(b, a);
        } else found = upcoming(a, b);
        if (!found) {
          if (shape < 2) warnings.add('BAD_DATE');
          continue;
        }
        if (got.date) {
          if (dayNumber(got.date) !== dayNumber(found)) warnings.add('SECOND_DATE');
          return;
        }
        got.date = found;
        if (guessed) warnings.add('YEAR_GUESSED');
        lineHasDate = true;
        got.weekday = WEEKDAYS.find(([w]) => hasWords(folded, w))?.[1] ?? null;
        cut(start, end, SOFT);
        return;
      }
    }
  };

  /** "Tomorrow", "next Friday", "the 15th": only when the message has no written date. */
  const takeNearDate = () => {
    const near = NEAR_DAY.exec(folded);
    const next = near ? null : NEXT_WEEKDAY.exec(folded);
    const only = near || next ? null : DAY_ONLY.exec(folded);
    const m = near ?? next ?? only;
    if (!m) return;
    let found: Day | null;
    if (near) found = plusDays(today, /النهارده|انهارده|today/.test(near[1]) ? 0 : near[1].startsWith('بعد') ? 2 : 1);
    else if (next) {
      const wanted = WEEKDAYS.find(([w]) => w === (next[1] ?? next[2]))![1];
      found = plusDays(today, (wanted - weekdayOf(today) + 6) % 7 + 1);
    } else {
      const day = Number(m[1]);
      const [y, mo, d] = today;
      const later = m[2] || day < d ? 1 : 0;
      found = mo + later > 12 ? real(y + 1, 1, day) : real(y, mo + later, day);
    }
    if (!found) return;
    got.date = found;
    warnings.add('DAY_GUESSED');
    lineHasDate = true;
    cut(m.index, m.index + m[0].length, SOFT);
  };

  const takePhones = (): Contact[] => {
    const found: Contact[] = [];
    let from = 0;
    for (;;) {
      PHONE_SHAPE.lastIndex = from;
      const m = PHONE_SHAPE.exec(folded);
      if (!m) break;
      const start = m.index;
      const end = start + m[0].length;
      if (isDigit(folded[start - 1]) || folded[start - 1] === '+' || isDigit(folded[end])) {
        from = start + 1;
        continue;
      }
      found.push({ phone: cleanSinglePhone(m[0]), who: '' });
      cut(start, end, PHONE);
      from = start + 3;
    }
    contacts.push(...found);
    return found;
  };

  const takeTime = () => {
    if (got.time) return;
    for (const m of [...folded.matchAll(TIME_RANGE)]) {
      const end = m.index + m[0].length;
      if (!clearOfDigits(m.index, end)) continue;
      const startHour = Number(m[1]);
      const endHour = Number(m[4]);
      if (startHour < 1 || startHour > 23 || endHour < 1 || endHour > 23) continue;
      // "5 to 10 pm" starts in the evening; "10 to 2 pm" does not say.
      const said = m[3] || (startHour <= 12 && endHour <= 12 && startHour % 12 < endHour % 12 ? m[6] : '');
      const read = clock(startHour, Number(m[2] || 0), said);
      if (read) got.time = read;
      else warnings.add('TIME_UNCLEAR');
      note(`الوقت: ${trimEdges(line.slice(m.index, end))}`);
      cut(m.index, end, SOFT);
      return;
    }
    for (const shape of TIME_SHAPES) {
      for (const m of [...folded.matchAll(shape)]) {
        const end = m.index + m[0].length;
        if (!clearOfDigits(m.index, end)) continue;
        const hour = Number(m[1]);
        const minute = !m[3] ? Number(m[2] || 0) : m[3] === 'ربع' ? 15 : m[3] === 'تلت' ? 20 : 30;
        if (hour > 23 || minute > 59) continue;
        const apart = m[4] ? null : PART_OF_DAY.exec(folded);
        const read = clock(hour, minute, m[4] ?? apart?.[1] ?? '');
        if (read) got.time = read;
        else {
          warnings.add('TIME_UNCLEAR');
          note(`الوقت: ${trimEdges(line.slice(m.index, end))}`);
        }
        if (read && apart && hour > 0 && hour <= 12) {
          // Same length, so the hour stays where it was found.
          setLine(line.slice(0, apart.index) + SOFT.repeat(apart[0].length) + line.slice(apart.index + apart[0].length));
        }
        cut(m.index, end, SOFT);
        return;
      }
    }
  };

  const takePayment = () => {
    for (const [method, list] of PAYMENTS) {
      for (const phrase of list) {
        const at = folded.indexOf(phrase);
        if (got.payment || at < 0 || isLetter(folded[at - 1]) || isLetter(folded[at + phrase.length])) continue;
        got.payment = method as PaymentMethod;
        cut(at, at + phrase.length, SOFT);
      }
    }
    // "1000 insta" is InstaPay; the word alone may be the page they came from.
    const short = got.payment ? null : AMOUNT_BY_INSTA.exec(folded);
    if (short) {
      got.payment = 'INSTAPAY';
      const end = short.index + short[0].length;
      cut(end - INSTA.length, end, SOFT);
    }
  };

  const markKnownPlaces = () => {
    for (const phrase of knownPlaces) {
      for (let at = folded.indexOf(phrase); at >= 0; at = folded.indexOf(phrase, at + 1)) {
        if (isLetter(folded[at - 1]) || isLetter(folded[at + phrase.length]) || known.length > KNOWN_END - KNOWN) continue;
        known.push(line.slice(at, at + phrase.length));
        cut(at, at + phrase.length, String.fromCharCode(KNOWN + known.length - 1));
      }
    }
  };

  // ---- words ----

  const dropFillers = (text: string, besidePhone: boolean) => {
    const list = text.split(' ').filter(Boolean);
    if (DAY_LENGTH_HERE.test(fold(list.slice(-2).join(' ')))) return trimEdges(list.join(' '));
    const filler = (w: string) => {
      const f = bare(w);
      return (
        (!f && !isKnown(w[0])) || FILLERS.has(f) || (lineHasDate && (f === 'يوم' || WEEKDAYS.some(([d]) => d === f))) || (besidePhone && PHONE_WORDS.has(f))
      );
    };
    while (list.length > 0 && filler(list[0]) && !DAY_LENGTH_HERE.test(fold(list.join(' ')))) list.shift();
    while (list.length > 0 && filler(list[list.length - 1])) list.pop();
    return trimEdges(list.join(' '));
  };

  const isNameLike = (f: string) => {
    const list = f.split(' ');
    return (
      list.length <= 5 &&
      list.every((w) => /\p{L}/u.test(w) && /^[\p{L}/.'-]+$/u.test(w) && !NOT_NAMES.has(w) && !STOPS.has(w)) &&
      !(list.length === 1 && (isPlaceType(list[0]) || SESSION_WORDS.has(list[0])))
    );
  };

  /** Splits words with nothing between them into places, packages, occasions and the rest. */
  const runsOf = (text: string): Run[] => {
    const list = text.replace(/\+/g, ' + ').split(' ').filter(Boolean);
    const f = list.map(bare);
    const count = list.length;
    const runs: Run[] = [];
    let free: number[] = [];
    const joined = (from: number, to: number) => list.slice(from, to).join(' ');
    const pushFree = () => {
      if (free.length > 0) runs.push({ type: 'FREE', text: free.map((k) => list[k]).join(' '), tail: '' });
      free = [];
    };
    const isPair = (i: number) => i + 1 < count && AREA_PAIRS.includes(`${f[i]} ${f[i + 1]}`);
    const isAreaAt = (i: number) => isPair(i) || (isArea(f[i]) && !isNameWord(f[i]));
    /** How many words of an occasion start here. */
    const occasionAt = (i: number): number => {
      for (const [phrase] of OCCASIONS) {
        const size = phrase.split(' ').length;
        const here = f.slice(i, i + size).join(' ');
        if (here !== phrase && here !== `ال${phrase}`) continue;
        if (!NAME_OCCASIONS.has(phrase) || here !== phrase) return size;
        // Farah and Hannah are also names.
        const last = i === count - 1;
        const second = i > 0 && isNameWord(f[i - 1]) && i > 1;
        if (last && (i === 0 || second || !isNameWord(f[i - 1]))) return size;
      }
      return 0;
    };
    const startsPackage = (i: number) =>
      SESSION_WORDS.has(f[i]) || DAY_LENGTH_HERE.test(f.slice(i, i + 2).join(' ')) || (PACKAGE_START.has(f[i]) && !(i > 0 && isPlaceType(f[i - 1])));
    const isNamePart = (i: number) => i > 0 && (f[i - 1] === 'عبد' || f[i - 1] === 'ابو' || f[i - 1] === 'ام');

    let i = 0;
    while (i < count) {
      if (isNamePart(i)) {
        free.push(i);
        i += 1;
        continue;
      }
      if (isKnown(list[i][0]) || isKnown(trimEdges(list[i])[0])) {
        pushFree();
        let end = i + 1;
        while (end < count) {
          if (isPair(end)) end += 2;
          else if (isAreaAt(end) || f[end] === 'باشا') end += 1;
          else if (PLACE_LEAD.has(f[end]) && end + 1 < count && isAreaAt(end + 1)) end += 2;
          else break;
        }
        runs.push({ type: 'PLACE', text: joined(i, end), tail: '' });
        i = end;
        continue;
      }
      if (startsPackage(i)) {
        pushFree();
        let end = i + 1;
        while (end < count) {
          const w = f[end].replace(/^و(?=.{3})/, '');
          const joins = f[end - 1] === '+' || list[end - 1] === '+' || w !== f[end];
          if (isKnown(list[end][0]) || STOPS.has(f[end])) break;
          const more = list[end] === '+' || PACKAGE_MORE.has(w.replace(/^\d+/, '')) || /^\d+$/.test(w) || (f[end] === 'و' && end + 1 < count);
          const hall = isPlaceType(w) && (joins || end === count - 1 || STOPS.has(f[end + 1]) || list[end + 1] === '+');
          const event = occasionAt(end);
          if (more || hall || joins && !isNameWord(w)) end += 1;
          else if (event > 0) end += event;
          else if (isPlaceType(w) || isAreaAt(end) || isNameWord(w) || FILLERS.has(f[end])) break;
          else end += 1;
        }
        let last = end;
        while (last > i + 1 && (list[last - 1] === '+' || f[last - 1] === 'و' || (f[last - 1] === 'يوم' && SESSION_WORDS.has(f[last - 2])))) last -= 1;
        runs.push({ type: 'PACKAGE', text: joined(i, last), tail: '' });
        i = end;
        continue;
      }
      const event = occasionAt(i);
      if (event > 0) {
        while (free.length > 0 && ['حفله', 'يوم', 'ليله', 'مناسبه'].includes(f[free[free.length - 1]])) free.pop();
        pushFree();
        runs.push({ type: 'OCCASION', text: occasionOf(f.slice(i, i + event).join(' ')), tail: '' });
        i += event;
        continue;
      }
      const area = isAreaAt(i) || (f[i] === 'لوكيشن' && free.length > 0 && !isNameWord(f[free[free.length - 1]]));
      const type = isPlaceType(f[i]) && !isNameWord(f[i]);
      const nextStops = i + 1 >= count || STOPS.has(f[i + 1]) || list[i + 1] === '+';
      if (area || (type && !(nextStops && !(free.length > 0 && /^[a-z]/.test(f[i]))))) {
        let start = i;
        if (area || /^[a-z]/.test(f[i])) {
          // The words before an area belong to it, unless they are a person's name.
          while (free.length > 0) {
            const at = free[free.length - 1];
            const w = f[at];
            const before = free.length > 1 ? f[free[free.length - 2]] : '';
            if (isNameWord(w) || STOPS.has(w) || NOT_NAMES.has(w) || GREETINGS.has(w)) break;
            if (before && isNameWord(before) && (w.startsWith('ال') || free.length === 2)) break;
            free.pop();
            start = at;
          }
        }
        pushFree();
        let end = isPair(i) ? i + 2 : i + 1;
        while (end < count && !STOPS.has(f[end]) && !isKnown(list[end][0]) && !startsPackage(end) && occasionAt(end) === 0) end += 1;
        // Two names or more at the end may be the client, when nobody else is named.
        let cutAt = end;
        while (cutAt > start + (area ? 1 : 2) && isNameWord(f[cutAt - 1]) && !isPair(cutAt - 2)) cutAt -= 1;
        const beforeTail = f[cutAt - 1];
        const hasTail = end - cutAt >= 2 && !PLACE_TITLES.has(beforeTail) && (isArea(beforeTail) || isPair(cutAt - 2) || !isPlaceType(beforeTail));
        runs.push({ type: 'PLACE', text: joined(start, hasTail ? cutAt : end), tail: hasTail ? joined(cutAt, end) : '' });
        i = end;
        continue;
      }
      free.push(i);
      i += 1;
    }
    pushFree();
    // "Nile Crystal, Maadi Corniche" is one place.
    return runs.reduce<Run[]>((joinedRuns, run) => {
      const last = joinedRuns[joinedRuns.length - 1];
      if (last?.type === 'PLACE' && !last.tail && run.type === 'PLACE' && ADDRESS_STARTS.has(noArticle(bare(run.text.split(' ')[0])))) {
        last.text += ` ${run.text}`;
        last.tail = run.tail;
      } else joinedRuns.push(run);
      return joinedRuns;
    }, []);
  };
  const wholeOf = (run: Run) => [run.text, run.tail].filter(Boolean).join(' ');

  const addPlace = (kind: Kind, text: string, tail: string) => {
    const place = { kind, text: trimEdges(text), tail: trimEdges(tail) };
    places.push(place);
    openPlace = place;
  };

  function assign(kind: Kind, text: string, said: string, owner: Contact | null) {
    pending = null;
    if (kind === 'NOTE') {
      note(text);
      return;
    }
    if (kind === 'DATE' || kind === 'PHONE') {
      plain(text, owner, null);
      return;
    }
    if (kind === 'NAME') {
      // "The groom: Karim, gold package": the name ends at the comma.
      const comma = text.search(PIECES);
      if (comma > 0) {
        assign(kind, trimEdges(text.slice(0, comma)), said, owner);
        plain(trimEdges(text.slice(comma + 1)), owner, null);
        return;
      }
      if (runsOf(text)[0]?.type === 'PACKAGE') {
        plain(text, owner, null);
        return;
      }
      const [first, ...rest] = runsOf(text.replace(AND_SPOUSE, ' و'));
      const isSplit = rest.length > 0 && first.type === 'FREE' && isNameLike(fold(first.text));
      const list = (isSplit ? first.text : text.replace(AND_SPOUSE, ' و')).split(' ');
      while (list.length > 1 && PHONE_WORDS.has(bare(list[list.length - 1]))) list.pop();
      const value = trimEdges(list.join(' '));
      if (!name) name = value;
      else note(`${said}: ${value}`);
      if (isSplit) rest.forEach((run) => take(run, owner));
      return;
    }
    if (kind === 'PACKAGE') {
      const list = text.split(' ');
      while (list.length > 0 && PACKAGE_LEAD.has(fold(list[0])) && !DAY_LENGTH_HERE.test(fold(list.join(' ')))) list.shift();
      const value = trimEdges(list.join(' '));
      if (!value) return;
      if (packageText) {
        plain(value, owner, null);
        return;
      }
      const runs = isSavedPackage(value) ? [] : runsOf(value);
      const split = runs[0]?.type === 'PACKAGE' ? 1 : runs.findIndex((r, i) => i > 0 && r.type === 'PLACE');
      packageText = split > 0 ? runs.slice(0, split).map(wholeOf).join(' ') : value;
      if (split > 0) runs.slice(split).forEach((run) => take(run, owner));
      return;
    }
    if (kind === 'OCCASION') {
      const runs = runsOf(text);
      const split = runs.findIndex((r, i) => i > 0 && r.type === 'PLACE');
      const value = split > 0 && runs.slice(0, split).every((r) => r.type === 'OCCASION') ? runs[0].text : text;
      if (!occasion) occasion = value;
      else if (fold(occasion) !== fold(value)) note(`${said}: ${value}`);
      if (value !== text && split > 0) runs.slice(split).forEach((run) => take(run, owner));
      return;
    }
    const list = text.split(' ').filter(Boolean);
    const value = trimEdges(list.length > 1 && PLACE_LEAD.has(fold(list[0])) ? list.slice(1).join(' ') : list.join(' '));
    const [first, ...rest] = runsOf(value);
    const isOther = (r: Run) =>
      r.type === 'PACKAGE' || r.type === 'OCCASION' || (isKnown(first.text[0]) && r.type === 'FREE' && fold(r.text).split(' ').filter(isNameWord).length >= 2);
    if (first?.type === 'PLACE' && rest.length > 0 && isOther(rest[0])) {
      addPlace(kind, first.text, first.tail);
      const place = openPlace;
      rest.forEach((run) => take(run, owner));
      openPlace = place;
    } else if (first?.type === 'PLACE' && rest.length === 0) addPlace(kind, first.text, first.tail);
    else {
      // An unknown place: an occasion or a client written after it is not part of it.
      const runs = runsOf(value);
      while (runs.length > 1 && ['OCCASION', 'PACKAGE'].includes(runs[runs.length - 1].type)) take(runs.pop()!, owner);
      const all = runs.map(wholeOf).join(' ').split(' ').filter(Boolean);
      let cutAt = all.length;
      while (cutAt > 1 && isNameWord(bare(all[cutAt - 1]))) cutAt -= 1;
      const hasTail = all.length - cutAt >= 2 && !isNameWord(bare(all[0])) && !PLACE_TITLES.has(bare(all[cutAt - 1]));
      addPlace(kind, all.slice(0, hasTail ? cutAt : all.length).join(' '), hasTail ? all.slice(cutAt).join(' ') : '');
    }
  }

  const isSavedPackage = (text: string) => savedPackages.some((p) => fold(p.name.trim()) === fold(text));

  function take(run: Run, owner: Contact | null) {
    if (run.type === 'PLACE') {
      const text = dropFillers(run.text, false);
      const same = places.find((p) => fold(expand(p.text)) === fold(expand(text)));
      if (same) openPlace = same;
      else addPlace('PLACE', text, run.tail);
    } else if (run.type === 'PACKAGE') {
      if (!packageText) packageText = run.text;
      else if (fold(packageText) !== fold(run.text)) note(run.text);
    } else if (run.type === 'OCCASION') {
      if (!occasion) occasion = run.text;
      else if (fold(occasion) !== fold(run.text)) note(run.text);
    } else takeFree(run.text, owner);
  }

  function takeFree(raw: string, owner: Contact | null) {
    const text = dropFillers(raw, owner !== null);
    if (!text) return;
    const list = text.split(' ').filter(Boolean);
    const f = list.map(bare);
    if (f.every((w) => GREETINGS.has(w))) return;
    if (f.length === 1 && CASH.has(f[0])) {
      got.payment ??= 'CASH';
      return;
    }
    let from = 0;
    let to = list.length;
    if (f.some(isNameWord)) {
      while (from < to && (NOT_NAMES.has(f[from]) || FILLERS.has(f[from]))) from += 1;
      while (to > from && !isNameWord(f[to - 1]) && (NOT_NAMES.has(f[to - 1]) || FILLERS.has(f[to - 1]))) to -= 1;
    }
    let value = trimEdges(list.slice(from, to).join(' '));
    let rest = '';
    if (!isNameLike(fold(value))) {
      // A name with something else behind it.
      let size = 0;
      while (from + size < to && isNameWord(f[from + size])) size += 1;
      if (size < 2) {
        note(text);
        return;
      }
      value = trimEdges(list.slice(from, from + size).join(' '));
      rest = trimEdges(list.slice(from + size, to).join(' '));
    }
    if (owner && !owner.who) owner.who = value;
    else notes.push({ text: value, isName: true });
    if (rest) note(rest);
  }

  function plain(text: string, owner: Contact | null, lineOpenPlace: Place | null) {
    if (pending) {
      assign(pending.kind, text, pending.said, owner);
      return;
    }
    for (const piece of text.split(PIECES)) {
      const value = dropFillers(trimEdges(piece), owner !== null);
      if (!value) continue;
      const list = fold(value).split(' ').filter(Boolean);
      if (list.map(bare).every((w) => GREETINGS.has(w))) continue;
      // "The rest on the day": said about money, but with no amount to put anywhere.
      if (list.some((w) => moneyLabelAt(w, 0)?.end === w.length)) {
        note(value);
        continue;
      }
      if (!packageText && isSavedPackage(value)) {
        packageText = value;
        continue;
      }
      // Another date than the order's own: its words stay beside it.
      if (/\d[/.-]\d{1,2}[/.-]\d/.test(value)) {
        note(value);
        continue;
      }
      const runs = runsOf(value);
      const isAddress = runs.length === 1 && runs[0].type === 'PLACE' && ADDRESS_STARTS.has(noArticle(list[0]));
      if (lineOpenPlace && isAddress && !owner && !lineHasDate) {
        lineOpenPlace.text += ` ${wholeOf(runs[0])}`;
        openPlace = lineOpenPlace;
        continue;
      }
      const isStory = list.filter((w) => STOPS.has(w)).length >= 2 || (list.length > 9 && list.some((w) => STOPS.has(w)));
      if (!isStory) {
        runs.forEach((run) => take(run, owner));
        continue;
      }
      // Someone telling a story: what is clear goes to its field, and the words stay together in the notes.
      runs.filter((r) => r.type !== 'FREE').forEach((run) => take(run, owner));
      note(value);
    }
  }

  /** phoneBefore: "010... the groom" says whose number that is, and does not start the next line. */
  const readPart = (part: string, owner: Contact | null, lineOpenPlace: Place | null, phoneBefore: Contact | null) => {
    if (!trimEdges(part)) return;
    const labels = labelsIn(fold(part));
    const isPlain = (l: Found) => l.kind === 'DATE' || l.kind === 'PHONE';
    const before = trimEdges(part.slice(0, labels[0]?.start ?? part.length));
    const last = labels[labels.length - 1];
    const saidOf = (l: Found) => trimEdges(part.slice(l.start, l.end));
    const isPeople = (text: string) => fold(text).split(' ').every(isNameWord);
    const single = labels.length === 1 ? labels[0] : null;
    const namesNextLine = single && ['SHOOT', 'VENUE', 'ADDRESS', 'PLACE'].includes(single.kind) && isPeople(before);
    if (last && before && !trimEdges(part.slice(last.end)) && !isPlain(last) && !namesNextLine) {
      // The labels came after their values.
      labels.forEach((l, i) => {
        const value = trimEdges(part.slice(labels[i - 1]?.end ?? 0, l.start));
        if (!value) return;
        if (isPlain(l)) plain(value, owner, null);
        else assign(l.kind, value, saidOf(l), owner);
      });
      return;
    }
    if (before) plain(before, owner, lineOpenPlace);
    labels.forEach((l, i) => {
      const value = trimEdges(part.slice(l.end, labels[i + 1]?.start ?? part.length));
      const isAfterPhone = i === 0 && !before && l.kind === 'NAME' && phoneBefore && !/^\s*:/.test(part.slice(l.end));
      if (value && isAfterPhone && !isNameWord(fold(value).split(' ')[0])) {
        // "010... the groom / gold package": what follows is not the groom's name.
        phoneBefore.who ||= saidOf(l);
        plain(value, owner, null);
      } else if (value) {
        if (isPlain(l)) plain(value, owner, null);
        else assign(l.kind, value, saidOf(l), owner);
      } else if (l.kind === 'NAME' && (owner ?? phoneBefore)) (owner ?? phoneBefore)!.who ||= saidOf(l);
      else if (!isPlain(l)) pending = { kind: l.kind, said: saidOf(l) };
    });
  };

  // ---- the message, line by line ----

  const lines: Line[] = [];
  for (const rawLine of raw.slice(0, 4000).replace(/\r\n?/g, '\n').split('\n')) {
    setLine(tidy(tidy(rawLine).replace(CHAT_PREFIX, '')));
    if (!line) continue;
    lineHasDate = false;
    for (let m = LINK.exec(line); m; m = LINK.exec(line)) {
      links.push(m[0]);
      cut(m.index, m.index + m[0].length, SOFT);
    }
    for (let m = HOUR_WORD.exec(folded); m; m = HOUR_WORD.exec(folded)) {
      const at = m.index + (m[1]?.length ?? 0);
      const word = m[2] ?? m[3];
      setLine(line.slice(0, at) + NUMBER_WORDS[word] + line.slice(at + word.length));
    }
    takeDate();
    const phones = takePhones();
    takeTime();
    takePayment();
    lines.push({ text: line, hasDate: lineHasDate, phones });
  }
  for (const l of lines) {
    if (got.date || warnings.has('BAD_DATE')) break;
    setLine(l.text);
    lineHasDate = false;
    takeNearDate();
    l.text = line;
    l.hasDate = lineHasDate;
  }

  const items = moneyItemsOf(lines.map((l) => fold(l.text)));
  const prices = (memory.prices ?? []).filter((p) => p > 0);
  const isUsuallyDeposit = (amount: number) => prices.length >= 10 && prices.filter((p) => p <= amount).length < prices.length * 0.02;
  const money = planMoney(items, isUsuallyDeposit);
  for (let i = items.length - 1; i >= 0; i -= 1) {
    if (!money.used.has(i)) continue;
    const joinsNext = money.used.has(i + 1) && items[i + 1]?.line === items[i].line && items[i + 1].gapIsPlain && items[i + 1].gapBreaks === 0;
    setLine(lines[items[i].line].text);
    // Small words between a name and its amount go with them.
    const gapEnd = joinsNext ? line.indexOf(SOFT, items[i].end) : -1;
    cut(items[i].start, gapEnd >= 0 ? gapEnd : items[i].end, SOFT);
    lines[items[i].line].text = line;
  }

  for (const l of lines) {
    setLine(l.text);
    lineHasDate = l.hasDate;
    if (LONG_NUMBER.test(folded)) warnings.add('BAD_PHONE');
    markKnownPlaces();
    const segments = line.split(PHONE);
    const namesFirst = l.phones.length > 0 && trimEdges(segments[0]) !== '';
    const lineOpenPlace = openPlace;
    openPlace = null;
    segments.forEach((segment, index) => {
      const owner = l.phones[namesFirst ? index : index - 1] ?? null;
      segment.split(SOFT).forEach((part) => readPart(part, owner, lineOpenPlace, l.phones[index - 1] ?? null));
    });
  }

  // ---- putting it together ----

  const nameWords = (text: string) => Math.min(2, fold(text).split(' ').filter(isNameWord).length);
  const nameIsSaid = name !== '';
  if (!name) {
    const people = [
      ...notes.filter((n) => n.isName).map((n) => ({ text: n.text, from: n as Note | null })),
      ...contacts.filter((c) => c.who).slice(0, 1).map((c) => ({ text: c.who, from: null })),
    ];
    const best = people.reduce<(typeof people)[number] | null>((b, p) => (!b || nameWords(p.text) > nameWords(b.text) ? p : b), null);
    if (best) {
      name = best.text;
      if (best.from) notes.splice(notes.indexOf(best.from), 1);
    }
  }
  for (const place of places) {
    if (!place.tail) continue;
    if (name && (nameIsSaid || nameWords(name) > 0)) place.text += ` ${place.tail}`;
    else {
      if (name) note(name);
      name = place.tail;
    }
  }

  const mine = ` ${fold(name)} `;
  const isOther = (c: Contact) => c.who !== '' && !mine.startsWith(` ${fold(c.who)} `);
  const seen = new Set<string>();
  const ordered = [...contacts.filter((c) => !isOther(c)), ...contacts.filter(isOther)].filter((c) => {
    const key = phoneComparisonKey(c.phone);
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });
  const phoneNotes = ordered.flatMap((c, i) => (isOther(c) ? [`${c.who}: ${c.phone}`] : i >= 2 ? [`رقم تاني: ${c.phone}`] : []));

  // "The palace: ..." names nothing by itself.
  const isOnlyType = (p: Place) => !p.text.includes(' ') && isPlaceType(fold(p.text));
  if (places.some((p) => !isOnlyType(p))) places.splice(0, places.length, ...places.filter((p) => !isOnlyType(p)));
  const main = (['SHOOT', 'PLACE', 'VENUE', 'ADDRESS'] as Kind[]).map((k) => places.find((p) => p.kind === k)).find(Boolean);
  const PLACE_NOTE: Partial<Record<Kind, string>> = { VENUE: 'القاعة', ADDRESS: 'العنوان', SHOOT: 'مكان التصوير' };
  const placeNotes = places.filter((p) => p !== main).map((p) => `${PLACE_NOTE[p.kind] ?? 'مكان'}: ${p.text}`);

  /** The one saved package these words mean; with several, the person picks. */
  const savedPackage = () => {
    if (!packageText) return null;
    const wanted = packageKey(expand(packageText));
    const same = savedPackages.filter((p) => packageKey(p.name) === wanted);
    if (same.length === 1) return same[0];
    const asked = words(wanted);
    const close = savedPackages.filter((p) => {
      const theirs = words(packageKey(p.name));
      return theirs.size > 0 && ([...asked].every((w) => theirs.has(w)) || [...theirs].every((w) => asked.has(w)));
    });
    if (close.length > 1) warnings.add('SEVERAL_PACKAGES');
    return close.length === 1 ? close[0] : null;
  };
  const saved = savedPackage();
  if (!occasion && packageText) occasion = occasionOf(expand(packageText));

  // The price of a saved package says what a lone amount is.
  let { total, deposit, remaining } = money;
  let guessed = money.guessed;
  if (saved && saved.price > 0) {
    const isLone = guessed && [total, deposit, remaining].filter((v) => v !== null).length === 1;
    const lone = total ?? deposit;
    if (isLone && lone !== null && remaining === null) {
      if (lone === saved.price) guessed = false;
      total = lone <= saved.price * 0.6 ? null : lone;
      deposit = lone <= saved.price * 0.6 ? lone : null;
    }
    if (total === null && (deposit !== null || remaining !== null)) {
      if (deposit !== null && deposit <= saved.price) {
        total = saved.price;
        remaining = total - deposit;
      } else if (remaining !== null && remaining < saved.price) {
        total = saved.price;
        deposit = total - remaining;
      }
    }
  }
  if (guessed) warnings.add('MONEY_GUESSED');
  if (total !== null && ((deposit !== null && deposit > total) || (deposit !== null && remaining !== null && total !== deposit + remaining))) {
    warnings.add('MONEY_MISMATCH');
  } else if (money.unclear) warnings.add('MONEY_UNCLEAR');

  // The form works out what is left from the price, so without one it is kept as a note.
  if (total === null && deposit === null && remaining !== null) note(`المتبقي: ${Math.trunc(remaining)}`);

  const day = got.date;
  if (!name) warnings.add('NO_NAME');
  if (contacts.length === 0) warnings.add('NO_PHONE');
  if (!day) warnings.add('NO_DATE');
  if (day && isBeforeToday(day)) warnings.add('PAST_DATE');
  if (day && got.weekday !== null && weekdayOf(day) !== got.weekday) warnings.add('WEEKDAY_MISMATCH');

  return {
    clientName: expand(name).slice(0, 100),
    phones: ordered.slice(0, 2).map((c) => c.phone),
    date: day && { year: day[0], month: day[1], day: day[2] },
    time: got.time,
    packageName: (saved?.name ?? expand(packageText)).slice(0, 120),
    packageIsSaved: saved !== null,
    occasion: expand(occasion).slice(0, 80),
    location: expand(main?.text ?? links[0] ?? '').replace(/ {2,}/g, ' ').slice(0, 200),
    total,
    deposit,
    remaining,
    payment: got.payment,
    notes: [...placeNotes, ...phoneNotes, ...(main ? links : links.slice(1)), ...notes.map((n) => n.text)].map((n) => expand(n).replace(/ {2,}/g, ' ')),
    warnings: WARNING_ORDER.filter((w) => warnings.has(w)),
  };
}
