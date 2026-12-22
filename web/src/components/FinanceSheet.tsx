import { ChevronLeft, ChevronRight, Plus, Trash2 } from 'lucide-react';
import { useMemo, useState } from 'react';
import { financeReport, isInPeriod, periodOf, shiftPeriod } from '../lib/finance';
import { formatMoney, getExpenseCategoryLabel, normalizeToLatin, parseNumberOrZero } from '../lib/studioLogic';
import type { AppLanguage, Booking, ExpenseCategory, StudioExpense } from '../types/studio';
import { Segments, Sheet, useConfirm } from './ui';

const CATEGORIES: ExpenseCategory[] = ['RENT', 'EQUIPMENT', 'ADS', 'PRINTING', 'TRANSPORT', 'OTHER'];

/** Income, costs and profit for one month or for all time, and the studio's expenses. */
export function FinanceSheet({
  bookings,
  expenses,
  currency,
  nowMillis,
  lang,
  onSaveExpense,
  onDeleteExpense,
  onToast,
  onClose,
}: {
  bookings: Booking[];
  expenses: StudioExpense[];
  currency: string;
  nowMillis: number;
  lang: AppLanguage;
  onSaveExpense: (exp: Partial<StudioExpense>) => Promise<void>;
  onDeleteExpense: (id: string) => Promise<void>;
  onToast: (msg: string, tone?: 'info' | 'error') => void;
  onClose: () => void;
}) {
  const en = lang === 'en';
  const confirm = useConfirm();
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

  const addExpense = async (e: React.FormEvent) => {
    e.preventDefault();
    const value = parseNumberOrZero(normalizeToLatin(amount));
    if (!title.trim() || value <= 0) {
      onToast(en ? 'Write what it was for and the amount' : 'اكتب المصروف ده إيه ومبلغه', 'error');
      return;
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
        value={scope}
        onChange={setScope}
        options={[
          { id: 'MONTH', label: en ? 'By month' : 'شهر بشهر' },
          { id: 'ALL', label: en ? 'All time' : 'من الأول' },
        ]}
      />
      {scope === 'MONTH' && (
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

      <div className="card stack" data-testid="finance-report">
        <div>
          <div className="muted-text">{en ? 'Profit after costs' : 'صافي الربح'}</div>
          <div className="money-headline mono" data-testid="finance-profit" style={{ color: report.netProfit < 0 ? 'var(--crimson)' : undefined }}>
            {money(report.netProfit)}
          </div>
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
    </Sheet>
  );
}
