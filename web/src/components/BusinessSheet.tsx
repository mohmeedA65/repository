import { CheckCircle2, ChevronLeft, ChevronRight, CircleX, Megaphone, MessageCircle, TrendingDown, TrendingUp, Wallet } from 'lucide-react';
import { useMemo, useState, type ReactNode } from 'react';
import type { OrderSources } from '../hooks/useOrderSources';
import type { AdRecord } from '../lib/adRecords';
import {
  ALL_DAYS, businessAlerts, businessFacts, compareMonths, compareYears, dayOf, ENOUGH_ORDERS, expensesByCategory, groupProfits, monthOfDay, monthRange, monthResults, profitReport,
  type Business, type BusinessAlert, type DayRange, type ProfitReport,
} from '../lib/business';
import { dataGaps, lastYear } from '../lib/businessAdvice';
import { BusinessWords } from '../lib/businessWords';
import type { AppLanguage, Booking, CrewAssignment, StudioExpense } from '../types/studio';
import { AdsTab } from './BusinessAds';
import { AdvisorTab, ForecastTab } from './BusinessOutlook';
import { AnalysisCard, ColumnChart, Figure, Key, Part, shortMoney, shortMonth, type Column } from './BusinessParts';
import { Expandable, Segments, Sheet } from './ui';

type Tab = 'PROFIT' | 'ADS' | 'FORECAST' | 'ADVISOR';

/** The studio's numbers read for the admin: profit, ads, what is coming, and questions answered from them. */
export function BusinessSheet({
  bookings,
  expenses,
  assignments,
  sources,
  currency,
  nowMillis,
  lang,
  onOpenBooking,
  onSaveAds,
  onDeleteAds,
  onToast,
  onClose,
}: {
  bookings: Booking[];
  expenses: StudioExpense[];
  assignments: CrewAssignment[];
  sources: OrderSources;
  currency: string;
  nowMillis: number;
  lang: AppLanguage;
  onOpenBooking: (id: string) => void;
  onSaveAds: (records: AdRecord[]) => Promise<void>;
  onDeleteAds: (ids: string[]) => Promise<void>;
  onToast: (msg: string, tone?: 'info' | 'error') => void;
  onClose: () => void;
}) {
  const [tab, setTab] = useState<Tab>('PROFIT');
  const [toUntagged, setToUntagged] = useState(false);
  const today = dayOf(nowMillis);
  // The clock moves every few seconds; the analysis only changes with the day or the data.
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const data = useMemo(() => businessFacts(bookings, expenses, assignments, sources.list, nowMillis), [bookings, expenses, assignments, sources.list, today]);
  const t = useMemo(() => new BusinessWords(today, currency, lang), [today, currency, lang]);
  const en = lang === 'en';

  return (
    <Sheet title="AI Business Intelligence" subtitle={en ? 'Worked out on this phone, from your own numbers' : 'محسوب على موبايلك من أرقام الاستوديو نفسها'} lang={lang} tall onClose={onClose}>
      <Segments
        value={tab}
        onChange={(next) => {
          setTab(next);
          setToUntagged(false);
        }}
        options={[
          { id: 'PROFIT', label: en ? 'Profit' : 'الأرباح', testId: 'business-tab-profit' },
          { id: 'ADS', label: en ? 'Ads' : 'الإعلانات', testId: 'business-tab-ads' },
          { id: 'FORECAST', label: en ? 'Forecast' : 'التوقعات', testId: 'business-tab-forecast' },
          { id: 'ADVISOR', label: en ? 'Advisor' : 'المستشار', testId: 'business-tab-advisor' },
        ]}
      />
      {tab === 'PROFIT' && (
        <>
          <Alerts data={data} t={t} />
          <ProfitTab
            data={data}
            t={t}
            onTagOrders={() => {
              setTab('ADS');
              setToUntagged(true);
            }}
          />
        </>
      )}
      {tab === 'ADS' && (
        <AdsTab data={data} expenses={expenses} sources={sources} t={t} nowMillis={nowMillis} toUntagged={toUntagged} onOpenBooking={onOpenBooking} onSaveAds={onSaveAds} onDeleteAds={onDeleteAds} onToast={onToast} />
      )}
      {tab === 'FORECAST' && <ForecastTab data={data} t={t} />}
      {tab === 'ADVISOR' && <AdvisorTab data={data} t={t} />}
    </Sheet>
  );
}

const ALERT_ICONS: Record<BusinessAlert['type'], ReactNode> = {
  UNCOLLECTED: <Wallet size={18} />,
  EXPENSES_UP: <TrendingUp size={18} />,
  BOOKINGS_DOWN: <TrendingDown size={18} />,
  MESSAGE_COST_UP: <MessageCircle size={18} />,
  CONVERSION_DOWN: <TrendingDown size={18} />,
  PACKAGE_DOWN: <TrendingDown size={18} />,
  CANCELLED_UP: <CircleX size={18} />,
  CAMPAIGN_WASTE: <Megaphone size={18} />,
};

function Alerts({ data, t }: { data: Business; t: BusinessWords }) {
  const alerts = useMemo(() => businessAlerts(data).map((a) => ({ type: a.type, ...t.alert(a) })), [data, t]);
  if (alerts.length === 0) {
    return (
      <div className="card row-wrap" data-testid="business-alerts" style={{ flexWrap: 'nowrap' }}>
        <CheckCircle2 size={20} color="var(--emerald)" style={{ flex: 'none' }} />
        <span>{t.say('مفيش حاجة غير طبيعية في أرقامك دلوقتي.', 'Nothing unusual in your numbers right now.')}</span>
      </div>
    );
  }
  return (
    <section className="card stack" style={{ gap: 14 }} data-testid="business-alerts">
      <strong>{t.say(`محتاج تشوف (${alerts.length})`, `Needs a look (${alerts.length})`)}</strong>
      <Expandable items={alerts} first={3} lang={t.lang}>
        {(a) => (
          <div key={a.title} style={{ display: 'flex', gap: 12 }}>
            <span className="alert-icon">{ALERT_ICONS[a.type]}</span>
            <div style={{ minWidth: 0 }}>
              <strong style={{ fontSize: 15 }}>{a.title}</strong>
              <div className="muted-text">{a.detail}</div>
              <div className="small-text">{a.source}</div>
            </div>
          </div>
        )}
      </Expandable>
    </section>
  );
}

type Scope = 'MONTH' | 'YEAR' | 'ALL';

function ProfitTab({ data, t, onTagOrders }: { data: Business; t: BusinessWords; onTagOrders: () => void }) {
  const thisMonth = monthOfDay(data.today);
  const [scope, setScope] = useState<Scope>('MONTH');
  const [month, setMonth] = useState(thisMonth);
  const year = Math.floor(month / 12);
  const range = useMemo(() => (scope === 'MONTH' ? monthRange(month) : scope === 'YEAR' ? monthRange(year * 12, 12) : ALL_DAYS), [scope, month, year]);
  const r = useMemo(() => profitReport(data, range), [data, range]);
  const step = scope === 'YEAR' ? 12 : 1;
  const [Prev, Next] = t.lang === 'en' ? [ChevronLeft, ChevronRight] : [ChevronRight, ChevronLeft];

  return (
    <>
      <Segments
        value={scope}
        onChange={setScope}
        options={[
          { id: 'MONTH', label: t.say('شهر', 'Month') },
          { id: 'YEAR', label: t.say('سنة', 'Year') },
          { id: 'ALL', label: t.say('من الأول', 'All time') },
        ]}
      />
      {scope !== 'ALL' && (
        <div className="row-between">
          <button type="button" className="btn btn-sm btn-icon btn-soft" aria-label={t.say('اللي قبله', 'Earlier')} onClick={() => setMonth(month - step)}>
            <Prev size={18} />
          </button>
          <strong style={{ fontSize: 17 }} data-testid="business-period">{scope === 'YEAR' ? t.say(`سنة ${year}`, `${year}`) : t.month(month)}</strong>
          <button type="button" className="btn btn-sm btn-icon btn-soft" aria-label={t.say('اللي بعده', 'Later')} onClick={() => setMonth(month + step)}>
            <Next size={18} />
          </button>
        </div>
      )}
      <ProfitCard data={data} t={t} r={r} range={range} scope={scope} month={month} />
      <MoneyInHand t={t} r={r} range={range} />
      <AnalysisCard title={t.say('الأوردر الواحد', 'One order')} source={t.source(range, 'ORDERS', 'EXPENSES')} testId="business-averages">
        <div className="figures">
          <Figure name={t.say('متوسط قيمة الحجز', 'Average booking')} value={t.money(r.averageOrder)} />
          <Figure name={t.say('متوسط ربح الأوردر', 'Average profit')} value={t.profit(r.averageProfit)} hint={t.say('بعد المصور والطباعة', 'after the team and printing')} />
          <Figure
            name={t.say('الأوردرات', 'Orders')}
            value={String(r.orders)}
            hint={r.cancelled > 0 ? t.say(r.cancelled === 1 ? 'واتلغى واحد، مش محسوب' : `واتلغى ${r.cancelled}، مش محسوبين`, `${r.cancelled} cancelled, not counted`) : undefined}
          />
          <Figure
            name={t.say('الصافي من كل أوردر', 'Net per order')}
            value={r.orders > 0 ? t.profit(r.netProfit / r.orders) : t.money(0)}
            hint={t.say('بعد الإعلانات والمصاريف كمان', 'after ads and expenses too')}
            tone={r.netProfit < 0 ? 'BAD' : undefined}
          />
        </div>
      </AnalysisCard>
      <TwelveMonths
        data={data}
        t={t}
        last={scope === 'YEAR' ? year * 12 + 11 : month > thisMonth || month < thisMonth - 11 ? month : thisMonth}
        selected={scope === 'MONTH' ? month : null}
        onSelect={(m) => {
          setScope('MONTH');
          setMonth(m);
        }}
      />
      {scope !== 'ALL' && <Versus data={data} t={t} scope={scope} month={month} />}
      <Ranking data={data} t={t} range={range} />
      <Gaps data={data} t={t} onTagOrders={onTagOrders} />
    </>
  );
}

function ProfitCard({ data, t, r, range, scope, month }: { data: Business; t: BusinessWords; r: ProfitReport; range: DayRange; scope: Scope; month: number }) {
  const c = scope === 'MONTH' ? compareMonths(data, month, month - 1) : scope === 'YEAR' ? compareYears(data, Math.floor(month / 12)) : null;
  const share = (amount: number) => (r.booked > 0 ? amount / r.booked : null);
  const kinds = expensesByCategory(data, range).filter((e) => e.category !== 'ADS').slice(0, 3);
  let change = '';
  if (c) {
    const difference = c.now.netProfit - c.then.netProfit;
    const before = scope === 'MONTH' ? t.monthName((((month - 1) % 12) + 12) % 12) : String(Math.floor(month / 12) - 1);
    const part = c.range.from !== range.from || c.range.to !== range.to ? t.say(' لحد نفس اليوم', ' up to the same day') : '';
    change =
      Math.abs(difference) < 1
        ? t.say(`زي ${before}${part}`, `The same as ${before}${part}`)
        : difference > 0
          ? t.say(`أعلى من ${before} بـ ${t.money(difference)}${part}`, `${t.money(difference)} above ${before}${part}`)
          : t.say(`أقل من ${before} بـ ${t.money(-difference)}${part}`, `${t.money(-difference)} below ${before}${part}`);
  }
  return (
    <section className="card stack" style={{ gap: 14 }} data-testid="business-profit">
      <div>
        <div className="muted-text">{t.say('صافي الربح', 'Net profit')}</div>
        <div className="money-headline mono" style={{ color: r.netProfit < 0 ? 'var(--crimson)' : undefined }}>{t.profit(r.netProfit)}</div>
        {change && <strong style={{ fontSize: 14 }}>{change}</strong>}
      </div>
      <Part strong name={t.say('المحجوز (سعر الأوردرات)', 'Booked (price of the orders)')} value={t.money(r.booked)} share={null} />
      <Part name={t.say('أجور المصورين والفريق', 'Photographers and team')} value={t.money(r.crew)} share={share(r.crew)} />
      <Part name={t.say('طباعة الأوردرات', 'Printing for orders')} value={t.money(r.printing)} share={share(r.printing)} />
      <Part name={t.say('الإعلانات', 'Ads')} value={t.money(r.ads)} share={share(r.ads)} />
      <Part
        name={t.say('مصاريف الاستوديو', 'Studio expenses')}
        value={t.money(r.otherExpenses)}
        share={share(r.otherExpenses)}
        hint={kinds.length > 0 ? kinds.map((k) => `${t.category(k.category)} ${t.money(k.amount)}`).join(t.say('، ', ', ')) : undefined}
      />
      <Part strong name={t.say('اللي فضل: صافي الربح', 'What is left: net profit')} value={t.profit(r.netProfit)} share={r.booked > 0 ? Math.max(0, r.netProfit / r.booked) : null} color="var(--emerald)" />
      <p className="source-line">
        {r.booked > 0 ? t.say('طول كل خط هو نصيبه من المحجوز. ', 'Each line shows its share of what was booked. ') : ''}
        {t.source(range, 'ORDERS', 'EXPENSES')}
      </p>
    </section>
  );
}

/** A booked price is not money yet: what was collected, what clients still owe, and what is really left in hand. */
function MoneyInHand({ t, r, range }: { t: BusinessWords; r: ProfitReport; range: DayRange }) {
  return (
    <AnalysisCard
      title={t.say('المحجوز غير اللي اتحصّل', 'Booked is not collected')}
      hint={t.say('العربون فلوس دخلت من سعر الأوردر، والباقي لسه عند العميل.', 'A deposit is money in out of the price; the rest is still with the client.')}
      source={t.source(range, 'ORDERS', 'EXPENSES')}
      testId="business-cash"
    >
      <div className="progress-track">
        <div className="progress-fill" style={{ width: `${r.booked > 0 ? Math.min(100, (r.collected / r.booked) * 100) : 0}%`, background: 'var(--chart-real)' }} />
      </div>
      <div className="facts">
        <div className="fact"><span>{t.say('اتحصّل من المحجوز', 'Collected of the booked')}</span><span className="mono">{t.money(r.collected)}</span></div>
        <div className="fact"><span>{t.say('باقي عند العملاء', 'Still with clients')}</span><span className="mono" style={{ color: r.remaining > 0 ? 'var(--crimson)' : undefined }}>{t.money(r.remaining)}</span></div>
        {range.from !== ALL_DAYS.from && (
          <div className="fact"><span>{t.say('دخل بتاريخ الدفع', 'Came in, by payment date')}</span><span className="mono">{t.money(r.received)}</span></div>
        )}
        <div className="fact"><span>{t.say('الفلوس اللي معاك فعلاً', 'Really in your hand')}</span><span className="mono" style={{ color: r.cashProfit < 0 ? 'var(--crimson)' : undefined }}>{t.profit(r.cashProfit)}</span></div>
      </div>
      <div className="muted-text">
        {t.say('«معاك فعلاً» = اللي اتحصّل، ناقص اللي اندفع للمصورين والطباعة والإعلانات والمصاريف.', '"In your hand" is what was collected less what was paid to the team, printing, ads and expenses.')}
      </div>
    </AnalysisCard>
  );
}

function TwelveMonths({ data, t, last, selected, onSelect }: { data: Business; t: BusinessWords; last: number; selected: number | null; onSelect: (month: number) => void }) {
  const months = useMemo(() => monthResults(data, last, 12), [data, last]);
  const [table, setTable] = useState(false);
  const chosen = months.find((m) => m.month === selected);
  const spoken = (m: (typeof months)[number]) =>
    t.say(
      `${t.month(m.month)}: محجوز ${t.money(m.booked)}، دخل ${t.money(m.received)}، صافي الربح ${t.profit(m.netProfit)}`,
      `${t.month(m.month)}: booked ${t.money(m.booked)}, came in ${t.money(m.received)}, net profit ${t.profit(m.netProfit)}`
    );
  const columns = (values: (m: (typeof months)[number]) => Column['values']) => months.map((m) => ({ id: m.month, name: shortMonth(m.month, t), spoken: spoken(m), values: values(m) }));
  return (
    <AnalysisCard
      title={t.say('شهر بشهر', 'Month by month')}
      hint={chosen ? t.month(chosen.month) : t.say('دوس على أي شهر تشوف أرقامه', 'Tap a month to see its numbers')}
      source={t.source({ from: monthRange(last - 11).from, to: monthRange(last).to }, 'ORDERS', 'EXPENSES')}
      testId="business-months"
    >
      <Key
        items={[
          { color: 'var(--chart-planned)', name: t.say('محجوز', 'Booked'), value: chosen && t.money(chosen.booked) },
          { color: 'var(--chart-real)', name: t.say('دخل فعلاً', 'Came in'), value: chosen && t.money(chosen.received) },
        ]}
      />
      <ColumnChart
        columns={columns((m) => [{ value: m.booked, color: 'var(--chart-planned)' }, { value: m.received, color: 'var(--chart-real)' }])}
        selected={selected}
        onSelect={onSelect}
        tick={(v) => shortMoney(v, t)}
      />
      <Key items={[{ color: 'var(--emerald)', name: t.say('صافي الربح', 'Net profit'), value: chosen && t.profit(chosen.netProfit) }]} />
      <ColumnChart
        columns={columns((m) => [{ value: m.netProfit, color: m.netProfit < 0 ? 'var(--crimson)' : 'var(--emerald)' }])}
        selected={selected}
        onSelect={onSelect}
        tick={(v) => shortMoney(v, t)}
        height={92}
      />
      <button type="button" className="link-btn" style={{ alignSelf: 'flex-start' }} onClick={() => setTable(!table)}>
        {table ? t.say('اخفي الجدول', 'Hide the table') : t.say('شوف الأرقام في جدول', 'See the numbers in a table')}
      </button>
      {table && (
        <table className="versus" data-testid="business-months-table">
          <thead>
            <tr>
              <th />
              <th>{t.say('محجوز', 'Booked')}</th>
              <th>{t.say('دخل', 'Came in')}</th>
              <th>{t.say('الصافي', 'Net')}</th>
            </tr>
          </thead>
          <tbody>
            {[...months].reverse().map((m) => (
              <tr key={m.month}>
                <th scope="row">{t.month(m.month)}</th>
                <td className="mono">{Math.round(m.booked).toLocaleString('en-US')}</td>
                <td className="mono">{Math.round(m.received).toLocaleString('en-US')}</td>
                <td className="mono" style={{ color: m.netProfit < 0 ? 'var(--crimson)' : undefined }}>{Math.round(m.netProfit).toLocaleString('en-US')}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </AnalysisCard>
  );
}

function Versus({ data, t, scope, month }: { data: Business; t: BusinessWords; scope: 'MONTH' | 'YEAR'; month: number }) {
  const [against, setAgainst] = useState<'BEFORE' | 'LAST_YEAR'>('BEFORE');
  const other = scope === 'YEAR' ? month - 12 : against === 'BEFORE' ? month - 1 : month - 12;
  const c = useMemo(() => (scope === 'YEAR' ? compareYears(data, Math.floor(month / 12)) : compareMonths(data, month, other)), [data, scope, month, other]);
  const name = (m: number) => (scope === 'YEAR' ? String(Math.floor(m / 12)) : against === 'BEFORE' ? t.monthName(((m % 12) + 12) % 12) : t.month(m));
  const number = (n: number) => Math.round(n).toLocaleString('en-US');
  const change = (now: number, then: number) => {
    if (Math.round(now) === Math.round(then)) return t.say('زي بعض', 'same');
    if (then <= 0 || now < 0) return `${now > then ? '+' : '-'}${number(Math.abs(now - then))}`;
    const percent = (Math.abs(now - then) / then) * 100;
    return percent < 0.5 ? t.say('زي بعض', 'same') : `${now > then ? '+' : '-'}${t.percent(percent)}`;
  };
  const rows: Array<{ name: string; of: (r: ProfitReport) => number; good?: boolean; strong?: boolean }> = [
    { name: t.say('الأوردرات', 'Orders'), of: (r) => r.orders, good: true },
    { name: t.say('المحجوز', 'Booked'), of: (r) => r.booked, good: true },
    { name: t.say('اتحصّل منه', 'Collected'), of: (r) => r.collected, good: true },
    { name: t.say('أجور وطباعة', 'Team, printing'), of: (r) => r.crew + r.printing },
    { name: t.say('الإعلانات', 'Ads'), of: (r) => r.ads },
    { name: t.say('المصاريف', 'Expenses'), of: (r) => r.otherExpenses },
    { name: t.say('صافي الربح', 'Net profit'), of: (r) => r.netProfit, good: true, strong: true },
  ];
  const whole = c && (scope === 'YEAR' ? c.range.from === monthRange(month - (month % 12)).from && c.range.to === monthRange(month - (month % 12), 12).to : c.range.to === monthRange(month).to);
  return (
    <AnalysisCard
      title={t.say('مقارنة', 'Compared')}
      hint={c && !whole ? t.say(`${t.period(c.range)}، ونفس الأيام من ${name(other)}`, `${t.period(c.range)}, and the same days of ${name(other)}`) : undefined}
      source={c ? t.source({ from: c.before.from, to: c.range.to }, 'ORDERS', 'EXPENSES') : undefined}
      testId="business-versus"
    >
      {scope === 'MONTH' && (
        <Segments
          value={against}
          onChange={setAgainst}
          options={[
            { id: 'BEFORE', label: t.say('بالشهر اللي قبله', 'The month before') },
            { id: 'LAST_YEAR', label: t.say('بنفس الشهر من سنة', 'A year earlier') },
          ]}
        />
      )}
      {c ? (
        <table className="versus">
          <thead>
            <tr>
              <th />
              <th>{name(month)}</th>
              <th>{name(other)}</th>
              <th>{t.say('الفرق', 'Change')}</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((row) => {
              const [now, then] = [row.of(c.now), row.of(c.then)];
              const color = !row.good || Math.round(now) === Math.round(then) ? undefined : now > then ? 'var(--emerald)' : 'var(--crimson)';
              return (
                <tr key={row.name} data-strong={row.strong}>
                  <th scope="row">{row.name}</th>
                  <td className="mono">{number(now)}</td>
                  <td className="mono">{number(then)}</td>
                  <td className="mono" dir="ltr" style={{ color, textAlign: t.lang === 'en' ? 'right' : 'left' }}>{change(now, then)}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
      ) : (
        <div className="muted-text">{t.say(`مفيش أوردرات مسجلة نقارن بيها ${t.during(scope === 'YEAR' ? monthRange(other - (other % 12), 12) : monthRange(other))}.`, `No orders are recorded ${t.during(scope === 'YEAR' ? monthRange(other - (other % 12), 12) : monthRange(other))} to compare with.`)}</div>
      )}
    </AnalysisCard>
  );
}

function Ranking({ data, t, range }: { data: Business; t: BusinessWords; range: DayRange }) {
  const [by, setBy] = useState<'PACKAGE' | 'OCCASION'>('PACKAGE');
  const groups = useMemo(() => groupProfits(data, range, by), [data, range, by]);
  const top = Math.max(1, ...groups.map((g) => g.profit));
  return (
    <AnalysisCard
      title={t.say('بتكسب من إيه أكتر؟', 'What earns the most?')}
      hint={t.say('الربح هنا بعد المصور والطباعة، وقبل الإعلانات والمصاريف.', 'Profit here is after the team and printing, before ads and expenses.')}
      source={t.source(range, 'ORDERS')}
      testId="business-ranking"
    >
      <Segments
        value={by}
        onChange={setBy}
        options={[
          { id: 'PACKAGE', label: t.say('الباكدجات', 'Packages') },
          { id: 'OCCASION', label: t.say('المناسبات', 'Occasions') },
        ]}
      />
      {groups.length === 0 && <div className="muted-text">{t.say('مفيش أوردرات ليها سعر في الفترة دي.', 'No priced orders in this period.')}</div>}
      <Expandable key={by} items={groups} first={5} lang={t.lang}>
        {(g) => (
          <Part
            key={g.key}
            name={t.say(g.ar, g.en)}
            value={t.profit(g.profit)}
            share={Math.max(0, g.profit) / top}
            color="var(--accent)"
            hint={
              t.say(`${t.orders(g.orders)}، متوسط الربح ${t.profit(g.averageProfit)}`, `${t.orders(g.orders)}, ${t.profit(g.averageProfit)} on average`) +
              (g.orders < ENOUGH_ORDERS ? t.say('. عدد قليل للحكم', '. Too few to judge by') : '')
            }
          />
        )}
      </Expandable>
    </AnalysisCard>
  );
}

/** What is not written down, and so makes the analysis less exact. */
function Gaps({ data, t, onTagOrders }: { data: Business; t: BusinessWords; onTagOrders: () => void }) {
  const g = dataGaps(data);
  const missing = [
    g.withoutPrice > 0 && t.say(`${t.orders(g.withoutPrice)} من غير سعر: الربح الحقيقي أعلى من اللي ظاهر.`, `${t.orders(g.withoutPrice)} without a price: the real profit is higher than shown.`),
    g.withoutCrew > 0 && t.say(`${t.orders(g.withoutCrew)} اتصوروا من غير أجر مصور مكتوب: الربح ممكن يكون أقل.`, `${t.orders(g.withoutCrew)} already shot with no team cost: the profit may be lower.`),
    g.withoutBookedDay > 0 && t.say(`${t.orders(g.withoutBookedDay)} مش معروف اتحجزوا يوم إيه: مش داخلين في أيام الحجز.`, `${t.orders(g.withoutBookedDay)} do not say which day they were booked: left out of the booking days.`),
    g.adsUntil === null
      ? t.say('مفيش تقارير إعلانات مستوردة: أيام الإعلان وتكلفة العميل مش هتتحسب.', 'No ads reports yet: ad days and the cost of a client can not be worked out.')
      : g.adsUntil < data.today - 14 && t.say(`آخر تقرير إعلانات لحد ${t.day(g.adsUntil)}. استورد الجديد.`, `The ads reports stop on ${t.day(g.adsUntil)}. Import the new one.`),
  ].filter((line): line is string => typeof line === 'string');
  if (missing.length === 0 && g.withoutSource === 0) return null;
  return (
    <AnalysisCard title={t.say('عشان التحليل يبقى أدق', 'To make this more exact')} source={t.source(lastYear(data), 'ORDERS', 'ADS')} testId="business-gaps">
      {missing.map((line) => (
        <div key={line} style={{ display: 'flex', gap: 10 }}>
          <span className="tip-dot" style={{ background: 'var(--muted)' }} />
          <span style={{ minWidth: 0 }}>{t.sentence(line)}</span>
        </div>
      ))}
      {g.withoutSource > 0 && (
        <div style={{ display: 'flex', gap: 10 }}>
          <span className="tip-dot" style={{ background: 'var(--muted)' }} />
          <div style={{ minWidth: 0 }}>
            {t.sentence(t.say(`${t.bookings(g.withoutSource)} في آخر 90 يوم مش مكتوب العميل جه منين.`, `${t.bookings(g.withoutSource)} in the last 90 days do not say how the client found you.`))}
            <div>
              <button type="button" className="link-btn" onClick={onTagOrders}>{t.say('اكتبهم دلوقتي', 'Fill them in now')}</button>
            </div>
          </div>
        </div>
      )}
    </AnalysisCard>
  );
}
