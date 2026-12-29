// The analysis in words. Every sentence is made from the numbers of business.ts and businessAdvice.ts.
// BusinessWords on Android says exactly the same; both are checked against business_words.json.
import type { AppLanguage, ExpenseCategory } from '../types/studio';
import type { AdRecord } from './adRecords';
import {
  ALL_DAYS, dayMillis, lastDays, monthOfDay, monthRange, type BusinessAlert, type Comparison, type Confidence, type DayRange, type SlotResult, type Verdict,
} from './business';
import type { DataGaps, ProfitStep, TrendReason } from './businessAdvice';
import { arabicCount } from './moneyInsights';
import { formatMoney, getExpenseCategoryLabel } from './studioLogic';

const MONTHS = {
  ar: ['يناير', 'فبراير', 'مارس', 'أبريل', 'مايو', 'يونيو', 'يوليو', 'أغسطس', 'سبتمبر', 'أكتوبر', 'نوفمبر', 'ديسمبر'],
  en: ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'],
};
const WEEKDAYS = {
  ar: ['الأحد', 'الاثنين', 'الثلاثاء', 'الأربعاء', 'الخميس', 'الجمعة', 'السبت'],
  en: ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'],
};
const DAY_PARTS = {
  ar: ['12 بالليل لـ 4 الفجر', '4 الفجر لـ 8 الصبح', '8 الصبح لـ 12 الضهر', '12 الضهر لـ 4 العصر', '4 العصر لـ 8 بالليل', '8 لـ 12 بالليل'],
  en: ['midnight to 4 am', '4 am to 8 am', '8 am to noon', 'noon to 4 pm', '4 pm to 8 pm', '8 pm to midnight'],
};

/** Where the numbers of an analysis come from. */
export type DataSource = 'ORDERS' | 'EXPENSES' | 'ADS' | 'CAME_FROM';

export interface AlertText {
  title: string;
  detail: string;
  source: string;
}

export class BusinessWords {
  constructor(
    readonly today: number,
    readonly currency: string,
    readonly lang: AppLanguage
  ) {}

  say(ar: string, en: string): string {
    return this.lang === 'en' ? en : ar;
  }

  /** A sentence of its own: English starts it with a capital letter. */
  sentence(text: string): string {
    return this.lang === 'en' ? text.charAt(0).toUpperCase() + text.slice(1) : text;
  }

  // --- Numbers ---

  /** Whole pounds, except small amounts like the price of a message. */
  money(amount: number): string {
    return formatMoney(Math.abs(amount) >= 100 ? Math.round(amount) : Math.round(amount * 10) / 10, this.currency, this.lang);
  }
  /** A profit, or the loss it is when it is below zero. */
  profit(amount: number): string {
    return amount < 0 ? this.say(`خسارة ${this.money(-amount)}`, `a loss of ${this.money(-amount)}`) : this.money(amount);
  }
  /** Money really in hand. Below zero, more was paid out than came in, which is not a loss yet. */
  inHand(amount: number): string {
    return amount < 0 ? this.say(`ناقص ${this.money(-amount)}`, `short by ${this.money(-amount)}`) : this.money(amount);
  }
  number(n: number): string {
    return String(Math.round(n * 10) / 10);
  }
  percent(n: number): string {
    return `${Math.round(n)}%`;
  }
  /** "ولا حجز", "حجز واحد", "حجزين", "7 حجوزات", "1,087 حجز". */
  private count(n: number, [one, two, few]: [string, string, string], en: string): string {
    const digits = n.toLocaleString('en-US');
    if (this.lang === 'en') return n === 0 ? `no ${en}s` : `${digits} ${en}${n === 1 ? '' : 's'}`;
    return n === 0 ? `ولا ${one.replace(/ واحد$/, '')}` : arabicCount(n, one, two, few).replace(String(n), digits);
  }
  /** The word that goes with one of something, or with more: "اتصور" and "اتصوروا". */
  agree(n: number, one: string, more: string): string {
    return n === 1 ? one : more;
  }
  orders(n: number): string {
    return this.count(n, ['أوردر واحد', 'أوردرين', 'أوردرات'], 'order');
  }
  bookings(n: number): string {
    return this.count(n, ['حجز واحد', 'حجزين', 'حجوزات'], 'booking');
  }
  /** "6 من 8 حجوزات", or "حجز واحد" when it is the only one. */
  bookingsOf(n: number, all: number): string {
    return all === 1 ? this.bookings(1) : this.say(`${n} من ${this.bookings(all)}`, `${n} of ${this.bookings(all)}`);
  }
  messages(n: number): string {
    return this.count(n, ['رسالة', 'رسالتين', 'رسايل'], 'message');
  }
  reports(n: number): string {
    return this.count(n, ['تقرير حملة', 'تقريرين حملات', 'تقارير حملات'], 'campaign report');
  }
  /** Of the reports about to be saved, those that are there already. */
  alreadySaved(n: number, all: number): string {
    if (all === 1) return this.say('متسجل قبل كده، وهيتحدّث مش هيتكرر.', 'Already there: it will be updated, not repeated.');
    return n === 1
      ? this.say('واحد منهم متسجل قبل كده وهيتحدّث، مش هيتكرر.', '1 of them is already there and will be updated, not repeated.')
      : this.say(`${n} منهم متسجلين قبل كده وهيتحدّثوا، مش هيتكرروا.`, `${n} of them are already there and will be updated, not repeated.`);
  }
  /** What deleting these reports changes: a cost the studio wrote by hand stays where it is. */
  deletingReports(records: AdRecord[]): string {
    const counted = records.reduce((sum, r) => sum + (r.recordedByHand ? 0 : r.spend), 0);
    const campaign = this.say('الحملة نفسها على فيسبوك مش هتتأثر.', 'The campaign itself on Facebook is not touched.');
    if (counted > 0) return `${this.say(`صرفها (${this.money(counted)}) هيتشال من المصاريف.`, `Its cost (${this.money(counted)}) leaves the expenses.`)} ${campaign}`;
    return records.some((r) => r.recordedByHand)
      ? `${this.say('مصاريفك مش هتتغير، عشان صرفها مكتوب بإيدك.', 'Your expenses stay as they are: you wrote its cost by hand.')} ${campaign}`
      : campaign;
  }
  /** What the records do not say, and what that does to the numbers. */
  gaps(g: DataGaps): string[] {
    const lines: string[] = [];
    if (g.withoutPrice > 0) lines.push(this.say(`${this.orders(g.withoutPrice)} من غير سعر: الربح الحقيقي أعلى من اللي ظاهر.`, `${this.orders(g.withoutPrice)} without a price: the real profit is higher than shown.`));
    if (g.withoutCrew > 0) {
      lines.push(this.say(`${this.orders(g.withoutCrew)} ${this.agree(g.withoutCrew, 'اتصور', 'اتصوروا')} من غير أجر مصور مكتوب: الربح ممكن يكون أقل.`, `${this.orders(g.withoutCrew)} already shot with no team cost: the profit may be lower.`));
    }
    if (g.withoutBookedDay > 0) {
      lines.push(this.say(`${this.orders(g.withoutBookedDay)} من غير يوم حجز معروف، فمش ${this.agree(g.withoutBookedDay, 'محسوب', 'محسوبين')} في أيام الحجز.`, `${this.orders(g.withoutBookedDay)} with no booking day, so left out of the booking days.`));
    }
    if (g.adsUntil === null) lines.push(this.say('مفيش تقارير إعلانات مستوردة: أيام الإعلان وتكلفة العميل مش هتتحسب.', 'No ads reports yet: ad days and the cost of a client can not be worked out.'));
    else if (g.adsUntil < this.today - 14) lines.push(this.say(`آخر تقرير إعلانات لحد ${this.day(g.adsUntil)}. استورد الجديد.`, `The ads reports stop on ${this.day(g.adsUntil)}. Import the new one.`));
    return lines;
  }
  /** Recent bookings that do not say where the client came from. */
  untold(n: number): string {
    return this.say(`${this.bookings(n)} في آخر 90 يوم مش مكتوب العميل جه منين.`, `${this.bookings(n)} in the last 90 days ${this.agree(n, 'does', 'do')} not say how the client found you.`);
  }
  days(n: number): string {
    return this.count(n, ['يوم واحد', 'يومين', 'أيام'], 'day');
  }
  list(items: string[]): string {
    if (items.length < 2) return items.join('');
    const last = items[items.length - 1];
    return this.say(items.join(' و'), `${items.slice(0, -1).join(', ')} and ${last}`);
  }

  // --- Dates ---

  weekday(slot: number): string {
    return WEEKDAYS[this.lang === 'en' ? 'en' : 'ar'][slot];
  }
  weekdays(slots: number[]): string {
    return this.list(slots.map((s) => this.weekday(s)));
  }
  /** "يوم الجمعة" or "أيام الجمعة والسبت". */
  onDays(slots: number[]): string {
    return this.say(`${slots.length === 1 ? 'يوم' : 'أيام'} ${this.weekdays(slots)}`, this.weekdays(slots));
  }
  dayPart(slot: number): string {
    return DAY_PARTS[this.lang === 'en' ? 'en' : 'ar'][slot];
  }
  monthName(monthOfYear: number): string {
    return MONTHS[this.lang === 'en' ? 'en' : 'ar'][monthOfYear];
  }
  month(month: number): string {
    return `${this.monthName(month % 12)} ${Math.floor(month / 12)}`;
  }
  day(day: number, withYear = true): string {
    const date = new Date(dayMillis(day));
    return `${date.getDate()} ${withYear ? this.month(monthOfDay(day)) : this.monthName(date.getMonth())}`;
  }
  /** "ديسمبر 2026", "سنة 2026" or "من 1 أكتوبر لـ 29 ديسمبر 2026". Days still to come are left out. */
  period(range: DayRange): string {
    if (range.from === ALL_DAYS.from) return this.say('من أول أوردر مسجل', 'since the first order');
    const from = monthOfDay(range.from);
    if (range.from === monthRange(from).from && range.to === monthRange(from).to) return this.month(from);
    if (from % 12 === 0 && range.from === monthRange(from).from && range.to === monthRange(from, 12).to) {
      return this.say(`سنة ${from / 12}`, `the year ${from / 12}`);
    }
    const end = range.from <= this.today ? Math.min(range.to, this.today) : range.to;
    if (end === range.from) return this.day(end);
    const sameMonth = monthOfDay(end) === from;
    const sameYear = Math.floor(monthOfDay(end) / 12) === Math.floor(from / 12);
    const start = sameMonth ? String(new Date(dayMillis(range.from)).getDate()) : this.day(range.from, !sameYear);
    return this.say(`من ${start} لـ ${this.day(end)}`, `${start} to ${this.day(end)}`);
  }
  /** The period inside a sentence: "في نوفمبر 2026", "في سنة 2025", "من 1 لـ 29 نوفمبر 2026". */
  during(range: DayRange): string {
    const text = this.period(range);
    if (this.lang === 'en') return / to /.test(text) ? `from ${text}` : `in ${text}`;
    return text.startsWith('من ') ? text : `في ${text}`;
  }
  /** The net profit of [range] against the month or the year before. When only some of its days are compared, they are named. */
  change(c: Comparison, range: DayRange): string {
    const from = monthOfDay(c.before.from);
    const before = monthOfDay(c.range.from) - from === 12 ? String(Math.floor(from / 12)) : this.monthName(from % 12);
    const some = c.range.from !== range.from;
    const than = some ? this.say(`نفس الأيام في ${before}`, `the same days of ${before}`) : before;
    const by = c.now.netProfit - c.then.netProfit;
    const text =
      Math.abs(by) < 1
        ? this.say(`زي ${than}`, `the same as ${than}`)
        : by > 0
          ? this.say(`أعلى من ${than} بـ ${this.money(by)}`, `${this.money(by)} above ${than}`)
          : this.say(`أقل من ${than} بـ ${this.money(-by)}`, `${this.money(-by)} below ${than}`);
    if (some) return `${this.period(c.range)}: ${text}`;
    return this.sentence(text) + (c.range.to === range.to ? '' : this.say(' لحد نفس اليوم', ' up to the same day'));
  }
  /** The line under every analysis: which days it covers and what it was worked out from. */
  source(range: DayRange, ...from: DataSource[]): string {
    const names: Record<DataSource, [string, string]> = {
      ORDERS: ['الأوردرات', 'orders'],
      EXPENSES: ['المصاريف المسجلة', 'recorded expenses'],
      ADS: ['تقارير الإعلانات', 'ads reports'],
      CAME_FROM: ['«العميل جه منين؟»', '"How did they find you?"'],
    };
    const data = this.list(from.map((s) => this.say(...names[s])));
    return this.say(`الفترة: ${this.period(range)}. المصدر: ${data}.`, `Period: ${this.period(range)}. Source: ${data}.`);
  }
  category(category: string): string {
    return getExpenseCategoryLabel(category as ExpenseCategory, this.lang);
  }
  /** "مصاريف الإعلانات", "المصاريف الأخرى". */
  private expensesOf(category: string): string {
    const name = this.category(category);
    return this.say(category === 'OTHER' ? 'المصاريف الأخرى' : `مصاريف ال${name}`, `${name} spending`);
  }

  // --- How a day or an hour does ---

  verdict(verdict: Verdict): string {
    switch (verdict) {
      case 'GOOD':
        return this.say('أداء متوقع مرتفع', 'Expected to do well');
      case 'WEAK':
        return this.say('الأفضل تقلل فيه', 'Better to spend less');
      case 'NORMAL':
        return this.say('أداء متوسط', 'Average');
      default:
        return this.say('يحتاج اختبار', 'Needs testing');
    }
  }
  confidence(confidence: Confidence): string {
    if (confidence === 'HIGH') return this.say('ثقة عالية', 'High confidence');
    return confidence === 'MEDIUM' ? this.say('ثقة متوسطة', 'Medium confidence') : this.say('ثقة ضعيفة', 'Low confidence');
  }
  /** Why a day, or a part of the day, got its place: what the same money brings then against the rest. */
  dayReason(slot: SlotResult, of: 'DAYS' | 'HOURS' = 'DAYS'): string {
    if (slot.ratio === null) {
      return slot.times === 0
        ? this.say('الإعلانات ما اشتغلتش فيه لسه.', 'No ads ran on it yet.')
        : this.say(`الإعلانات اشتغلت فيه ${this.days(slot.times)} بس.`, `Ads ran on only ${this.days(slot.times)} like it.`);
    }
    const cost = slot.messages > 0 ? slot.spend / slot.messages : null;
    const each = cost === null ? '' : this.say(` الرسالة بـ ${this.money(cost)}.`, ` A message costs ${this.money(cost)}.`);
    if (slot.verdict === 'NORMAL') return (of === 'DAYS' ? this.say('قريب من باقي الأيام.', 'Close to the other days.') : this.say('قريب من باقي الأوقات.', 'Close to the other times.')) + each;
    return this.difference(slot.ratio) + each;
  }
  private difference(ratio: number): string {
    const percent = this.percent(Math.abs(ratio - 1) * 100);
    return ratio > 1
      ? this.say(`رسايل أكتر بـ ${percent} لنفس الفلوس.`, `${percent} more messages for the same money.`)
      : this.say(`رسايل أقل بـ ${percent} لنفس الفلوس.`, `${percent} fewer messages for the same money.`);
  }

  // --- What is coming ---

  /** "من 7 لـ 9 أوردرات". */
  ordersBetween(from: number, to: number): string {
    const [low, high] = [Math.round(from), Math.round(to)];
    if (low === high) return this.orders(high);
    return this.say(`من ${low} لـ ${high} ${high <= 10 ? 'أوردرات' : 'أوردر'}`, `${low} to ${high} orders`);
  }
  forecastConfidence(confidence: Confidence): string {
    const level = confidence === 'HIGH' ? 'عالي' : confidence === 'MEDIUM' ? 'متوسط' : 'ضعيف';
    return this.say(`مستوى الثقة في التوقع: ${level}.`, `${this.confidence(confidence)} in this forecast.`);
  }
  /** How likely next month is to be calmer than a usual one. */
  decline(chance: Confidence, averageOrders: number): string {
    const usual = this.orders(Math.round(averageOrders));
    if (chance === 'LOW') return this.say(`مفيش علامة على شهر أهدى من المعتاد (${usual} في الشهر).`, `No sign of a calmer month than usual (${usual} a month).`);
    return chance === 'HIGH'
      ? this.say(`غالباً هيكون أهدى من المعتاد (${usual} في الشهر).`, `It will probably be calmer than usual (${usual} a month).`)
      : this.say(`ممكن يكون أهدى من المعتاد (${usual} في الشهر).`, `It may be calmer than usual (${usual} a month).`);
  }

  // --- Alerts ---

  alert(a: BusinessAlert): AlertText {
    const thisMonth = monthRange(monthOfDay(this.today));
    switch (a.type) {
      case 'UNCOLLECTED': {
        const oldest = this.day(a.oldest);
        return {
          title: this.say(`ليك ${this.money(a.total)} عند العملاء`, `Clients owe you ${this.money(a.total)}`),
          detail: this.say(
            `متبقية على ${this.orders(a.count)} بعد التصوير، ${a.count === 1 ? 'من' : 'أقدمهم من'} ${oldest}.`,
            `Left on ${this.orders(a.count)} after the shoot, ${a.count === 1 ? 'from' : 'the oldest from'} ${oldest}.`
          ),
          source: this.source(ALL_DAYS, 'ORDERS'),
        };
      }
      case 'EXPENSES_UP':
        return {
          title: a.category
            ? this.say(`${this.expensesOf(a.category)} أعلى من المعتاد`, `${this.expensesOf(a.category)} is above usual`)
            : this.say('مصاريف الشهر ده أعلى من المعتاد', "This month's expenses are above usual"),
          detail: this.say(`وصلت ${this.money(a.now)}، والمعتاد ${this.money(a.usual)} في الشهر.`, `They reached ${this.money(a.now)}; a usual month is ${this.money(a.usual)}.`),
          source: this.source(thisMonth, 'EXPENSES'),
        };
      case 'BOOKINGS_DOWN':
        return {
          title: this.say('الحجوزات الجديدة قلّت', 'Fewer new bookings'),
          detail: this.sentence(this.say(`${this.bookings(a.now)} في آخر 30 يوم، والمعتاد حوالي ${Math.round(a.usual)}.`, `${this.bookings(a.now)} in the last 30 days; about ${Math.round(a.usual)} is usual.`)),
          source: this.source(lastDays(this.today, 30), 'ORDERS'),
        };
      case 'MESSAGE_COST_UP':
        return {
          title: this.say('الرسالة من الإعلانات بقت أغلى', 'Messages from ads cost more'),
          detail: this.say(`بقت بـ ${this.money(a.now)}، وكانت بـ ${this.money(a.usual)}.`, `Now ${this.money(a.now)} each, up from ${this.money(a.usual)}.`),
          source: this.source(a, 'ADS'),
        };
      case 'CONVERSION_DOWN':
        return {
          title: this.say('الرسايل بتتحول لحجوزات أقل', 'Fewer messages turn into bookings'),
          detail: this.say(`من كل 100 رسالة حجز ${this.number(a.now)}، والمعتاد ${this.number(a.usual)}.`, `${this.number(a.now)} of every 100 messages booked; ${this.number(a.usual)} is usual.`),
          source: this.source(monthRange(a.month), 'ADS', a.onlyAds ? 'CAME_FROM' : 'ORDERS'),
        };
      case 'PACKAGE_DOWN':
        return {
          title: this.say(`ربح «${a.name}» نزل`, `"${a.name}" earns less`),
          detail: this.say(`بتسيبلك ${this.money(a.now)} في الأوردر، وكانت ${this.money(a.usual)}.`, `It leaves ${this.money(a.now)} an order, down from ${this.money(a.usual)}.`),
          source: this.source(lastDays(this.today, 90), 'ORDERS'),
        };
      case 'CANCELLED_UP':
        return {
          title: this.say('الإلغاءات زادت الشهر ده', 'More cancellations this month'),
          detail: this.say(
            `اتلغى ${this.orders(a.count)}، يعني ${this.percent(a.now)} من أوردرات الشهر، والمعتاد ${this.percent(a.usual)}.`,
            `${this.orders(a.count)} cancelled, ${this.percent(a.now)} of the month's orders; ${this.percent(a.usual)} is usual.`
          ),
          source: this.source(thisMonth, 'ORDERS'),
        };
      case 'CAMPAIGN_WASTE': {
        const source = this.source(monthRange(monthOfDay(this.today) - 1, 2), 'ADS', ...(a.reason === 'NO_BOOKINGS' ? (['CAME_FROM'] as const) : []));
        const spent = this.money(a.spend);
        const usual = this.money(a.usual);
        if (a.reason === 'NO_MESSAGES') {
          return {
            title: this.say(`«${a.name}» بتصرف من غير رسايل`, `"${a.name}" spends and brings no messages`),
            detail: this.say(`صرفت ${spent} من غير ولا رسالة، والرسالة في باقي الحملات بـ ${usual}.`, `It spent ${spent} without one message; elsewhere a message costs ${usual}.`),
            source,
          };
        }
        if (a.reason === 'EXPENSIVE') {
          return {
            title: this.say(`رسايل «${a.name}» غالية`, `Messages from "${a.name}" are expensive`),
            detail: this.say(`الرسالة فيها بـ ${this.money(a.now)}، وفي باقي الحملات بـ ${usual}. صرفت ${spent}.`, `${this.money(a.now)} each against ${usual} elsewhere. It spent ${spent}.`),
            source,
          };
        }
        return {
          title: this.say(`«${a.name}» ما جابتش ولا حجز`, `"${a.name}" brought no booking`),
          detail: this.say(`صرفت ${spent}، والحجز من الإعلانات بيكلف حوالي ${usual}.`, `It spent ${spent}; a booking from ads costs about ${usual}.`),
          source,
        };
      }
    }
  }

  // --- Reasons and steps ---

  reason(r: TrendReason): string {
    const [now, usual] = [this.money(r.now), this.money(r.usual)];
    switch (r.type) {
      case 'SEASON': {
        const calmer = this.percent((1 - r.now / r.usual) * 100);
        return this.say(`الموسم: الناس دلوقتي بتحجز لشهور أهدى بـ ${calmer} من اللي قبلها.`, `Season: people now book for months that are usually ${calmer} calmer than the ones before.`);
      }
      case 'SPEND':
        return this.say(`الإعلانات: صرفت ${now} في 30 يوم بدل ${usual}.`, `Ads: you spent ${now} in 30 days instead of ${usual}.`);
      case 'MESSAGE_COST':
        return this.say(`الرسالة بقت أغلى: ${now} بدل ${usual}.`, `Messages cost more: ${now} instead of ${usual}.`);
      case 'MESSAGES':
        return this.say(`الرسايل أقل: ${Math.round(r.now)} بدل ${Math.round(r.usual)} في 30 يوم.`, `Fewer messages: ${Math.round(r.now)} instead of ${Math.round(r.usual)} in 30 days.`);
      case 'CONVERSION':
        return this.say(
          `من كل 100 رسالة بيحجز ${this.number(r.now)} بدل ${this.number(r.usual)}: راجع سرعة الرد والأسعار.`,
          `${this.number(r.now)} of every 100 messages book instead of ${this.number(r.usual)}: check how fast you reply, and your prices.`
        );
      case 'PRICE':
        return this.say(`السعر: متوسط الحجز بقى ${now} بدل ${usual}.`, `Price: the average booking is now ${now} instead of ${usual}.`);
      default:
        return r.usual < 0.5
          ? this.say(`الإلغاءات: اتلغى ${this.bookings(r.now)} من الجداد، وده نادر عندك.`, `Cancellations: ${this.bookings(r.now)} of the new ones, which is rare for you.`)
          : this.say(`الإلغاءات: اتلغى ${this.bookings(r.now)} من الجداد، والمعتاد حوالي ${Math.round(r.usual)}.`, `Cancellations: ${this.bookings(r.now)} of the new ones; about ${Math.round(r.usual)} is usual.`);
    }
  }

  step(s: ProfitStep): string {
    switch (s.type) {
      case 'COLLECT':
        return this.say(`حصّل ${this.money(s.total)} متبقية على ${this.orders(s.count)} بعد التصوير.`, `Collect the ${this.money(s.total)} left on ${this.orders(s.count)} already shot.`);
      case 'ADS_BUDGET': {
        const [cost, leaves, spent] = [this.money(s.cost ?? 0), this.money(s.leaves), this.money(s.spend)];
        if (s.verdict === 'RAISE') return this.say(`زوّد ميزانية الإعلانات بالتدريج: الحجز منها بيكلفك ${cost} وبيسيبلك ${leaves}.`, `Raise the ads budget step by step: a booking from ads costs ${cost} and leaves ${leaves}.`);
        return s.cost === null
          ? this.say(`قلّل ميزانية الإعلانات: صرفت ${spent} في 3 شهور ومفيش ولا حجز مكتوب إنه منها.`, `Cut the ads budget: ${spent} in 3 months and no booking says it came from an ad.`)
          : this.say(`قلّل ميزانية الإعلانات: الحجز منها بيكلفك ${cost} وبيسيبلك ${leaves} بس.`, `Cut the ads budget: a booking from ads costs ${cost} and leaves only ${leaves}.`);
      }
      case 'STOP_CAMPAIGN': {
        const spent = this.money(s.spend);
        if (s.reason === 'EXPENSIVE') return this.say(`راجع حملة «${s.name}»: الرسالة فيها بـ ${this.money(s.now)}، وفي باقي الحملات بـ ${this.money(s.usual)}.`, `Review "${s.name}": a message costs ${this.money(s.now)} against ${this.money(s.usual)} elsewhere.`);
        return s.reason === 'NO_MESSAGES'
          ? this.say(`راجع حملة «${s.name}» أو وقّفها: صرفت ${spent} في آخر شهرين من غير ولا رسالة.`, `Review or stop "${s.name}": it spent ${spent} in two months without one message.`)
          : this.say(`راجع حملة «${s.name}» أو وقّفها: صرفت ${spent} في آخر شهرين وما جابتش ولا حجز.`, `Review or stop "${s.name}": it spent ${spent} in two months and brought no booking.`);
      }
      case 'CUT_EXPENSES':
        return this.say(`راجع ${this.expensesOf(s.category)}: أعلى من المعتاد بـ ${this.money(s.over)} الشهر ده.`, `Check ${this.expensesOf(s.category).toLowerCase()}: ${this.money(s.over)} above usual this month.`);
      case 'PUSH_PACKAGE':
        return this.say(`ركّز على «${s.name}»: بتسيبلك ${this.money(s.profit)} في الأوردر، والمتوسط ${this.money(s.usual)}.`, `Push "${s.name}": it leaves ${this.money(s.profit)} an order against ${this.money(s.usual)} on average.`);
      case 'LOW_MARGIN':
        return this.say(
          `راجع سعر «${s.name}» أو تكلفتها: من كل 100 بيفضلك ${Math.round(s.keeps)}، والمتوسط ${Math.round(s.usual)}.`,
          `Review the price or cost of "${s.name}": you keep ${Math.round(s.keeps)} of every 100 against ${Math.round(s.usual)} on average.`
        );
      case 'MOVE_DAYS': {
        const [weak, good] = [this.onDays(s.weak), this.onDays(s.good)];
        return s.good.length > 0
          ? this.say(`انقل جزء من ميزانية ${weak} ل${good}: نفس الفلوس بتجيب رسايل أكتر.`, `Move part of the budget from ${weak} to ${good}: the same money brings more messages.`)
          : this.say(`قلل إعلانات ${weak}: الرسايل فيها أقل لنفس الفلوس.`, `Spend less on ${weak}: the same money brings fewer messages.`);
      }
      case 'TAG_ORDERS':
        return this.say(`اكتب «العميل جه منين؟» في ${this.bookings(s.count)}، عشان نعرف الإعلان بيجيب كام حجز.`, `Fill in "How did they find you?" on ${this.bookings(s.count)}, to know what ads really bring.`);
      default:
        return this.say(`اكتب السعر في ${this.orders(s.count)}، عشان الربح يطلع مظبوط.`, `Add the price to ${this.orders(s.count)}, so the profit is right.`);
    }
  }
}
