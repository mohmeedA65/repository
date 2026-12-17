import {
  CalendarClock,
  Clock,
  MapPin,
  MessageCircle,
  Navigation,
  Phone,
  Play,
  Plus,
  Square,
  TrendingUp,
  Wallet,
} from 'lucide-react';
import { useMemo, useState } from 'react';
import { usePermissions } from '../lib/roles';
import {
  calculateFinancials,
  computeLiveElapsedMillis,
  extractPhones,
  formatElapsedDuration,
  formatMoney,
  getBookingStatusLabel,
  isSameLocalDay,
  sanitizeMemberKey,
  toWhatsAppDigits,
} from '../lib/studioLogic';
import type { AppLanguage, Booking, CrewAssignment, StudioProfile } from '../types/studio';
import { IosInstallBanner } from './IosInstallBanner';
import { MyEarningsCard } from './CrewCards';

interface HomeTabProps {
  bookings: Booking[];
  profile: StudioProfile;
  localDeviceId: string;
  nowMillis: number;
  lang: AppLanguage;
  onCreateBooking: () => void;
  onOpenBooking: (booking: Booking) => void;
  onToggleCheckIn: (booking: Booking) => Promise<void>;
  /** Team member: their copies, for the earnings card. */
  myAssignments?: CrewAssignment[];
}

function formatCountdown(targetMillis: number, nowMillis: number, lang: AppLanguage): string {
  const diff = targetMillis - nowMillis;
  if (diff <= 0) {
    return lang === 'en' ? 'In session window' : 'موعد الجلسة الآن';
  }
  const totalMins = Math.floor(diff / 60_000);
  const days = Math.floor(totalMins / (60 * 24));
  const hrs = Math.floor((totalMins % (60 * 24)) / 60);
  const mins = totalMins % 60;
  if (days > 0) {
    return lang === 'en' ? `In ${days}d ${hrs}h` : `بعد ${days} يوم و ${hrs} س`;
  }
  if (hrs > 0) {
    return lang === 'en' ? `In ${hrs}h ${mins}m` : `بعد ${hrs} س و ${mins} د`;
  }
  return lang === 'en' ? `In ${mins}m` : `بعد ${mins} دقيقة`;
}

export function HomeTab({
  bookings,
  profile,
  localDeviceId,
  nowMillis,
  lang,
  onCreateBooking,
  onOpenBooking,
  onToggleCheckIn,
  myAssignments = [],
}: HomeTabProps) {
  const perms = usePermissions();
  const [busyBookingId, setBusyBookingId] = useState<string | null>(null);
  const currency = profile.currency || 'ج.م';
  const myKey = sanitizeMemberKey(localDeviceId);

  const { nextSession, todaySessions, monthStats } = useMemo(() => {
    const active = bookings.filter((b) => b.status !== 'CANCELLED' && b.status !== 'COMPLETED');
    const twoHoursMs = 2 * 60 * 60 * 1000;
    const next =
      active
        .filter((b) => b.sessionDateMillis >= nowMillis - twoHoursMs)
        .sort((a, b) => a.sessionDateMillis - b.sessionDateMillis)[0] ?? null;

    const today = bookings
      .filter((b) => b.status !== 'CANCELLED' && isSameLocalDay(b.sessionDateMillis, nowMillis))
      .sort((a, b) => a.sessionDateMillis - b.sessionDateMillis);

    const nowDate = new Date(nowMillis);
    const curMonth = nowDate.getMonth();
    const curYear = nowDate.getFullYear();
    let monthCount = 0;
    let monthRevenue = 0;
    let monthCollected = 0;
    let totalRemainingAll = 0;

    for (const b of bookings) {
      if (b.status === 'CANCELLED') continue;
      const fin = calculateFinancials(b);
      totalRemainingAll += fin.remaining;
      const d = new Date(b.sessionDateMillis);
      if (d.getMonth() === curMonth && d.getFullYear() === curYear) {
        monthCount += 1;
        monthRevenue += fin.finalTotal;
        monthCollected += fin.depositAmount;
      }
    }

    return {
      nextSession: next,
      todaySessions: today,
      monthStats: {
        monthCount,
        monthRevenue,
        monthCollected,
        totalRemainingAll,
      },
    };
  }, [bookings, nowMillis]);

  const handleCheckInClick = async (booking: Booking) => {
    setBusyBookingId(booking.id);
    try {
      await onToggleCheckIn(booking);
    } finally {
      setBusyBookingId(null);
    }
  };

  return (
    <div className="screen-body">
      <IosInstallBanner lang={lang} />
      {perms.seesOnlyAssignedBookings && (
        <MyEarningsCard assignments={myAssignments} currency={profile.currency || 'ج.م'} lang={lang} />
      )}

      <div className="row-between">
        <h2 className="section-title">
          <CalendarClock size={18} style={{ color: 'var(--accent)' }} />
          <span>{lang === 'en' ? 'Next Upcoming Session' : 'السيشن القادم'}</span>
        </h2>
        {perms.canCreateAndEditBookings && (
          <button type="button" className="btn btn-primary btn-sm" onClick={onCreateBooking}>
            <Plus size={16} />
            <span>{lang === 'en' ? 'New Booking' : 'حجز جديد'}</span>
          </button>
        )}
      </div>

      {nextSession ? (
        (() => {
          const fin = calculateFinancials(nextSession);
          const phone = extractPhones(nextSession.clientPhone, nextSession.clientPhone2)[0] ?? '';
          const waDigits = toWhatsAppDigits(phone);
          const mySession = nextSession.locationSessions?.[myKey];
          const isCheckedIn = Boolean(mySession?.isOnSite);
          const activeOthers = Object.values(nextSession.locationSessions || {}).filter((s) => s.isOnSite);
          const dateLabel = new Intl.DateTimeFormat(lang === 'en' ? 'en-GB' : 'ar-EG', {
            weekday: 'short',
            day: 'numeric',
            month: 'short',
            ...(nextSession.hasExplicitTime ? { hour: '2-digit', minute: '2-digit' } : {}),
          }).format(new Date(nextSession.sessionDateMillis));

          return (
            <div className="hero-card" onClick={() => onOpenBooking(nextSession)} style={{ cursor: 'pointer' }}>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 11, position: 'relative', zIndex: 1 }}>
                <div className="row-between">
                  <span
                    className="pill mono"
                    style={{
                      background: 'rgba(201, 164, 92, 0.2)',
                      color: 'var(--hero-accent)',
                      border: '1px solid rgba(201, 164, 92, 0.4)',
                    }}
                  >
                    <Clock size={13} />
                    <span>{formatCountdown(nextSession.sessionDateMillis, nowMillis, lang)}</span>
                  </span>
                  <span className="pill" style={{ background: 'rgba(255,255,255,0.12)', color: '#fff' }}>
                    {getBookingStatusLabel(nextSession.status, lang)}
                  </span>
                </div>

                <div>
                  <div style={{ fontSize: 21, fontWeight: 800, lineHeight: 1.3 }}>{nextSession.clientName}</div>
                  <div style={{ fontSize: 13.5, opacity: 0.85, marginTop: 2 }}>
                    {nextSession.packageName}
                    {nextSession.occasionType ? ` • ${nextSession.occasionType}` : ''}
                  </div>
                </div>

                <div style={{ display: 'flex', flexDirection: 'column', gap: 5, fontSize: 13, opacity: 0.9 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <CalendarClock size={14} style={{ color: 'var(--hero-accent)' }} />
                    <span>{dateLabel}</span>
                  </div>
                  {nextSession.location && (
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                      <MapPin size={14} style={{ color: 'var(--hero-accent)' }} />
                      <span>{nextSession.location}</span>
                    </div>
                  )}
                </div>

                {activeOthers.length > 0 && (
                  <div className="row-wrap">
                    {activeOthers.map((s) => (
                      <span
                        key={s.deviceId}
                        className="pill mono"
                        style={{ background: 'rgba(110, 231, 183, 0.18)', color: '#6EE7B7' }}
                      >
                        <span className="live-dot online" />
                        {s.memberName || 'مصور'} • {formatElapsedDuration(computeLiveElapsedMillis(s, nowMillis), lang)}
                      </span>
                    ))}
                  </div>
                )}

                <div
                  className="row-between"
                  style={{
                    borderTop: '1px solid rgba(255,255,255,0.14)',
                    paddingTop: 10,
                    marginTop: 2,
                  }}
                >
                  {perms.canSeeBookingMoney ? (
                    <div style={{ fontSize: 12.5 }}>
                      <span style={{ opacity: 0.78 }}>{lang === 'en' ? 'Remaining: ' : 'المتبقي: '}</span>
                      <strong className="mono" style={{ color: fin.remaining > 0 ? '#FCD34D' : '#6EE7B7', fontSize: 14 }}>
                        {formatMoney(fin.remaining, currency, lang)}
                      </strong>
                    </div>
                  ) : (
                    <span />
                  )}

                  <div className="row-wrap" onClick={(e) => e.stopPropagation()}>
                    {phone && (
                      <a href={`tel:${phone}`} className="btn btn-sm" style={{ background: 'rgba(255,255,255,0.14)', color: '#fff' }}>
                        <Phone size={14} />
                      </a>
                    )}
                    {waDigits && (
                      <a
                        href={`https://wa.me/${waDigits}`}
                        target="_blank"
                        rel="noreferrer"
                        className="btn btn-sm"
                        style={{ background: 'rgba(31,111,80,0.85)', color: '#fff' }}
                      >
                        <MessageCircle size={14} />
                      </a>
                    )}
                    {nextSession.location && (
                      <a
                        href={`https://maps.google.com/?q=${encodeURIComponent(nextSession.location)}`}
                        target="_blank"
                        rel="noreferrer"
                        className="btn btn-sm"
                        style={{ background: 'rgba(255,255,255,0.14)', color: '#fff' }}
                      >
                        <Navigation size={14} />
                      </a>
                    )}
                    <button
                      type="button"
                      className={`btn btn-sm ${isCheckedIn ? 'btn-danger' : 'btn-primary'}`}
                      disabled={busyBookingId === nextSession.id}
                      onClick={() => void handleCheckInClick(nextSession)}
                    >
                      {isCheckedIn ? <Square size={13} /> : <Play size={13} />}
                      <span>
                        {isCheckedIn
                          ? lang === 'en'
                            ? 'Check Out'
                            : 'إنهاء اللوكيشن'
                          : lang === 'en'
                            ? 'Arrived'
                            : 'وصلت اللوكيشن'}
                      </span>
                    </button>
                  </div>
                </div>
              </div>
            </div>
          );
        })()
      ) : (
        <div className="card" style={{ textAlign: 'center', padding: '24px 16px' }}>
          <div style={{ fontWeight: 800, fontSize: 15 }}>
            {lang === 'en' ? 'No upcoming sessions scheduled' : 'لا توجد جلسات قادمة مسجلة حالياً'}
          </div>
          <div className="muted-text" style={{ marginTop: 4, marginBottom: 12 }}>
            {lang === 'en' ? 'Tap New Booking to issue a receipt' : 'أضف حجزاً جديداً وسيظهر تلقائياً على الأندرويد والآيفون'}
          </div>
          {perms.canCreateAndEditBookings && (
            <button type="button" className="btn btn-primary" onClick={onCreateBooking}>
              <Plus size={17} />
              <span>{lang === 'en' ? 'Add First Booking' : 'إضافة حجز جديد'}</span>
            </button>
          )}
        </div>
      )}

      {todaySessions.length > 0 && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
          <h3 className="section-title">
            <MapPin size={16} style={{ color: 'var(--emerald)' }} />
            <span>
              {lang === 'en' ? `Today's Sessions (${todaySessions.length})` : `جلسات اليوم (${todaySessions.length})`}
            </span>
          </h3>
          {todaySessions.map((b) => {
            const mySession = b.locationSessions?.[myKey];
            const isOnSite = Boolean(mySession?.isOnSite);
            const activeCount = Object.values(b.locationSessions || {}).filter((s) => s.isOnSite).length;
            const timeStr = new Intl.DateTimeFormat(lang === 'en' ? 'en-GB' : 'ar-EG', {
              hour: '2-digit',
              minute: '2-digit',
            }).format(new Date(b.sessionDateMillis));

            return (
              <div
                key={b.id}
                className="card card-press"
                onClick={() => onOpenBooking(b)}
                style={{ cursor: 'pointer', display: 'flex', flexDirection: 'column', gap: 9 }}
              >
                <div className="row-between">
                  <div>
                    <div style={{ fontWeight: 800, fontSize: 15 }}>{b.clientName}</div>
                    <div className="muted-text" style={{ fontSize: 12.5 }}>
                      {timeStr} • {b.location || b.packageName}
                    </div>
                  </div>
                  <button
                    type="button"
                    className={`btn btn-sm ${isOnSite ? 'btn-danger' : 'btn-emerald'}`}
                    disabled={busyBookingId === b.id}
                    onClick={(e) => {
                      e.stopPropagation();
                      void handleCheckInClick(b);
                    }}
                  >
                    {isOnSite ? <Square size={12} /> : <Play size={12} />}
                    <span>
                      {isOnSite
                        ? formatElapsedDuration(computeLiveElapsedMillis(mySession, nowMillis), lang)
                        : lang === 'en'
                          ? 'Check In'
                          : 'دخول'}
                    </span>
                  </button>
                </div>
                {activeCount > 0 && (
                  <div className="row-wrap">
                    {Object.values(b.locationSessions || {})
                      .filter((s) => s.isOnSite)
                      .map((s) => (
                        <span key={s.deviceId} className="pill pill-emerald mono">
                          <span className="live-dot online" />
                          {s.memberName || 'مصور'} ({formatElapsedDuration(computeLiveElapsedMillis(s, nowMillis), lang)})
                        </span>
                      ))}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}

      <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
        <h3 className="section-title">
          <TrendingUp size={16} style={{ color: 'var(--accent)' }} />
          <span>{lang === 'en' ? 'Studio Snapshot' : 'ملخص الاستوديو'}</span>
        </h3>
        <div className="kpi-grid">
          <div className="card">
            <div className="muted-text">{lang === 'en' ? 'This Month Bookings' : 'حجوزات هذا الشهر'}</div>
            <div className="mono" style={{ fontSize: 22, fontWeight: 800, marginTop: 4 }}>
              {monthStats.monthCount}
            </div>
          </div>
          {perms.canSeeBookingMoney && (<>
          <div className="card">
            <div className="muted-text">{lang === 'en' ? 'Month Revenue' : 'إيرادات الشهر'}</div>
            <div className="mono" style={{ fontSize: 17, fontWeight: 800, marginTop: 6, color: 'var(--accent)' }}>
              {formatMoney(monthStats.monthRevenue, currency, lang)}
            </div>
          </div>
          <div className="card">
            <div className="muted-text" style={{ display: 'flex', alignItems: 'center', gap: 5 }}>
              <Wallet size={13} />
              <span>{lang === 'en' ? 'Month Collected' : 'المحصّل هذا الشهر'}</span>
            </div>
            <div className="mono" style={{ fontSize: 17, fontWeight: 800, marginTop: 6, color: 'var(--emerald)' }}>
              {formatMoney(monthStats.monthCollected, currency, lang)}
            </div>
          </div>
          <div className="card">
            <div className="muted-text">{lang === 'en' ? 'Pending Balances' : 'إجمالي المتبقي'}</div>
            <div
              className="mono"
              style={{
                fontSize: 17,
                fontWeight: 800,
                marginTop: 6,
                color: monthStats.totalRemainingAll > 0 ? 'var(--amber)' : 'var(--emerald)',
              }}
            >
              {formatMoney(monthStats.totalRemainingAll, currency, lang)}
            </div>
          </div>
          </>)}
        </div>
      </div>
    </div>
  );
}
