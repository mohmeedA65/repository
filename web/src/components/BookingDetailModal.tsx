import { CalendarPlus, CheckCircle2, MapPin, MessageCircle, Navigation, Pencil, Phone, Play, Receipt, Square, Trash2 } from 'lucide-react';
import { useRef, useState } from 'react';
import { usePermissions } from '../lib/roles';
import type { CrewAssignment, CrewAssignmentStatus } from '../types/studio';
import { CrewStatusCard, MyAssignmentCard } from './CrewCards';
import { SaveContactButton } from './SaveContactButton';
import { ClientMessageSheet } from './ClientMessageSheet';
import { DeliveryCard } from './DeliveryCard';
import { PaymentLedger } from './PaymentLedger';
import { newPaymentId } from '../lib/repository';
import { mapsLink } from './HomeTab';
import { Sheet, useConfirm } from './ui';
import { addToPhoneCalendar } from '../lib/calendarFile';
import { shareOrDownloadReceiptPng } from '../lib/receiptCanvas';
import {
  calculateFinancials,
  computeLiveElapsedMillis,
  extractPhones,
  formatElapsedDuration,
  formatMoney,
  getBookingStatusLabel,
  getPaymentMethodLabel,
  normalizeToLatin,
  parseExtras,
  parseNumberOrZero,
  parsePaymentHistory,
  sanitizeMemberKey,
  toWhatsAppDigits,
  type DeliveryStage,
} from '../lib/studioLogic';
import type { AppLanguage, Booking, BookingStatus, PaymentMethod, StudioProfile } from '../types/studio';

interface BookingDetailModalProps {
  booking: Booking;
  profile: StudioProfile;
  localDeviceId: string;
  nowMillis: number;
  lang: AppLanguage;
  onClose: () => void;
  onEdit: (booking: Booking) => void;
  onDelete: (bookingId: string) => Promise<void>;
  onRecordPayment: (bookingId: string, amount: number, method: PaymentMethod, note: string, atMillis: number, paymentId: string) => Promise<void>;
  onChangeStatus: (booking: Booking, nextStatus: BookingStatus) => Promise<void>;
  onToggleCheckIn: (booking: Booking) => Promise<void>;
  onSaveDelivery?: (booking: Booking, stage: DeliveryStage, galleryLink: string) => Promise<void>;
  onToast: (msg: string, tone?: 'info' | 'error') => void;
  /** Team member: their own copy of this order (fee, status). */
  myAssignment?: CrewAssignment | null;
  onMarkMyAssignment?: (status: CrewAssignmentStatus) => Promise<void>;
  /** Admin: every member's copy of this order. */
  crewAssignments?: CrewAssignment[];
  onSetCrewFeePaid?: (assignmentId: string, paid: boolean) => Promise<void>;
  onReceiveCrewCash?: (assignment: CrewAssignment) => Promise<void>;
  onSetCrewFee?: (assignment: CrewAssignment, fee: number) => Promise<void>;
}

export function BookingDetailModal({
  booking,
  profile,
  localDeviceId,
  nowMillis,
  lang,
  onClose,
  onEdit,
  onDelete,
  onRecordPayment,
  onChangeStatus,
  onToggleCheckIn,
  onSaveDelivery,
  onToast,
  myAssignment = null,
  onMarkMyAssignment,
  crewAssignments = [],
  onSetCrewFeePaid,
  onReceiveCrewCash,
  onSetCrewFee,
}: BookingDetailModalProps) {
  const perms = usePermissions();
  const [busy, setBusy] = useState(false);
  const [showMessages, setShowMessages] = useState(false);
  const confirm = useConfirm();
  const [showPaymentBox, setShowPaymentBox] = useState(false);
  const [payAmount, setPayAmount] = useState('');
  const [payMethod, setPayMethod] = useState<PaymentMethod>(booking.paymentMethod);
  const [payNote, setPayNote] = useState('');
  const [sharingReceipt, setSharingReceipt] = useState(false);

  const fin = calculateFinancials(booking);
  const currency = profile.currency || 'ج.م';
  const phones = extractPhones(booking.clientPhone, booking.clientPhone2);
  const waDigits = phones[0] ? toWhatsAppDigits(phones[0]) : '';
  const extras = parseExtras(booking.extrasSummary);
  const payments = parsePaymentHistory(booking.paymentHistory);
  const myKey = sanitizeMemberKey(localDeviceId);
  const mySession = booking.locationSessions?.[myKey];
  const isOnSite = Boolean(mySession?.isOnSite);
  const allLocationSessions = Object.values(booking.locationSessions || {});

  const dateText =
    booking.sessionDateMillis > 0
      ? new Intl.DateTimeFormat(lang === 'en' ? 'en-GB' : 'ar-EG-u-nu-latn', {
          weekday: 'long',
          year: 'numeric',
          month: 'long',
          day: 'numeric',
          ...(booking.hasExplicitTime ? { hour: '2-digit', minute: '2-digit' } : {}),
        }).format(new Date(booking.sessionDateMillis))
      : lang === 'en' ? 'Not set yet' : 'لسه ما اتحددش';

  const payTry = useRef<{ amount: number; at: number; id: string } | null>(null);
  const handlePaymentSubmit = async () => {
    const amt = parseNumberOrZero(normalizeToLatin(payAmount));
    if (amt <= 0) {
      onToast(lang === 'en' ? 'Enter a valid amount > 0' : 'أدخل مبلغاً صحيحاً أكبر من صفر', 'error');
      return;
    }
    // Trying again after a failure is the same payment, not a second one.
    if (payTry.current?.amount !== amt) payTry.current = { amount: amt, at: Date.now(), id: newPaymentId() };
    setBusy(true);
    try {
      await onRecordPayment(booking.id, amt, payMethod, payNote, payTry.current.at, payTry.current.id);
      payTry.current = null;
      setPayAmount('');
      setPayNote('');
      setShowPaymentBox(false);
    } finally {
      setBusy(false);
    }
  };

  const handleShareReceipt = async () => {
    setSharingReceipt(true);
    try {
      const outcome = await shareOrDownloadReceiptPng(booking, profile, lang);
      onToast(
        outcome === 'shared'
          ? lang === 'en'
            ? 'Receipt shared ✓'
            : 'تمت مشاركة الإيصال ✓'
          : lang === 'en'
            ? 'Receipt image downloaded ✓'
            : 'تم حفظ صورة الإيصال ✓'
      );
    } catch (err: unknown) {
      const name = (err as { name?: string })?.name ?? '';
      if (name !== 'AbortError') {
        onToast(lang === 'en' ? 'Could not export receipt' : 'تعذر تصدير صورة الإيصال', 'error');
      }
    } finally {
      setSharingReceipt(false);
    }
  };

  return (
    <Sheet
      title={booking.clientName}
      subtitle={<bdi dir="ltr">#{booking.receiptNumber}</bdi>}
      lang={lang}
      onClose={onClose}
      actions={
        perms.canCreateAndEditBookings && booking.status !== 'COMPLETED' && booking.status !== 'CANCELLED' ? (
          <button type="button" className="btn btn-sm btn-primary" onClick={() => onEdit(booking)}>
            <Pencil size={15} />
            <span>{lang === 'en' ? 'Edit' : 'تعديل'}</span>
          </button>
        ) : undefined
      }
    >
          <div className="quick-actions">
            {phones[0] && (
              <a href={`tel:${phones[0]}`} className="quick-action">
                <Phone size={20} />
                {lang === 'en' ? 'Call' : 'اتصال'}
              </a>
            )}
            {waDigits &&
              (perms.canCreateAndEditBookings ? (
                <button type="button" className="quick-action" data-testid="open-messages" onClick={() => setShowMessages(true)}>
                  <MessageCircle size={20} />
                  {lang === 'en' ? 'WhatsApp' : 'واتساب'}
                </button>
              ) : (
                <a href={`https://wa.me/${waDigits}`} target="_blank" rel="noreferrer" className="quick-action">
                  <MessageCircle size={20} />
                  {lang === 'en' ? 'WhatsApp' : 'واتساب'}
                </a>
              ))}
            {booking.location && (
              <a href={mapsLink(booking)} target="_blank" rel="noreferrer" className="quick-action">
                <Navigation size={20} />
                {lang === 'en' ? 'Map' : 'الخريطة'}
              </a>
            )}
            {booking.sessionDateMillis > 0 && booking.status !== 'CANCELLED' && (
              <button
                type="button"
                className="quick-action"
                data-testid="add-to-calendar"
                onClick={() =>
                  void addToPhoneCalendar({
                    id: booking.id,
                    title: `${lang === 'en' ? 'Shoot' : 'تصوير'}: ${booking.clientName}`,
                    startMillis: booking.sessionDateMillis,
                    hasTime: booking.hasExplicitTime,
                    location: booking.location,
                    notes: [booking.packageName, phones.join(' / ')].filter(Boolean).join('\n'),
                  })
                }
              >
                <CalendarPlus size={20} />
                {lang === 'en' ? 'Calendar' : 'للتقويم'}
              </button>
            )}
          </div>

          {myAssignment && (
            <MyAssignmentCard
              assignment={myAssignment}
              currency={currency}
              lang={lang}
              busy={busy}
              onMark={async (status) => {
                if (!onMarkMyAssignment) return;
                setBusy(true);
                try {
                  await onMarkMyAssignment(status);
                } finally {
                  setBusy(false);
                }
              }}
            />
          )}
          <div className="card stack">
            <div className="facts">
              <div className="fact">
                <span>{lang === 'en' ? 'Status' : 'الحالة'}</span>
                <span>{getBookingStatusLabel(booking.status, lang)}</span>
              </div>
              <div className="fact">
                <span>{lang === 'en' ? 'Date' : 'الميعاد'}</span>
                <span>{dateText}</span>
              </div>
              {booking.location && (
                <div className="fact">
                  <span>{lang === 'en' ? 'Place' : 'المكان'}</span>
                  <span>{booking.location}</span>
                </div>
              )}
              <div className="fact">
                <span>{lang === 'en' ? 'Package' : 'الباقة'}</span>
                <span>{booking.packageName}</span>
              </div>
              {booking.occasionType && (
                <div className="fact">
                  <span>{lang === 'en' ? 'Occasion' : 'المناسبة'}</span>
                  <span>{booking.occasionType}</span>
                </div>
              )}
              {booking.photographerName && (
                <div className="fact">
                  <span>{lang === 'en' ? 'Photographer' : 'المصور'}</span>
                  <span>{booking.photographerName}</span>
                </div>
              )}
              {phones.map((phone, i) => (
                <div className="fact" key={phone}>
                  <span>{lang === 'en' ? `Phone${i > 0 ? ' 2' : ''}` : `موبايل${i > 0 ? ' تاني' : ''}`}</span>
                  <a href={`tel:${phone}`} dir="ltr" style={{ color: 'inherit' }}>{phone}</a>
                </div>
              ))}
              {extras.map((ex, i) => (
                <div className="fact" key={`${ex.label}_${i}`}>
                  <span>{ex.label}</span>
                  <span className="mono">{formatMoney(ex.price, currency, lang)}</span>
                </div>
              ))}
            </div>
            {booking.notes && <div className="order-notes">{booking.notes}</div>}
            {phones.length > 0 && (
              <SaveContactButton
                clientName={booking.clientName}
                sessionDateMillis={booking.sessionDateMillis}
                phone1={booking.clientPhone}
                phone2={booking.clientPhone2}
                occasion={booking.occasionType}
                packageName={booking.packageName}
                location={booking.location}
                lang={lang}
                onToast={onToast}
              />
            )}
          </div>

          {/* Financials + Collect Payment (hidden from photographers) */}
          {perms.canSeeBookingMoney && (
          <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 9 }}>
            <div className="row-between">
              <span className="section-title" style={{ fontSize: 14 }}>
                <span>{lang === 'en' ? 'Payments' : 'الحساب'}</span>
              </span>
              {booking.status !== 'CANCELLED' && (
                <button
                  type="button"
                  className="btn btn-sm btn-primary"
                  onClick={() => {
                    setPayAmount(fin.remaining > 0 ? String(Math.round(fin.remaining * 100) / 100) : '');
                    setShowPaymentBox((v) => !v);
                  }}
                >
                  {lang === 'en' ? 'Add a payment' : 'سجّل دفعة'}
                </button>
              )}
            </div>

            <div className="order-money">
              <div className="order-money-tile">
                <span>{lang === 'en' ? 'Total' : 'الإجمالي'}</span>
                <strong className="mono">{formatMoney(fin.finalTotal, currency, lang)}</strong>
              </div>
              <div className="order-money-tile">
                <span>{lang === 'en' ? 'Paid' : 'اتدفع'}</span>
                <strong className="mono">{formatMoney(fin.depositAmount, currency, lang)}</strong>
              </div>
              <div className={`order-money-tile ${fin.remaining > 0 ? 'order-money-due' : 'order-money-clear'}`}>
                <span>{lang === 'en' ? 'Left' : 'الباقي'}</span>
                <strong className="mono">
                  {fin.remaining > 0 ? formatMoney(fin.remaining, currency, lang) : lang === 'en' ? 'Paid ✓' : 'خالص ✓'}
                </strong>
              </div>
            </div>

            {showPaymentBox && (
              <div
                style={{
                  borderTop: '1px solid var(--border)',
                  paddingTop: 10,
                  marginTop: 4,
                  display: 'flex',
                  flexDirection: 'column',
                  gap: 8,
                }}
              >
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 8 }}>
                  <input
                    type="text"
                    inputMode="decimal"
                    className="field-input"
                    value={payAmount}
                    onChange={(e) => setPayAmount(e.target.value)}
                    placeholder={lang === 'en' ? 'Amount' : 'المبلغ'}
                  />
                  <select
                    className="field-select"
                    value={payMethod}
                    onChange={(e) => setPayMethod(e.target.value as PaymentMethod)}
                  >
                    {(['CASH', 'INSTAPAY', 'VODAFONE_CASH', 'BANK_TRANSFER', 'CARD'] as PaymentMethod[]).map((m) => (
                      <option key={m} value={m}>
                        {getPaymentMethodLabel(m, lang)}
                      </option>
                    ))}
                  </select>
                </div>
                <input
                  type="text"
                  className="field-input"
                  value={payNote}
                  onChange={(e) => setPayNote(e.target.value)}
                  placeholder={lang === 'en' ? 'Note (optional)' : 'ملاحظة الدفعة (اختياري)'}
                />
                <div className="row-between">
                  <button type="button" className="btn btn-sm btn-outline" onClick={() => setShowPaymentBox(false)}>
                    {lang === 'en' ? 'Cancel' : 'إلغاء'}
                  </button>
                  <button type="button" className="btn btn-sm btn-emerald" disabled={busy} onClick={() => void handlePaymentSubmit()}>
                    {lang === 'en' ? 'Save Payment' : 'تأكيد التحصيل'}
                  </button>
                </div>
              </div>
            )}

            {payments.length > 0 && (
              <div style={{ borderTop: '1px solid var(--border)', paddingTop: 8 }}>
                <div className="muted-text" style={{ marginBottom: 4 }}>
                  {lang === 'en' ? 'Payment History' : 'سجل الدفعات'}
                </div>
                {payments.map((p, idx) => (
                  <div key={`${p.dateMillis}_${idx}`} className="row-between" style={{ fontSize: 12.5, padding: '2px 0' }}>
                    <span>
                      {getPaymentMethodLabel(p.method, lang)} {p.note ? `• ${p.note}` : ''}
                    </span>
                    <strong className="mono" style={{ color: 'var(--emerald)' }}>
                      +{formatMoney(p.amount, currency, lang)}
                    </strong>
                  </div>
                ))}
              </div>
            )}
            <PaymentLedger booking={booking} currency={currency} lang={lang} />
          </div>
          )}

          {perms.canCreateAndEditBookings && crewAssignments.length > 0 && (
            <CrewStatusCard
              assignments={crewAssignments}
              currency={currency}
              lang={lang}
              onSetFeePaid={(id, paid) => void onSetCrewFeePaid?.(id, paid)}
              onSetFee={booking.status === 'CANCELLED' ? undefined : onSetCrewFee}
              busy={busy}
              onReceiveCash={
                onReceiveCrewCash
                  ? async (a) => {
                      setBusy(true);
                      try {
                        await onReceiveCrewCash(a);
                      } finally {
                        setBusy(false);
                      }
                    }
                  : undefined
              }
            />
          )}

          {perms.canCreateAndEditBookings && booking.status !== 'CANCELLED' && onSaveDelivery && (
            <DeliveryCard booking={booking} lang={lang} onSave={(stage, link) => onSaveDelivery(booking, stage, link)} />
          )}

          {/* Live Venue Location Check-In & Team Timer */}
          <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div className="row-between">
              <span className="section-title" style={{ fontSize: 14 }}>
                <MapPin size={16} />
                <span>{lang === 'en' ? 'At the venue' : 'الحضور في المكان'}</span>
              </span>
              {booking.status !== 'CANCELLED' && (
                <button
                  type="button"
                  className={`btn btn-sm ${isOnSite ? 'btn-danger' : 'btn-emerald'}`}
                  disabled={busy}
                  onClick={async () => {
                    setBusy(true);
                    try {
                      await onToggleCheckIn(booking);
                    } finally {
                      setBusy(false);
                    }
                  }}
                >
                  {isOnSite ? <Square size={13} /> : <Play size={13} />}
                  <span>
                    {isOnSite
                      ? lang === 'en'
                        ? 'Check Out'
                        : 'تسجيل انصراف'
                      : lang === 'en'
                        ? 'Check In Now'
                        : 'وصلت اللوكيشن'}
                  </span>
                </button>
              )}
            </div>
            {allLocationSessions.length === 0 ? (
              <div className="muted-text">
                {lang === 'en'
                  ? 'Nobody has checked in at the venue yet.'
                  : 'لسه محدش سجّل وصوله للمكان.'}
              </div>
            ) : (
              allLocationSessions.map((sess) => (
                <div key={sess.deviceId} className="row-between" style={{ fontSize: 13 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <span className={`live-dot ${sess.isOnSite ? 'online' : 'offline'}`} />
                    <strong>{sess.memberName || sess.deviceId}</strong>
                  </div>
                  <span className={`pill mono ${sess.isOnSite ? 'pill-emerald' : 'pill-muted'}`}>
                    {sess.isOnSite
                      ? `${lang === 'en' ? 'On-Site' : 'بالموقع'} • ${formatElapsedDuration(computeLiveElapsedMillis(sess, nowMillis), lang)}`
                      : `${lang === 'en' ? 'Worked' : 'المدة'}: ${formatElapsedDuration(computeLiveElapsedMillis(sess, nowMillis), lang)}`}
                  </span>
                </div>
              ))
            )}
          </div>

          {/* Order money for the member it was sent to (read-only) */}
          {!perms.canSeeBookingMoney && myAssignment && myAssignment.orderTotal > 0 && (
            <div className="order-money" data-testid="member-order-money">
              <div className="order-money-tile">
                <span>{lang === 'en' ? 'Order total' : 'حساب الأوردر'}</span>
                <strong className="mono">{formatMoney(myAssignment.orderTotal, currency, lang)}</strong>
              </div>
              <div className="order-money-tile">
                <span>{lang === 'en' ? 'Paid' : 'اتدفع'}</span>
                <strong className="mono">{formatMoney(myAssignment.orderPaid, currency, lang)}</strong>
              </div>
              <div className={`order-money-tile ${fin.remaining > 0 ? 'order-money-due' : 'order-money-clear'}`}>
                <span>{lang === 'en' ? 'Still owed' : 'الباقي'}</span>
                <strong className="mono">
                  {fin.remaining > 0 ? formatMoney(fin.remaining, currency, lang) : lang === 'en' ? 'Paid ✓' : 'خالص ✓'}
                </strong>
              </div>
            </div>
          )}

          {/* Share PNG Receipt */}
          {(perms.canSeeBookingMoney || myAssignment) && (
          <button
            type="button"
            className="btn btn-soft"
            disabled={sharingReceipt}
            onClick={() => void handleShareReceipt()}
          >
            <Receipt size={18} />
            <span>
              {sharingReceipt
                ? lang === 'en'
                  ? 'Preparing Receipt Image...'
                  : 'جاري تجهيز صورة الإيصال...'
                : lang === 'en'
                  ? 'Send the receipt'
                  : 'ابعت الإيصال كصورة'}
            </span>
          </button>
          )}

          {/* Status Transitions */}
          {perms.canCreateAndEditBookings && (
          <div className="row-wrap">
            {booking.status === 'PENDING' && (
              <button
                type="button"
                className="btn btn-sm btn-emerald"
                disabled={busy}
                onClick={async () => {
                  setBusy(true);
                  try {
                    await onChangeStatus(booking, 'CONFIRMED');
                  } finally {
                    setBusy(false);
                  }
                }}
              >
                <CheckCircle2 size={14} />
                <span>{lang === 'en' ? 'Confirm' : 'تأكيد الحجز'}</span>
              </button>
            )}
            {(booking.status === 'PENDING' || booking.status === 'CONFIRMED' || booking.status === 'IN_PROGRESS') && (
              <button
                type="button"
                className="btn btn-sm btn-emerald"
                disabled={busy}
                onClick={async () => {
                  setBusy(true);
                  try {
                    await onChangeStatus(booking, 'COMPLETED');
                  } finally {
                    setBusy(false);
                  }
                }}
              >
                <CheckCircle2 size={14} />
                <span>{lang === 'en' ? 'Mark Completed' : 'إتمام السيشن'}</span>
              </button>
            )}
            {booking.status === 'COMPLETED' && (
              <button
                type="button"
                className="btn btn-sm btn-outline"
                disabled={busy}
                onClick={async () => {
                  setBusy(true);
                  try {
                    await onChangeStatus(booking, 'IN_PROGRESS');
                  } finally {
                    setBusy(false);
                  }
                }}
              >
                {lang === 'en' ? 'Reopen Booking' : 'إعادة فتح الحجز'}
              </button>
            )}
            {booking.status !== 'COMPLETED' && booking.status !== 'CANCELLED' && (
              <button
                type="button"
                className="btn btn-sm btn-danger"
                disabled={busy}
                onClick={async () => {
                  const yes = await confirm({
                    title: lang === 'en' ? `Cancel ${booking.clientName}'s booking?` : `تلغي حجز ${booking.clientName}؟`,
                    message: lang === 'en' ? 'A cancelled booking cannot be opened again.' : 'الحجز الملغي مش بيرجع يتفتح تاني.',
                    action: lang === 'en' ? 'Cancel the booking' : 'الغي الحجز',
                  });
                  if (!yes) return;
                  setBusy(true);
                  try {
                    await onChangeStatus(booking, 'CANCELLED');
                  } finally {
                    setBusy(false);
                  }
                }}
              >
                {lang === 'en' ? 'Cancel Booking' : 'إلغاء الحجز'}
              </button>
            )}
          </div>
          )}

          {perms.canDeleteBookings && (
            <button
              type="button"
              className="btn btn-sm btn-danger"
              disabled={busy}
              onClick={async () => {
                const yes = await confirm({
                  title: lang === 'en' ? `Delete ${booking.clientName}'s booking?` : `تمسح حجز ${booking.clientName}؟`,
                  message:
                    lang === 'en'
                      ? 'It is removed from every phone, with its payments, and cannot come back.'
                      : 'هيتمسح من كل الموبايلات بدفعاته ومش هيرجع تاني.',
                  action: lang === 'en' ? 'Delete the booking' : 'امسح الحجز',
                });
                if (!yes) return;
                setBusy(true);
                try {
                  await onDelete(booking.id);
                } finally {
                  setBusy(false);
                }
              }}
            >
              <Trash2 size={15} />
              <span>{lang === 'en' ? 'Delete booking' : 'مسح الحجز'}</span>
            </button>
          )}

      {showMessages && (
        <ClientMessageSheet
          booking={booking}
          profile={profile}
          phone={phones[0] ?? ''}
          nowMillis={nowMillis}
          lang={lang}
          onClose={() => setShowMessages(false)}
        />
      )}
    </Sheet>
  );
}
