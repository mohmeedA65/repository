import { ChevronLeft, ChevronRight, MapPin, MessageCircle, Plus, Trash2 } from 'lucide-react';
import { useMemo, useState } from 'react';
import { expenseNoteText, isAdRecord, reportedAdsCost } from '../lib/adRecords';
import { buildClientMessages, whatsAppUrl } from '../lib/clientMessages';
import { financeReport, isInPeriod, periodOf, shiftPeriod } from '../lib/finance';
import {
  arabicCount,
  lateClientBalances,
  moneyTips,
  monthIndex,
  monthlyIncome,
  monthOutlook,
  topPlaces,
  visitsText,
  type MoneyTipAction,
  type RecurringExpense,
} from '../lib/moneyInsights';
import { daysUntil } from '../lib/photographerOrders';
import {
  calculateFinancials,
  cleanSinglePhone,
  formatMoney,
  getExpenseCategoryLabel,
  normalizeToLatin,
  parseNumberOrZero,
} from '../lib/studioLogic';
import type { AppLanguage, Booking, CrewAssignment, ExpenseCategory, StudioExpense, StudioProfile } from '../types/studio';
import { mapsLink } from './HomeTab';
import { Expandable, Segments, Sheet, useConfirm } from './ui';

const CATEGORIES: ExpenseCategory[] = ['RENT', 'EQUIPMENT', 'ADS', 'PRINTING', 'TRANSPORT', 'OTHER'];

type MoneyTab = 'SUMMARY' | 'PLACES' | 'EXPENSES';

/** Profit, suggestions and who owes money; the places shot at most; and the studio's expenses. */
export function FinanceSheet({
  bookings,
  expenses,
  assignments,
  profile,
  nowMillis,
  lang,
  onOpenBooking,
  onSaveExpense,
  onDeleteExpense,
  onToast,
  onClose,
}: {
  bookings: Booking[];
  expenses: StudioExpense[];
  assignments: CrewAssignment[];
  profile: StudioProfile;
  nowMillis: number;
  lang: AppLanguage;
  onOpenBooking: (id: string) => void;
  onSaveExpense: (exp: Partial<StudioExpense>) => Promise<void>;
  onDeleteExpense: (id: string) => Promise<void>;
  onToast: (msg: string, tone?: 'info' | 'error') => void;
  onClose: () => void;
}) {
  const en = lang === 'en';
  const currency = profile.currency || 'ج.م';
  const confirm = useConfirm();
  const [tab, setTab] = useState<MoneyTab>('SUMMARY');
  const [scope, setScope] = useState<'MONTH' | 'ALL'>('MONTH');
  const [month, setMonth] = useState(() => periodOf(nowMillis));
  const [title, setTitle] = useState('');
  const [amount, setAmount] = useState('');
  const [category, setCategory] = useState<ExpenseCategory>('EQUIPMENT');
  const [busy, setBusy] = useState(false);

  const period = scope === 'MONTH' ? month : null;
  const report = useMemo(() => financeReport(bookings, expenses, period), [bookings, expenses, period]);
  const shownExpenses = expenses.filter((e) => isInPeriod(e.dateMillis, period));
  const money = (n: number) => formatMoney(n, currency, lang);
  const locale = en ? 'en-GB' : 'ar-EG-u-nu-latn';
  const Prev = en ? ChevronLeft : ChevronRight;
  const Next = en ? ChevronRight : ChevronLeft;

  const today = new Date(nowMillis).setHours(12, 0, 0, 0);
  const isThisMonth = period !== null && period.year * 12 + period.month === monthIndex(today);
  const outlook = useMemo(() => monthOutlook(bookings, expenses, today), [bookings, expenses, today]);
  const tips = useMemo(() => moneyTips(bookings, expenses, assignments, currency, today, lang), [bookings, expenses, assignments, currency, today, lang]);
  const late = useMemo(() => lateClientBalances(bookings, today), [bookings, today]);
  const months = useMemo(() => monthlyIncome(bookings, today), [bookings, today]);

  const recordBill = (bill: RecurringExpense) => {
    setTab('EXPENSES');
    setTitle(bill.title);
    setAmount(String(bill.amount));
    setCategory(bill.category);
  };
  const runTip = (action: MoneyTipAction) => {
    if (action.type === 'BOOKING') onOpenBooking(action.bookingId);
    else if (action.type === 'EXPENSE') recordBill(action.expense);
    else setTab('PLACES');
  };

  const addExpense = async (e: React.FormEvent) => {
    e.preventDefault();
    const value = parseNumberOrZero(normalizeToLatin(amount));
    if (!title.trim() || value <= 0) {
      onToast(en ? 'Write what it was for and the amount' : 'اكتب المصروف ده إيه ومبلغه', 'error');
      return;
    }
    const reported = category === 'ADS' ? reportedAdsCost(Date.now(), expenses) : 0;
    if (reported > 0) {
      const other = await confirm({
        title: en ? 'Are these other ads?' : 'دي إعلانات تانية؟',
        message: en
          ? `The ads reports already count ${money(reported)} this month. Save this only if it was spent on something else.`
          : `تقارير الحملات محسوب فيها ${money(reported)} إعلانات الشهر ده. سجّل المصروف ده بس لو اتصرف على حاجة غيرها.`,
        action: en ? 'Yes, save it too' : 'أيوه، سجّله كمان',
        safe: true,
      });
      if (!other) return;
    }
    setBusy(true);
    try {
      await onSaveExpense({ title: title.trim(), amount: value, category, dateMillis: Date.now() });
      setTitle('');
      setAmount('');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Sheet title={en ? 'Money' : 'الفلوس والمصاريف'} lang={lang} onClose={onClose}>
      <Segments
        value={tab}
        onChange={setTab}
        options={[
          { id: 'SUMMARY', label: en ? 'Summary' : 'الملخص', testId: 'money-tab-summary' },
          { id: 'PLACES', label: en ? 'Places' : 'الأماكن', testId: 'money-tab-places' },
          { id: 'EXPENSES', label: en ? 'Expenses' : 'المصاريف', testId: 'money-tab-expenses' },
        ]}
      />
      {tab === 'PLACES' && <PlacesList bookings={bookings} nowMillis={nowMillis} money={money} lang={lang} />}
      {tab !== 'PLACES' && (
        <div className="chips-scroll">
          {(['MONTH', 'ALL'] as const).map((id) => (
            <button key={id} type="button" className={`chip${scope === id ? ' active' : ''}`} aria-pressed={scope === id} onClick={() => setScope(id)}>
              {id === 'MONTH' ? (en ? 'By month' : 'شهر بشهر') : en ? 'All time' : 'من الأول'}
            </button>
          ))}
        </div>
      )}
      {tab !== 'PLACES' && scope === 'MONTH' && (
        <div className="row-between">
          <button type="button" className="btn btn-sm btn-icon btn-soft" aria-label={en ? 'Previous month' : 'الشهر اللي فات'} onClick={() => setMonth(shiftPeriod(month, -1))}>
            <Prev size={18} />
          </button>
          <strong style={{ fontSize: 17 }} data-testid="finance-month">
            {new Intl.DateTimeFormat(locale, { month: 'long', year: 'numeric' }).format(new Date(month.year, month.month, 1))}
          </strong>
          <button type="button" className="btn btn-sm btn-icon btn-soft" aria-label={en ? 'Next month' : 'الشهر الجاي'} onClick={() => setMonth(shiftPeriod(month, 1))}>
            <Next size={18} />
          </button>
        </div>
      )}

      {tab === 'SUMMARY' && (
        <>
      <div className="card stack" data-testid="finance-report">
        <div>
          <div className="muted-text">{en ? 'Profit after costs' : 'صافي الربح'}</div>
          <div className="money-headline mono" data-testid="finance-profit" style={{ color: report.netProfit < 0 ? 'var(--crimson)' : undefined }}>
            {money(report.netProfit)}
          </div>
          {isThisMonth && outlook.differencePercent !== null && (
            <strong style={{ fontSize: 14 }}>{comparisonText(outlook.differencePercent, en)}</strong>
          )}
          {isThisMonth && outlook.missingTotal > 0 && (
            <div className="muted-text">
              {en
                ? `Expected at month end: ${money(outlook.expectedProfit)}, after ${money(outlook.missingTotal)} of monthly bills not recorded yet.`
                : `المتوقع لما الشهر يقفل ${money(outlook.expectedProfit)}، بعد ${money(outlook.missingTotal)} مصاريف بتتكرر كل شهر ولسه ما اتسجلتش.`}
            </div>
          )}
          {isThisMonth && outlook.upcomingShoots > 0 && (
            <div className="muted-text">
              {en
                ? `Includes ${outlook.upcomingShoots} shoot(s) still to come this month.`
                : `الربح شامل ${arabicCount(outlook.upcomingShoots, 'تصوير واحد', 'تصويرين', 'تصويرات')} لسه جاي الشهر ده.`}
            </div>
          )}
        </div>
        <div className="facts">
          <div className="fact"><span>{en ? `Orders (${report.bookingsCount})` : `الحجوزات (${report.bookingsCount})`}</span><span className="mono">{money(report.revenue)}</span></div>
          <div className="fact"><span>{en ? 'Photographers' : 'أجور المصورين'}</span><span className="mono">{money(report.crewCosts)}</span></div>
          <div className="fact"><span>{en ? 'Printing' : 'الطباعة'}</span><span className="mono">{money(report.printCosts)}</span></div>
          <div className="fact"><span>{en ? 'Studio expenses' : 'مصاريف الاستوديو'}</span><span className="mono">{money(report.expenses)}</span></div>
        </div>
      </div>
      <div className="card stack">
        <div className="row-between">
          <span>{en ? 'Collected' : 'اتحصّل'} <strong className="mono">{money(report.collected)}</strong></span>
          <span>{en ? 'Left' : 'باقي'} <strong className="mono" style={{ color: report.remaining > 0 ? 'var(--crimson)' : undefined }}>{money(report.remaining)}</strong></span>
        </div>
        <div className="progress-track"><div className="progress-fill" style={{ width: `${report.collectedPercent}%` }} /></div>
      </div>

      {tips.length > 0 && (
        <div className="card stack" data-testid="money-tips">
          <strong>{en ? 'Suggestions from your numbers' : 'اقتراحات من أرقامك'}</strong>
          <Expandable items={tips} first={3} lang={lang}>
            {(tip) => (
              <div key={tip.id} style={{ display: 'flex', gap: 10 }}>
                <span className="tip-dot" style={{ background: tip.tone === 'WARNING' ? 'var(--amber)' : 'var(--emerald)' }} />
                <div style={{ minWidth: 0 }}>
                  <strong style={{ fontSize: 15 }}>{tip.title}</strong>
                  <div className="muted-text">{tip.detail}</div>
                  {tip.action && (
                    <button type="button" className="link-btn" onClick={() => runTip(tip.action!)}>
                      {tipActionLabel(tip.action, en)}
                    </button>
                  )}
                </div>
              </div>
            )}
          </Expandable>
        </div>
      )}

      {late.length > 0 && (
        <div className="card stack" data-testid="late-balances">
          <div>
            <strong>{en ? 'Who still owes after the shoot' : 'مين عليه فلوس بعد التصوير'}</strong>
            <div className="muted-text">
              {money(late.reduce((total, b) => total + calculateFinancials(b).remaining, 0))}
              {en ? ' from every month, oldest first' : ' من كل الشهور، الأقدم الأول'}
            </div>
          </div>
          <Expandable items={late} first={4} lang={lang}>
            {(b) => {
              const days = -daysUntil(b.sessionDateMillis, nowMillis);
              const phone = cleanSinglePhone(b.clientPhone) || b.clientPhone2;
              const message = buildClientMessages(b, profile, lang, nowMillis).find((m) => m.id === 'remaining_balance')!.message;
              return (
                <div key={b.id} className="row-between">
                  <button type="button" className="plain-btn" onClick={() => onOpenBooking(b.id)}>
                    <strong>{b.clientName}</strong>
                    <span className="muted-text">{en ? `Shoot was ${days} day(s) ago` : `التصوير من ${arabicCount(days, 'يوم', 'يومين', 'أيام')}`}</span>
                  </button>
                  <strong className="mono" style={{ flex: 'none' }}>{money(calculateFinancials(b).remaining)}</strong>
                  {phone && (
                    <a
                      className="btn btn-sm btn-icon btn-soft"
                      href={whatsAppUrl(phone, message)}
                      target="_blank"
                      rel="noreferrer"
                      aria-label={en ? `Send ${b.clientName} a WhatsApp reminder` : `ابعت تذكير واتساب لـ ${b.clientName}`}
                    >
                      <MessageCircle size={18} />
                    </a>
                  )}
                </div>
              );
            }}
          </Expandable>
        </div>
      )}

      <div className="card stack">
        <div>
          <strong>{en ? 'Income in the last 6 months' : 'الدخل في آخر 6 شهور'}</strong>
          <div className="muted-text">{en ? 'Tap a month to see its details' : 'دوس على أي شهر تشوف تفاصيله'}</div>
        </div>
        <MonthBars
          months={months}
          selected={period ? period.year * 12 + period.month : null}
          locale={locale}
          onSelect={(index) => {
            setScope('MONTH');
            setMonth({ year: Math.floor(index / 12), month: index % 12 });
          }}
        />
      </div>
        </>
      )}

      {tab === 'EXPENSES' && (
        <>
      {isThisMonth && outlook.missingExpenses.length > 0 && (
        <div className="card stack" data-testid="usual-bills">
          <strong>{en ? 'Monthly bills not recorded yet' : 'بتتكرر كل شهر ولسه ما اتسجلتش'}</strong>
          {outlook.missingExpenses.map((bill) => (
            <div key={bill.title} className="row-between">
              <span>{bill.title} <strong className="mono">{money(bill.amount)}</strong></span>
              <button type="button" className="btn btn-sm btn-soft" onClick={() => recordBill(bill)}>{en ? 'Record' : 'سجّله'}</button>
            </div>
          ))}
        </div>
      )}
      <form className="card stack" onSubmit={addExpense}>
        <strong>{en ? 'Add an expense' : 'ضيف مصروف'}</strong>
        <input className="field-input" value={title} onChange={(e) => setTitle(e.target.value)} placeholder={en ? 'What was it for?' : 'المصروف ده إيه؟ زي إيجار أو معدات'} />
        <div className="two-cols">
          <input className="field-input mono" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} placeholder={en ? 'Amount' : 'المبلغ'} />
          <select className="field-select" value={category} onChange={(e) => setCategory(e.target.value as ExpenseCategory)}>
            {CATEGORIES.map((c) => (
              <option key={c} value={c}>{getExpenseCategoryLabel(c, lang)}</option>
            ))}
          </select>
        </div>
        <button type="submit" className="btn btn-primary" disabled={busy}>
          <Plus size={17} />
          {en ? 'Save the expense' : 'سجّل المصروف'}
        </button>
      </form>

      {shownExpenses.map((exp) => (
        <div key={exp.id} className="card row-between">
          <div style={{ minWidth: 0 }}>
            <strong>{exp.title}</strong>
            <div className="muted-text">
              {getExpenseCategoryLabel(exp.category, lang)}
              {exp.dateMillis > 0 && `${en ? ', ' : '، '}${new Intl.DateTimeFormat(locale, { day: 'numeric', month: 'short' }).format(exp.dateMillis)}`}
            </div>
            {isAdRecord(exp) && <div className="muted-text">{expenseNoteText(exp, lang)}</div>}
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10, flex: 'none' }}>
            <strong className="mono">{money(exp.amount)}</strong>
            <button
              type="button"
              className="btn btn-sm btn-icon btn-soft"
              aria-label={en ? `Delete ${exp.title}` : `امسح ${exp.title}`}
              onClick={async () => {
                const yes = await confirm({
                  title: en ? `Delete "${exp.title}"?` : `تمسح مصروف «${exp.title}»؟`,
                  action: en ? 'Delete the expense' : 'امسح المصروف',
                });
                if (yes) await onDeleteExpense(exp.id);
              }}
            >
              <Trash2 size={16} />
            </button>
          </div>
        </div>
      ))}
        </>
      )}
    </Sheet>
  );
}

function comparisonText(percent: number, en: boolean): string {
  if (percent >= 5) return en ? `Heading ${percent}% above your last 3 months` : `الشهر ده هيقفل أعلى من متوسط آخر 3 شهور بـ ${percent}%`;
  if (percent <= -5) return en ? `Heading ${-percent}% below your last 3 months` : `الشهر ده هيقفل أقل من متوسط آخر 3 شهور بـ ${-percent}%`;
  return en ? "Heading for about your last 3 months' average" : 'الشهر ده هيقفل زي متوسط آخر 3 شهور';
}

function tipActionLabel(action: MoneyTipAction, en: boolean): string {
  if (action.type === 'BOOKING') return en ? 'Open the booking' : 'افتح الحجز';
  if (action.type === 'EXPENSE') return en ? 'Record it now' : 'سجّله دلوقتي';
  return en ? 'See all places' : 'شوف كل الأماكن';
}

/** Booked income per month. Tapping a month shows that month on the page. */
function MonthBars({
  months,
  selected,
  locale,
  onSelect,
}: {
  months: Array<{ month: number; income: number }>;
  selected: number | null;
  locale: string;
  onSelect: (index: number) => void;
}) {
  const top = Math.max(1, ...months.map((m) => m.income));
  return (
    <div className="month-bars">
      {months.map(({ month, income }) => {
        const name = new Intl.DateTimeFormat(locale, { month: 'short' }).format(new Date(Math.floor(month / 12), month % 12, 1));
        const amount = income >= 1000 ? `${(income / 1000).toFixed(income % 1000 === 0 ? 0 : 1)}k` : String(Math.round(income));
        return (
          <button key={month} type="button" aria-pressed={month === selected} aria-label={`${name}: ${amount}`} onClick={() => onSelect(month)}>
            <span className="mono">{income > 0 ? amount : ''}</span>
            <i style={{ height: Math.max(2, (income / top) * 96), opacity: selected === null || month === selected ? 1 : 0.4 }} />
            <span>{name}</span>
          </button>
        );
      })}
    </div>
  );
}

function PlacesList({ bookings, nowMillis, money, lang }: { bookings: Booking[]; nowMillis: number; money: (n: number) => string; lang: AppLanguage }) {
  const en = lang === 'en';
  const [span, setSpan] = useState<'ALL' | 'YEAR'>('ALL');
  const [order, setOrder] = useState<'VISITS' | 'INCOME'>('VISITS');
  const hour = Math.floor(nowMillis / 3_600_000);
  const places = useMemo(() => {
    const now = (hour + 1) * 3_600_000 - 1;
    const list = topPlaces(bookings, now, lang, span === 'YEAR' ? now - 365 * 86_400_000 : 0);
    return order === 'INCOME' ? [...list].sort((a, b) => b.income - a.income) : list;
  }, [bookings, hour, lang, span, order]);
  const sizeOf = (p: { visits: number; income: number }) => (order === 'INCOME' ? p.income : p.visits);
  const top = Math.max(1, places.length > 0 ? sizeOf(places[0]) : 1);
  const visits = places.reduce((total, p) => total + p.visits, 0);
  const chip = (active: boolean, label: string, onClick: () => void) => (
    <button key={label} type="button" className={`chip${active ? ' active' : ''}`} aria-pressed={active} onClick={onClick}>{label}</button>
  );
  return (
    <>
      <div className="chips-scroll">
        {chip(span === 'ALL', en ? 'All time' : 'من أول ما بدأت', () => setSpan('ALL'))}
        {chip(span === 'YEAR', en ? 'Last 12 months' : 'آخر 12 شهر', () => setSpan('YEAR'))}
      </div>
      {places.length === 0 ? (
        <div className="card muted-text">
          {en
            ? "No places yet. Write the shoot's place on the booking; it shows here once the shoot's time has passed."
            : 'لسه مفيش أماكن هنا. اكتب مكان التصوير في الحجز، وأول ما ميعاده يعدي هيظهر في القايمة.'}
        </div>
      ) : (
        <div className="card stack" style={{ gap: 14 }} data-testid="top-places">
          <div>
            <strong>{en ? 'Places you shoot at most' : 'أكتر الأماكن اللي صورت فيها'}</strong>
            <div className="muted-text">
              {en
                ? `${places.length} place(s) over ${visits} shoot(s)`
                : `${arabicCount(places.length, 'مكان واحد', 'مكانين', 'أماكن')} في ${arabicCount(visits, 'تصوير واحد', 'تصويرين', 'تصويرات')}`}
            </div>
          </div>
          <div className="row-wrap">
            {chip(order === 'VISITS', en ? 'Most visited' : 'الأكتر زيارة', () => setOrder('VISITS'))}
            {chip(order === 'INCOME', en ? 'Most income' : 'الأكتر دخل', () => setOrder('INCOME'))}
          </div>
          <Expandable items={places} first={8} lang={lang}>
            {(p) => {
              const last = new Intl.DateTimeFormat(en ? 'en-GB' : 'ar-EG-u-nu-latn', { day: 'numeric', month: 'short', year: 'numeric' }).format(p.lastVisitMillis);
              const time = `${Math.floor(p.averageMinutes / 60)}:${String(p.averageMinutes % 60).padStart(2, '0')}`;
              const facts = [
                order === 'INCOME' ? visitsText(p.visits, lang) : money(p.income),
                p.visits > 1 && (en ? `${money(p.income / p.visits)} per booking` : `متوسط الحجز ${money(p.income / p.visits)}`),
                p.averageMinutes > 0 && (en ? `${time} h on average` : `متوسط الوقت ${time} ساعة`),
                en ? `last on ${last}` : `آخر مرة ${last}`,
              ].filter(Boolean);
              return (
                <div key={p.key} className="row-between">
                  <div className="stack" style={{ gap: 5, flex: 1, minWidth: 0 }}>
                    <div className="row-between">
                      <strong style={{ overflowWrap: 'anywhere' }}>{p.name}</strong>
                      <strong style={{ flex: 'none' }}>{order === 'INCOME' ? money(p.income) : visitsText(p.visits, lang)}</strong>
                    </div>
                    <div className="progress-track">
                      <div className="progress-fill" style={{ width: `${Math.max(2, (sizeOf(p) / top) * 100)}%`, background: 'var(--accent)' }} />
                    </div>
                    <div className="muted-text">{facts.join(en ? ', ' : '، ')}</div>
                  </div>
                  <a
                    className="btn btn-sm btn-icon btn-soft"
                    href={mapsLink({ venueLat: null, venueLng: null, location: p.mapQuery })}
                    target="_blank"
                    rel="noreferrer"
                    aria-label={en ? `Open ${p.name} on the map` : `افتح ${p.name} على الخريطة`}
                  >
                    <MapPin size={18} />
                  </a>
                </div>
              );
            }}
          </Expandable>
        </div>
      )}
    </>
  );
}
