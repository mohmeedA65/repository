import { Sparkles } from 'lucide-react';
import { useState } from 'react';
import { readOrderText, type OrderTextMemory, type OrderTextResult, type OrderTextWarning } from '../lib/orderText';
import { formatMoney } from '../lib/studioLogic';
import type { AppLanguage, PaymentMethod } from '../types/studio';
import { FormSection } from './FormParts';

const WARNINGS: Record<OrderTextWarning, [ar: string, en: string]> = {
  NO_NAME: ['الاسم مش موجود، اكتبه تحت.', 'No name found. Type it below.'],
  NO_PHONE: ['مفيش رقم تليفون صحيح.', 'No valid phone number.'],
  BAD_PHONE: ['فيه رقم ناقص أو زايد، اتساب في الملاحظات.', 'A number has missing or extra digits. It was left in the notes.'],
  NO_DATE: ['مفيش تاريخ واضح، اختاره تحت.', 'No clear date. Pick it below.'],
  BAD_DATE: ['فيه تاريخ مش موجود في التقويم.', 'One date does not exist in the calendar.'],
  PAST_DATE: ['التاريخ ده عدّى.', 'This date has passed.'],
  YEAR_GUESSED: ['السنة مش مكتوبة، اتحسبت أقرب مرة جاية.', 'No year was written, so the next one coming was used.'],
  DAY_GUESSED: ['اليوم اتحسب من كلام زي «بكره» أو «الجمعة الجاية»، راجع التاريخ.', 'The day was worked out from words like "tomorrow". Check the date.'],
  WEEKDAY_MISMATCH: ['اليوم المكتوب مش ماشي مع التاريخ.', 'The weekday does not fit the date.'],
  SECOND_DATE: ['فيه تاريخين: الأول اتاخد، والتاني في الملاحظات.', 'There are two dates: the first was used, the other is in the notes.'],
  TIME_UNCLEAR: ['الوقت مش واضح صباحًا ولا مساءً، اختاره تحت.', 'The time could be morning or evening. Pick it below.'],
  SEVERAL_PACKAGES: ['فيه أكتر من باقة بالاسم ده، اختار الصح تحت.', 'Several packages fit this name. Pick the right one below.'],
  MONEY_GUESSED: ['المبالغ مش مكتوب جنبها كلها هي إيه، فراجع السعر والعربون.', 'Not every amount says what it is. Check the price and the deposit.'],
  MONEY_MISMATCH: ['السعر مش بيساوي العربون + المتبقي، راجع المبالغ.', 'The price is not the deposit plus the remaining. Check the amounts.'],
  MONEY_UNCLEAR: ['فيه مبلغ زيادة مش واضح هو إيه، اتساب في الملاحظات.', 'One more amount is not clear. It was left in the notes.'],
};

export const PAYMENT_METHODS: Record<PaymentMethod, [ar: string, en: string]> = {
  CASH: ['نقدي', 'Cash'],
  INSTAPAY: ['إنستاباي', 'InstaPay'],
  VODAFONE_CASH: ['فودافون كاش', 'Vodafone Cash'],
  BANK_TRANSFER: ['تحويل بنكي', 'Bank transfer'],
  CARD: ['كارت', 'Card'],
};

/** Write or paste a client's details in any order; onSorted puts them in the form's fields. */
export function OrderTextCard({
  memory,
  currency,
  lang,
  onSorted,
}: {
  /** Asked for only when the button is pressed: it goes through every earlier order. */
  memory: () => OrderTextMemory;
  currency: string;
  lang: AppLanguage;
  onSorted: (read: OrderTextResult) => void;
}) {
  const en = lang === 'en';
  const [text, setText] = useState('');
  const [read, setRead] = useState<OrderTextResult | null>(null);

  const sort = () => {
    const result = readOrderText(text, memory());
    setRead(result);
    onSorted(result);
  };

  const locale = en ? 'en-US' : 'ar-EG-u-nu-latn';
  const at = new Date(read?.date?.year ?? 2000, (read?.date?.month ?? 1) - 1, read?.date?.day ?? 1, read?.time?.hour ?? 12, read?.time?.minute ?? 0);
  const rows: [string, string][] = !read
    ? []
    : (
        [
          [en ? 'Name' : 'الاسم', read.clientName],
          // Kept left to right, so two numbers never swap places on an Arabic screen.
          [en ? 'Numbers' : 'الأرقام', read.phones.map((p) => `\u2066${p}\u2069`).join('\n')],
          // The weekday and the month's name, so a day and month read the wrong way round are easy to see.
          [
            en ? 'Date' : 'التاريخ',
            read.date ? at.toLocaleDateString(locale, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' }) : '',
          ],
          [en ? 'Time' : 'الوقت', read.time ? at.toLocaleTimeString(locale, { hour: 'numeric', minute: '2-digit' }) : ''],
          [en ? 'Package' : 'الباقة', read.packageName],
          [en ? 'Occasion' : 'المناسبة', read.occasion],
          [en ? 'Place' : 'المكان', read.location],
          [en ? 'Payment' : 'طريقة الدفع', read.payment ? PAYMENT_METHODS[read.payment][en ? 1 : 0] : ''],
          [en ? 'In the notes' : 'في الملاحظات', read.notes.join('\n')],
        ] as [string, string][]
      ).filter(([, value]) => value);

  const amounts = read
    ? ([
        [en ? 'Price' : 'السعر', read.total],
        [en ? 'Deposit' : 'العربون', read.deposit],
        [en ? 'Remaining' : 'المتبقي', read.remaining],
      ] as [string, number | null][])
    : [];
  const hasAmounts = amounts.some(([, amount]) => amount !== null);
  const found = rows.length > 0 || hasAmounts;

  return (
    <FormSection
      title={en ? 'Write it all at once' : 'اكتب البيانات مرة واحدة'}
      subtitle={en ? 'In any order, and the app puts each detail in its field' : 'بأي ترتيب، والتطبيق يوزّعها في الخانات'}
      icon={Sparkles}
    >
      <div className="form-pad">
        <textarea
          id="ed-text"
          className="field-textarea"
          aria-label={en ? 'The client\'s details' : 'بيانات العميل'}
          rows={3}
          dir="auto"
          value={text}
          onChange={(e) => setText(e.target.value.slice(0, 4000))}
          placeholder={
            en
              ? 'Example: deposit 1000 Sara Ahmed 5000 Baron Palace wedding 15/2 5 pm 010...'
              : 'مثال: ديبوزيت 1000 سارة أحمد 5000 قصر البارون زفاف 15/2 الساعة 5 م 010...'
          }
        />
        <button type="button" className="btn btn-primary" disabled={!text.trim()} onClick={sort}>
          <span>{en ? 'Sort the details' : 'رتّب البيانات'}</span>
        </button>
        {read && (
          <div className="stack" style={{ gap: 8 }} role="status">
            <strong style={{ fontSize: 13.5 }}>
              {!found
                ? en ? 'No details were found in this text.' : 'مفيش بيانات اتعرفت في الكلام ده.'
                : en ? 'Placed in the fields below. Check them before saving:' : 'اتوزعت في الخانات تحت، راجعها قبل الحفظ:'}
            </strong>
            {hasAmounts && (
              <div className="bar-amounts sorted-amounts">
                {amounts.map(([name, amount]) => (
                  <div key={name}>
                    <span>{name}</span>
                    <strong className="mono">{amount === null ? '—' : formatMoney(amount, currency, lang)}</strong>
                  </div>
                ))}
              </div>
            )}
            {rows.map(([name, value]) => (
              <div key={name} style={{ display: 'grid', gridTemplateColumns: '88px minmax(0, 1fr)', gap: 8, fontSize: 14 }}>
                <span className="muted-text">{name}</span>
                <span style={{ whiteSpace: 'pre-line', overflowWrap: 'anywhere' }}>{value}</span>
              </div>
            ))}
            {found && !read.packageName && (
              <div style={{ color: 'var(--amber)', fontWeight: 700, fontSize: 13 }}>
                {en ? 'No package was written. Pick it or type it below.' : 'الباقة مش مكتوبة، اختارها أو اكتبها تحت.'}
              </div>
            )}
            {found &&
              read.warnings.map((w) => (
                <div key={w} style={{ color: 'var(--amber)', fontWeight: 700, fontSize: 13 }}>{WARNINGS[w][en ? 1 : 0]}</div>
              ))}
          </div>
        )}
      </div>
    </FormSection>
  );
}
