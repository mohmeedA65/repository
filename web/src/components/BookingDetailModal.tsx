import {
  CheckCircle2,
  CreditCard,
  Edit3,
  MapPin,
  MessageCircle,
  Navigation,
  Phone,
  Play,
  Share2,
  Square,
  Trash2,
  X,
} from 'lucide-react';
import { useState } from 'react';
import { usePermissions } from '../lib/roles';
import type { CrewAssignment, CrewAssignmentStatus } from '../types/studio';
import { CrewStatusCard, MyAssignmentCard } from './CrewCards';
import { SaveContactButton } from './SaveContactButton';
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
  onRecordPayment: (bookingId: string, amount: number, method: PaymentMethod, note: string) => Promise<void>;
  onChangeStatus: (booking: Booking, nextStatus: BookingStatus) => Promise<void>;
  onToggleCheckIn: (booking: Booking) => Promise<void>;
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
  const [confirmDelete, setConfirmDelete] = useState(false);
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
      ? new Intl.DateTimeFormat(lang === 'en' ? 'en-GB' : 'ar-EG', {
          weekday: 'long',
          year: 'numeric',
          month: 'long',
          day: 'numeric',
          ...(booking.hasExplicitTime ? { hour: '2-digit', minute: '2-digit' } : {}),
        }).format(new Date(booking.sessionDateMillis))
      : '—';

  const handlePaymentSubmit = async () => {
    const amt = parseNumberOrZero(normalizeToLatin(payAmount));
    if (amt <= 0) {
      onToast(lang === 'en' ? 'Enter a valid amount > 0' : 'أدخل مبلغاً صحيحاً أكبر من صفر', 'error');
      return;
    }
    setBusy(true);
    try {
      await onRecordPayment(booking.id, amt, payMethod, payNote);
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
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet-panel" onClick={(e) => e.stopPropagation()}>
        <div className="sheet-header">
          <div>
            <div className="mono muted-text" style={{ fontSize: 12 }}>#{booking.receiptNumber}</div>
            <div style={{ fontWeight: 800, fontSize: 17 }}>{booking.clientName}</div>
          </div>
          <div className="row-wrap">
            {perms.canCreateAndEditBookings && booking.status !== 'COMPLETED' && booking.status !== 'CANCELLED' && (
              <button type="button" className="btn btn-sm btn-soft" onClick={() => onEdit(booking)}>
                <Edit3 size={15} />
                <span>{lang === 'en' ? 'Edit' : 'تعديل'}</span>
              </button>
            )}
            <button type="button" className="btn btn-sm btn-soft" onClick={onClose} aria-label="Close">
              <X size={17} />
            </button>
          </div>
        </div>

        <div className="sheet-body">
          {/* Status + Contact Shortcuts */}
          <div className="row-between">
            <span className="pill pill-accent">{getBookingStatusLabel(booking.status, lang)}</span>
            <div className="row-wrap">
              {phones[0] && (
                <a href={`tel:${phones[0]}`} className="btn btn-sm btn-soft">
                  <Phone size={14} />
                  <span>{lang === 'en' ? 'Call' : 'اتصال'}</span>
                </a>
              )}
              {waDigits && (
                <a href={`https://wa.me/${waDigits}`} target="_blank" rel="noreferrer" className="btn btn-sm btn-emerald">
                  <MessageCircle size={14} />
                  <span>WhatsApp</span>
                </a>
              )}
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
              {booking.location && (
                <a
                  href={`https://maps.google.com/?q=${encodeURIComponent(booking.location)}`}
                  target="_blank"
                  rel="noreferrer"
                  className="btn btn-sm btn-outline"
                >
                  <Navigation size={14} />
                </a>
              )}
            </div>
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
          {perms.canCreateAndEditBookings && crewAssignments.length > 0 && (
            <CrewStatusCard
              assignments={crewAssignments}
              currency={currency}
              lang={lang}
              onSetFeePaid={(id, paid) => void onSetCrewFeePaid?.(id, paid)}
              onSetFee={onSetCrewFee}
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

          {/* Session Info */}
          <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            <div className="row-between">
              <span className="muted-text">{lang === 'en' ? 'Package' : 'الباقة'}</span>
              <strong>{booking.packageName}</strong>
            </div>
            {booking.occasionType && (
              <div className="row-between">
                <span className="muted-text">{lang === 'en' ? 'Occasion' : 'المناسبة'}</span>
                <span>{booking.occasionType}</span>
              </div>
            )}
            <div className="row-between">
              <span className="muted-text">{lang === 'en' ? 'Date' : 'الموعد'}</span>
              <span style={{ textAlign: 'end' }}>{dateText}</span>
            </div>
            {booking.location && (
              <div className="row-between">
                <span className="muted-text">{lang === 'en' ? 'Venue' : 'المكان'}</span>
                <span>{booking.location}</span>
              </div>
            )}
            {booking.photographerName && (
              <div className="row-between">
                <span className="muted-text">{lang === 'en' ? 'Photographer' : 'المصور'}</span>
                <span>{booking.photographerName}</span>
              </div>
            )}
            {phones.length > 0 && (
              <div className="row-between">
                <span className="muted-text">{lang === 'en' ? 'Phone' : 'الهاتف'}</span>
                <span className="mono">{phones.join(' / ')}</span>
              </div>
            )}
            {extras.length > 0 && (
              <div style={{ marginTop: 4, borderTop: '1px solid var(--border)', paddingTop: 8 }}>
                <div className="muted-text" style={{ marginBottom: 4 }}>
                  {lang === 'en' ? 'Extras' : 'الإضافات'}
                </div>
                {extras.map((ex, i) => (
                  <div key={`${ex.label}_${i}`} className="row-between" style={{ fontSize: 13 }}>
                    <span>• {ex.label}</span>
                    <strong className="mono">{formatMoney(ex.price, currency, lang)}</strong>
                  </div>
                ))}
              </div>
            )}
            {booking.notes && (
              <div className="muted-text" style={{ marginTop: 4, borderTop: '1px solid var(--border)', paddingTop: 8 }}>
                {booking.notes}
              </div>
            )}
          </div>

          {/* Live Venue Location Check-In & Team Timer */}
          <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div className="row-between">
              <span className="section-title" style={{ fontSize: 14 }}>
                <MapPin size={15} style={{ color: 'var(--emerald)' }} />
                <span>{lang === 'en' ? 'Live Location Check-In & Timer' : 'تواجد اللوكيشن والعداد الحي'}</span>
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
                  ? 'No photographer check-ins recorded yet for this booking.'
                  : 'لم يبدأ أي مصور عداد الحضور في اللوكيشن لهذه الجلسة بعد.'}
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

          {/* Financials + Collect Payment (hidden from photographers) */}
          {perms.canSeeBookingMoney && (
          <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 9 }}>
            <div className="row-between">
              <span className="section-title" style={{ fontSize: 14 }}>
                <CreditCard size={15} style={{ color: 'var(--accent)' }} />
                <span>{lang === 'en' ? 'Payments & Receipt' : 'الماليات والتحصيل'}</span>
              </span>
              {booking.status !== 'CANCELLED' && (
                <button
                  type="button"
                  className="btn btn-sm btn-primary"
                  onClick={() => {
                    setPayAmount(fin.remaining > 0 ? String(Math.round(fin.remaining)) : '');
                    setShowPaymentBox((v) => !v);
                  }}
                >
                  {lang === 'en' ? '+ Collect Payment' : '+ تسجيل دفعة'}
                </button>
              )}
            </div>

            <div className="row-between">
              <span className="muted-text">{lang === 'en' ? 'Total' : 'الإجمالي'}</span>
              <strong className="mono">{formatMoney(fin.finalTotal, currency, lang)}</strong>
            </div>
            <div className="row-between">
              <span className="muted-text">{lang === 'en' ? 'Paid' : 'المحصّل'}</span>
              <strong className="mono" style={{ color: 'var(--emerald)' }}>
                {formatMoney(fin.depositAmount, currency, lang)}
              </strong>
            </div>
            <div className="row-between">
              <span className="muted-text">{lang === 'en' ? 'Remaining' : 'المتبقي'}</span>
              <strong className="mono" style={{ color: fin.remaining > 0 ? 'var(--crimson)' : 'var(--emerald)' }}>
                {formatMoney(fin.remaining, currency, lang)}
              </strong>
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
                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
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
          </div>
          )}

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
            className="btn btn-primary"
            disabled={sharingReceipt}
            onClick={() => void handleShareReceipt()}
          >
            <Share2 size={17} />
            <span>
              {sharingReceipt
                ? lang === 'en'
                  ? 'Preparing Receipt Image...'
                  : 'جاري تجهيز صورة الإيصال...'
                : lang === 'en'
                  ? 'Share / Save Receipt PNG'
                  : 'مشاركة / حفظ الإيصال كصورة'}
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

          {/* Delete */}
          {!perms.canDeleteBookings ? null : !confirmDelete ? (
            <button type="button" className="btn btn-sm btn-danger" onClick={() => setConfirmDelete(true)}>
              <Trash2 size={14} />
              <span>{lang === 'en' ? 'Delete Booking' : 'حذف الحجز'}</span>
            </button>
          ) : (
            <div className="card" style={{ borderColor: 'var(--crimson)' }}>
              <div style={{ fontWeight: 700, marginBottom: 8 }}>
                {lang === 'en' ? 'Permanently delete this booking?' : 'تأكيد حذف الحجز نهائياً من السيرفر؟'}
              </div>
              <div className="row-between">
                <button type="button" className="btn btn-sm btn-soft" onClick={() => setConfirmDelete(false)}>
                  {lang === 'en' ? 'No' : 'تراجع'}
                </button>
                <button
                  type="button"
                  className="btn btn-sm btn-danger"
                  disabled={busy}
                  onClick={async () => {
                    setBusy(true);
                    try {
                      await onDelete(booking.id);
                    } finally {
                      setBusy(false);
                    }
                  }}
                >
                  {lang === 'en' ? 'Yes, Delete' : 'نعم، احذف'}
                </button>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
