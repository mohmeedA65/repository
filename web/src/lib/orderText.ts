import { cleanSinglePhone, normalizeToLatin, phoneComparisonKey } from './studioLogic';

/*
 * Sorts a client's details, written in any order, into the fields of an order.
 *
 * app/src/main/java/com/example/data/OrderTextReader.kt is the same reader for Android. Both are
 * tested with order_text_cases.json, so change them together.
 */

/** Something the person should look at before saving, in the order they are shown. */
const WARNING_ORDER = [
  'NO_NAME', 'NO_PHONE', 'BAD_PHONE', 'NO_DATE', 'BAD_DATE', 'PAST_DATE', 'YEAR_GUESSED', 'WEEKDAY_MISMATCH', 'SECOND_DATE',
  'TIME_UNCLEAR', 'SEVERAL_PACKAGES',
] as const;
export type OrderTextWarning = (typeof WARNING_ORDER)[number];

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
  /** Everything that has no field of its own. Nothing the client wrote is dropped silently. */
  notes: string[];
  warnings: OrderTextWarning[];
}

type Kind = 'NAME' | 'PHONE' | 'DATE' | 'SHOOT' | 'VENUE' | 'ADDRESS' | 'PLACE' | 'PACKAGE' | 'OCCASION' | 'NOTE';
interface Label { kind: Kind; anywhere: boolean; words: string }
interface Found { kind: Kind; start: number; end: number }
interface Place { kind: Kind; text: string }
interface Contact { phone: string; who: string }
type Day = [year: number, month: number, day: number];

const PHONE = '\u0001';
const SOFT = '\u0002';

const DROPPED = new RegExp('[\\u0001\\u0002\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF\\u0640\\u064B-\\u065F\\u0670*]', 'g');
const tidy = (raw: string) => normalizeToLatin(raw).replace(DROPPED, '').replace(/[ \t\u00A0\u202F\u2007]+/g, ' ').trim();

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
function hasWords(text: string, words: string): boolean {
  for (let i = text.indexOf(words); i >= 0; i = text.indexOf(words, i + 1)) {
    if (!isLetter(text[i - 1]) && !isLetter(text[i + words.length])) return true;
  }
  return false;
}

const CHAT_PREFIX = /^\[[^\]]*\d{1,2}:\d{2}[^\]]*\]\s*[^:]{1,40}:\s*/;
const LINK = /(?:https?:\/\/|maps\.app\.goo\.gl\/)\S+/i;
const PIECES = /[,;|]| - /;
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
  all(String.raw`(\d{1,2})\s*(?:من\s+)?شهر\s*(\d{1,2})`),
  all(String.raw`(\d{1,2})\s*/\s*(\d{1,2})`),
];
const DAY_WORD_NEXT = /^\s*(?:يوم|day)/;
const WEEKDAYS: [string, number][] = [
  ['الاحد', 0], ['الاثنين', 1], ['الاتنين', 1], ['الثلاثاء', 2], ['التلات', 2], ['الاربعاء', 3], ['الاربع', 3], ['الخميس', 4],
  ['الجمعه', 5], ['السبت', 6], ['sunday', 0], ['monday', 1], ['tuesday', 2], ['wednesday', 3], ['thursday', 4], ['friday', 5],
  ['saturday', 6],
];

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

const AMOUNT = String.raw`(\d{1,3}(?:,\d{3})+|\d+(?:\.\d+)?)(?:\s*(الاف|الف|k)${NOT_LETTER})?(?:\s*(?:جنيها|جنيه|جم|ج\.م|ج|egp|le)${NOT_LETTER})?`;
const GAP = String.raw`[^\d\u0001\u0002]{0,15}?`;
const DEPOSIT_WORD = '(?:العربون|عربون|المقدم|مقدم|ديبوزت|deposit|المدفوع|مدفوع|دفعت|دفع)';
const DEPOSIT_AFTER = all(String.raw`(?:المبلغ\s+)?${DEPOSIT_WORD}${GAP}${AMOUNT}`);
const DEPOSIT_BEFORE = all(String.raw`${AMOUNT}\s*${DEPOSIT_WORD}${NOT_LETTER}`);
const TOTAL = all(String.raw`(?:الاجمالي|اجمالي|السعر|سعر|المبلغ|الاتفاق|total|price)${GAP}${AMOUNT}`);

const label = (kind: Kind, anywhere: boolean, ...words: string[]): Label[] => words.map((w) => ({ kind, anywhere, words: w }));
const LABELS: Label[] = [
  ...label('NAME', true, 'الاسم', 'اسم العميل', 'اسم العميله', 'اسم العروسه', 'اسم العريس', 'حجز باسم', 'client name'),
  ...label('NAME', false, 'العميل', 'العميله', 'العروسه', 'العريس', 'name', 'اسم'),
  ...label(
    'PHONE', false, 'رقم التليفون', 'رقم الموبايل', 'رقم الواتساب', 'رقم الواتس', 'ارقام التليفون', 'رقم تاني', 'رقم اخر', 'الرقم', 'رقم',
    'الموبايل', 'موبايل', 'التليفون', 'تليفون', 'الواتساب', 'الواتس', 'واتساب', 'واتس', 'phone', 'mobile', 'whatsapp', 'tel'
  ),
  ...label('DATE', true, 'التاريخ', 'تاريخ التصوير', 'ميعاد التصوير', 'بتاريخ', 'date'),
  ...label('DATE', false, 'تاريخ', 'يوم التصوير', 'الميعاد', 'ميعاد', 'الموعد', 'موعد'),
  ...label(
    'SHOOT', true, 'مكان التصوير', 'مكان السيشن', 'مكان الفوتوسيشن', 'لوكيشن التصوير', 'لوكيشن السيشن', 'اللوكيشن', 'لوكيشن', 'location'
  ),
  ...label('SHOOT', false, 'التصوير في', 'السيشن في', 'هنتصور في'),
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

const OCCASIONS: [string, string][] = [
  ['كتب كتاب', 'كتب كتاب'], ['كتب الكتاب', 'كتب كتاب'], ['زفاف', 'زفاف'], ['خطوبه', 'خطوبة'], ['تخرج', 'تخرج'], ['بورتريه', 'بورتريه'],
  ['wedding', 'زفاف'], ['engagement', 'خطوبة'], ['graduation', 'تخرج'], ['فرح', 'زفاف'],
];
/** فرح is also a name, so it only counts when it stands alone. */
function occasionOf(text: string): string {
  const f = fold(text);
  return (
    OCCASIONS.find(([w]) => (w === 'فرح' ? f === w || f === 'الفرح' : hasWords(f, w) || hasWords(f, `ال${w}`)))?.[1] ?? ''
  );
}

const HALF = String.raw`(?:half|هاف|نصف|نص)\s*-?\s*(?:day|داي|يوم)${NOT_LETTER}`;
const FULL = String.raw`(?:full|فول)\s*-?\s*(?:day|داي|يوم)${NOT_LETTER}|يوم كامل|اليوم كامل`;
const DAY_LENGTH = new RegExp(`${HALF}|${FULL}`);
const packageKey = (text: string) =>
  fold(tidy(text)).replace(all(HALF), ' halfday ').replace(all(FULL), ' fullday ').replace(/[^a-z0-9\u0621-\u064a]+/g, ' ').trim();

const words = (text: string) => new Set(text.split(' '));
const PLACE_LEAD = words('في ف هو هي هيكون هتكون');
const PACKAGE_LEAD = words('هحجز هنحجز احجز عايز عايزه عاوز عاوزه حابه حابب باقه باكدج معاكم يوم');
const SESSION_WORDS = words('سيشن السيشن فوتوسيشن تصوير البوم session photosession');
const PHONE_WORDS = words(
  'رقم الرقم موبايل الموبايل تليفون التليفون واتس الواتس واتساب الواتساب و او تاني اخر phone mobile whatsapp tel'
);
const FILLERS = words('و او في ف الموافق الساعه جنيه ج جم ده دي هو هي');
const NOT_NAMES = words(
  'السلام سلام عليكم صباح مساء الخير النور شكرا لو سمحت سمحتي سمحتم اهلا هاي الو عايز عايزه عاوز عاوزه حابه حابب ممكن انا احنا ' +
    'تمام ان شاء الله باقي الباقي مع من كام بكام التفاصيل البيانات بيانات تفاصيل دي ده hi hello thanks please the'
);
const PLACE_WORDS = words(
  'قصر فندق قاعه شارع حي مدينه نادي كمبوند فيلا حديقه جنينه ستوديو كنيسه مسجد دار ميدان كورنيش برج عماره محطه منتجع قريه مطعم كافيه ' +
    'تجمع زمالك معادي مهندسين دقي مقطم عباسيه هرم hotel palace street club hall villa compound garden resort studio cafe restaurant'
);
const isPlaceText = (f: string) => f.split(' ').some((w) => PLACE_WORDS.has(w) || PLACE_WORDS.has(w.replace(/^ال/, '')));
const isNameLike = (f: string) => {
  const list = f.split(' ');
  return list.length <= 5 && list.every((w) => /\p{L}/u.test(w) && /^[\p{L}/.'-]+$/u.test(w) && !NOT_NAMES.has(w));
};

function real(year: number, month: number, day: number): Day | null {
  if (year < 2000 || year > 2100 || month < 1 || month > 12 || day < 1) return null;
  return day <= new Date(Date.UTC(year, month, 0)).getUTCDate() ? [year, month, day] : null;
}
const dayNumber = ([y, m, d]: Day) => y * 10_000 + m * 100 + d;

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
      : LABELS.find((l) => (l.anywhere || at === firstWord) && text.startsWith(l.words, at) && !isLetter(text[at + l.words.length]));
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

export function readOrderText(raw: string, packageNames: string[] = [], now: Date = new Date()): OrderTextResult {
  const savedPackages = packageNames.filter((p) => p.trim());
  const today: Day = [now.getFullYear(), now.getMonth() + 1, now.getDate()];
  const isBeforeToday = (d: Day) => dayNumber(d) < dayNumber(today);

  let name = '';
  const contacts: Contact[] = [];
  // Held in one object: the steps below are closures, and these change inside them.
  const got: { date: Day | null; time: OrderTextResult['time']; total: number | null; deposit: number | null } = {
    date: null, time: null, total: null, deposit: null,
  };
  let packageText = '';
  let occasion = '';
  const places: Place[] = [];
  const links: string[] = [];
  const notes: string[] = [];
  const warnings = new Set<OrderTextWarning>();
  /** A label alone on its line names the line after it. */
  let pending: { kind: Kind; said: string } | null = null;
  let openPlace: Place | null = null;
  let weekday: number | null = null;
  let line = '';
  let folded = '';
  let lineHasDate = false;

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
        const guessed = shape >= 4 || (shape >= 2 && !m[3]);
        const [a, b, c] = [Number(m[1]), Number(m[2]), Number(m[3])];
        let found: Day | null;
        if (shape === 0) found = real(a, b, c);
        else if (shape === 1) {
          const y = m[3].length === 2 ? 2000 + c : c;
          found = b > 12 ? real(y, a, b) : real(y, b, a);
        } else if (shape === 2) found = guessed ? upcoming(a, monthNumber(m[2])) : real(c, monthNumber(m[2]), a);
        else if (shape === 3) found = guessed ? upcoming(b, monthNumber(m[1])) : real(c, monthNumber(m[1]), b);
        else if (shape === 4) found = upcoming(a, b);
        else {
          if (DAY_WORD_NEXT.test(folded.slice(end))) continue;
          found = upcoming(a, b) ?? upcoming(b, a);
        }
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
        weekday = WEEKDAYS.find(([w]) => hasWords(folded, w))?.[1] ?? null;
        cut(start, end, SOFT);
        return;
      }
    }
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
      notes.push(`الوقت: ${trimEdges(line.slice(m.index, end))}`);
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
        const read = clock(hour, minute, m[4] ?? '');
        if (read) got.time = read;
        else {
          warnings.add('TIME_UNCLEAR');
          notes.push(`الوقت: ${trimEdges(line.slice(m.index, end))}`);
        }
        cut(m.index, end, SOFT);
        return;
      }
    }
  };

  const takeAmount = (shape: RegExp): number | null => {
    for (const m of [...folded.matchAll(shape)]) {
      const end = m.index + m[0].length;
      const before = folded[m.index - 1];
      if (isDigit(folded[end]) || isDigit(before) || isLetter(before)) continue;
      const amount = Number(m[1].replace(/,/g, '')) * (m[2] ? 1000 : 1);
      if (!(amount > 0) || amount > 100_000_000) continue;
      cut(m.index, end, SOFT);
      return amount;
    }
    return null;
  };

  const choosePackage = (text: string, owner: Contact | null) => {
    const list = text.split(' ');
    while (list.length > 0 && PACKAGE_LEAD.has(fold(list[0]))) list.shift();
    const value = trimEdges(list.join(' '));
    if (!value) return;
    if (!packageText) packageText = value;
    else plain(value, owner, null);
  };

  function assign(kind: Kind, text: string, said: string, owner: Contact | null) {
    pending = null;
    if (kind === 'NAME') {
      if (!name) name = text;
      else notes.push(`${said}: ${text}`);
    } else if (kind === 'SHOOT' || kind === 'VENUE' || kind === 'ADDRESS' || kind === 'PLACE') {
      const list = text.split(' ');
      const place = { kind, text: trimEdges(list.length > 1 && PLACE_LEAD.has(fold(list[0])) ? list.slice(1).join(' ') : text) };
      places.push(place);
      openPlace = place;
    } else if (kind === 'PACKAGE') choosePackage(text, owner);
    else if (kind === 'OCCASION') {
      if (!occasion) occasion = occasionOf(text) || text;
      else notes.push(`${said}: ${text}`);
    } else if (kind === 'NOTE') notes.push(text);
    else plain(text, owner, null);
  }

  const dropFillers = (text: string, besidePhone: boolean) => {
    if (DAY_LENGTH.test(fold(text))) return text;
    const list = text.split(' ');
    const filler = (w: string) => {
      const f = fold(trimEdges(w));
      return (
        !f || FILLERS.has(f) || (lineHasDate && (f === 'يوم' || WEEKDAYS.some(([d]) => d === f))) || (besidePhone && PHONE_WORDS.has(f))
      );
    };
    while (list.length > 0 && filler(list[0])) list.shift();
    while (list.length > 0 && filler(list[list.length - 1])) list.pop();
    return trimEdges(list.join(' '));
  };

  function plain(text: string, owner: Contact | null, lineOpenPlace: Place | null) {
    if (pending) {
      assign(pending.kind, text, pending.said, owner);
      return;
    }
    for (const piece of text.split(PIECES)) {
      const value = dropFillers(trimEdges(piece), owner !== null);
      if (!value) continue;
      const f = fold(value);
      const isPlace = isPlaceText(f);
      const occasionHere = OCCASIONS.find(([w]) => f === w || f === `ال${w}` || f === `حفله ${w}`)?.[1];
      if (lineOpenPlace && isPlace && !owner && !lineHasDate) {
        lineOpenPlace.text += ` ${value}`;
        openPlace = lineOpenPlace;
      } else if (!packageText && (DAY_LENGTH.test(f) || savedPackages.some((p) => fold(p) === f))) packageText = value;
      else if (occasionHere && !occasion) occasion = occasionHere;
      else if (!packageText && SESSION_WORDS.has(f.split(' ')[0])) packageText = value;
      else if (isPlace) {
        const place: Place = { kind: 'PLACE', text: value };
        places.push(place);
        openPlace = place;
      } else if (owner && !owner.who && isNameLike(f)) owner.who = value;
      else if (!name && isNameLike(f)) name = value;
      else notes.push(value);
    }
  }

  const readPart = (part: string, owner: Contact | null, lineOpenPlace: Place | null) => {
    if (!trimEdges(part)) return;
    const labels = labelsIn(fold(part));
    const before = trimEdges(part.slice(0, labels[0]?.start ?? part.length));
    const only = labels.length === 1 ? labels[0] : null;
    if (only && before && !trimEdges(part.slice(only.end)) && only.kind !== 'DATE' && only.kind !== 'PHONE') {
      // The label came after its value.
      assign(only.kind, before, trimEdges(part.slice(only.start, only.end)), owner);
      return;
    }
    if (before) plain(before, owner, lineOpenPlace);
    labels.forEach((found, i) => {
      const value = trimEdges(part.slice(found.end, labels[i + 1]?.start ?? part.length));
      const said = trimEdges(part.slice(found.start, found.end));
      const isPlain = found.kind === 'DATE' || found.kind === 'PHONE';
      if (!value) {
        if (!isPlain) pending = { kind: found.kind, said };
      } else if (isPlain) plain(value, owner, null);
      else assign(found.kind, value, said, owner);
    });
  };

  for (const rawLine of raw.slice(0, 4000).replace(/\r\n?/g, '\n').split('\n')) {
    setLine(tidy(tidy(rawLine).replace(CHAT_PREFIX, '')));
    if (!line) continue;
    lineHasDate = false;
    for (let m = LINK.exec(line); m; m = LINK.exec(line)) {
      links.push(m[0]);
      cut(m.index, m.index + m[0].length, SOFT);
    }
    takeDate();
    const linePhones = takePhones();
    takeTime();
    got.deposit ??= takeAmount(DEPOSIT_AFTER) ?? takeAmount(DEPOSIT_BEFORE);
    got.total ??= takeAmount(TOTAL);
    if (LONG_NUMBER.test(folded)) warnings.add('BAD_PHONE');

    const segments = line.split(PHONE);
    const namesFirst = linePhones.length > 0 && trimEdges(segments[0]) !== '';
    const lineOpenPlace = openPlace;
    openPlace = null;
    segments.forEach((segment, index) => {
      const owner = linePhones[namesFirst ? index : index - 1] ?? null;
      segment.split(SOFT).forEach((part) => readPart(part, owner, lineOpenPlace));
    });
  }

  if (!name) name = contacts.find((c) => c.who)?.who ?? '';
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

  const main = (['SHOOT', 'PLACE', 'VENUE', 'ADDRESS'] as Kind[]).map((k) => places.find((p) => p.kind === k)).find(Boolean);
  const PLACE_NOTE: Partial<Record<Kind, string>> = { VENUE: 'القاعة', ADDRESS: 'العنوان', SHOOT: 'مكان التصوير' };
  const placeNotes = places.filter((p) => p !== main).map((p) => `${PLACE_NOTE[p.kind] ?? 'مكان'}: ${p.text}`);

  /** The one saved package these words mean; with several, the person picks. */
  const savedPackage = (): string | null => {
    if (!packageText) return null;
    const wanted = packageKey(packageText);
    const same = savedPackages.filter((p) => packageKey(p) === wanted);
    if (same.length === 1) return same[0];
    const asked = words(wanted);
    const close = savedPackages.filter((p) => {
      const theirs = new Set(packageKey(p).split(' ').filter(Boolean));
      return theirs.size > 0 && ([...asked].every((w) => theirs.has(w)) || [...theirs].every((w) => asked.has(w)));
    });
    if (close.length > 1) warnings.add('SEVERAL_PACKAGES');
    return close.length === 1 ? close[0] : null;
  };
  const saved = savedPackage();
  if (!occasion && packageText) occasion = occasionOf(packageText);

  const day = got.date;
  if (!name) warnings.add('NO_NAME');
  if (contacts.length === 0) warnings.add('NO_PHONE');
  if (!day) warnings.add('NO_DATE');
  if (day && isBeforeToday(day)) warnings.add('PAST_DATE');
  if (day && weekday !== null && new Date(Date.UTC(day[0], day[1] - 1, day[2])).getUTCDay() !== weekday) warnings.add('WEEKDAY_MISMATCH');

  return {
    clientName: name.slice(0, 100),
    phones: ordered.slice(0, 2).map((c) => c.phone),
    date: day && { year: day[0], month: day[1], day: day[2] },
    time: got.time,
    packageName: (saved ?? packageText).slice(0, 120),
    packageIsSaved: saved !== null,
    occasion: occasion.slice(0, 60),
    location: (main?.text ?? links[0] ?? '').slice(0, 200),
    total: got.total,
    deposit: got.deposit,
    notes: [...placeNotes, ...phoneNotes, ...(main ? links : links.slice(1)), ...notes],
    warnings: WARNING_ORDER.filter((w) => warnings.has(w)),
  };
}
