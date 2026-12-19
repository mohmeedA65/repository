import { CalendarDays, Copy, LogOut, MapPin, Phone, Receipt, Share2 } from 'lucide-react';
import { useMemo, useState } from 'react';
import { crewStatusLabel } from '../lib/crew';
import { daysUntil, summarizePhotographerOrders } from '../lib/photographerOrders';
import { formatMoney } from '../lib/studioLogic';
import { MonthCalendar } from './MonthCalendar';
import type { AppThemeMode, CrewAssignment, CrewAssignmentStatus } from '../types/studio';

type Lang = 'ar' | 'en';
const t = (lang: Lang, ar: string, en: string) => (lang === 'en' ? en : ar);

function pillClass(status: CrewAssignmentStatus): string {
  if (status === 'DONE') return 'pill pill-emerald';
  if (status === 'ACCEPTED') return 'pill pill-accent';
  return 'pill pill-amber';
}

function dateText(millis: number, lang: Lang, withTime: boolean): string {
  if (!millis) return t(lang, 'لسه الميعاد ما اتحددش', 'Date not set yet');
  return new Intl.DateTimeFormat(lang === 'en' ? 'en-GB' : 'ar-EG', {
    weekday: 'short',
    day: 'numeric',
    month: 'long',
    ...(withTime ? { hour: '2-digit', minute: '2-digit' } : {}),
  }).format(new Date(millis));
}

function dayLabel(millis: number, now: number, lang: Lang): string {
  if (!millis) return '';
  const days = daysUntil(millis, now);
  if (days === 0) return t(lang, 'النهارده', 'Today');
  if (days === 1) return t(lang, 'بكرة', 'Tomorrow');
  if (days >= 2 && days <= 10) return t(lang, `بعد ${days} أيام`, `In ${days} days`);
  return '';
}

function mapsUrl(a: CrewAssignment): string | null {
  const q = a.venueLat != null && a.venueLng != null ? `${a.venueLat},${a.venueLng}` : a.location.trim();
  return q ? `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(q)}` : null;
}

export interface NotLinkedInfo {
  email: string;
}

/**
 * The photographer's own app: only the orders the admin sent them, what is still owed to them,
 * and what is coming up next. No studio prices, no other bookings, no admin tools.
 */
export function PhotographerHome({
  displayName,
  studioName,
  assignments,
  currency,
  nowMillis,
  lang,
  notLinked,
  onOpenOrder,
  onMark,
  onRecordCollection,
  onShareReceipt,
  onToast,
}: {
  displayName: string;
  studioName: string;
  assignments: CrewAssignment[];
  currency: string;
  nowMillis: number;
  lang: Lang;
  notLinked?: NotLinkedInfo | null;
  onOpenOrder: (bookingId: string) => void;
  onMark: (assignment: CrewAssignment, status: CrewAssignmentStatus) => Promise<void>;
  onRecordCollection: (assignment: CrewAssignment, amount: number) => Promise<void>;
  onShareReceipt?: (assignment: CrewAssignment) => Promise<void>;
  onToast: (message: string, tone?: 'info' | 'error') => void;
}) {
  const summary = useMemo(
    () => summarizePhotographerOrders(assignments, nowMillis),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [assignments, Math.floor(nowMillis / 60_000)]
  );
  const [busyId, setBusyId] = useState<string | null>(null);
  const [showAllPast, setShowAllPast] = useState(false);
  const money = (n: number) => formatMoney(n, currency, lang);

  const mark = async (a: CrewAssignment, status: CrewAssignmentStatus) => {
    setBusyId(a.id);
    try {
      await onMark(a, status);
    } catch (err: unknown) {
      onToast((err as { message?: string })?.message || t(lang, 'تعذر الحفظ', 'Could not save'), 'error');
    } finally {
      setBusyId(null);
    }
  };

  const collect = async (a: CrewAssignment, amount: number) => {
    try {
      await onRecordCollection(a, amount);
      onToast(
        amount > 0
          ? t(lang, 'اتسجل إنك استلمت الفلوس من العميل ✓ سلّمها للأدمن', 'Recorded ✓ hand it to the admin')
          : t(lang, 'اتلغى تسجيل التحصيل', 'Collection cleared')
      );
    } catch (err: unknown) {
      onToast((err as { message?: string })?.message || t(lang, 'تعذر الحفظ', 'Could not save'), 'error');
    }
  };

  const orderCard = (a: CrewAssignment, highlighted: boolean) => {
    const maps = mapsUrl(a);
    const phones = [a.clientPhone, a.clientPhone2].map((p) => p.trim()).filter(Boolean);
    const rel = dayLabel(a.sessionDateMillis, nowMillis, lang);
    const kind = [a.occasionType, a.packageName].filter(Boolean).filter((v, i, arr) => arr.indexOf(v) === i).join(' • ');
    const remaining = Math.max(0, a.orderTotal - a.orderPaid);
    const d = a.sessionDateMillis ? new Date(a.sessionDateMillis) : null;
    const locale = lang === 'en' ? 'en-GB' : 'ar-EG';
    return (
      <div
        key={a.id}
        className={`card card-press order-card${highlighted ? ' order-card-next' : ''}`}
        data-testid={`photographer-order-${a.bookingId}`}
        onClick={() => onOpenOrder(a.bookingId)}
      >
        <div className="order-card-head">
          <div className="order-date-badge">
            {d ? (
              <>
                <span className="order-date-day">{new Intl.DateTimeFormat(locale, { day: 'numeric' }).format(d)}</span>
                <span className="order-date-month">{new Intl.DateTimeFormat(locale, { month: 'short' }).format(d)}</span>
              </>
            ) : (
              <span className="order-date-month">{t(lang, 'بدون ميعاد', 'No date')}</span>
            )}
          </div>
          <div style={{ minWidth: 0, flex: 1 }}>
            <div className="order-client">{a.clientName || t(lang, 'عميل', 'Client')}</div>
            {kind && <div className="muted-text" style={{ fontSize: 13 }}>{kind}</div>}
            {a.receiptNumber && <div className="mono muted-text" style={{ fontSize: 11.5 }}>#{a.receiptNumber}</div>}
          </div>
          {rel ? (
            <span className="pill pill-accent">{rel}</span>
          ) : a.status === 'DONE' ? (
            <span className={pillClass(a.status)}>{crewStatusLabel(a.status, lang)}</span>
          ) : null}
        </div>

        <div className="order-info">
          <div className="order-info-row">
            <CalendarDays size={16} />
            <span>{dateText(a.sessionDateMillis, lang, a.hasExplicitTime)}</span>
          </div>
          {a.location && (
            <div className="order-info-row">
              <MapPin size={16} />
              <span>{a.location}</span>
            </div>
          )}
          {phones.map((p) => (
            <div className="order-info-row" key={p}>
              <Phone size={16} />
              <a className="mono" href={`tel:${p.replace(/[^\d+]/g, '')}`} onClick={(e) => e.stopPropagation()} style={{ color: 'inherit' }}>
                {p}
              </a>
            </div>
          ))}
        </div>

        {a.orderTotal > 0 && (
          <div className="order-money" data-testid={`order-money-${a.bookingId}`}>
            <div className="order-money-tile">
              <span>{t(lang, 'حساب الأوردر', 'Order total')}</span>
              <strong className="mono">{money(a.orderTotal)}</strong>
            </div>
            <div className="order-money-tile">
              <span>{t(lang, 'اتدفع', 'Paid')}</span>
              <strong className="mono">{money(a.orderPaid)}</strong>
            </div>
            <div className={`order-money-tile ${remaining > 0 ? 'order-money-due' : 'order-money-clear'}`}>
              <span>{t(lang, 'الباقي', 'Still owed')}</span>
              <strong className="mono">{remaining > 0 ? money(remaining) : t(lang, 'خالص ✓', 'Paid ✓')}</strong>
            </div>
          </div>
        )}

        <div className="order-fee-row">
          <span>{t(lang, 'أجرك', 'Your fee')}</span>
          <strong className="mono" data-testid="photographer-order-fee">{money(a.fee)}</strong>
          <span className={a.feePaid ? 'order-fee-paid' : 'order-fee-owed'}>
            {a.feePaid ? t(lang, 'اتقبض ✓', 'paid ✓') : t(lang, 'لسه ما اتقبضش', 'not paid yet')}
          </span>
        </div>

        {(a.crewNote || a.clientNotes) && (
          <div className="order-notes">
            {a.crewNote && (
              <div>
                <strong>{t(lang, 'المطلوب منك: ', 'What to do: ')}</strong>
                {a.crewNote}
              </div>
            )}
            {a.clientNotes && (
              <div>
                <strong>{t(lang, 'ملاحظات: ', 'Notes: ')}</strong>
                {a.clientNotes}
              </div>
            )}
          </div>
        )}

        <ClientCollection a={a} lang={lang} money={money} onSave={(amount) => collect(a, amount)} />

        <div className="order-actions" onClick={(e) => e.stopPropagation()}>
          {phones[0] && (
            <a className="btn btn-outline btn-sm" href={`tel:${phones[0].replace(/[^\d+]/g, '')}`}>
              <Phone size={15} /> {t(lang, 'اتصال', 'Call')}
            </a>
          )}
          {maps && (
            <a className="btn btn-outline btn-sm" href={maps} target="_blank" rel="noreferrer">
              <MapPin size={15} /> {t(lang, 'الخريطة', 'Map')}
            </a>
          )}
          {onShareReceipt && (
            <button
              type="button"
              className="btn btn-outline btn-sm"
              disabled={busyId === `receipt-${a.id}`}
              data-testid={`photographer-receipt-${a.bookingId}`}
              onClick={async () => {
                setBusyId(`receipt-${a.id}`);
                try {
                  await onShareReceipt(a);
                } finally {
                  setBusyId(null);
                }
              }}
            >
              <Receipt size={15} /> {t(lang, 'الإيصال', 'Receipt')}
            </button>
          )}
        </div>
        {a.status !== 'DONE' && (
          <button
            type="button"
            className="btn btn-primary"
            disabled={busyId === a.id}
            data-testid="photographer-mark-done"
            onClick={(e) => {
              e.stopPropagation();
              void mark(a, 'DONE');
            }}
          >
            {t(lang, 'خلصت التصوير', 'I finished the shoot')}
          </button>
        )}
      </div>
    );
  };

  const [next, ...later] = summary.upcoming;
  const past = showAllPast ? summary.past : summary.past.slice(0, 5);

  return (
    <div className="screen-body" data-testid="photographer-home">
      <div className="hero-card">
        <div style={{ fontSize: 22, fontWeight: 800 }}>{t(lang, `أهلاً، ${displayName}`, `Hi, ${displayName}`)}</div>
        <div style={{ color: 'var(--hero-accent)', fontWeight: 700, marginTop: 4 }}>{studioName}</div>
        <span className="pill" style={{ marginTop: 10, background: 'rgba(255,255,255,0.14)', color: '#fff' }}>
          {t(lang, 'حساب مصور', 'Photographer account')}
        </span>
      </div>

      {notLinked && <NotLinkedCard email={notLinked.email} displayName={displayName} lang={lang} onToast={onToast} />}

      <div className="card" data-testid="photographer-summary" style={{ display: 'flex', flexDirection: 'column', gap: 8, borderColor: 'var(--accent)' }}>
        <div className="muted-text">{t(lang, 'المتبقي ليك', 'Still owed to you')}</div>
        <div className="mono" data-testid="photographer-owed" style={{ fontSize: 28, fontWeight: 800, color: 'var(--accent)' }}>
          {money(summary.owed)}
        </div>
        <div style={{ display: 'flex', gap: 12 }}>
          <div style={{ flex: 1 }}>
            <div className="muted-text" style={{ fontSize: 12 }}>{t(lang, 'اتقبض', 'Paid')}</div>
            <strong className="mono">{money(summary.paid)}</strong>
          </div>
          <div style={{ flex: 1 }}>
            <div className="muted-text" style={{ fontSize: 12 }}>{t(lang, 'أوردرات جاية', 'Coming up')}</div>
            <strong className="mono">{summary.upcoming.length}</strong>
          </div>
        </div>
        {summary.cashHeld > 0 && (
          <strong data-testid="photographer-cash-held">
            {t(lang, `معاك للأدمن ${money(summary.cashHeld)} من العملاء`, `Holding ${money(summary.cashHeld)} from clients for the admin`)}
          </strong>
        )}
      </div>

      {next && (
        <>
          <h3 style={{ margin: '4px 0 0', fontSize: 16 }}>{t(lang, 'الأوردر الجاي', 'Next order')}</h3>
          {orderCard(next, true)}
        </>
      )}
      {later.length > 0 && (
        <>
          <h3 style={{ margin: '4px 0 0', fontSize: 16 }}>
            {t(lang, `الأوردرات القادمة (${later.length})`, `Coming up (${later.length})`)}
          </h3>
          {later.map((a) => orderCard(a, false))}
        </>
      )}
      {!next && !notLinked && (
        <div className="card" style={{ textAlign: 'center' }}>
          <strong>{t(lang, 'مفيش أوردرات جاية دلوقتي', 'No upcoming orders right now')}</strong>
          <div className="muted-text" style={{ marginTop: 4 }}>
            {t(lang, 'أول ما الأدمن يبعتلك أوردر هيظهر هنا على طول.', 'As soon as the admin sends you an order it shows up here.')}
          </div>
        </div>
      )}
      {summary.past.length > 0 && (
        <>
          <h3 style={{ margin: '4px 0 0', fontSize: 16 }}>
            {t(lang, `أوردرات سابقة (${summary.past.length})`, `Past orders (${summary.past.length})`)}
          </h3>
          {past.map((a) => (
            <div key={a.id} className="card card-press" style={{ cursor: 'pointer', display: 'flex', flexDirection: 'column', gap: 8 }} onClick={() => onOpenOrder(a.bookingId)}>
            <div className="row-between">
              <div style={{ minWidth: 0 }}>
                <strong>{a.clientName || t(lang, 'عميل', 'Client')}</strong>
                <div className="muted-text" style={{ fontSize: 12, color: a.bookingStatus === 'CANCELLED' ? 'var(--crimson)' : undefined }}>
                  {a.bookingStatus === 'CANCELLED' ? t(lang, 'اتلغى', 'Cancelled') : dateText(a.sessionDateMillis, lang, false)}
                </div>
              </div>
              <div style={{ textAlign: 'end' }}>
                <strong className="mono">{money(a.fee)}</strong>
                <div style={{ fontSize: 12, fontWeight: 700, color: a.feePaid ? 'var(--emerald)' : 'var(--accent)' }}>
                  {a.feePaid ? t(lang, 'اتقبض ✓', 'Paid ✓') : t(lang, 'لسه ليك', 'Owed')}
                </div>
              </div>
            </div>
            {!a.cashHandedOver && (
              <ClientCollection a={a} lang={lang} money={money} onSave={(amount) => collect(a, amount)} />
            )}
            </div>
          ))}
          {summary.past.length > 5 && (
            <button type="button" className="btn btn-outline btn-sm" onClick={() => setShowAllPast((v) => !v)}>
              {showAllPast ? t(lang, 'عرض أقل', 'Show less') : t(lang, 'عرض الكل', 'Show all')}
            </button>
          )}
        </>
      )}
    </div>
  );
}

function NotLinkedCard({
  email,
  displayName,
  lang,
  onToast,
}: {
  email: string;
  displayName: string;
  lang: Lang;
  onToast: (message: string, tone?: 'info' | 'error') => void;
}) {
  const message = t(
    lang,
    `أنا ${displayName}، ضيفني على فريق الاستوديو في التطبيق بالإيميل ده:\n${email}`,
    `This is ${displayName}. Please add me to the studio team in the app with this email:\n${email}`
  );
  const share = async () => {
    try {
      if (navigator.share) {
        await navigator.share({ text: message });
        return;
      }
    } catch {
      return; // the person closed the share sheet
    }
    window.open(`https://wa.me/?text=${encodeURIComponent(message)}`, '_blank');
  };
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(email);
      onToast(t(lang, 'اتنسخ الإيميل ✓', 'Email copied ✓'));
    } catch {
      onToast(email);
    }
  };
  return (
    <div className="card" data-testid="photographer-not-linked" style={{ display: 'flex', flexDirection: 'column', gap: 10, borderColor: 'var(--accent)' }}>
      <strong style={{ fontSize: 16 }}>{t(lang, 'لسه ما اتضافتش لفريق الاستوديو', 'You are not on the studio team yet')}</strong>
      <div className="muted-text">
        {t(
          lang,
          'ابعت الإيميل ده لصاحب الاستوديو علشان يضيفك. أول ما يضيفك هتظهرلك رسالة توافق عليها، وبعدها أوردراتك والمتبقي ليك هيظهروا هنا.',
          'Send this email to the studio owner so they can add you. Once they do, accept the invitation and your orders and earnings show up here.'
        )}
      </div>
      <div className="mono" style={{ padding: 10, borderRadius: 12, background: 'var(--accent-soft)', color: 'var(--on-accent-soft)', fontWeight: 700, direction: 'ltr', textAlign: 'start' }}>
        {email}
      </div>
      <div style={{ display: 'flex', gap: 8 }}>
        <button type="button" className="btn btn-primary" style={{ flex: 1 }} onClick={() => void share()}>
          <Share2 size={15} /> {t(lang, 'ابعته للأدمن', 'Send to admin')}
        </button>
        <button type="button" className="btn btn-outline" style={{ flex: 1 }} onClick={() => void copy()}>
          <Copy size={15} /> {t(lang, 'نسخ', 'Copy')}
        </button>
      </div>
    </div>
  );
}

/** A photographer's account tab: who they are, look and language, and sign out. */
export function PhotographerAccount({
  displayName,
  email,
  studioName,
  lang,
  themeMode,
  onToggleLang,
  onChangeThemeMode,
  onSignOut,
}: {
  displayName: string;
  email: string;
  studioName: string;
  lang: Lang;
  themeMode: AppThemeMode;
  onToggleLang: () => void;
  onChangeThemeMode: (mode: AppThemeMode) => void;
  onSignOut: () => void;
}) {
  const modes: Array<{ id: AppThemeMode; ar: string; en: string }> = [
    { id: 'SYSTEM', ar: 'تلقائي', en: 'System' },
    { id: 'DARK', ar: 'داكن', en: 'Dark' },
    { id: 'LIGHT', ar: 'فاتح', en: 'Light' },
  ];
  return (
    <div className="screen-body" data-testid="photographer-account">
      <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
        <strong style={{ fontSize: 18 }}>{displayName}</strong>
        <span className="muted-text" style={{ direction: 'ltr', textAlign: 'start' }}>{email}</span>
        <span style={{ color: 'var(--accent)', fontWeight: 700 }}>{t(lang, `مصور في ${studioName}`, `Photographer at ${studioName}`)}</span>
      </div>
      <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
        <strong>{t(lang, 'الشكل واللغة', 'Look and language')}</strong>
        <div className="row-wrap">
          <button type="button" className="btn btn-outline btn-sm" onClick={onToggleLang}>
            {lang === 'en' ? 'العربية' : 'English'}
          </button>
        </div>
        <div className="row-wrap">
          {modes.map((m) => (
            <button
              key={m.id}
              type="button"
              className={`btn btn-sm ${themeMode === m.id ? 'btn-primary' : 'btn-outline'}`}
              onClick={() => onChangeThemeMode(m.id)}
            >
              {t(lang, m.ar, m.en)}
            </button>
          ))}
        </div>
      </div>
      <button type="button" className="btn btn-outline" data-testid="photographer-sign-out" onClick={onSignOut}>
        <LogOut size={16} /> {t(lang, 'تسجيل الخروج', 'Sign out')}
      </button>
    </div>
  );
}

/** The photographer's calendar tab: which days have one of their orders. */
export function PhotographerCalendar({
  assignments,
  nowMillis,
  lang,
  onOpenOrder,
}: {
  assignments: CrewAssignment[];
  nowMillis: number;
  lang: Lang;
  onOpenOrder: (bookingId: string) => void;
}) {
  return (
    <div className="screen-body" data-testid="photographer-calendar">
      <MonthCalendar
        items={assignments.map((a) => ({
          id: a.bookingId,
          dateMillis: a.sessionDateMillis,
          title: a.clientName || t(lang, 'عميل', 'Client'),
          subtitle: [a.occasionType, a.location].filter(Boolean).join(' • '),
          cancelled: a.bookingStatus === 'CANCELLED',
        }))}
        nowMillis={nowMillis}
        lang={lang}
        onOpen={onOpenOrder}
      />
    </div>
  );
}

/**
 * What to collect from the client for this order, and the button that records what the member
 * took. The admin then marks it received when the cash is handed over.
 */
function ClientCollection({
  a,
  lang,
  money,
  onSave,
}: {
  a: CrewAssignment;
  lang: Lang;
  money: (n: number) => string;
  onSave: (amount: number) => Promise<void>;
}) {
  const [editing, setEditing] = useState(false);
  const [text, setText] = useState('');
  const [saving, setSaving] = useState(false);
  if (a.bookingStatus === 'CANCELLED' || (a.clientDue <= 0 && a.collectedAmount <= 0)) return null;
  const open = () => {
    setText(String(a.collectedAmount > 0 ? a.collectedAmount : a.clientDue));
    setEditing(true);
  };
  const amount = Number(text.replace(/,/g, '').trim());
  const valid = text.trim() !== '' && Number.isFinite(amount) && amount >= 0;
  return (
    <div
      data-testid={`client-collection-${a.bookingId}`}
      onClick={(e) => e.stopPropagation()}
      style={{ background: 'var(--surface-2)', borderRadius: 12, padding: 10, display: 'flex', flexDirection: 'column', gap: 8, color: 'var(--text)' }}
    >
      {editing ? (
        <>
          <strong>{t(lang, 'استلمت كام من العميل؟', 'How much did you collect?')}</strong>
          <input
            className="field-input mono"
            inputMode="decimal"
            data-testid="collection-amount"
            value={text}
            onChange={(e) => setText(e.target.value.replace(/[^\d.,]/g, '').slice(0, 12))}
          />
          <div style={{ display: 'flex', gap: 8 }}>
            <button
              type="button"
              className="btn btn-primary btn-sm"
              style={{ flex: 1 }}
              disabled={!valid || saving}
              data-testid="collection-save"
              onClick={async () => {
                setSaving(true);
                try {
                  await onSave(amount);
                  setEditing(false);
                } finally {
                  setSaving(false);
                }
              }}
            >
              {t(lang, 'حفظ', 'Save')}
            </button>
            <button type="button" className="btn btn-outline btn-sm" style={{ flex: 1 }} onClick={() => setEditing(false)}>
              {t(lang, 'إلغاء', 'Cancel')}
            </button>
          </div>
        </>
      ) : a.cashHandedOver ? (
        <strong>
          {t(lang, `استلمت ${money(a.collectedAmount)} من العميل وسلّمتها للأدمن ✓`, `Collected ${money(a.collectedAmount)} and handed it over ✓`)}
        </strong>
      ) : a.collectedAmount > 0 ? (
        <div className="row-between" style={{ gap: 8 }}>
          <div>
            <strong>{t(lang, `استلمت ${money(a.collectedAmount)} من العميل`, `You collected ${money(a.collectedAmount)}`)}</strong>
            <div className="muted-text" style={{ fontSize: 12 }}>{t(lang, 'سلّمها للأدمن', 'Hand it to the admin')}</div>
          </div>
          <button type="button" className="btn btn-outline btn-sm" data-testid="collection-edit" onClick={open}>
            {t(lang, 'تعديل', 'Edit')}
          </button>
        </div>
      ) : (
        <>
          <div>
            {t(lang, 'مطلوب تحصيله من العميل: ', 'Collect from the client: ')}
            <strong className="mono">{money(a.clientDue)}</strong>
          </div>
          <button type="button" className="btn btn-outline" data-testid="collection-record" onClick={open}>
            {t(lang, 'استلمت الفلوس من العميل', 'I collected the money')}
          </button>
        </>
      )}
    </div>
  );
}
