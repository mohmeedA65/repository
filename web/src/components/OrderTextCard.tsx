import { Sparkles } from 'lucide-react';
import { useState } from 'react';
import { readOrderText, type OrderTextResult, type OrderTextWarning } from '../lib/orderText';
import type { AppLanguage, StudioPackage } from '../types/studio';

const WARNINGS: Record<OrderTextWarning, [ar: string, en: string]> = {
  NO_NAME: ['الاسم مش موجود، اكتبه تحت.', 'No name found. Type it below.'],
  NO_PHONE: ['مفيش رقم تليفون صحيح.', 'No valid phone number.'],
  BAD_PHONE: ['فيه رقم ناقص أو زايد، اتساب في الملاحظات.', 'A number has missing or extra digits. It was left in the notes.'],
  NO_DATE: ['مفيش تاريخ واضح، اختاره تحت.', 'No clear date. Pick it below.'],
  BAD_DATE: ['فيه تاريخ مش موجود في التقويم.', 'One date does not exist in the calendar.'],
  PAST_DATE: ['التاريخ ده عدّى.', 'This date has passed.'],
  YEAR_GUESSED: ['السنة مش مكتوبة، اتحسبت أقرب مرة جاية.', 'No year was written, so the next one coming was used.'],
  WEEKDAY_MISMATCH: ['اليوم المكتوب مش ماشي مع التاريخ.', 'The weekday does not fit the date.'],
  SECOND_DATE: ['فيه تاريخين: الأول اتاخد، والتاني في الملاحظات.', 'There are two dates: the first was used, the other is in the notes.'],
  TIME_UNCLEAR: ['الوقت مش واضح صباحًا ولا مساءً، اختاره تحت.', 'The time could be morning or evening. Pick it below.'],
  SEVERAL_PACKAGES: ['فيه أكتر من باقة بالاسم ده، اختار الصح تحت.', 'Several packages fit this name. Pick the right one below.'],
};

/** Write or paste a client's details in any order; onSorted puts them in the form's fields. */
export function OrderTextCard({
  packages,
  lang,
  onSorted,
}: {
  packages: StudioPackage[];
  lang: AppLanguage;
  onSorted: (read: OrderTextResult) => void;
}) {
  const en = lang === 'en';
  const [text, setText] = useState('');
  const [read, setRead] = useState<OrderTextResult | null>(null);

  const sort = () => {
    const result = readOrderText(text, packages.map((p) => p.name));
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
          [en ? 'Price' : 'السعر', read.total?.toLocaleString('en-US') ?? ''],
          [en ? 'Deposit' : 'العربون', read.deposit?.toLocaleString('en-US') ?? ''],
          [en ? 'In the notes' : 'في الملاحظات', read.notes.join('\n')],
        ] as [string, string][]
      ).filter(([, value]) => value);

  return (
    <div className="card stack" style={{ gap: 10 }}>
      <label className="field-label" htmlFor="ed-text">{en ? 'Write it all at once' : 'اكتب البيانات مرة واحدة'}</label>
      <textarea
        id="ed-text"
        className="field-textarea"
        rows={5}
        dir="auto"
        value={text}
        onChange={(e) => setText(e.target.value.slice(0, 4000))}
        placeholder={
          en
            ? "Type or paste the client's message in any order: name, numbers, date, place, package..."
            : 'اكتب أو الصق رسالة العميل بأي ترتيب: الاسم، الأرقام، التاريخ، المكان، الباقة...'
        }
      />
      <button type="button" className="btn btn-primary" disabled={!text.trim()} onClick={sort}>
        <Sparkles size={16} />
        <span>{en ? 'Sort the details' : 'رتّب البيانات'}</span>
      </button>
      {read && (
        <div className="stack" style={{ gap: 6 }} role="status">
          <strong style={{ fontSize: 13 }}>
            {rows.length === 0
              ? en ? 'No details were found in this text.' : 'مفيش بيانات اتعرفت في الكلام ده.'
              : en ? 'Placed in the fields below. Check them before saving:' : 'اتوزعت في الخانات تحت، راجعها قبل الحفظ:'}
          </strong>
          {rows.map(([name, value]) => (
            <div key={name} style={{ display: 'grid', gridTemplateColumns: '88px minmax(0, 1fr)', gap: 8, fontSize: 14 }}>
              <span className="muted-text">{name}</span>
              <span style={{ whiteSpace: 'pre-line', overflowWrap: 'anywhere' }}>{value}</span>
            </div>
          ))}
          {rows.length > 0 &&
            read.warnings.map((w) => (
              <div key={w} style={{ color: 'var(--amber)', fontWeight: 700, fontSize: 13 }}>{WARNINGS[w][en ? 1 : 0]}</div>
            ))}
        </div>
      )}
    </div>
  );
}
