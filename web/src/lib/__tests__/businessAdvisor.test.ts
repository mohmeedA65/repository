import { describe, expect, it } from 'vitest';
import { type Business, type Comparison, type DayRange, businessAlerts, compareMonths, compareYears, dayOf, hourReport, monthOfDay, monthRange, weekdayReport } from '../business';
import { dataGaps } from '../businessAdvice';
import { BusinessAdvisor, periodIn, QUESTIONS, subjectOf } from '../businessAdvisor';
import { BusinessWords } from '../businessWords';
import type { AdRecord } from '../adRecords';
import { alone, facts, studios } from './studios';

// Android says the same sentences: BusinessWordsTest reads the file this test keeps (npx vitest run -u writes it again).
const MORE = {
  ar: [
    'كسبت كام الشهر ده؟', 'صافي الربح السنة دي', 'المصاريف كام السنة دي؟', 'الإيرادات الشهر اللي فات', 'متوسط الحجز كام', 'كام أوردر اتلغى السنة دي؟', 'العملاء بييجوا منين؟',
    'إمتى موسم الأفراح؟', 'إيه أكتر شهور فيها شغل وزحمة؟', 'الإعلانات عاملة إيه؟', 'جالي كام حجز في نوفمبر؟', 'إيه أخبار الجو؟',
  ],
  en: ['How much profit did I make this year?', 'expenses last month', 'when is the busy season', 'how many bookings this month', 'where do clients come from'],
};

// Orders that make the studio say "one": owed after the shoot, cancelled, untagged, without a team cost, without a price, from an ad.
const ONE: Array<[number, string]> = [[5, 'o71'], [5, 'o73'], [8, 'o78'], [2, 'o6'], [0, 'o287'], [0, 'o281']];
const COUNTED = {
  ar: ['ليه الحجوزات قلّت؟', 'العميل الجديد بيكلفني كام؟', 'أنهي حملات رسايلها كتير وحجوزاتها قليلة؟', 'مين عليه فلوس؟', 'أزوّد صافي الربح إزاي؟', 'أزوّد ميزانية الإعلانات ولا أقللها؟', 'صافي الربح السنة دي', 'كام أوردر اتلغى السنة دي؟', 'العملاء بييجوا منين؟', 'الإعلانات عاملة إيه؟', 'جالي كام حجز في نوفمبر؟'],
  en: ['Why did bookings drop?', 'What does a new client cost me?', 'Who owes me money?', 'How do I raise net profit?', 'How much profit did I make this year?', 'how many cancelled this year', 'where do clients come from', 'how are my ads doing'],
};

/** The line under the net profit, for this month and the last one, this year and the last one. */
function changes(data: Business, t: BusinessWords): Array<string | null> {
  const month = monthOfDay(data.today);
  const year = Math.floor(month / 12);
  return [
    ...[month, month - 1].map((m) => ({ c: compareMonths(data, m, m - 1), range: monthRange(m) })),
    ...[year, year - 1].map((y) => ({ c: compareYears(data, y), range: monthRange(y * 12, 12) })),
  ].map(({ c, range }) => c && t.change(c, range));
}

describe('what the studio is told', () => {
  it('alerts, days and answers', async () => {
    const told = studios.flatMap((s, i) =>
      (i < 3 ? (['ar', 'en'] as const) : (['ar'] as const)).map((lang) => {
        const data = facts(s);
        const t = new BusinessWords(data.today, 'ج.م', lang);
        const advisor = new BusinessAdvisor(data, t);
        return {
          title: s.title,
          lang,
          alerts: businessAlerts(data).map((a) => t.alert(a)),
          days: weekdayReport(data)?.slots.map((d) => [t.weekday(d.slot), t.verdict(d.verdict), t.dayReason(d)]) ?? null,
          hours: hourReport(data)?.slots.map((d) => [t.dayPart(d.slot), t.verdict(d.verdict), t.dayReason(d, 'HOURS')]) ?? null,
          gaps: t.gaps(dataGaps(data)),
          changes: changes(data, t),
          answers: [...QUESTIONS.map((q) => q[lang]), ...MORE[lang]].map((question) => ({ question, ...advisor.answer(question) })),
        };
      })
    );
    const single = ONE.flatMap(([i, only]) =>
      (['ar', 'en'] as const).map((lang) => {
        const data = facts(alone(studios[i], only));
        const t = new BusinessWords(data.today, 'ج.م', lang);
        const advisor = new BusinessAdvisor(data, t);
        const answers = COUNTED[lang].map((question) => ({ question, ...advisor.answer(question) }));
        return { title: studios[i].title, only, lang, alerts: businessAlerts(data).map((a) => t.alert(a)), days: null, hours: null, gaps: t.gaps(dataGaps(data)), changes: changes(data, t), answers };
      })
    );
    await expect(`${JSON.stringify([...told, ...single], null, 1)}\n`).toMatchFileSnapshot('../../../../app/src/test/resources/business_words.json');
  });

  it('never prints a broken number or an empty name', () => {
    for (const s of studios) {
      const data = facts(s);
      for (const lang of ['ar', 'en'] as const) {
        const t = new BusinessWords(data.today, 'ج.م', lang);
        const advisor = new BusinessAdvisor(data, t);
        const all = [...businessAlerts(data).map((a) => t.alert(a)), ...[...QUESTIONS.map((q) => q[lang]), ...MORE[lang]].map((q) => advisor.answer(q))];
        expect(JSON.stringify(all)).not.toMatch(/NaN|undefined|null|Infinity|«»|""[^,\]}]/);
      }
    }
  });
});

describe('one is said as one', () => {
  it('in every answer about a studio with a single order', () => {
    const wrong = /واحد (اتصوروا|شغالين|مش محسوبين)|(أوردر|حجز) واحد [^.]*(دفعوا|مصدرهم|فيهم)|مصدرهم: حجز واحد|(^|\D)1 (من|منهم) [^.]*(فيهم|مصدرهم)|(^|\D)1 (orders|bookings|messages|days|reports)|(^|\D)1 (order|booking) [^.]*(have|do not)|(^|\D)1 of [^.]*(do not|have) /;
    const said = new Set<string>();
    for (const s of studios) {
      for (const order of (s.orders as unknown[][]).slice(-25)) {
        const data = facts(alone(s, order[0] as string));
        for (const lang of ['ar', 'en'] as const) {
          const t = new BusinessWords(data.today, 'ج.م', lang);
          const advisor = new BusinessAdvisor(data, t);
          const all = [...businessAlerts(data).map((a) => t.alert(a)).flatMap((a) => [a.title, a.detail]), ...t.gaps(dataGaps(data)), t.untold(1), ...COUNTED[lang].map((q) => advisor.answer(q)).flatMap((a) => [a.title, ...a.lines])];
          for (const line of all) {
            expect(line).not.toMatch(wrong);
            if (/واحد|(^|\D)1 (order|booking)/.test(line)) said.add(line.replace(/[\d,.]+/g, '#'));
          }
        }
      }
    }
    // The sweep really met such sentences.
    expect(said.size).toBeGreaterThan(25);
  });

  it('for reports too, and deleting them says what really changes', () => {
    const [ar, en] = (['ar', 'en'] as const).map((lang) => new BusinessWords(20816, 'ج.م', lang));
    expect([1, 2, 5, 12].map((n) => ar.reports(n))).toEqual(['تقرير حملة', 'تقريرين حملات', '5 تقارير حملات', '12 تقرير حملة']);
    expect([1, 2].map((n) => en.reports(n))).toEqual(['1 campaign report', '2 campaign reports']);
    expect([ar.alreadySaved(1, 1), ar.alreadySaved(1, 4), ar.alreadySaved(3, 4)]).toEqual([
      'متسجل قبل كده، وهيتحدّث مش هيتكرر.', 'واحد منهم متسجل قبل كده وهيتحدّث، مش هيتكرر.', '3 منهم متسجلين قبل كده وهيتحدّثوا، مش هيتكرروا.',
    ]);
    const report = (spend: number, recordedByHand: boolean) => ({ spend, recordedByHand }) as AdRecord;
    const campaign = 'الحملة نفسها على فيسبوك مش هتتأثر.';
    expect(ar.deletingReports([report(1861, false), report(300, true)])).toBe(`صرفها (1,861 ج.م) هيتشال من المصاريف. ${campaign}`);
    expect(ar.deletingReports([report(1861, true)])).toBe(`مصاريفك مش هتتغير، عشان صرفها مكتوب بإيدك. ${campaign}`);
    expect(ar.deletingReports([report(0, false)])).toBe(campaign);
  });
});

describe('the profit against the one before', () => {
  it('names the days when only some of them are compared', () => {
    const [today, month, year] = [dayOf(new Date(2026, 11, 29, 12).getTime()), 2026 * 12 + 11, monthRange(2026 * 12, 12)];
    const [ar, en] = (['ar', 'en'] as const).map((lang) => new BusinessWords(today, 'ج.م', lang));
    const c = (now: number, then: number, range: DayRange, before: DayRange) => ({ now: { netProfit: now }, then: { netProfit: then }, range, before }) as Comparison;
    const until = (range: DayRange, to: number): DayRange => ({ from: range.from, to });
    const soFar = c(100, 900, until(monthRange(month), today), until(monthRange(month - 1), today - 30));
    expect([ar.change(soFar, monthRange(month)), en.change(soFar, monthRange(month))]).toEqual(['أقل من نوفمبر بـ 800 ج.م لحد نفس اليوم', '800 EGP below November up to the same day']);
    const whole = c(900, 100, monthRange(month - 1), monthRange(month - 2));
    expect([ar.change(whole, monthRange(month - 1)), en.change(whole, monthRange(month - 1))]).toEqual(['أعلى من أكتوبر بـ 800 ج.م', '800 EGP above October']);
    // The studio opened in September 2025, so the two years share the days since October.
    const some = c(100, 900, { from: monthRange(month - 2).from, to: today }, { from: monthRange(month - 14).from, to: today - 365 });
    expect([ar.change(some, year), en.change(some, year)]).toEqual(['من 1 أكتوبر لـ 29 ديسمبر 2026: أقل من نفس الأيام في 2025 بـ 800 ج.م', '1 October to 29 December 2026: 800 EGP below the same days of 2025']);
    const equal = c(500, 500, until(year, today), { from: monthRange(2025 * 12).from, to: today - 365 });
    expect([ar.change(equal, year), en.change(equal, year)]).toEqual(['زي 2025 لحد نفس اليوم', 'The same as 2025 up to the same day']);
  });
  it('does not call the money in hand a loss', () => {
    const [ar, en] = (['ar', 'en'] as const).map((lang) => new BusinessWords(20816, 'ج.م', lang));
    expect([ar.inHand(-1866), ar.inHand(1866), en.inHand(-1866), en.inHand(1866)]).toEqual(['ناقص 1,866 ج.م', '1,866 ج.م', 'short by 1,866 EGP', '1,866 EGP']);
  });
});

describe('questions', () => {
  // The owner's own nine examples, as he wrote them, and the button that asks the same.
  const his = [
    'ما أفضل الأيام للإعلان الأسبوع القادم؟',
    'هل أزيد ميزانية الإعلانات أم أقللها؟',
    'ما أكثر باكدج يحقق أرباحًا؟',
    'لماذا قلت الحجوزات هذا الشهر؟',
    'ما متوسط تكلفة الحصول على عميل جديد؟',
    'ما أفضل نوع مناسبات أركز عليه في الإعلانات؟',
    'ما الحملات التي تحقق رسائل كثيرة ولكن حجوزات قليلة؟',
    'ما الميزانية التي تنصح باختبارها في الأسبوع القادم؟',
    'كيف أستطيع زيادة صافي الربح؟',
  ];
  const subjects = ['DAYS', 'BUDGET', 'PACKAGE', 'WHY_FEWER', 'CLIENT_COST', 'OCCASION', 'CAMPAIGNS', 'TEST_BUDGET', 'MORE_PROFIT', 'FORECAST', 'HOURS', 'BALANCES'];

  it('understands the nine questions he wrote', () => {
    expect(his.map(subjectOf)).toEqual(subjects.slice(0, 9));
  });
  it('understands every button in both languages', () => {
    expect(QUESTIONS.map((q) => subjectOf(q.ar))).toEqual(subjects);
    expect(QUESTIONS.map((q) => subjectOf(q.en))).toEqual(subjects);
  });
  it('understands other ways to ask', () => {
    const asked: Array<[string, string | null]> = [
      ['إمتى أعمل إعلان؟ أنهي يوم أحسن', 'DAYS'], ['أفضل أوقات اليوم لبدء الحملات', 'HOURS'], ['الرسالة بكام؟', 'CLIENT_COST'], ['كسبت كام في ديسمبر', 'PROFIT'],
      ['الحجوزات قلت ليه', 'WHY_FEWER'], ['الشغل قليل اليومين دول', 'WHY_FEWER'], ['ازاي اكسب اكتر', 'MORE_PROFIT'], ['أوقف الإعلانات؟', 'BUDGET'], ['How much profit did I make?', 'PROFIT'],
      ['العملاء عليهم كام', 'BALANCES'], ['كام أوردر ملغي', 'CANCELLED'], ['صرفت كام الشهر ده', 'EXPENSES'], ['دخل كام النهارده', 'INCOME'], ['ازيك', null], ['', null],
    ];
    expect(asked.map(([q]) => [q, subjectOf(q)])).toEqual(asked);
  });
  it('reads the period in the question', () => {
    const today = dayOf(new Date(2026, 11, 29, 12).getTime());
    const month = (y: number, m: number, count = 1) => monthRange(y * 12 + m - 1, count);
    const last = (n: number) => ({ from: today - n + 1, to: today });
    const cases: Array<[string, unknown]> = [
      ['كسبت كام الشهر ده', month(2026, 12)], ['الإيرادات الشهر اللي فات', month(2026, 11)], ['صافي الربح السنة دي', month(2026, 1, 12)], ['أرباح السنة اللي فاتت', month(2025, 1, 12)],
      ['الربح في مارس', month(2026, 3)], ['الربح في مارس 2025', month(2025, 3)], ['مصاريف لديسمبر', month(2026, 12)], ['أرباح 2025', month(2025, 1, 12)], ['المصاريف آخر 3 شهور', month(2026, 10, 3)],
      ['الحجوزات في آخر ١٠ أيام', last(10)], ['profit last 6 months', month(2026, 7, 6)], ['expenses in May', month(2026, 5)], ['may I see my profit', null], ['الأرباح', null], ['دخل كام النهارده', last(1)],
    ];
    expect(cases.map(([q]) => [q, periodIn(q, today)])).toEqual(cases);
  });
});
