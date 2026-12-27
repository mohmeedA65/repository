import { useEffect, useState } from 'react';
import { observePaymentEntries } from '../lib/repository';
import { formatMoney, getPaymentMethodLabel } from '../lib/studioLogic';
import type { AppLanguage, Booking, PaymentEntry } from '../types/studio';

const KINDS: Record<PaymentEntry['kind'], [ar: string, en: string]> = {
  OPENING: ['عربون عند الحجز', 'Deposit when booked'],
  PAYMENT: ['دفعة', 'Payment'],
  CREW_CASH: ['كاش حصّله المصور', 'Cash a photographer collected'],
  CORRECTION: ['تعديل باليد', 'Corrected by hand'],
  SHEET: ['تعديل من الشيت', 'Changed in the sheet'],
  IMPORT: ['تعديل من ملف Excel', 'Changed by an Excel file'],
};

/** Every change to the paid amount, who made it and from where. Nothing here can be edited or deleted. */
export function PaymentLedger({ booking, currency, lang }: { booking: Booking; currency: string; lang: AppLanguage }) {
  const en = lang === 'en';
  const [entries, setEntries] = useState<PaymentEntry[]>([]);
  const [showAll, setShowAll] = useState(false);
  useEffect(() => observePaymentEntries(booking.userId, booking.id, setEntries), [booking.userId, booking.id]);
  if (entries.length === 0) return null;
  const money = (value: number) => formatMoney(value, currency, lang);
  const last = entries[0].after;
  return (
    <div data-testid="payment-ledger" style={{ borderTop: '1px solid var(--border)', paddingTop: 8, display: 'flex', flexDirection: 'column', gap: 8 }}>
      <div className="muted-text">{en ? 'Who changed the paid amount, and when' : 'مين غيّر المدفوع وإمتى'}</div>
      {Math.abs(last - booking.depositAmount) >= 0.005 && (
        <div style={{ fontSize: 12.5, color: 'var(--crimson)' }}>
          {en
            ? `The paid amount is now ${money(booking.depositAmount)} but the last change here made it ${money(last)}. An older app version made the difference.`
            : `المدفوع دلوقتي ${money(booking.depositAmount)}، وآخر حركة هنا كانت ${money(last)}. الفرق اتعمل من نسخة قديمة من التطبيق.`}
        </div>
      )}
      {entries.slice(0, showAll ? entries.length : 5).map((e) => (
        <div key={e.id} className="row-between" style={{ fontSize: 12.5, gap: 10 }}>
          <div style={{ minWidth: 0 }}>
            <div style={{ fontWeight: 600 }}>
              {[KINDS[e.kind]?.[en ? 1 : 0], getPaymentMethodLabel(e.method, lang), e.note].filter(Boolean).join('، ')}
            </div>
            <div className="muted-text">
              {[e.byEmail.split('@')[0], e.source === 'ANDROID' ? (en ? 'Android' : 'أندرويد') : en ? 'iPhone' : 'آيفون', e.device]
                .filter(Boolean)
                .join('، ')}
            </div>
            <div className="muted-text">
              {new Intl.DateTimeFormat(en ? 'en-GB' : 'ar-EG-u-nu-latn', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(e.atMillis))}
            </div>
          </div>
          <div style={{ textAlign: 'end', flexShrink: 0 }}>
            <strong className="mono" style={{ color: e.amount < 0 ? 'var(--crimson)' : 'var(--emerald)' }}>
              {e.amount < 0 ? '- ' : '+ '}
              {money(Math.abs(e.amount))}
            </strong>
            <div className="muted-text">{en ? `Now ${money(e.after)}` : `بقى ${money(e.after)}`}</div>
          </div>
        </div>
      ))}
      {!showAll && entries.length > 5 && (
        <button type="button" className="btn btn-sm btn-outline" onClick={() => setShowAll(true)}>
          {en ? `Show all (${entries.length})` : `اعرض الكل (${entries.length})`}
        </button>
      )}
    </div>
  );
}
