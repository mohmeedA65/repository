import { describe, expect, it } from 'vitest';
import { businessAlerts, dayOf, hourReport, monthRange, weekdayReport } from '../business';
import { BusinessAdvisor, periodIn, QUESTIONS, subjectOf } from '../businessAdvisor';
import { BusinessWords } from '../businessWords';
import { facts, studios } from './studios';

// Android says the same sentences: BusinessWordsTest reads the file this test keeps (npx vitest run -u writes it again).
const MORE = {
  ar: [
    'كسبت كام الشهر ده؟', 'صافي الربح السنة دي', 'المصاريف كام السنة دي؟', 'الإيرادات الشهر اللي فات', 'متوسط الحجز كام', 'كام أوردر اتلغى السنة دي؟', 'العملاء بييجوا منين؟',
    'إمتى موسم الأفراح؟', 'إيه أكتر شهور فيها شغل وزحمة؟', 'الإعلانات عاملة إيه؟', 'جالي كام حجز في نوفمبر؟', 'إيه أخبار الجو؟',
  ],
  en: ['How much profit did I make this year?', 'expenses last month', 'when is the busy season', 'how many bookings this month', 'where do clients come from'],
};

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
          answers: [...QUESTIONS.map((q) => q[lang]), ...MORE[lang]].map((question) => ({ question, ...advisor.answer(question) })),
        };
      })
    );
    await expect(`${JSON.stringify(told, null, 1)}\n`).toMatchFileSnapshot('../../../../app/src/test/resources/business_words.json');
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
