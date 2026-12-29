import { Send } from 'lucide-react';
import { useMemo, useState } from 'react';
import { forecastNextMonth, seasonReport, type Business, type Confidence, type Forecast, type SeasonReport } from '../lib/business';
import { BusinessAdvisor, QUESTIONS, type Answer } from '../lib/businessAdvisor';
import type { BusinessWords } from '../lib/businessWords';
import { AnalysisCard, ColumnChart, Key, shortMonth } from './BusinessParts';
import { Segments } from './ui';

const CONFIDENCE_PILL: Record<Confidence, string> = { HIGH: 'pill-emerald', MEDIUM: 'pill-indigo', LOW: 'pill-amber' };

/** What next month will probably bring, how close the same guess was before, and the busy seasons. */
export function ForecastTab({ data, t }: { data: Business; t: BusinessWords }) {
  const f = useMemo(() => forecastNextMonth(data), [data]);
  const advisor = useMemo(() => new BusinessAdvisor(data, t), [data, t]);
  return (
    <>
      {f ? (
        <>
          <NextMonth f={f} t={t} answer={advisor.forecast()} />
          <PastGuesses f={f} t={t} />
        </>
      ) : (
        <AnswerCard answer={advisor.forecast()} t={t} />
      )}
      <Seasons data={data} t={t} advisor={advisor} />
    </>
  );
}

function NextMonth({ f, t, answer }: { f: Forecast; t: BusinessWords; answer: Answer }) {
  const size = Math.max(f.high, f.averageOrders, f.bookedOrders, 1) * 1.08;
  const at = (orders: number) => `${(orders / size) * 100}%`;
  const between = (low: string, high: string) => (low === high ? low : t.say(`من ${low} لـ ${high}`, `${low} to ${high}`));
  return (
    <section className="card stack" style={{ gap: 14 }} data-testid="forecast-next">
      <div>
        <div className="row-between">
          <span className="muted-text">{t.say(`المتوقع في ${t.month(f.month)}`, `Expected in ${t.month(f.month)}`)}</span>
          <span className={`pill ${CONFIDENCE_PILL[f.confidence]}`}>{t.confidence(f.confidence)}</span>
        </div>
        <div className="money-headline" style={{ fontSize: 26 }}>{t.ordersBetween(f.low, f.high)}</div>
      </div>
      <div className="range-track" aria-hidden="true">
        <i data-part="range" style={{ insetInlineStart: at(f.low), width: `max(4px, ${at(f.high - f.low)})` }} />
        {f.bookedOrders > 0 && <i data-part="booked" style={{ insetInlineStart: 0, width: at(f.bookedOrders) }} />}
        <i data-part="usual" style={{ insetInlineStart: at(f.averageOrders) }} />
      </div>
      <Key
        items={[
          { color: 'var(--chart-real)', name: t.say('محجوز فعلاً', 'Already booked'), value: String(f.bookedOrders) },
          { color: 'color-mix(in srgb, var(--chart-planned) 45%, var(--surface-2))', name: t.say('المتوقع', 'Expected'), value: between(String(Math.round(f.low)), String(Math.round(f.high))) },
          { color: 'var(--ink)', name: t.say('الشهر العادي', 'A usual month'), value: String(Math.round(f.averageOrders)) },
        ]}
      />
      <div className="facts">
        <div className="fact"><span>{t.say('الإيرادات', 'Revenue')}</span><span className="mono">{between(t.money(f.revenueLow), t.money(f.revenueHigh))}</span></div>
        <div className="fact"><span>{t.say('صافي الربح', 'Net profit')}</span><span className="mono" style={{ color: f.profit < 0 ? 'var(--crimson)' : undefined }}>{between(t.profit(f.profitLow), t.profit(f.profitHigh))}</span></div>
        <div className="fact"><span>{t.say('محجوز فعلاً', 'Already booked')}</span><span className="mono">{t.money(f.bookedValue)}</span></div>
      </div>
      <div><strong style={{ fontSize: 15 }}>{t.decline(f.decline, f.averageOrders)}</strong></div>
      <div className="muted-text">
        {f.method === 'PACE'
          ? t.say(
              `الحساب: المحجوز دلوقتي، وفوقه اللي بيتحجز عادةً في الوقت ده، من ${f.basedOn} شهور فاتت.`,
              `How: what is booked now, plus what usually still gets booked at this point, from ${f.basedOn} past months.`
            )
          : t.say(`الحساب: متوسط ${f.basedOn} شهور فاتت مع الموسم.`, `How: the average of ${f.basedOn} past months, with the season.`)}{' '}
        {t.say(
          `مصاريف الشهر محسوبة ${t.money(f.monthlyExpenses)} زي المعتاد.`,
          `Monthly expenses are taken as the usual ${t.money(f.monthlyExpenses)}.`
        )}
      </div>
      <p className="source-line">{answer.source}</p>
    </section>
  );
}

/** The same way of guessing, tried on months whose truth is known. */
function PastGuesses({ f, t }: { f: Forecast; t: BusinessWords }) {
  const [selected, setSelected] = useState<number | null>(null);
  if (f.tests.length === 0) {
    return (
      <AnalysisCard title={t.say('التوقع ضد اللي حصل', 'Forecast against what happened')} testId="forecast-tests">
        <div className="muted-text">{t.say('لسه مفيش شهور كفاية أجرب التوقع عليها، فخد الرقم اللي فوق كتقدير مبدئي.', 'There are not enough past months to try the forecast on yet, so take the number above as a first estimate.')}</div>
      </AnalysisCard>
    );
  }
  const chosen = f.tests.find((x) => x.month === selected);
  return (
    <AnalysisCard
      title={t.say('التوقع ضد اللي حصل', 'Forecast against what happened')}
      hint={
        f.error === null
          ? t.say('نفس الحساب على شهور فاتت.', 'The same way tried on past months.')
          : t.say(`نفس الحساب على ${f.tests.length} شهور فاتت: الفرق ${t.percent(f.error * 100)} في المتوسط.`, `The same way on ${f.tests.length} past months: ${t.percent(f.error * 100)} off on average.`)
      }
      source={t.source({ from: firstOf(f.tests[0].month), to: lastOf(f.tests[f.tests.length - 1].month) }, 'ORDERS')}
      testId="forecast-tests"
    >
      <Key
        items={[
          { color: 'var(--chart-planned)', name: chosen ? t.say(`توقع ${t.monthName(chosen.month % 12)}`, `Forecast for ${t.monthName(chosen.month % 12)}`) : t.say('التوقع', 'Forecast'), value: chosen && String(Math.round(chosen.expected)) },
          { color: 'var(--chart-real)', name: t.say('اللي حصل', 'What happened'), value: chosen && String(chosen.actual) },
        ]}
      />
      <ColumnChart
        columns={f.tests.map((x) => ({
          id: x.month,
          name: shortMonth(x.month, t),
          spoken: t.say(`${t.month(x.month)}: توقع ${Math.round(x.expected)}، وحصل ${x.actual}`, `${t.month(x.month)}: forecast ${Math.round(x.expected)}, happened ${x.actual}`),
          values: [{ value: x.expected, color: 'var(--chart-planned)' }, { value: x.actual, color: 'var(--chart-real)' }],
        }))}
        selected={selected}
        onSelect={setSelected}
        tick={(v) => t.number(v)}
        height={92}
      />
    </AnalysisCard>
  );
}

function Seasons({ data, t, advisor }: { data: Business; t: BusinessWords; advisor: BusinessAdvisor }) {
  const [kind, setKind] = useState<SeasonReport['kind']>('ALL');
  const [selected, setSelected] = useState<number | null>(null);
  const report = useMemo(() => seasonReport(data, kind), [data, kind]);
  const answer = advisor.season(kind);
  const shown = selected ?? new Date(data.today * 86_400_000).getUTCMonth();
  return (
    <AnalysisCard title={t.say('مواسم الشغل', 'Busy seasons')} source={answer.source} testId="forecast-seasons">
      <Segments
        value={kind}
        onChange={setKind}
        options={[
          { id: 'ALL', label: t.say('الكل', 'All') },
          { id: 'WEDDING', label: t.say('الأفراح', 'Weddings') },
          { id: 'ENGAGEMENT', label: t.say('الخطوبة', 'Engagements') },
        ]}
      />
      <strong style={{ fontSize: 15 }}>{t.sentence(answer.title)}</strong>
      {report && (
        <>
          <Key
            items={[
              { color: 'var(--chart-real)', name: t.say('موسم واضح', 'Clearly busy') },
              { color: 'color-mix(in srgb, var(--muted) 45%, var(--surface-2))', name: t.say('باقي الشهور', 'Other months') },
            ]}
          />
          <ColumnChart
            columns={report.index.map((value, m) => ({
              id: m,
              name: shortMonth(m, t),
              spoken: t.say(`${t.monthName(m)}: ${t.percent(value * 100)} من الشهر العادي`, `${t.monthName(m)}: ${t.percent(value * 100)} of a usual month`),
              values: [{ value: value * 100, color: report.high.includes(m) ? 'var(--chart-real)' : 'color-mix(in srgb, var(--muted) 45%, var(--surface-2))' }],
            }))}
            selected={shown}
            onSelect={setSelected}
            tick={(v) => t.percent(v)}
            height={92}
          />
          <div className="muted-text">
            {t.say(
              `${t.monthName(shown)} بيجيله ${t.percent(report.index[shown] * 100)} من شغل الشهر العادي (100%).`,
              `${t.monthName(shown)} gets ${t.percent(report.index[shown] * 100)} of the work of a usual month (100%).`
            )}
          </div>
        </>
      )}
      <Lines lines={answer.lines} t={t} />
    </AnalysisCard>
  );
}

const firstOf = (month: number) => Math.round(Date.UTC(Math.floor(month / 12), month % 12, 1) / 86_400_000);
const lastOf = (month: number) => firstOf(month + 1) - 1;

function Lines({ lines, t }: { lines: string[]; t: BusinessWords }) {
  if (lines.length === 0) return null;
  return (
    <ul className="answer-lines">
      {lines.map((line) => <li key={line}>{t.sentence(line)}</li>)}
    </ul>
  );
}

function AnswerCard({ answer, t, question }: { answer: Answer; t: BusinessWords; question?: string }) {
  return (
    <section className="card stack" data-testid="advisor-answer">
      <div>
        {question && <div className="muted-text">{question}</div>}
        <strong style={{ fontSize: 17 }}>{t.sentence(answer.title)}</strong>
      </div>
      <Lines lines={answer.lines} t={t} />
      {answer.source && <p className="source-line">{answer.source}</p>}
    </section>
  );
}

/** Questions answered from the studio's own numbers, with the reasons, the period and the source. */
export function AdvisorTab({ data, t }: { data: Business; t: BusinessWords }) {
  const [asked, setAsked] = useState<string[]>([]);
  const [text, setText] = useState('');
  const advisor = useMemo(() => new BusinessAdvisor(data, t), [data, t]);
  const ask = (question: string) => {
    const clean = question.trim();
    if (!clean) return;
    setAsked((before) => [clean, ...before.filter((q) => q !== clean)].slice(0, 20));
    setText('');
  };
  return (
    <>
      <form
        className="row-between"
        onSubmit={(e) => {
          e.preventDefault();
          ask(text);
        }}
      >
        <input
          className="field-input ask-input"
          value={text}
          maxLength={200}
          enterKeyHint="send"
          data-testid="advisor-input"
          onChange={(e) => setText(e.target.value)}
          placeholder={t.say('اسأل عن أرقام الاستوديو', "Ask about the studio's numbers")}
          aria-label={t.say('سؤالك', 'Your question')}
        />
        <button type="submit" className="btn btn-primary btn-icon" disabled={!text.trim()} aria-label={t.say('اسأل', 'Ask')} data-testid="advisor-send">
          <Send size={18} style={{ transform: t.lang === 'en' ? undefined : 'scaleX(-1)' }} />
        </button>
      </form>
      <div className={asked.length > 0 ? 'chips-scroll' : 'row-wrap'}>
        {QUESTIONS.map((q) => (
          <button key={q.en} type="button" className="chip" onClick={() => ask(t.say(q.ar, q.en))}>
            {t.say(q.ar, q.en)}
          </button>
        ))}
      </div>
      {asked.map((question) => <AnswerCard key={question} question={question} answer={advisor.answer(question)} t={t} />)}
      <div className="muted-text">
        {t.say(
          'الإجابات بتتحسب على موبايلك من أرقام الاستوديو، ومفيش بيانات عملاء بتتبعت لأي خدمة برّه.',
          "Answers are worked out on this phone from the studio's numbers. No client details are sent to any outside service."
        )}
      </div>
    </>
  );
}
