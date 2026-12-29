// What the studio's own orders and expenses say about its money. Mirrors MoneyInsights on Android.
import type { AppLanguage, Booking, CrewAssignment, ExpenseCategory, StudioExpense } from '../types/studio';
import { isAdRecord } from './adRecords';
import { financeReport } from './finance';
import { cashToHandOver, daysUntil } from './photographerOrders';
import { calculateFinancials, formatMoney, getExpenseCategoryLabel, normalizeArabicSearch, normalizeToLatin } from './studioLogic';

const DAY = 86_400_000;
const SAME_PLACE_METERS = 150;
const LOW_MARGIN = 0.25;
const BILL_WORDS = new Set([
  'فاتوره', 'فواتير', 'مصاريف', 'مصروف', 'دفع', 'اشتراك', 'قسط', 'شراء', 'حساب', 'bill', 'monthly', 'the',
]);
const MONTH_WORDS = new Set([
  'شهر', 'يناير', 'فبراير', 'مارس', 'ابريل', 'مايو', 'يونيو', 'يونيه', 'يوليو', 'يوليه', 'اغسطس', 'سبتمبر',
  'اكتوبر', 'نوفمبر', 'ديسمبر', 'january', 'february', 'march', 'april', 'may', 'june', 'july', 'august',
  'september', 'october', 'november', 'december',
]);

/** A cost that came in each of the last two months and is not recorded this month yet. */
export interface RecurringExpense {
  title: string;
  category: ExpenseCategory;
  amount: number;
  lastDayOfMonth: number;
}

export interface MonthOutlook {
  expectedProfit: number;
  upcomingShoots: number;
  missingExpenses: RecurringExpense[];
  missingTotal: number;
  /** Against the average of the last three months, or null when there is too little history. */
  differencePercent: number | null;
}

export interface PlaceStats {
  key: string;
  name: string;
  visits: number;
  income: number;
  lastVisitMillis: number;
  /** Average time on site in minutes, 0 when no arrival was recorded there. */
  averageMinutes: number;
  mapQuery: string;
}

export type MoneyTipAction =
  | { type: 'BOOKING'; bookingId: string }
  | { type: 'EXPENSE'; expense: RecurringExpense }
  | { type: 'PLACES' };

export interface MoneyTip {
  id: string;
  title: string;
  detail: string;
  tone: 'WARNING' | 'OPPORTUNITY';
  action?: MoneyTipAction;
}

export const monthIndex = (millis: number): number => {
  const d = new Date(millis);
  return d.getFullYear() * 12 + d.getMonth();
};

const sum = <T>(list: T[], of: (item: T) => number): number => list.reduce((total, item) => total + of(item), 0);

function groupBy<T, K>(list: T[], keyOf: (item: T) => K): Map<K, T[]> {
  const groups = new Map<K, T[]>();
  for (const item of list) {
    const key = keyOf(item);
    const group = groups.get(key);
    if (group) group.push(item);
    else groups.set(key, [item]);
  }
  return groups;
}

/** "تصوير واحد", "تصويرين", "4 تصويرات", "12 تصوير". */
export function arabicCount(count: number, one: string, two: string, few: string): string {
  if (count === 1) return one;
  if (count === 2) return two;
  return count >= 3 && count <= 10 ? `${count} ${few}` : `${count} ${one.replace(/ واحد$/, '')}`;
}

export function visitsText(visits: number, lang: AppLanguage): string {
  if (lang === 'en') return visits === 1 ? 'once' : `${visits} times`;
  return arabicCount(visits, 'مرة', 'مرتين', 'مرات');
}

// --- This month ---

/** "إيجار شهر 11" and "إيجار ديسمبر" are the same bill. */
function withoutMonth(title: string): string {
  return title
    .trim()
    .split(/\s+/)
    .filter((word) => {
      const plain = normalizeArabicSearch(word).replace(/^[/().-]+|[/().-]+$/g, '');
      return !MONTH_WORDS.has(plain) && !/^\d+(\.\d+)?$/.test(plain) && !/^\d{1,2}[/-]\d{2,4}$/.test(plain);
    })
    .join(' ');
}

/**
 * The same bill is rarely typed the same way twice: "إيجار الاستوديو" one month, "إيجار شهر 11" the
 * next. The category and the first word that names the thing tell bills apart.
 */
function billKey(expense: StudioExpense): string {
  const words = normalizeArabicSearch(withoutMonth(expense.title)).split(' ').filter(Boolean);
  const name = words.find((w) => !BILL_WORDS.has(w)) ?? words[0] ?? '';
  return `${expense.category}:${name.length > 4 ? name.replace(/^ال/, '') : name}`;
}

export function missingRecurringExpenses(expenses: StudioExpense[], nowMillis: number): RecurringExpense[] {
  const thisMonth = monthIndex(nowMillis);
  const bills: RecurringExpense[] = [];
  // A campaign's cost comes from its report, nobody has to write it down every month.
  const valid = expenses.filter((e) => e.dateMillis > 0 && e.amount > 0 && !isAdRecord(e));
  for (const list of groupBy(valid, billKey).values()) {
    const months = groupBy(list, (e) => monthIndex(e.dateMillis));
    const last = months.get(thisMonth - 1) ?? [];
    const before = months.get(thisMonth - 2) ?? [];
    // Something bought several times a month (like transport) is not a monthly bill.
    if (months.has(thisMonth) || last.length < 1 || last.length > 2 || before.length < 1 || before.length > 2) continue;
    const latest = last.reduce((a, b) => (b.dateMillis > a.dateMillis ? b : a));
    bills.push({
      title: withoutMonth(latest.title) || latest.title,
      category: latest.category,
      amount: sum(last, (e) => e.amount),
      lastDayOfMonth: new Date(latest.dateMillis).getDate(),
    });
  }
  return bills.sort((a, b) => b.amount - a.amount);
}

const reportFor = (bookings: Booking[], expenses: StudioExpense[], index: number) =>
  financeReport(bookings, expenses, { year: Math.floor(index / 12), month: index % 12 });

/** What this month should end on: what is booked and recorded so far, less the usual costs still to come. */
export function monthOutlook(bookings: Booking[], expenses: StudioExpense[], nowMillis: number): MonthOutlook {
  const thisMonth = monthIndex(nowMillis);
  const missingExpenses = missingRecurringExpenses(expenses, nowMillis);
  const missingTotal = sum(missingExpenses, (e) => e.amount);
  const expectedProfit = reportFor(bookings, expenses, thisMonth).netProfit - missingTotal;
  const past = [1, 2, 3].map((n) => reportFor(bookings, expenses, thisMonth - n)).filter((r) => r.bookingsCount > 0);
  const usual = past.length < 2 ? 0 : sum(past, (r) => r.netProfit) / past.length;
  return {
    expectedProfit,
    missingExpenses,
    missingTotal,
    upcomingShoots: bookings.filter(
      (b) => b.status !== 'CANCELLED' && b.sessionDateMillis > 0 && monthIndex(b.sessionDateMillis) === thisMonth && daysUntil(b.sessionDateMillis, nowMillis) > 0
    ).length,
    differencePercent: usual > 0 ? Math.round(((expectedProfit - usual) / usual) * 100) : null,
  };
}

/** Income of the last six months, oldest first. */
export function monthlyIncome(bookings: Booking[], nowMillis: number): Array<{ month: number; income: number }> {
  const current = monthIndex(nowMillis);
  return [5, 4, 3, 2, 1, 0].map((back) => ({ month: current - back, income: reportFor(bookings, [], current - back).revenue }));
}

// --- Who owes money ---

/** Orders already shot with money left on the client, oldest first. */
export function lateClientBalances(bookings: Booking[], nowMillis: number): Booking[] {
  return bookings
    .filter(
      (b) => b.status !== 'CANCELLED' && b.sessionDateMillis > 0 && daysUntil(b.sessionDateMillis, nowMillis) < 0 && calculateFinancials(b).remaining > 0
    )
    .sort((a, b) => a.sessionDateMillis - b.sessionDateMillis);
}

// --- Places ---

/** The place's name as typed, without a map link or raw coordinates. */
function placeName(location: string): string {
  return normalizeToLatin(location)
    .replace(/https?:\/\/\S+/gi, ' ')
    .replace(/-?\d{1,3}\.\d+\s*[,،]\s*-?\d{1,3}\.\d+/g, ' ')
    .replace(/\s+/g, ' ')
    .replace(/^[\s\-,،.]+|[\s\-,،.]+$/g, '');
}

/** "قاعة الماسة" and "الماسه" are the same place. */
function placeKey(location: string): string {
  const words = normalizeArabicSearch(placeName(location)).split(/[\s\-،,]+/).filter(Boolean);
  const meaningful = words.filter((w) => w !== 'قاعه' && w !== 'القاعه' && w !== 'hall');
  return (meaningful.length > 0 ? meaningful : words).map((w) => (w.length > 4 ? w.replace(/^ال/, '') : w)).join(' ');
}

const isPinned = (b: Booking): boolean => b.venueLat != null && b.venueLng != null && !(b.venueLat === 0 && b.venueLng === 0);

function metersBetween(a: Booking, b: Booking): number {
  if (!isPinned(a) || !isPinned(b)) return Infinity;
  const perDegree = 111_320;
  const lat = (a.venueLat! - b.venueLat!) * perDegree;
  const lng = (a.venueLng! - b.venueLng!) * perDegree * Math.cos((a.venueLat! * Math.PI) / 180);
  return Math.hypot(lat, lng);
}

/** Places the studio has shot at, most visited first. Upcoming and cancelled orders do not count. */
export function topPlaces(bookings: Booking[], nowMillis: number, lang: AppLanguage, sinceMillis = 0): PlaceStats[] {
  const groups = new Map<string, Booking[]>();
  const unnamed: Booking[] = [];
  const add = (key: string, b: Booking) => groups.set(key, [...(groups.get(key) ?? []), b]);
  for (const b of bookings) {
    if (b.status === 'CANCELLED' || b.sessionDateMillis < Math.max(1, sinceMillis) || b.sessionDateMillis > nowMillis) continue;
    const key = placeKey(b.location);
    if (key) add(key, b);
    else if (isPinned(b)) unnamed.push(b);
    else if (b.location.trim()) add(b.location.trim(), b);
  }
  // An order with only a map pin belongs to the named place at that same spot, if there is one.
  for (const b of unnamed) {
    let nearest = `pin:${b.venueLat},${b.venueLng}`;
    let distance = SAME_PLACE_METERS;
    for (const [key, list] of groups) {
      const d = Math.min(...list.map((other) => metersBetween(b, other)));
      if (d <= distance) {
        nearest = key;
        distance = d;
      }
    }
    add(nearest, b);
  }
  return [...groups.entries()]
    .map(([key, list]) => {
      const names = [...groupBy(list.map((b) => placeName(b.location)).filter(Boolean), (n) => n).values()].sort((a, b) => b.length - a.length);
      const pinned = list.filter(isPinned).sort((a, b) => b.sessionDateMillis - a.sessionDateMillis)[0];
      const times = list
        .map((b) => Math.max(0, ...Object.values(b.locationSessions ?? {}).filter((s) => !s.isOnSite).map((s) => s.totalMinutes || 0)))
        .filter((minutes) => minutes > 0);
      return {
        key,
        name: names[0]?.[0] ?? (lang === 'en' ? 'Place on the map' : 'مكان على الخريطة'),
        visits: list.length,
        income: sum(list, (b) => calculateFinancials(b).finalTotal),
        lastVisitMillis: Math.max(...list.map((b) => b.sessionDateMillis)),
        averageMinutes: times.length > 0 ? Math.round(sum(times, (n) => n) / times.length) : 0,
        mapQuery: pinned ? `${pinned.venueLat},${pinned.venueLng}` : list[list.length - 1].location.trim(),
      };
    })
    .sort((a, b) => b.visits - a.visits || b.income - a.income);
}

// --- Suggestions ---

/** Suggestions from the studio's own numbers, the ones that lose money first. Each needs enough orders behind it. */
export function moneyTips(
  bookings: Booking[],
  expenses: StudioExpense[],
  assignments: CrewAssignment[],
  currency: string,
  nowMillis: number,
  lang: AppLanguage
): MoneyTip[] {
  const t = (ar: string, en: string) => (lang === 'en' ? en : ar);
  const money = (n: number) => formatMoney(n, currency, lang);
  const live = bookings.filter((b) => b.status !== 'CANCELLED' && b.sessionDateMillis > 0);
  const lastYear = live.filter((b) => b.sessionDateMillis >= nowMillis - 365 * DAY && b.sessionDateMillis <= nowMillis);
  const price = (b: Booking) => calculateFinancials(b).finalTotal;
  const profit = (b: Booking) => calculateFinancials(b).netProfit;
  const cost = (b: Booking) => price(b) - profit(b);
  const today = new Date(nowMillis).getDate();
  const thisMonth = monthIndex(nowMillis);
  const tips: MoneyTip[] = [];

  const liveIds = new Set(bookings.filter((b) => b.status !== 'CANCELLED').map((b) => b.id));
  const holding = [...groupBy(assignments.filter((a) => liveIds.has(a.bookingId) && cashToHandOver(a) > 0), (a) => normalizeArabicSearch(a.memberName) || a.memberEmail).values()];
  if (holding.length > 0) {
    const who = holding.map((list) => `${list[0].memberName || list[0].memberEmail.split('@')[0]} ${money(sum(list, cashToHandOver))}`).join(t('، ', ', '));
    tips.push({
      id: 'cash_with_team',
      title: t('فلوس لسه مع المصورين', 'Cash still with the photographers'),
      detail: t(`حصّلوها من العملاء ولسه ما استلمتهاش: ${who}.`, `Collected from clients and not handed over yet: ${who}.`),
      tone: 'WARNING',
      action: { type: 'BOOKING', bookingId: holding[0][0].bookingId },
    });
  }

  for (const bill of missingRecurringExpenses(expenses, nowMillis).filter((b) => b.lastDayOfMonth <= today).slice(0, 2)) {
    tips.push({
      id: `recurring_${bill.title}`,
      title: t(`«${bill.title}» لسه ما اتسجلش الشهر ده`, `"${bill.title}" is not recorded this month`),
      detail: t(
        `اتسجل الشهرين اللي فاتوا، وآخر مرة كان ${money(bill.amount)}. من غيره الربح بيبان أعلى من الحقيقة.`,
        `It was recorded in the last two months, ${money(bill.amount)} last time. Without it the profit looks too high.`
      ),
      tone: 'WARNING',
      action: { type: 'EXPENSE', expense: bill },
    });
  }

  const thin = live
    .filter((b) => b.sessionDateMillis >= nowMillis - 60 * DAY && price(b) > 0 && cost(b) > 0 && profit(b) / price(b) < LOW_MARGIN)
    .sort((a, b) => profit(a) / price(a) - profit(b) / price(b));
  if (thin.length > 0) {
    const worst = thin[0];
    const more = thin.length > 1 ? t(` وفي ${thin.length - 1} غيره كده.`, ` ${thin.length - 1} more like it.`) : '';
    tips.push({
      id: 'low_margin',
      title: t(`حجز ${worst.clientName} مكسبه قليل`, `${worst.clientName}'s order earns little`),
      detail: t(
        `سعره ${money(price(worst))}، والمصورين والطباعة ${money(cost(worst))}. راجع الأجر أو السعر.${more}`,
        `Priced ${money(price(worst))}, team and printing cost ${money(cost(worst))}. Review the fees or the price.${more}`
      ),
      tone: 'WARNING',
      action: { type: 'BOOKING', bookingId: worst.id },
    });
  }

  // The category furthest above its usual month: half as much again or more.
  const jump = [...groupBy(expenses.filter((e) => e.dateMillis > 0 && e.amount > 0), (e) => e.category)]
    .map(([category, list]) => {
      const byMonth = groupBy(list, (e) => monthIndex(e.dateMillis));
      const total = (index: number) => sum(byMonth.get(index) ?? [], (e) => e.amount);
      const past = [1, 2, 3].map((n) => total(thisMonth - n)).filter((n) => n > 0);
      return { category, now: total(thisMonth), usual: past.length >= 2 ? sum(past, (n) => n) / past.length : 0 };
    })
    .filter((c) => c.usual > 0 && c.now >= c.usual * 1.5)
    .sort((a, b) => b.now - b.usual - (a.now - a.usual))[0];
  if (jump) {
    const label = getExpenseCategoryLabel(jump.category, lang);
    tips.push({
      id: 'expense_jump',
      title: t(`مصاريف «${label}» زادت الشهر ده`, `${label} spending is up this month`),
      detail: t(`وصلت ${money(jump.now)}، ومتوسط الشهور اللي فاتت ${money(jump.usual)}.`, `${money(jump.now)} so far, against a usual ${money(jump.usual)}.`),
      tone: 'WARNING',
    });
  }

  if (today >= 20) {
    const count = (index: number) => live.filter((b) => monthIndex(b.sessionDateMillis) === index).length;
    const past = [1, 2, 3].map((n) => count(thisMonth - n)).filter((n) => n > 0);
    const usual = past.length >= 2 ? Math.round(sum(past, (n) => n) / past.length) : 0;
    const next = count(thisMonth + 1);
    if (usual >= 3 && next * 2 < usual) {
      tips.push({
        id: 'quiet_month',
        title: t('الشهر الجاي لسه فاضي', 'Next month is still quiet'),
        detail: t(
          `محجوز فيه ${next}، ومتوسطك ${usual} في الشهر. وقت مناسب لعرض أو رسالة لعملاءك القدام.`,
          `${next} booked, against your usual ${usual} a month. A good time for an offer or a message to past clients.`
        ),
        tone: 'OPPORTUNITY',
      });
    }
  }

  if (lastYear.length >= 12) {
    const [weekday, list] = [...groupBy(lastYear, (b) => new Date(b.sessionDateMillis).getDay())].sort((a, b) => b[1].length - a[1].length)[0];
    const share = Math.round((list.length / lastYear.length) * 100);
    const day = t(
      ['الأحد', 'الاتنين', 'التلات', 'الأربع', 'الخميس', 'الجمعة', 'السبت'][weekday],
      ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'][weekday]
    );
    if (share >= 35) {
      tips.push({
        id: 'busy_day',
        title: t(`يوم ${day} عليه ${share}% من شغلك`, `${share}% of your work is on ${day}`),
        detail: t(`جرّب سعر أعلى ليوم ${day}، وعرض على الأيام الهادية.`, `Try a higher price for ${day} and an offer on the quiet days.`),
        tone: 'OPPORTUNITY',
      });
    }
  }

  const priced = lastYear.filter((b) => price(b) > 0);
  const average = (list: Booking[]) => sum(list, profit) / list.length;
  const packages = [...groupBy(priced.filter((b) => b.packageName.trim()), (b) => normalizeArabicSearch(b.packageName)).values()].filter((l) => l.length >= 3);
  if (packages.length >= 2) {
    const usual = average(priced);
    const best = packages.reduce((a, b) => (average(b) > average(a) ? b : a));
    if (usual > 0 && average(best) >= usual * 1.2) {
      const line = best[best.length - 1].packageName.trim().split('\n')[0];
      const name = line.length > 40 ? `${line.slice(0, 39)}…` : line;
      tips.push({
        id: 'best_package',
        title: t(`أكتر باقة بتكسّبك: ${name}`, `Your best earning package: ${name}`),
        detail: t(
          `مكسبها ${money(average(best))} في المتوسط، ومتوسط كل شغلك ${money(usual)}. رشّحها الأول للعميل الجديد.`,
          `It earns ${money(average(best))} on average, against ${money(usual)} overall. Offer it first to new clients.`
        ),
        tone: 'OPPORTUNITY',
      });
    }
  }

  const place = topPlaces(lastYear, nowMillis, lang)[0];
  if (place && place.visits >= 4) {
    tips.push({
      id: 'partner_place',
      title: t(`صورت في «${place.name}» ${visitsText(place.visits, lang)}`, `You shot at "${place.name}" ${visitsText(place.visits, lang)}`),
      detail: t(
        `جابتلك ${money(place.income)} في سنة. اتفق مع إدارة المكان يرشحوك لعملاءهم.`,
        `It brought ${money(place.income)} in a year. Ask them to recommend you to their clients.`
      ),
      tone: 'OPPORTUNITY',
      action: { type: 'PLACES' },
    });
  }
  return tips;
}
