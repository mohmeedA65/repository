// Answers questions about the studio from its own numbers, on the phone itself: nothing is sent anywhere.
// It reads which subject and which period the question is about, then says what the numbers say, or that
// they are not enough. Same rules and sentences as BusinessAdvisor on Android.
import {
  ALL_DAYS, adsSummary, bookingDays, campaignResults, compareMonths, compareYears, conversion, costPerMessage, ENOUGH_ORDERS, expensesByCategory, forecastNextMonth,
  groupProfits, hourReport, lastDays, monthOfDay, monthRange, profitReport, roas, seasonReport, soldIn, sourceMix, sourcesKnown, sum, usualLeadDays, weekdayOf,
  weekdayReport, type Business, type Comparison, type DayRange, type SlotReport, type SlotResult,
} from './business';
import { bookingsTrend, budgetAdvice, chattyCampaigns, lastYear, profitSteps, testBudget } from './businessAdvice';
import type { BusinessWords } from './businessWords';
import { sourceLabel } from './orderSources';
import { normalizeArabicSearch } from './studioLogic';

export interface Answer {
  /** The answer itself, in one line. */
  title: string;
  /** The numbers and the reasons behind it. */
  lines: string[];
  /** The period and where the numbers come from; empty when there were none. */
  source: string;
}

/** Shown as buttons above the question box. */
export const QUESTIONS: ReadonlyArray<{ ar: string; en: string }> = [
  { ar: 'أحسن أيام للإعلان الأسبوع الجاي؟', en: 'Best days for ads next week?' },
  { ar: 'أزوّد ميزانية الإعلانات ولا أقللها؟', en: 'Should I raise or cut the ads budget?' },
  { ar: 'أكتر باكدج بيكسّبني إيه؟', en: 'Which package earns the most?' },
  { ar: 'ليه الحجوزات قلّت؟', en: 'Why did bookings go down?' },
  { ar: 'العميل الجديد بيكلفني كام؟', en: 'What does a new client cost me?' },
  { ar: 'أركّز على أنهي مناسبات في الإعلانات؟', en: 'Which occasions should my ads focus on?' },
  { ar: 'أنهي حملات رسايلها كتير وحجوزاتها قليلة؟', en: 'Which campaigns bring messages but few bookings?' },
  { ar: 'أجرّب ميزانية كام الأسبوع الجاي؟', en: 'What budget should I test next week?' },
  { ar: 'أزوّد صافي الربح إزاي؟', en: 'How can I grow my net profit?' },
  { ar: 'المتوقع الشهر الجاي إيه؟', en: 'What do you expect next month?' },
  { ar: 'أحسن وقت في اليوم للإعلان؟', en: 'What is the best time of day for ads?' },
  { ar: 'مين عليه فلوس؟', en: 'Who still owes me?' },
];

type Subject =
  | 'WHY_FEWER' | 'TEST_BUDGET' | 'BUDGET' | 'HOURS' | 'DAYS' | 'CAMPAIGNS' | 'CLIENT_COST' | 'PACKAGE' | 'SEASON' | 'OCCASION' | 'MORE_PROFIT' | 'FORECAST'
  | 'BALANCES' | 'CANCELLED' | 'SOURCES' | 'EXPENSES' | 'INCOME' | 'AVERAGE' | 'PROFIT' | 'BOOKINGS' | 'ADS';

/** Every group of words must have one in the question. The first subject that fits is the one. */
const ADS = ['اعلان', 'حمله', 'حملات', 'ads', ' ad ', 'campaign'];
const SUBJECTS: Array<[Subject, string[][]]> = [
  ['WHY_FEWER', [['ليه', 'لماذا', 'سبب', 'why'], ['حجوز', 'حجز', 'اوردر', 'شغل', 'booking', 'order']]],
  ['TEST_BUDGET', [['ميزاني', 'budget'], ['اختبار', 'تختبر', 'جرب', 'تنصح', 'اسبوع', 'test', 'try', 'week']]],
  ['BUDGET', [['ميزاني', 'budget']]],
  ['BUDGET', [['ازود', 'ازيد', 'اقلل', 'اوقف', 'raise', 'increase', 'cut', 'stop'], ADS]],
  ['HOURS', [['ساعه', 'ساعات', 'وقت', 'اوقات', 'hour', 'time of'], [...ADS, 'رسايل', 'message']]],
  ['DAYS', [[' يوم ', 'ايام', 'day'], [...ADS, 'رسايل', 'انزل', 'message', 'post']]],
  ['CAMPAIGNS', [['حمله', 'حملات', 'campaign']]],
  ['WHY_FEWER', [['قلت', 'قليل', 'نزلت', 'انخفض', 'زادت', 'fewer', 'went down', 'drop'], ['الحجوزات', 'الاوردرات', 'الشغل', 'booking', 'order']]],
  ['CLIENT_COST', [['تكلف', 'يكلف', 'بكام', 'cost'], ['عميل', 'عملاء', 'زبون', 'حجز', 'رسال', 'client', 'customer', 'booking', 'message']]],
  ['PACKAGE', [['باكدج', 'باكيدج', 'بكج', 'باقه', 'باقات', 'package']]],
  ['SEASON', [['موسم', 'مواسم', 'زحمه', 'ذروه', 'season', 'busy', 'busiest']]],
  ['OCCASION', [['مناسب', 'occasion', 'event']]],
  ['MORE_PROFIT', [['ازود', 'ازيد', 'زياده', 'ازاي', 'كيف', 'increase', 'grow', 'raise', 'improve', 'how can', 'how do i', 'how to'], ['ربح', 'ارباح', 'مكسب', 'اكسب', 'دخل', 'profit', 'income', 'earn']]],
  ['FORECAST', [['توقع', 'الجاي', 'القادم', 'forecast', 'expect', 'next month']]],
  ['BALANCES', [['مستحق', 'باقي', 'عليه', 'عليهم', 'متاخر', 'ديون', 'مدفعش', 'owe', 'unpaid', 'balance']]],
  ['CANCELLED', [['لغاء', 'اتلغ', 'ملغ', 'لغو', 'cancel']]],
  ['SOURCES', [['منين', 'مصدر', 'مصادر', 'where', 'find me', 'found', 'come from']]],
  ['EXPENSES', [['مصاريف', 'مصروف', 'صرفت', 'نفقات', 'expens', 'spend', 'spent']]],
  ['INCOME', [['ايراد', 'دخل', 'حصلت', 'اتحصل', 'التحصيل', 'المحصل', 'collected', 'revenue', 'income']]],
  ['AVERAGE', [['متوسط', 'average']]],
  ['PROFIT', [['ربح', 'ارباح', 'كسبت', 'مكسب', 'profit', 'earn', 'made']]],
  ['BOOKINGS', [['حجوز', 'حجز', 'اوردر', 'booking', 'order']]],
  ['ADS', [[...ADS, 'رسايل', 'رساله', 'message']]],
];

/** With the letters an Arabic word can carry in front: "بديسمبر", "لمارس". */
const MONTH_NAMES = [
  /[ وفبل](يناير) | january /, /[ وفبل](فبراير) | february /, /[ وفبل](مارس) | (in|of|last) march | march 20/, /[ وفبل](ابريل) | april /, /[ وفبل](مايو) | (in|of|last) may | may 20/,
  /[ وفبل](يونيو|يونيه) | june /, /[ وفبل](يوليو|يوليه) | july /, /[ وفبل](اغسطس) | august /, /[ وفبل](سبتمبر) | september /, /[ وفبل](اكتوبر) | october /,
  /[ وفبل](نوفمبر) | november /, /[ وفبل](ديسمبر) | december /,
];

const plain = (question: string) => ` ${normalizeArabicSearch(question).replace(/[^\p{L}\p{N}]+/gu, ' ').trim()} `;

export function subjectOf(question: string): Subject | null {
  const q = plain(question);
  return SUBJECTS.find(([, groups]) => groups.every((words) => words.some((w) => q.includes(w))))?.[0] ?? null;
}

/** The period the question names, or null when it names none. */
export function periodIn(question: string, today: number): DayRange | null {
  const q = plain(question);
  const has = (...words: string[]) => words.some((w) => q.includes(w));
  const month = monthOfDay(today);
  const year = Math.floor(month / 12);
  const named = Number(/ (20\d\d) /.exec(q)?.[1] ?? 0);
  const monthNamed = MONTH_NAMES.findIndex((name) => name.test(q));
  if (monthNamed >= 0) {
    const latest = year * 12 + monthNamed <= month ? year : year - 1;
    return monthRange((named || latest) * 12 + monthNamed);
  }
  const last = / (?:اخر|last) (\d{1,3}) (شهور|شهر|اشهر|months?|يوم|ايام|days?|سنين|سنوات|years?) /.exec(q);
  if (last) {
    const count = Math.max(1, Number(last[1]));
    if (/^(ش|ا?شهر|month)/.test(last[2])) return monthRange(month - count + 1, count);
    return lastDays(today, /^(س|year)/.test(last[2]) ? count * 365 : count);
  }
  if (has('السنه اللي فاتت', 'السنه الماضيه', 'السنه السابقه', 'العام الماضي', 'العام السابق', 'last year')) return monthRange((year - 1) * 12, 12);
  if (has('السنه دي', 'السنادي', 'هذه السنه', 'السنه الحاليه', 'هذا العام', 'العام الحالي', 'this year')) return monthRange(year * 12, 12);
  if (has('الشهر اللي فات', 'الشهر الماضي', 'الشهر السابق', 'last month')) return monthRange(month - 1);
  if (has('الشهر ده', 'الشهر دا', 'هذا الشهر', 'الشهر الحالي', 'this month')) return monthRange(month);
  if (has(' اخر شهر ')) return lastDays(today, 30);
  if (has(' اخر سنه ', 'last 12 months')) return lastDays(today, 365);
  if (has('الاسبوع ده', 'هذا الاسبوع', 'الاسبوع اللي فات', 'الاسبوع الماضي', 'اخر اسبوع', 'this week', 'last week')) return lastDays(today, 7);
  if (has('النهارده', 'انهارده', 'today')) return lastDays(today, 1);
  if (has('من الاول', 'من البدايه', 'من اول', 'all time', 'since the start')) return ALL_DAYS;
  return named ? monthRange(named * 12, 12) : null;
}

export class BusinessAdvisor {
  constructor(
    private readonly data: Business,
    private readonly t: BusinessWords
  ) {}

  answer(question: string): Answer {
    const { title, lines, source } = this.find(question);
    return { title: this.t.sentence(title), lines: lines.map((l) => this.t.sentence(l)), source };
  }

  private find(question: string): Answer {
    const asked = periodIn(question, this.data.today);
    const month = asked ?? monthRange(monthOfDay(this.data.today));
    const year = asked ?? lastYear(this.data);
    const quarter = asked ?? monthRange(monthOfDay(this.data.today) - 2, 3);
    switch (subjectOf(question)) {
      case 'WHY_FEWER':
        return this.whyFewer();
      case 'BOOKINGS':
        return this.newBookings(month);
      case 'TEST_BUDGET':
        return this.budgetToTest();
      case 'BUDGET':
        return this.budget();
      case 'HOURS':
        return this.hours();
      case 'DAYS':
        return this.days();
      case 'CAMPAIGNS':
        return this.campaigns(quarter);
      case 'CLIENT_COST':
        return this.clientCost();
      case 'PACKAGE':
        return this.groups(year, 'PACKAGE');
      case 'OCCASION':
        return this.groups(year, 'OCCASION');
      case 'SEASON': {
        const q = plain(question);
        const about = (...words: string[]) => words.some((w) => q.includes(w));
        return this.season(about('فرح', 'افراح', 'زفاف', 'wedding') ? 'WEDDING' : about('خطوب', 'engagement') ? 'ENGAGEMENT' : 'ALL');
      }
      case 'MORE_PROFIT':
        return this.moreProfit();
      case 'FORECAST':
        return this.forecast();
      case 'BALANCES':
        return this.balances();
      case 'CANCELLED':
        return this.cancelled(month);
      case 'SOURCES':
        return this.sources(quarter);
      case 'EXPENSES':
        return this.expenses(month);
      case 'INCOME':
        return this.income(month);
      case 'AVERAGE':
        return this.averages(year);
      case 'PROFIT':
        return this.profit(month);
      case 'ADS':
        return this.ads(quarter);
      default:
        return {
          title: this.t.say('مش متأكد إني فهمت السؤال', "I'm not sure I understood"),
          lines: [
            this.t.say(
              'بجاوب من أرقام الاستوديو بس: الأرباح، المصاريف، المستحقات، الباكدجات، المناسبات، الإعلانات، الإلغاءات والتوقعات.',
              "I answer only from the studio's numbers: profit, expenses, unpaid balances, packages, occasions, ads, cancellations and what to expect."
            ),
            this.t.say('جرّب سؤال من اللي فوق.', 'Try one of the questions above.'),
          ],
          source: '',
        };
    }
  }

  // --- Ads ---

  private slots(report: SlotReport, verdict: SlotResult['verdict']): SlotResult[] {
    return report.slots.filter((s) => s.verdict === verdict).sort((a, b) => (b.ratio ?? 0) - (a.ratio ?? 0));
  }

  days(): Answer {
    const { t, data } = this;
    const week = weekdayReport(data);
    if (!week) {
      return {
        title: t.say('مفيش بيانات تقول أحسن يوم للإعلانات', 'Nothing yet says which day is best for ads'),
        lines: [t.say('استورد تقرير الحملات من Ads Manager مقسوم بالأيام، وهقولك أحسن الأيام من أرقامك.', 'Import your campaigns report from Ads Manager split by day, and I will tell you from your own numbers.')],
        source: '',
      };
    }
    const source = t.source(week, 'ADS');
    if (!week.enough) {
      return {
        title: t.say('البيانات غير كافية عشان أحدد أحسن يوم', 'Not enough data to name the best day'),
        lines: [
          t.say(`عندي إعلانات في ${t.days(week.days)} جابت ${t.messages(week.messages)}.`, `I have ads on ${t.days(week.days)} that brought ${t.messages(week.messages)}.`),
          t.say('محتاج 21 يوم و60 رسالة على الأقل. كمّل إعلاناتك واستورد التقرير الجديد.', 'I need at least 21 days and 60 messages. Keep your ads running and import the new report.'),
        ],
        source,
      };
    }
    const [good, weak, test] = [this.slots(week, 'GOOD'), this.slots(week, 'WEAK').reverse(), this.slots(week, 'TEST')];
    const lines = [...good, ...weak].map(
      (s) => `${t.weekday(s.slot)}: ${t.dayReason(s)}${s.confidence ? ` ${t.confidence(s.confidence)}.` : ''}`
    );
    if (good.length > 0) {
      const next = Array.from({ length: 7 }, (_, i) => data.today + 1 + i).filter((day) => good.some((s) => s.slot === weekdayOf(day)));
      const dates = t.list(next.map((day) => `${t.weekday(weekdayOf(day))} ${t.day(day, false)}`));
      lines.push(t.say(`الأسبوع الجاي: ${dates}.`, `Next week: ${dates}.`));
    } else if (weak.length === 0) {
      lines.push(t.say('وزّع الميزانية بالتساوي: الفرق بين الأيام ممكن يكون صدفة.', 'Spread the budget evenly: the difference between days could be chance.'));
    }
    if (test.length > 0) lines.push(t.say(`لسه محتاجين اختبار: ${t.weekdays(test.map((s) => s.slot))}.`, `Still need testing: ${t.weekdays(test.map((s) => s.slot))}.`));
    const booked = bookingDays(data);
    if (booked.best !== null) {
      lines.push(
        t.say(
          `أكتر يوم العملاء بيحجزوا فيه: ${t.weekday(booked.best)} (${booked.counts[booked.best]} من ${booked.total}).`,
          `The day most clients book on: ${t.weekday(booked.best)} (${booked.counts[booked.best]} of ${booked.total}).`
        )
      );
    }
    return {
      title:
        good.length > 0
          ? t.say(`أحسن ${good.length === 1 ? 'يوم' : 'أيام'} للإعلان: ${t.weekdays(good.map((s) => s.slot))}`, `Best ${good.length === 1 ? 'day' : 'days'} for ads: ${t.weekdays(good.map((s) => s.slot))}`)
          : t.say('مفيش يوم أحسن من الباقي بشكل واضح', 'No day is clearly better than the rest'),
      lines,
      source,
    };
  }

  hours(): Answer {
    const { t } = this;
    const report = hourReport(this.data);
    if (!report) {
      return {
        title: t.say('مفيش بيانات تقول أحسن وقت في اليوم', 'Nothing yet says which time of day is best'),
        lines: [t.say('استورد تقرير حملات مقسوم بالساعات (Time of day)، وهقولك أحسن وقت من أرقامك.', 'Import a campaigns report split by time of day, and I will tell you from your own numbers.')],
        source: '',
      };
    }
    const source = t.source(report, 'ADS');
    if (!report.enough) {
      return {
        title: t.say('البيانات غير كافية عشان أحدد أحسن وقت', 'Not enough data to name the best time'),
        lines: [t.say(`عندي ${t.messages(report.messages)} مقسومين بالساعات، ومحتاج 100 على الأقل.`, `I have ${t.messages(report.messages)} split by hour and need at least 100.`)],
        source,
      };
    }
    const [good, weak] = [this.slots(report, 'GOOD'), this.slots(report, 'WEAK').reverse()];
    const line = (s: SlotResult) => `${t.say('من ', '')}${t.dayPart(s.slot)}: ${t.dayReason(s, 'HOURS')}`;
    return {
      title:
        good.length > 0
          ? t.say(`أحسن وقت للإعلان: من ${t.dayPart(good[0].slot)}`, `Best time for ads: ${t.dayPart(good[0].slot)}`)
          : t.say('مفيش وقت أحسن من الباقي بشكل واضح', 'No time of day is clearly better'),
      lines: good.length + weak.length > 0 ? [...good, ...weak].map(line) : [t.say('الفرق بين الأوقات ممكن يكون صدفة.', 'The difference between times could be chance.')],
      source,
    };
  }

  private untold(n: number, all: number): string {
    const { t } = this;
    return t.say(`${t.bookingsOf(n, all)} مش مكتوب ${t.agree(n, 'فيه', 'فيهم')} العميل جه منين.`, `${t.bookingsOf(n, all)} ${t.agree(n, 'does', 'do')} not say how the client found you.`);
  }

  /** What one booking leaves after its own costs. */
  private leaves(profit: number): string {
    const { t } = this;
    return profit < 0
      ? t.say(`الحجز بيخسّرك ${t.money(-profit)} بعد المصور والطباعة.`, `A booking loses ${t.money(-profit)} after the team and printing.`)
      : t.say(`الحجز بيسيبلك ${t.money(profit)} بعد المصور والطباعة.`, `A booking leaves ${t.money(profit)} after the team and printing.`);
  }

  budget(): Answer {
    const { t } = this;
    const b = budgetAdvice(this.data);
    const source = t.source(b.range, 'ORDERS', 'EXPENSES', 'ADS');
    const cost = t.money(b.cost ?? 0);
    const spent = t.money(b.spend);
    const leaves = this.leaves(b.orderProfit);
    switch (b.verdict) {
      case 'NO_ADS':
        return {
          title: t.say('مفيش صرف إعلانات متسجل في آخر 3 شهور', 'No ads spending is recorded in the last 3 months'),
          lines: [t.say('استورد تقرير الحملات، وهقولك الإعلانات بتكسّبك ولا لأ.', 'Import your campaigns report and I will tell you whether ads pay off.')],
          source,
        };
      case 'FEW':
        return {
          title: t.say('البيانات غير كافية عشان أحكم على الميزانية', 'Not enough data to judge the budget'),
          lines: [
            t.say(
              `صرفت ${spent} و${b.bookings === 0 ? 'ماجالكش' : 'جالك'} ${t.bookings(b.bookings)}${b.onlyAds ? ' من الإعلانات' : ''}، ومحتاج 10 على الأقل.`,
              `You spent ${spent} and got ${t.bookings(b.bookings)}${b.onlyAds ? ' from ads' : ''}; I need at least 10.`
            ),
            t.say('خلّي الميزانية زي ما هي دلوقتي.', 'Keep the budget as it is for now.'),
          ],
          source,
        };
      case 'TAG':
        return {
          title: t.say('محتاج أعرف العملاء جم منين الأول', 'I need to know where clients came from first'),
          lines: [
            this.untold(b.sold - b.withSource, b.sold),
            t.say(`لو كلهم من الإعلانات يبقى الحجز كلفك ${cost}، ولو جزء منهم بس يبقى أكتر.`, `If ads brought them all, a booking cost ${cost}; if only some, it cost more.`),
            leaves,
          ],
          source,
        };
      default: {
        const each = b.onlyAds
          ? t.say(`الحجز من الإعلانات بيكلفك ${cost} (${spent} على ${t.bookings(b.bookings)}).`, `A booking from ads costs you ${cost} (${spent} over ${t.bookings(b.bookings)}).`)
          : t.say(`حتى لو كل حجوزاتك من الإعلانات، الحجز بيكلفك ${cost}.`, `Even if ads brought every booking, each one costs ${cost}.`);
        const lines = [b.bookings > 0 ? each : t.say(`صرفت ${spent} ومفيش ولا حجز مكتوب إنه من الإعلانات.`, `You spent ${spent} and no booking says it came from an ad.`), leaves];
        const test = testBudget(this.data);
        if (test && b.verdict !== 'KEEP') lines.push(t.say(`ابدأ بـ ${t.money(test.suggested)} في الأسبوع بدل ${t.money(test.weekly)}.`, `Start with ${t.money(test.suggested)} a week instead of ${t.money(test.weekly)}.`));
        if (b.verdict === 'KEEP') lines.push(t.say('الزيادة مش مضمونة: حسّن الحملات والأيام الضعيفة الأول.', 'More spending is not a safe bet: improve the weak campaigns and days first.'));
        else lines.push(t.say('راجع تكلفة الحجز بعد أسبوعين قبل أي تغيير تاني.', 'Check the cost of a booking after two weeks before changing it again.'));
        return {
          title:
            b.verdict === 'RAISE'
              ? t.say('زوّد ميزانية الإعلانات بالتدريج', 'Raise the ads budget step by step')
              : b.verdict === 'KEEP'
                ? t.say('خلّي ميزانية الإعلانات زي ما هي', 'Keep the ads budget as it is')
                : t.say('قلّل ميزانية الإعلانات', 'Cut the ads budget'),
          lines,
          source,
        };
      }
    }
  }

  budgetToTest(): Answer {
    const { t } = this;
    const test = testBudget(this.data);
    if (!test) {
      return {
        title: t.say('البيانات غير كافية عشان أقترح ميزانية', 'Not enough data to suggest a budget'),
        lines: [t.say('محتاج تقرير حملات مقسوم بالأيام فيه أسبوعين صرف على الأقل من آخر 45 يوم.', 'I need a campaigns report split by day, with at least two weeks of spending in the last 45 days.')],
        source: '',
      };
    }
    const { verdict, bookings } = budgetAdvice(this.data);
    const lines = [t.say(`أسبوعك العادي ${t.money(test.weekly)} إعلانات.`, `Your usual week is ${t.money(test.weekly)} of ads.`)];
    lines.push(
      verdict === 'RAISE'
        ? t.say('زيادة 20% بس، عشان الحجز من الإعلانات مكسّبك.', 'Only 20% more, because bookings from ads pay off.')
        : verdict === 'LOWER'
          ? bookings > 0
            ? t.say('أقل بـ 20%، عشان الحجز من الإعلانات تكلفته عالية.', '20% less, because bookings from ads cost too much.')
            : t.say('أقل بـ 20%، عشان مفيش ولا حجز مكتوب إنه من الإعلانات.', '20% less, because no booking says it came from an ad.')
          : t.say('نفس المبلغ، عشان لسه مفيش دليل إن الزيادة هتكسّبك.', 'The same amount, because nothing shows yet that more would pay off.')
    );
    const week = weekdayReport(this.data);
    if (week) {
      const [good, weak] = [this.slots(week, 'GOOD'), this.slots(week, 'WEAK')].map((l) => l.map((s) => s.slot).sort((a, b) => a - b));
      if (good.length > 0) lines.push(t.say(`زوّد نصيب ${t.onDays(good)}.`, `Give more of it to ${t.onDays(good)}.`));
      if (weak.length > 0) lines.push(t.say(`قلل نصيب ${t.onDays(weak)}.`, `Give less of it to ${t.onDays(weak)}.`));
    }
    const s = adsSummary(this.data, monthRange(monthOfDay(test.to)));
    const each = costPerMessage({ spend: s.messagesSpend, messages: s.messages });
    if (each !== null && verdict === 'RAISE') lines.push(t.say(`لو الرسالة عدّت ${t.money(each * 1.25)} ارجع للميزانية القديمة (دلوقتي ${t.money(each)}).`, `If a message passes ${t.money(each * 1.25)}, go back to the old budget (now ${t.money(each)}).`));
    lines.push(t.say('أنا بنصح بس: التنفيذ من Ads Manager بإيدك.', 'This is only advice: you change it yourself in Ads Manager.'));
    return { title: t.say(`جرّب ${t.money(test.suggested)} الأسبوع الجاي`, `Try ${t.money(test.suggested)} next week`), lines, source: t.source(test, 'ADS', 'ORDERS') };
  }

  clientCost(): Answer {
    const { t } = this;
    const b = budgetAdvice(this.data);
    if (b.verdict === 'NO_ADS') return this.budget();
    const s = adsSummary(this.data, b.range);
    const cost = t.money(b.cost ?? 0);
    const lines = b.cost === null ? [t.say(`صرفت ${t.money(b.spend)}.`, `You spent ${t.money(b.spend)}.`)] : b.onlyAds
      ? [t.say(`صرفت ${t.money(b.spend)}، و${t.bookings(b.bookings)} من الإعلانات ${t.agree(b.bookings, 'دفع', 'دفعوا')} عربون.`, `You spent ${t.money(b.spend)}, and ${t.bookings(b.bookings)} from ads paid a deposit.`)]
      : b.sold === 1 ? [t.say('ده لو الحجز الوحيد جه من إعلان، ومش مكتوب مصدره.', 'That is if an ad brought your only booking, which does not say how the client found you.')]
      : [
          t.say(`ده لو كل الحجوزات (${b.sold}) جاية من الإعلانات، فالرقم الحقيقي أعلى.`, `That is if ads brought all ${b.sold} bookings, so the true cost is higher.`),
          t.say(`${b.sold - b.withSource} منهم مش مكتوب ${t.agree(b.sold - b.withSource, 'مصدره', 'مصدرهم')}.`, `${b.sold - b.withSource} of them ${t.agree(b.sold - b.withSource, 'does', 'do')} not say how the client found you.`),
        ];
    const each = costPerMessage({ spend: s.messagesSpend, messages: s.messages });
    if (each !== null) lines.push(t.say(`الرسالة بـ ${t.money(each)} (${t.messages(s.messages!)}).`, `A message costs ${t.money(each)} (${t.messages(s.messages!)}).`));
    if (b.sold > 0) lines.push(this.leaves(b.orderProfit));
    return {
      title: b.cost === null ? t.say('مفيش ولا عميل مكتوب إنه جه من الإعلانات', 'No client is marked as coming from an ad') : b.onlyAds ? t.say(`العميل الجديد من الإعلانات بيكلفك ${cost}`, `A new client from ads costs you ${cost}`) : t.say(`العميل الجديد بيكلفك ${cost} على الأقل`, `A new client costs you at least ${cost}`),
      lines,
      source: t.source(b.range, 'ORDERS', 'EXPENSES', 'ADS'),
    };
  }

  campaigns(range: DayRange): Answer {
    const { t } = this;
    const all = campaignResults(this.data, range).filter((c) => c.spend > 0);
    if (all.length === 0) {
      return {
        title: t.say('مفيش حملات متسجلة في الفترة دي', 'No campaigns are recorded in this period'),
        lines: [t.say('استورد تقرير الحملات من Ads Manager.', 'Import your campaigns report from Ads Manager.')],
        source: t.source(range, 'ADS'),
      };
    }
    const source = t.source(range, 'ADS', 'CAME_FROM');
    const s = adsSummary(this.data, range);
    const known = sourcesKnown(s);
    const line = (c: (typeof all)[number]) => {
      const each = costPerMessage(c);
      const none = c.messages === 0 ? t.say('من غير ولا رسالة', 'no messages') : t.say('رسايلها مش في التقرير', 'its messages are not in the report');
      const told = each === null ? none : t.say(`${t.messages(c.messages!)} بـ ${t.money(each)} للواحدة`, `${t.messages(c.messages!)} at ${t.money(each)} each`);
      // Nobody can say that it brought none while most orders do not say where they came from.
      const nobody = known ? t.say('، وما جابتش ولا حجز', ', no bookings') : '';
      const booked = c.bookings === 0 ? nobody : t.say(`، و${t.bookings(c.bookings)}`, `, ${t.bookings(c.bookings)}`);
      return t.say(`«${c.name}»: صرفت ${t.money(c.spend)}، ${told}${booked}.`, `"${c.name}": spent ${t.money(c.spend)}, ${told}${booked}.`);
    };
    if (!known) {
      return {
        title: t.say('لسه مقدرش أربط الحملات بالحجوزات', "I can't link campaigns to bookings yet"),
        lines: [
          s.bookings === 0
            ? t.say('مفيش حجوزات مدفوع عربونها في الفترة دي.', 'No bookings with a deposit in this period.')
            : this.untold(s.bookings - s.withSource, s.bookings),
          ...all.slice(0, 3).map(line),
        ],
        source,
      };
    }
    const chatty = chattyCampaigns(this.data, range);
    const names = t.list(chatty.map((c) => t.say(`«${c.name}»`, `"${c.name}"`)));
    return {
      title:
        chatty.length > 0
          ? t.say(`رسايل كتير وحجوزات قليلة: ${names}`, `Many messages, few bookings: ${names}`)
          : t.say('مفيش حملة واضح إنها بتجيب رسايل من غير حجوزات', 'No campaign clearly brings messages without bookings'),
      lines: [...chatty, ...all.filter((c) => !chatty.some((x) => x.key === c.key))].slice(0, 4).map(line),
      source,
    };
  }

  ads(range: DayRange): Answer {
    const { t } = this;
    const s = adsSummary(this.data, range);
    if (s.spend <= 0) return { ...this.budget(), source: t.source(range, 'EXPENSES', 'ADS') };
    const lines: string[] = [];
    const each = costPerMessage({ spend: s.messagesSpend, messages: s.messages });
    if (each !== null) lines.push(t.say(`جابت ${t.messages(s.messages!)}، الواحدة بـ ${t.money(each)}.`, `They brought ${t.messages(s.messages!)} at ${t.money(each)} each.`));
    if (s.interested !== null) lines.push(t.say(`المهتمين فعلاً منهم: ${s.interested}.`, `Really interested: ${s.interested}.`));
    if (sourcesKnown(s)) {
      const back = roas({ spend: s.spend, value: s.fromAdsValue });
      lines.push(t.say(`${t.bookings(s.fromAds)} من الإعلانات ${t.agree(s.fromAds, 'دفع', 'دفعوا')} عربون، بقيمة ${t.money(s.fromAdsValue)}.`, `${t.bookings(s.fromAds)} from ads paid a deposit, worth ${t.money(s.fromAdsValue)}.`));
      if (back !== null) {
        const [spent, returned] = [t.money(100), t.money(back * 100)];
        lines.push(t.say(`كل ${spent} صرفتهم رجعوا حجوزات بـ ${returned} (ROAS ${t.number(back)}).`, `Every ${spent} spent came back as ${returned} of bookings (ROAS ${t.number(back)}).`));
      }
    } else if (s.bookings === 0) {
      lines.push(t.say('مفيش حجوزات مدفوع عربونها في الفترة دي.', 'No bookings with a deposit in this period.'));
    } else {
      const untold = s.bookings - s.withSource;
      lines.push(t.say(`${t.bookingsOf(untold, s.bookings)} مش مكتوب ${t.agree(untold, 'مصدره', 'مصدرهم')}، فمقدرش أحسب العائد.`, `${t.bookingsOf(untold, s.bookings)} ${t.agree(untold, 'has', 'have')} no source, so the return is not known.`));
    }
    return { title: t.say(`صرفت ${t.money(s.spend)} على الإعلانات`, `You spent ${t.money(s.spend)} on ads`), lines, source: t.source(range, 'EXPENSES', 'ADS', 'CAME_FROM') };
  }

  sources(range: DayRange): Answer {
    const { t } = this;
    const mix = sourceMix(this.data, range);
    const known = mix.filter((m) => m.kind !== '');
    const unknown = mix.find((m) => m.kind === '')?.bookings ?? 0;
    const source = t.source(range, 'CAME_FROM');
    if (known.length === 0) {
      return {
        title: t.say('محدش كتب العملاء جم منين لسه', 'Nobody wrote down how clients found you yet'),
        lines: [t.say('اختار «العميل جه منين؟» في الأوردرات، وهقولك أكتر مصدر بيجيب حجوزات.', 'Choose "How did they find you?" on your orders, and I will tell you what brings the most bookings.')],
        source,
      };
    }
    const name = (m: (typeof known)[number]) => (m.kind === '' ? '' : sourceLabel(m.kind, t.lang));
    const lines = known.map((m) => t.say(`${name(m)}: ${t.bookings(m.bookings)} بـ ${t.money(m.value)}.`, `${name(m)}: ${t.bookings(m.bookings)} worth ${t.money(m.value)}.`));
    if (unknown > 0) lines.push(t.say(`مش مكتوب ${t.agree(unknown, 'مصدره', 'مصدرهم')}: ${t.bookings(unknown)}.`, `Source not written: ${t.bookings(unknown)}.`));
    return { title: t.say(`أكتر حجوزاتك جاية من: ${name(known[0])}`, `Most of your bookings come from: ${name(known[0])}`), lines, source };
  }

  // --- Bookings ---

  newBookings(range: DayRange): Answer {
    const { t, data } = this;
    const sold = soldIn(data, range);
    const { orders } = profitReport(data, range);
    const lines = [orders === 0 ? t.say('ومفيش تصوير في نفس الفترة.', 'There are no shoots in the same period either.') : t.say(`التصوير في نفس الفترة: ${t.orders(orders)}.`, `Shoots in the same period: ${t.orders(orders)}.`)];
    if (sold.length > 0) lines.unshift(t.say(`قيمتهم ${t.money(sum(sold, (o) => o.price))}، والعميل فيهم دافع عربون.`, `They are worth ${t.money(sum(sold, (o) => o.price))}, each with a deposit paid.`));
    const trend = bookingsTrend(data);
    if (trend.change !== 'FEW') lines.push(t.say(`آخر 30 يوم: ${t.bookings(trend.now)}، والمعتاد حوالي ${Math.round(trend.usual)}.`, `Last 30 days: ${t.bookings(trend.now)}; about ${Math.round(trend.usual)} is usual.`));
    return {
      title: sold.length > 0 ? t.say(`جالك ${t.bookings(sold.length)}`, `You got ${t.bookings(sold.length)}`) : t.say('مفيش حجوزات جديدة في الفترة دي', 'No new bookings in this period'),
      lines,
      source: t.source(range, 'ORDERS'),
    };
  }

  whyFewer(): Answer {
    const { t } = this;
    const trend = bookingsTrend(this.data);
    const source = t.source({ from: trend.before.from, to: trend.range.to }, 'ORDERS', 'ADS');
    const usual = Math.round(trend.usual);
    const numbers = t.say(`${t.bookings(trend.now)} في آخر 30 يوم، والمعتاد حوالي ${usual}.`, `${t.bookings(trend.now)} in the last 30 days; about ${usual} is usual.`);
    if (trend.change === 'FEW') {
      return {
        title: t.say('البيانات غير كافية عشان أقارن الحجوزات', 'Not enough data to compare bookings'),
        lines: [
          t.say(`${trend.now === 0 ? 'ماجالكش' : 'جالك'} ${t.bookings(trend.now)} في آخر 30 يوم.`, `You got ${t.bookings(trend.now)} in the last 30 days.`),
          t.say('محتاج 4 شهور فيهم 3 حجوزات في الشهر على الأقل، ومعروف اتحجزوا إمتى.', 'I need 4 months with at least 3 bookings each, and the day each was booked.'),
        ],
        source,
      };
    }
    if (trend.change !== 'DOWN') {
      return { title: trend.change === 'UP' ? t.say('الحجوزات زادت، ما قلّتش', 'Bookings went up, not down') : t.say('الحجوزات ما قلّتش، زي المعتاد', 'Bookings did not fall, they are as usual'), lines: [numbers], source };
    }
    const lines = [numbers, ...trend.reasons.map((r) => t.reason(r))];
    if (!trend.clear) lines.push(t.say('الفرق صغير، وممكن يكون صدفة.', 'The difference is small and could be chance.'));
    if (trend.reasons.length === 0) lines.push(t.say('مفيش سبب واضح في الأرقام اللي عندي.', 'The numbers I have do not show a clear reason.'));
    return { title: t.say('الحجوزات قلّت فعلاً', 'Bookings really went down'), lines, source };
  }

  cancelled(range: DayRange): Answer {
    const { t } = this;
    const r = profitReport(this.data, range);
    const source = t.source(range, 'ORDERS');
    if (r.cancelled === 0) return { title: t.say('مفيش أوردرات اتلغت في الفترة دي', 'No orders were cancelled in this period'), lines: r.orders === 0 ? [] : [t.say(`عندك ${t.orders(r.orders)} ${t.agree(r.orders, 'شغال', 'شغالين')}.`, `You have ${t.orders(r.orders)} going ahead.`)], source };
    const all = r.orders + r.cancelled;
    const lines = [t.say(`ده ${t.percent((r.cancelled / all) * 100)} من ${t.orders(all)}.`, `That is ${t.percent((r.cancelled / all) * 100)} of ${t.orders(all)}.`)];
    if (r.cancelledPaid > 0) lines.push(t.say(`كان مدفوع ${t.agree(r.cancelled, 'فيه', 'فيهم')} ${t.money(r.cancelledPaid)}، ومش محسوبين في الأرباح.`, `${t.money(r.cancelledPaid)} had been paid on ${t.agree(r.cancelled, 'it', 'them')}; it is not counted in the profit.`));
    return { title: t.say(`اتلغى ${t.orders(r.cancelled)}`, `${t.orders(r.cancelled)} cancelled`), lines, source };
  }

  balances(): Answer {
    const { t, data } = this;
    const late = data.orders.filter((o) => o.live && o.left > 0 && o.shoot !== null && o.shoot < data.today).sort((a, b) => b.left - a.left || a.shoot! - b.shoot!);
    const source = t.source(ALL_DAYS, 'ORDERS');
    if (late.length === 0) return { title: t.say('مفيش حد عليه فلوس بعد التصوير', 'Nobody owes you after their shoot'), lines: [], source };
    const total = t.money(sum(late, (o) => o.left));
    return {
      title: t.say(`ليك ${total} على ${t.orders(late.length)} ${t.agree(late.length, 'اتصور', 'اتصوروا')}`, `You are owed ${total} on ${t.orders(late.length)} already shot`),
      lines: late.slice(0, 5).map((o) => t.say(`${o.booking.clientName}: ${t.money(o.left)} (تصوير ${t.day(o.shoot!)}).`, `${o.booking.clientName}: ${t.money(o.left)} (shot on ${t.day(o.shoot!)}).`)),
      source,
    };
  }

  // --- Money ---

  private versus(range: DayRange): string[] {
    const { t, data } = this;
    const month = monthOfDay(range.from);
    const isMonth = range.from === monthRange(month).from && range.to === monthRange(month).to;
    const isYear = month % 12 === 0 && range.from === monthRange(month).from && range.to === monthRange(month, 12).to;
    const c: Comparison | null = isMonth ? compareMonths(data, month, month - 1) : isYear ? compareYears(data, month / 12) : null;
    if (!c) return [];
    const [now, then] = [c.now, c.then];
    // The other year may only have some of these months on record: then the same months are compared, and named.
    const same = c.range.from === range.from;
    const lines = [
      same
        ? t.say(`كان ${t.profit(then.netProfit)} ${t.during(c.before)}.`, `It was ${t.profit(then.netProfit)} ${t.during(c.before)}.`)
        : t.say(`${t.period(c.range)}: ${t.profit(now.netProfit)}، وكان ${t.profit(then.netProfit)} ${t.during(c.before)}.`, `${t.period(c.range)}: ${t.profit(now.netProfit)}, against ${t.profit(then.netProfit)} ${t.during(c.before)}.`),
    ];
    if (now.netProfit < then.netProfit) {
      // The part that moved the profit down the most.
      const parts: Array<[string, number, number, number]> = [
        [t.say('الحجوزات أقل', 'less booked'), then.booked - now.booked, now.booked, then.booked],
        [t.say('أجور وطباعة أكتر', 'more on the team and printing'), now.crew + now.printing - then.crew - then.printing, now.crew + now.printing, then.crew + then.printing],
        [t.say('إعلانات أكتر', 'more on ads'), now.ads - then.ads, now.ads, then.ads],
        [t.say('مصاريف أكتر', 'more expenses'), now.otherExpenses - then.otherExpenses, now.otherExpenses, then.otherExpenses],
      ];
      const [what, , a, b] = parts.reduce((x, y) => (y[1] > x[1] ? y : x));
      lines.push(t.say(`أكبر سبب للفرق: ${what} (${t.money(a)} بدل ${t.money(b)}).`, `Main reason: ${what} (${t.money(a)} instead of ${t.money(b)}).`));
    }
    return lines;
  }

  profit(range: DayRange): Answer {
    const { t } = this;
    const r = profitReport(this.data, range);
    const source = t.source(range, 'ORDERS', 'EXPENSES');
    const costs = t.list(
      [
        r.crew > 0 && t.say(`أجور ${t.money(r.crew)}`, `${t.money(r.crew)} for the team`),
        r.printing > 0 && t.say(`طباعة ${t.money(r.printing)}`, `${t.money(r.printing)} printing`),
        r.ads > 0 && t.say(`إعلانات ${t.money(r.ads)}`, `${t.money(r.ads)} ads`),
        r.otherExpenses > 0 && t.say(`مصاريف ${t.money(r.otherExpenses)}`, `${t.money(r.otherExpenses)} expenses`),
      ].filter((c): c is string => typeof c === 'string')
    );
    const lines: string[] = [];
    if (r.booked > 0) {
      lines.push(t.say(`حجوزات بـ ${t.money(r.booked)}${costs && `، ناقص ${costs}`}.`, `${t.money(r.booked)} booked${costs && `, less ${costs}`}.`));
      lines.push(
        r.remaining > 0
          ? t.say(`اتحصّل منها فعلاً ${t.money(r.collected)}، والباقي عند العملاء ${t.money(r.remaining)}.`, `${t.money(r.collected)} of it is collected; clients still owe ${t.money(r.remaining)}.`)
          : t.say(`اتحصّل منها فعلاً ${t.money(r.collected)}، ومفيش باقي عند العملاء.`, `${t.money(r.collected)} of it is collected; nothing is left to pay.`)
      );
    } else {
      lines.push(t.say('مفيش أوردرات ليها سعر في الفترة دي.', 'No priced orders in this period.'));
      if (costs) lines.push(t.say(`المصروف: ${costs}.`, `Spent: ${costs}.`));
    }
    lines.push(...this.versus(range));
    if (r.withoutPrice > 0) lines.push(t.say(`${t.orders(r.withoutPrice)} من غير سعر، فالربح الحقيقي أعلى.`, `${t.orders(r.withoutPrice)} ${t.agree(r.withoutPrice, 'has', 'have')} no price, so the real profit is higher.`));
    if (r.withoutCrew > 0) lines.push(t.say(`${t.orders(r.withoutCrew)} من غير أجر مصور، فالربح ممكن يكون أقل.`, `${t.orders(r.withoutCrew)} ${t.agree(r.withoutCrew, 'has', 'have')} no team cost, so the profit may be lower.`));
    return {
      title: r.netProfit < 0 ? t.say(`طلعت ${t.profit(r.netProfit)}`, `It made ${t.profit(r.netProfit)}`) : t.say(`صافي الربح ${t.money(r.netProfit)}`, `Net profit is ${t.money(r.netProfit)}`),
      lines,
      source,
    };
  }

  income(range: DayRange): Answer {
    const { t } = this;
    const r = profitReport(this.data, range);
    return {
      title: t.say(`دخل فعلاً ${t.money(r.received)}`, `${t.money(r.received)} really came in`),
      lines: [
        t.say('ده اللي العملاء دفعوه بتاريخ الدفع نفسه.', 'That is what clients paid, by the day they paid.'),
        r.booked > 0
          ? t.say(`الأوردرات اللي تصويرها في الفترة دي بـ ${t.money(r.booked)}: اتحصّل ${t.money(r.collected)} وباقي ${t.money(r.remaining)}.`, `Orders shot in this period are worth ${t.money(r.booked)}: ${t.money(r.collected)} collected, ${t.money(r.remaining)} left.`)
          : t.say('مفيش أوردرات ليها سعر تصويرها في الفترة دي.', 'No priced orders are shot in this period.'),
      ],
      source: t.source(range, 'ORDERS'),
    };
  }

  expenses(range: DayRange): Answer {
    const { t, data } = this;
    const list = expensesByCategory(data, range);
    const r = profitReport(data, range);
    const lines = list.map((c) => `${t.category(c.category)}: ${t.money(c.amount)}`);
    if (r.crew + r.printing > 0) {
      lines.push(t.say(`غير أجور المصورين ${t.money(r.crew)} والطباعة ${t.money(r.printing)} اللي جوه الأوردرات.`, `Not counting ${t.money(r.crew)} for the team and ${t.money(r.printing)} printing inside the orders.`));
    }
    return { title: t.say(`المصاريف ${t.money(sum(list, (c) => c.amount))}`, `Expenses are ${t.money(sum(list, (c) => c.amount))}`), lines, source: t.source(range, 'EXPENSES', 'ORDERS') };
  }

  averages(range: DayRange): Answer {
    const { t } = this;
    const r = profitReport(this.data, range);
    const priced = r.orders - r.withoutPrice;
    const source = t.source(range, 'ORDERS');
    if (priced === 0) return { title: t.say('مفيش أوردرات ليها سعر في الفترة دي', 'No priced orders in this period'), lines: [], source };
    return {
      title: t.say(`متوسط الحجز ${t.money(r.averageOrder)}`, `The average booking is ${t.money(r.averageOrder)}`),
      lines: [
        t.say(`بيسيبلك ${t.money(r.averageProfit)} في المتوسط بعد المصور والطباعة، وقبل الإعلانات والمصاريف.`, `It leaves ${t.money(r.averageProfit)} on average after the team and printing, before ads and expenses.`),
        t.say(`محسوبين من ${t.orders(priced)}.`, `Worked out from ${t.orders(priced)}.`),
      ],
      source,
    };
  }

  groups(range: DayRange, by: 'PACKAGE' | 'OCCASION'): Answer {
    const { t, data } = this;
    const list = groupProfits(data, range, by).filter((g) => g.orders >= ENOUGH_ORDERS);
    const source = t.source(range, 'ORDERS');
    const name = (g: (typeof list)[number]) => (by === 'PACKAGE' ? t.say(`«${g.ar}»`, `"${g.en}"`) : t.say(g.ar, g.en));
    if (list.length === 0) {
      return {
        title: t.say('البيانات غير كافية للمقارنة', 'Not enough data to compare'),
        lines: [t.say('محتاج 3 أوردرات ليها سعر على الأقل من نفس النوع.', 'I need at least 3 priced orders of the same kind.')],
        source,
      };
    }
    const lines = list.slice(0, 3).map((g) =>
      t.say(`${name(g)}: ${t.money(g.profit)} من ${t.orders(g.orders)}، يعني ${t.money(g.averageProfit)} للواحد.`, `${name(g)}: ${t.money(g.profit)} from ${t.orders(g.orders)}, ${t.money(g.averageProfit)} each.`)
    );
    const best = list.reduce((x, y) => (y.averageProfit > x.averageProfit ? y : x));
    if (best.key !== list[0].key) lines.push(t.say(`أعلى ربح في الأوردر الواحد: ${name(best)} بـ ${t.money(best.averageProfit)}.`, `The most per order: ${name(best)} at ${t.money(best.averageProfit)}.`));
    if (by === 'OCCASION') {
      const kind = list[0].key === 'WEDDING' || list[0].key === 'ENGAGEMENT' ? list[0].key : 'ALL';
      const season = seasonReport(data, kind);
      const lead = usualLeadDays(data, kind);
      if (season && season.high.length > 0) lines.push(t.say(`أكتر وقت زحمة ليها: ${t.list(season.high.map((m) => t.monthName(m)))}.`, `Busiest in ${t.list(season.high.map((m) => t.monthName(m)))}.`));
      if (lead !== null) lines.push(t.say(`العميل بيحجز قبلها بحوالي ${t.days(lead)}، فابدأ الإعلان قبلها.`, `Clients book about ${t.days(lead)} ahead, so start the ads before that.`));
    }
    lines.push(t.say('الربح هنا بعد المصور والطباعة، وقبل الإعلانات والمصاريف.', 'Profit here is after the team and printing, before ads and expenses.'));
    return {
      title: by === 'PACKAGE' ? t.say(`أكتر باكدج كسّبك: ${name(list[0])}`, `Your most profitable package: ${name(list[0])}`) : t.say(`ركّز على: ${name(list[0])}`, `Focus on: ${name(list[0])}`),
      lines,
      source,
    };
  }

  moreProfit(): Answer {
    const { t } = this;
    const steps = profitSteps(this.data);
    const source = t.source(lastYear(this.data), 'ORDERS', 'EXPENSES', 'ADS');
    if (steps.length === 0) {
      return { title: t.say('مفيش فرصة واضحة في أرقامك دلوقتي', 'Your numbers show no clear opening right now'), lines: [t.say('كل ما تسجل أوردرات ومصاريف وتقارير إعلانات أكتر، هقدر أقولك أدق.', 'The more orders, expenses and ads reports you record, the more I can tell you.')], source };
    }
    return { title: t.say('أكتر حاجات تزوّد ربحك دلوقتي', 'What would add most to your profit now'), lines: steps.slice(0, 6).map((s) => t.step(s)), source };
  }

  // --- What is coming ---

  forecast(): Answer {
    const { t, data } = this;
    const f = forecastNextMonth(data);
    if (!f) {
      return {
        title: t.say('البيانات غير كافية للتوقع', 'Not enough data to forecast'),
        lines: [t.say('محتاج 3 شهور شغل كاملة على الأقل متسجلة في التطبيق.', 'I need at least 3 whole months of work recorded in the app.')],
        source: t.source(ALL_DAYS, 'ORDERS'),
      };
    }
    const lines = [
      t.say(`إيرادات من ${t.money(f.revenueLow)} لـ ${t.money(f.revenueHigh)}، و${f.profit < 0 ? '' : 'ربح '}حوالي ${t.profit(f.profit)}.`, `Revenue from ${t.money(f.revenueLow)} to ${t.money(f.revenueHigh)}, and ${f.profit < 0 ? '' : 'profit '}around ${t.profit(f.profit)}.`),
      t.say(`محجوز فعلاً: ${t.orders(f.bookedOrders)} بـ ${t.money(f.bookedValue)}.`, `Already booked: ${t.orders(f.bookedOrders)} worth ${t.money(f.bookedValue)}.`),
      f.method === 'PACE'
        ? t.say('وزوّدت عليهم اللي بيتحجز عادةً من دلوقتي لحد آخر الشهر الجاي.', 'I added what usually still gets booked from now until the end of that month.')
        : t.say('محسوب من متوسط الشهور اللي فاتت والموسم.', 'Worked out from the average of past months and the season.'),
    ];
    if (f.error !== null) {
      lines.push(t.say(`جربت نفس الحساب على ${f.tests.length} شهور فاتت: الفرق ${t.percent(f.error * 100)} في المتوسط.`, `The same way on ${f.tests.length} past months was ${t.percent(f.error * 100)} off on average.`));
    }
    lines.push(t.forecastConfidence(f.confidence));
    if (f.decline !== 'LOW') lines.push(t.decline(f.decline, f.averageOrders));
    return {
      title: t.say(`المتوقع في ${t.month(f.month)}: ${t.ordersBetween(f.low, f.high)}`, `Expected in ${t.month(f.month)}: ${t.ordersBetween(f.low, f.high)}`),
      lines,
      source: t.source(lastYear(data), 'ORDERS', 'EXPENSES'),
    };
  }

  season(kind: 'ALL' | 'WEDDING' | 'ENGAGEMENT' = 'ALL'): Answer {
    const { t, data } = this;
    const all = seasonReport(data, kind);
    if (!all) {
      return {
        title: t.say('البيانات غير كافية عشان أعرف المواسم', 'Not enough data to see the seasons'),
        lines: [t.say('محتاج سنة شغل كاملة على الأقل متسجلة في التطبيق، فيها أوردرات كفاية.', 'I need at least one whole year of work recorded in the app, with enough orders.')],
        source: t.source(ALL_DAYS, 'ORDERS'),
      };
    }
    const names = (months: number[]) => t.list(months.map((m) => t.monthName(m)));
    const lines: string[] = [];
    const months = (n: number) => (n === 1 ? ['شهر', 'month'] : ['شهور', 'months']);
    const [low, high] = [months(all.low.length), months(all.high.length)];
    if (all.low.length > 0) lines.push(t.say(`أهدى ${low[0]}: ${names(all.low)}.`, `Calmest ${low[1]}: ${names(all.low)}.`));
    const kinds = [['WEDDING', 'الأفراح', 'Weddings'], ['ENGAGEMENT', 'الخطوبة', 'Engagements']] as const;
    for (const [other, ar, en] of kinds) {
      const r = kind === 'ALL' ? seasonReport(data, other) : null;
      if (r && r.high.length > 0) lines.push(t.say(`${ar}: الزحمة في ${names(r.high)}.`, `${en}: busiest in ${names(r.high)}.`));
    }
    const lead = usualLeadDays(data, kind);
    if (lead !== null) lines.push(t.say(`العميل بيحجز قبل التصوير بحوالي ${t.days(lead)}، فابدأ إعلانات الموسم قبله.`, `Clients book about ${t.days(lead)} before the shoot, so start a season's ads before that.`));
    const about = kind === 'ALL' ? ['', ''] : kind === 'WEDDING' ? [' في الأفراح', ' for weddings'] : [' في الخطوبة', ' for engagements'];
    return {
      title: all.high.length > 0 ? t.say(`أكتر ${high[0]} زحمة${about[0]}: ${names(all.high)}`, `Your busiest ${high[1]}${about[1]}: ${names(all.high)}`) : t.say('الشهور قريبة من بعضها، مفيش موسم واضح', 'Your months are close to each other, with no clear season'),
      lines,
      source: t.source(monthRange(all.from, all.years * 12), 'ORDERS'),
    };
  }
}

/** What the four questions on a card of the screen say about campaigns alone. */
export const bookingRate = (c: { messages: number | null; bookings: number }, t: BusinessWords): string | null => {
  const rate = conversion(c);
  return rate === null ? null : t.say(`من كل 100 رسالة حجز ${t.number(rate)}`, `${t.number(rate)} of every 100 messages booked`);
};
