import { ArrowDown, ArrowUp, Equal, FileUp, FlaskConical, Pencil, Trash2 } from 'lucide-react';
import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import type { OrderSources } from '../hooks/useOrderSources';
import { campaignKey, campaignNames, type AdRecord } from '../lib/adRecords';
import {
  ALL_DAYS, adsSummary, adWeekdays, bookingDays, campaignResults, costPerBooking, costPerMessage, ENOUGH_AD_BOOKINGS, firstDayOf, hourReport, inRange, monthOfDay, monthRange, roas, sourcesKnown,
  weekdayOf, weekdayReport, type Business, type CampaignResult, type DayRange, type SlotResult, type Verdict,
} from '../lib/business';
import { dataGaps, untagged } from '../lib/businessAdvice';
import { BusinessAdvisor } from '../lib/businessAdvisor';
import type { BusinessWords } from '../lib/businessWords';
import { normalizeToLatin, parseNumberOrZero } from '../lib/studioLogic';
import type { StudioExpense } from '../types/studio';
import { AdImportSheet } from './AdImportSheet';
import { AnalysisCard, ColumnChart, Figure, Key } from './BusinessParts';
import { ClientSourceField } from './ClientSourceField';
import { Expandable, useConfirm } from './ui';

type Span = 'MONTH' | 'LAST' | 'QUARTER' | 'ALL';
/** The week as it is printed here: Saturday first. */
const WEEK = [6, 0, 1, 2, 3, 4, 5];

/** What the ads really brought: the best days, the cost of a client, and each campaign on its own. */
export function AdsTab({
  data,
  expenses,
  sources,
  t,
  nowMillis,
  toUntagged,
  onOpenBooking,
  onSaveAds,
  onDeleteAds,
  onToast,
}: {
  data: Business;
  expenses: StudioExpense[];
  sources: OrderSources;
  t: BusinessWords;
  nowMillis: number;
  /** Opened from "fill them in now": start at the orders without a source. */
  toUntagged: boolean;
  onOpenBooking: (id: string) => void;
  onSaveAds: (records: AdRecord[]) => Promise<void>;
  onDeleteAds: (ids: string[]) => Promise<void>;
  onToast: (msg: string, tone?: 'info' | 'error') => void;
}) {
  const thisMonth = monthOfDay(data.today);
  const { adsUntil } = dataGaps(data);
  const [importing, setImporting] = useState(false);
  const [span, setSpan] = useState<Span>(adsUntil !== null && adsUntil < firstDayOf(thisMonth - 2) ? 'ALL' : 'QUARTER');
  const range = useMemo(
    () => (span === 'MONTH' ? monthRange(thisMonth) : span === 'LAST' ? monthRange(thisMonth - 1) : span === 'QUARTER' ? monthRange(thisMonth - 2, 3) : ALL_DAYS),
    [span, thisMonth]
  );
  const untaggedCard = useRef<HTMLDivElement>(null);
  const showUntagged = () => untaggedCard.current?.scrollIntoView({ block: 'start' });
  useEffect(() => {
    if (toUntagged) showUntagged();
  }, [toUntagged]);

  return (
    <>
      <section className="card stack" data-testid="ads-reports">
        {adsUntil === null ? (
          <>
            <strong>{t.say('لسه مفيش تقارير إعلانات', 'No ads reports yet')}</strong>
            <div className="muted-text">
              {t.say(
                'استورد تقرير الحملات من Ads Manager (ملف Excel أو CSV)، وهيظهر هنا أحسن أيام الإعلان وتكلفة الرسالة والحجز والعائد من كل حملة.',
                'Import your campaigns report from Ads Manager (an Excel or CSV file). The best ad days, the cost of a message and a booking, and what each campaign returned will show here.'
              )}
            </div>
          </>
        ) : (
          <span>{t.say(`التقارير المستوردة لحد ${t.day(adsUntil)}`, `Reports imported up to ${t.day(adsUntil)}`)}</span>
        )}
        <button type="button" className={`btn ${adsUntil === null ? 'btn-primary' : 'btn-soft'}`} data-testid="import-ads" onClick={() => setImporting(true)}>
          <FileUp size={18} />
          {t.say('استورد تقرير الحملات', 'Import a campaigns report')}
        </button>
      </section>

      {adsUntil !== null && <SmartWeek data={data} t={t} />}
      {adsUntil !== null && <Hours data={data} t={t} />}
      <BookingWeek data={data} t={t} />

      <div className="chips-scroll">
        {(
          [
            ['MONTH', t.say('الشهر ده', 'This month')],
            ['LAST', t.say('الشهر اللي فات', 'Last month')],
            ['QUARTER', t.say('آخر 3 شهور', 'Last 3 months')],
            ['ALL', t.say('من الأول', 'All time')],
          ] as const
        ).map(([id, label]) => (
          <button key={id} type="button" className={`chip${span === id ? ' active' : ''}`} aria-pressed={span === id} onClick={() => setSpan(id)}>
            {label}
          </button>
        ))}
      </div>
      <Funnel data={data} t={t} range={range} onTagOrders={showUntagged} />
      <Campaigns data={data} t={t} range={range} onSaveAds={onSaveAds} onDeleteAds={onDeleteAds} />
      <div ref={untaggedCard} style={{ scrollMarginTop: 90 }}>
        <Untagged data={data} t={t} sources={sources} campaigns={campaignNames(expenses)} onOpenBooking={onOpenBooking} />
      </div>
      <div className="muted-text">
        {t.say('القسم ده بيحلل وينصح بس. أي تغيير في الحملات بتعمله بنفسك من Ads Manager.', 'This section only analyses and advises. You change campaigns yourself in Ads Manager.')}
      </div>
      {importing && (
        <AdImportSheet
          expenses={expenses}
          t={t}
          nowMillis={nowMillis}
          onClose={() => setImporting(false)}
          onSave={async (records) => {
            await onSaveAds(records);
            setImporting(false);
            onToast(t.say(`اتسجل ${records.length === 1 ? 'تقرير حملة واحدة' : `${records.length} تقارير حملات`} ✓`, `${records.length} campaign report(s) saved ✓`));
          }}
        />
      )}
    </>
  );
}

const VERDICTS: Record<Verdict, { icon: ReactNode; pill: string }> = {
  GOOD: { icon: <ArrowUp size={15} strokeWidth={2.6} />, pill: 'pill-emerald' },
  NORMAL: { icon: <Equal size={15} strokeWidth={2.6} />, pill: 'pill-muted' },
  WEAK: { icon: <ArrowDown size={15} strokeWidth={2.6} />, pill: 'pill-amber' },
  TEST: { icon: <FlaskConical size={15} strokeWidth={2.4} />, pill: 'pill-indigo' },
};

function VerdictPill({ verdict, t }: { verdict: Verdict; t: BusinessWords }) {
  return (
    <span className={`pill ${VERDICTS[verdict].pill}`} style={{ flex: 'none' }}>
      {VERDICTS[verdict].icon}
      {t.verdict(verdict)}
    </span>
  );
}

function SlotRow({ name, slot, reason, t }: { name: string; slot: SlotResult; reason: string; t: BusinessWords }) {
  return (
    <div>
      <div className="row-between">
        <strong style={{ fontSize: 15 }}>{name}</strong>
        <VerdictPill verdict={slot.verdict} t={t} />
      </div>
      <div className="muted-text">
        {reason}
        {slot.confidence && ` ${t.confidence(slot.confidence)}.`}
      </div>
    </div>
  );
}

/** The next seven days, each judged by the messages the same money brought on that weekday before. */
function SmartWeek({ data, t }: { data: Business; t: BusinessWords }) {
  const week = useMemo(() => weekdayReport(data), [data]);
  const answer = useMemo(() => new BusinessAdvisor(data, t).answer(t.say('أحسن أيام للإعلان', 'best days for ads')), [data, t]);
  const title = t.say('تقويم الإعلانات الذكي', 'Smart ads calendar');
  if (!week || !week.enough) {
    return (
      <AnalysisCard title={title} hint={answer.title} source={answer.source} testId="ads-week">
        {answer.lines.map((line) => <div key={line}>{line}</div>)}
      </AnalysisCard>
    );
  }
  const next = Array.from({ length: 7 }, (_, i) => data.today + 1 + i);
  const slotOf = (day: number) => week.slots.find((s) => s.slot === weekdayOf(day))!;
  return (
    <AnalysisCard title={title} hint={answer.title} testId="ads-week">
      <div className="week-strip">
        {next.map((day) => (
          <div key={day} data-verdict={slotOf(day).verdict}>
            <span>{t.weekday(weekdayOf(day)).replace(/^ال/, '').slice(0, t.lang === 'en' ? 3 : undefined)}</span>
            <strong className="mono">{t.day(day, false).split(' ')[0]}</strong>
            {VERDICTS[slotOf(day).verdict].icon}
          </div>
        ))}
      </div>
      <div className="stack" style={{ gap: 14 }}>
        {next.map((day) => {
          const slot = slotOf(day);
          return <SlotRow key={day} name={`${t.weekday(slot.slot)} ${t.day(day, false)}`} slot={slot} reason={t.dayReason(slot)} t={t} />;
        })}
      </div>
      <p className="source-line">
        {t.say('التصنيف بيقارن كام رسالة بتيجي لنفس الفلوس، مش عدد الرسايل لوحده. ', 'Days are compared by the messages the same money brings, not by messages alone. ')}
        {t.source(week, 'ADS')}
      </p>
    </AnalysisCard>
  );
}

function Hours({ data, t }: { data: Business; t: BusinessWords }) {
  const report = useMemo(() => hourReport(data), [data]);
  const answer = useMemo(() => new BusinessAdvisor(data, t).answer(t.say('أحسن وقت في اليوم للإعلان', 'best time of day for ads')), [data, t]);
  return (
    <AnalysisCard title={t.say('أحسن وقت في اليوم', 'Best time of day')} hint={answer.title} source={answer.source} testId="ads-hours">
      {report?.enough
        ? report.slots.map((slot) => <SlotRow key={slot.slot} name={t.say(`من ${t.dayPart(slot.slot)}`, t.sentence(t.dayPart(slot.slot)))} slot={slot} reason={t.dayReason(slot, 'HOURS')} t={t} />)
        : answer.lines.map((line) => <div key={line}>{line}</div>)}
    </AnalysisCard>
  );
}

/** The days clients really booked on, and what a client cost on each of them once there are enough. */
function BookingWeek({ data, t }: { data: Business; t: BusinessWords }) {
  const days = useMemo(() => bookingDays(data), [data]);
  const paidBack = useMemo(() => adWeekdays(data), [data]);
  const [selected, setSelected] = useState<number | null>(null);
  if (days.total === 0) return null;
  const shown = selected ?? days.best;
  const hint =
    days.best !== null
      ? t.say(`أكتر يوم بيتحجز فيه: ${t.weekday(days.best)}`, `Most clients book on ${t.weekday(days.best)}`)
      : days.total < 35
        ? t.say(`العدد لسه قليل للحكم: ${t.bookings(days.total)} من 35 محتاجهم.`, `Still few to judge by: ${days.total} of the 35 bookings needed.`)
        : t.say('مفيش يوم سابق الباقي بشكل واضح', 'No day is clearly ahead of the rest');
  return (
    <AnalysisCard title={t.say('أيام الحجز الفعلي', 'Days clients really book')} hint={hint} source={t.source(days, 'ORDERS', ...(days.adTotal > 0 ? (['ADS', 'CAME_FROM'] as const) : []))} testId="booking-days">
      <Key items={[{ color: 'var(--chart-real)', name: shown === null ? t.say('حجوزات دفعت عربون', 'Bookings with a deposit') : t.weekday(shown), value: shown === null ? undefined : t.bookings(days.counts[shown]) }]} />
      <ColumnChart
        columns={WEEK.map((slot) => ({
          id: slot,
          name: t.weekday(slot).replace(/^ال/, '').slice(0, t.lang === 'en' ? 3 : undefined),
          spoken: `${t.weekday(slot)}: ${t.bookings(days.counts[slot])}`,
          values: [{ value: days.counts[slot], color: 'var(--chart-real)' }],
        }))}
        selected={shown}
        onSelect={setSelected}
        tick={(v) => t.number(v)}
        height={88}
      />
      {paidBack ? (
        <>
          <table className="versus">
            <thead>
              <tr>
                <th />
                <th>{t.say('من الإعلانات', 'From ads')}</th>
                <th>{t.say('العميل بـ', 'Cost each')}</th>
                <th>{t.say('العائد', 'ROAS')}</th>
              </tr>
            </thead>
            <tbody>
              {WEEK.map((slot) => {
                const day = paidBack[slot];
                const cost = costPerBooking(day);
                const back = roas(day);
                return (
                  <tr key={slot}>
                    <th scope="row">{t.weekday(slot)}</th>
                    <td className="mono">{day.bookings}</td>
                    <td className="mono">{cost === null ? '-' : t.money(cost)}</td>
                    <td className="mono">{back === null ? '-' : t.number(back)}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
          <div className="muted-text">
            {t.say('ده يوم الحجز نفسه، والعميل ممكن يكون شاف الإعلان قبله بأيام.', 'This is the day of the booking itself; the client may have seen the ad days before.')}
          </div>
        </>
      ) : (
        data.ads.length > 0 && (
          <div className="muted-text">
            {days.adTotal < ENOUGH_AD_BOOKINGS
              ? t.say(
                  `عشان أقارن تكلفة العميل والعائد بين الأيام محتاج ${ENOUGH_AD_BOOKINGS} حجز من الإعلانات، وعندي ${days.adTotal}.`,
                  `To compare the cost of a client and the return between days I need ${ENOUGH_AD_BOOKINGS} bookings from ads; I have ${days.adTotal}.`
                )
              : t.say('عشان أقارن تكلفة العميل والعائد بين الأيام، استورد تقارير كل الحملات مقسومة بالأيام.', 'To compare the cost of a client and the return between days, import every campaign split by day.')}
          </div>
        )
      )}
    </AnalysisCard>
  );
}

/** A message is only a question. What counts is who was really interested, then who paid a deposit. */
function Funnel({ data, t, range, onTagOrders }: { data: Business; t: BusinessWords; range: DayRange; onTagOrders: () => void }) {
  const s = adsSummary(data, range);
  const known = sourcesKnown(s);
  const each = costPerMessage({ spend: s.messagesSpend, messages: s.messages });
  const booking = known ? costPerBooking({ spend: s.spend, bookings: s.fromAds }) : null;
  const back = known ? roas({ spend: s.spend, value: s.fromAdsValue }) : null;
  const unknown = t.say('مش معروف', 'Not known');
  const steps: Array<{ name: string; count: number | null; real?: boolean }> = [
    { name: t.say('رسايل (استفسار بس)', 'Messages (only asking)'), count: s.messages },
    { name: t.say('مهتمين فعلاً', 'Really interested'), count: s.interested },
    { name: t.say('حجزوا ودفعوا عربون', 'Booked and paid a deposit'), count: known ? s.fromAds : null, real: true },
  ];
  const top = Math.max(1, ...steps.map((x) => x.count ?? 0));
  const reports = data.ads.filter((r) => inRange(firstDayOf(r.month), range));
  const written = reports.filter((r) => r.interested !== null).length;
  return (
    <AnalysisCard title={t.say('من الرسالة للحجز', 'From a message to a booking')} source={t.source(range, 'EXPENSES', 'ADS', 'CAME_FROM')} testId="ads-funnel">
      {s.spend <= 0 && s.reported <= 0 ? (
        <div className="muted-text">{t.say('مفيش صرف إعلانات متسجل في الفترة دي.', 'No ads spending is recorded in this period.')}</div>
      ) : (
        <>
          <div className="funnel">
            {steps.map((x) => (
              <div key={x.name}>
                <div className="row-between">
                  <span>{x.name}</span>
                  <strong className="mono">{x.count === null ? unknown : x.count.toLocaleString('en-US')}</strong>
                </div>
                {x.count !== null && <div className="funnel-bar" data-real={x.real} style={{ width: `${Math.max(x.count > 0 ? 1.5 : 0, (x.count / top) * 100)}%` }} />}
              </div>
            ))}
          </div>
          <div className="figures">
            <Figure name={t.say('صرف الإعلانات', 'Spent on ads')} value={t.money(s.spend)} />
            {each !== null && <Figure name={t.say('تكلفة الرسالة', 'Cost of a message')} value={t.money(each)} />}
            {known && (
              <>
                <Figure name={t.say('تكلفة الحجز', 'Cost of a booking')} value={booking === null ? t.say('مفيش حجوزات', 'No bookings') : t.money(booking)} />
                <Figure name={t.say('العائد على الإنفاق (ROAS)', 'Return on spend (ROAS)')} value={back === null ? '-' : t.number(back)} hint={t.say('قيمة الحجوزات ÷ الصرف', 'value booked ÷ spent')} />
                <Figure name={t.say('قيمة حجوزات الإعلانات', 'Value booked from ads')} value={t.money(s.fromAdsValue)} />
                <Figure
                  name={t.say('الربح بعد التكاليف', 'Profit after costs')}
                  value={t.profit(s.fromAdsProfit - s.spend)}
                  hint={t.say('بعد المصور والطباعة والإعلان', 'after the team, printing and the ads')}
                  tone={s.fromAdsProfit < s.spend ? 'BAD' : undefined}
                />
              </>
            )}
          </div>
          {written > 0 && written < reports.length && (
            <div className="muted-text">
              {t.say(`المهتمين مكتوبين في ${written} بس من ${reports.length} تقارير حملات.`, `Interested clients are written for only ${written} of ${reports.length} campaign reports.`)}
            </div>
          )}
          {!known && s.bookings > 0 && (
            <div>
              <div className="muted-text">
                {t.say(
                  `${s.bookings - s.withSource} من ${t.bookings(s.bookings)} مش مكتوب العميل فيهم جه منين، فمش هحسب للإعلانات حجوزات من عندي.`,
                  `${s.bookings - s.withSource} of ${t.bookings(s.bookings)} do not say how the client found you, so I will not guess what ads brought.`
                )}
              </div>
              <button type="button" className="link-btn" onClick={onTagOrders}>{t.say('اكتبهم دلوقتي', 'Fill them in now')}</button>
            </div>
          )}
          {known && s.withoutCampaign > 0 && (
            <div className="muted-text">
              {t.sentence(t.say(`${t.bookings(s.withoutCampaign)} من إعلان مش مكتوب أنهي حملة.`, `${t.bookings(s.withoutCampaign)} came from an ad with no campaign chosen.`))}
            </div>
          )}
        </>
      )}
    </AnalysisCard>
  );
}

function Campaigns({ data, t, range, onSaveAds, onDeleteAds }: { data: Business; t: BusinessWords; range: DayRange; onSaveAds: (records: AdRecord[]) => Promise<void>; onDeleteAds: (ids: string[]) => Promise<void> }) {
  const all = useMemo(() => campaignResults(data, range), [data, range]);
  if (all.length === 0) return null;
  const known = sourcesKnown(adsSummary(data, range));
  return (
    <AnalysisCard
      title={t.say(`الحملات (${all.length})`, `Campaigns (${all.length})`)}
      hint={known ? undefined : t.say('حجوزات كل حملة وربحها بيظهروا لما تكتب العميل جه منين.', "Each campaign's bookings and profit show once you write how clients found you.")}
      source={t.source(range, 'ADS', 'CAME_FROM')}
      testId="ads-campaigns"
    >
      <Expandable items={all} first={3} lang={t.lang}>
        {(c) => (
          <Campaign
            key={c.key}
            c={c}
            known={known}
            records={data.ads.filter((r) => campaignKey(r.campaign) === c.key && inRange(firstDayOf(r.month), range)).sort((a, b) => a.month - b.month)}
            t={t}
            onSaveAds={onSaveAds}
            onDeleteAds={onDeleteAds}
          />
        )}
      </Expandable>
    </AnalysisCard>
  );
}

function Campaign({ c, known, records, t, onSaveAds, onDeleteAds }: { c: CampaignResult; known: boolean; records: AdRecord[]; t: BusinessWords; onSaveAds: (records: AdRecord[]) => Promise<void>; onDeleteAds: (ids: string[]) => Promise<void> }) {
  const confirm = useConfirm();
  const [editing, setEditing] = useState(false);
  const each = costPerMessage(c);
  const booking = costPerBooking(c);
  const back = roas(c);
  // Without a source on most orders "no bookings" would only mean that nobody wrote it down.
  const told = known || c.bookings > 0;
  const facts = [
    c.from !== null && c.to !== null && t.period({ from: c.from, to: c.to }),
    c.budget !== null &&
      t.say(
        `الميزانية ${t.money(c.budget)}${c.budgetKind === 'DAILY' ? ' في اليوم' : c.budgetKind === 'LIFETIME' ? ' للحملة كلها' : ''}`,
        `budget ${t.money(c.budget)}${c.budgetKind === 'DAILY' ? ' a day' : c.budgetKind === 'LIFETIME' ? ' in all' : ''}`
      ),
  ].filter(Boolean);
  return (
    <div className="stack campaign">
      <div>
        <strong style={{ overflowWrap: 'anywhere' }}>{c.name}</strong>
        {facts.length > 0 && <div className="muted-text">{facts.join(t.say('، ', ', '))}</div>}
      </div>
      <div className="figures">
        <Figure name={t.say('صرفت', 'Spent')} value={t.money(c.spend)} />
        {c.messages !== null && (
          <Figure name={t.say('رسايل', 'Messages')} value={c.messages.toLocaleString('en-US')} hint={each === null ? undefined : t.say(`الواحدة بـ ${t.money(each)}`, `${t.money(each)} each`)} />
        )}
        {c.interested !== null && <Figure name={t.say('مهتمين فعلاً', 'Really interested')} value={String(c.interested)} />}
        {told && (
          <>
            <Figure name={t.say('حجزوا ودفعوا عربون', 'Booked with a deposit')} value={String(c.bookings)} hint={booking === null ? undefined : t.say(`الحجز بـ ${t.money(booking)}`, `${t.money(booking)} each`)} />
            <Figure name={t.say('قيمة الحجوزات', 'Value booked')} value={t.money(c.value)} hint={t.say(`اتحصّل ${t.money(c.collected)}`, `${t.money(c.collected)} collected`)} />
            <Figure name={t.say('الربح بعد التكاليف', 'Profit after costs')} value={t.profit(c.profit)} hint={back === null ? undefined : `ROAS ${t.number(back)}`} tone={c.profit < 0 ? 'BAD' : undefined} />
          </>
        )}
      </div>
      {editing ? (
        <Interested records={records} t={t} onSaveAds={onSaveAds} onDone={() => setEditing(false)} />
      ) : (
        records.length > 0 && (
          <div className="row-wrap">
            <button type="button" className="btn btn-sm btn-soft" onClick={() => setEditing(true)}>
              <Pencil size={15} />
              {t.say('اكتب عدد المهتمين', 'Write how many were interested')}
            </button>
            <button
              type="button"
              className="btn btn-sm btn-icon btn-soft"
              aria-label={t.say(`امسح تقارير ${c.name}`, `Delete the reports of ${c.name}`)}
              onClick={async () => {
                const yes = await confirm({
                  title: t.say(`تمسح تقارير «${c.name}»؟`, `Delete the reports of "${c.name}"?`),
                  message: t.say(`صرفها (${t.money(c.spend)}) هيتشال من المصاريف. الحملة نفسها على فيسبوك مش هتتأثر.`, `Its cost (${t.money(c.spend)}) leaves the expenses. The campaign itself on Facebook is not touched.`),
                  action: t.say('امسح التقارير', 'Delete the reports'),
                });
                if (yes) await onDeleteAds(records.map((r) => r.id));
              }}
            >
              <Trash2 size={16} />
            </button>
          </div>
        )
      )}
    </div>
  );
}

/** Nobody but the studio knows who really asked for a price and a date, so it is written by hand for each month. */
function Interested({ records, t, onSaveAds, onDone }: { records: AdRecord[]; t: BusinessWords; onSaveAds: (records: AdRecord[]) => Promise<void>; onDone: () => void }) {
  const [texts, setTexts] = useState(() => records.map((r) => (r.interested === null ? '' : String(r.interested))));
  const [busy, setBusy] = useState(false);
  return (
    <form
      className="stack"
      onSubmit={async (e) => {
        e.preventDefault();
        setBusy(true);
        try {
          const value = (text: string) => (text.trim() ? Math.max(0, Math.round(parseNumberOrZero(normalizeToLatin(text)))) : null);
          const changed = records.map((r, i) => ({ ...r, interested: value(texts[i]) })).filter((r, i) => r.interested !== records[i].interested);
          if (changed.length > 0) await onSaveAds(changed);
          onDone();
        } finally {
          setBusy(false);
        }
      }}
    >
      <div className="muted-text">{t.say('المهتم فعلاً: سأل عن سعر أو ميعاد محدد، مش مجرد استفسار.', 'Really interested: asked for a price or a date, not just a question.')}</div>
      {records.map((r, i) => (
        <label key={r.id} className="row-between">
          <span>{t.month(r.month)}</span>
          <input className="field-input mono" style={{ width: 110 }} inputMode="numeric" value={texts[i]} onChange={(e) => setTexts(texts.map((x, j) => (j === i ? e.target.value : x)))} />
        </label>
      ))}
      <div className="row-wrap">
        <button type="submit" className="btn btn-sm btn-primary" disabled={busy}>{t.say('احفظ العدد', 'Save')}</button>
        <button type="button" className="btn btn-sm btn-soft" onClick={onDone}>{t.say('رجوع', 'Go back')}</button>
      </div>
    </form>
  );
}

/** Orders of the last three months that do not say where the client came from, answered here in one tap each. */
function Untagged({ data, t, sources, campaigns, onOpenBooking }: { data: Business; t: BusinessWords; sources: OrderSources; campaigns: string[]; onOpenBooking: (id: string) => void }) {
  // An order answered here stays in the list, so its campaign can still be chosen or a wrong tap corrected.
  const [answered, setAnswered] = useState<string[]>([]);
  const missing = useMemo(() => untagged(data), [data]);
  const list = useMemo(() => {
    const here = data.orders.filter((o) => answered.includes(o.booking.id) && !missing.some((m) => m.booking.id === o.booking.id));
    return [...missing, ...here].sort((a, b) => (b.booked ?? 0) - (a.booked ?? 0) || b.booking.createdAtMillis - a.booking.createdAtMillis);
  }, [data, missing, answered]);
  if (list.length === 0) return null;
  return (
    <AnalysisCard
      title={t.say(`العميل جه منين؟ (${missing.length} لسه)`, `How did they find you? (${missing.length} left)`)}
      hint={t.say('حجوزات آخر 90 يوم. من غيرها مش هعرف الإعلان جاب كام حجز فعلاً.', 'Bookings of the last 90 days. Without this nobody knows what an ad really brought.')}
      testId="untagged-orders"
    >
      {!sources.shared && (
        <div className="muted-text">
          {t.say('اختياراتك محفوظة على الموبايل ده بس دلوقتي، وهتوصل لباقي الموبايلات أول ما قاعدة البيانات تقبلها.', 'For now your answers are kept on this phone only. They reach the other phones once the database accepts them.')}
        </div>
      )}
      <Expandable items={list} first={4} lang={t.lang}>
        {(o) => {
          const source = sources.list.find((s) => s.bookingId === o.booking.id);
          return (
            <div key={o.booking.id} className="stack campaign">
              <button type="button" className="plain-btn" onClick={() => onOpenBooking(o.booking.id)}>
                <strong>{o.booking.clientName}</strong>
                <span className="muted-text">
                  {[o.booking.occasionType || o.booking.packageName, o.booked !== null && t.say(`اتحجز ${t.day(o.booked)}`, `booked ${t.day(o.booked)}`)].filter(Boolean).join(t.say('، ', ', '))}
                </span>
              </button>
              <ClientSourceField
                kind={source?.kind ?? ''}
                campaign={source?.campaign ?? ''}
                campaigns={campaigns}
                lang={t.lang}
                onChange={(kind, campaign) => {
                  setAnswered((now) => (now.includes(o.booking.id) ? now : [...now, o.booking.id]));
                  sources.set(o.booking.id, kind, campaign);
                }}
              />
            </div>
          );
        }}
      </Expandable>
    </AnalysisCard>
  );
}
