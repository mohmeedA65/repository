import {
  AlertCircle,
  CalendarClock,
  CalendarPlus,
  ChevronLeft,
  ChevronRight,
  HandCoins,
  Images,
  MapPin,
  MessageCircle,
  Navigation,
  Phone,
  Play,
  Send,
  Square,
} from 'lucide-react';
import { useMemo, useState } from 'react';
import { dayKey } from '../lib/calendar';
import { dayScheduleText } from '../lib/clientMessages';
import { financeReport, periodOf } from '../lib/finance';
import { daysUntil } from '../lib/photographerOrders';
import { usePermissions } from '../lib/roles';
import { shareText } from '../lib/share';
import {
  calculateFinancials,
  computeLiveElapsedMillis,
  extractPhones,
  findNextSession,
  formatElapsedDuration,
  formatMoney,
  isSameLocalDay,
  pendingDeliveries,
  sanitizeMemberKey,
} from '../lib/studioLogic';
import type { AppLanguage, Booking, StudioMember, StudioProfile } from '../types/studio';
import type { BookingFilter } from './BookingsTab';
import { ClientMessageSheet } from './ClientMessageSheet';
import { IosInstallBanner } from './IosInstallBanner';
import { EmptyState } from './ui';

interface HomeTabProps {
  bookings: Booking[];
  profile: StudioProfile;
  members: StudioMember[];
  localDeviceId: string;
  nowMillis: number;
  lang: AppLanguage;
  onCreateBooking: () => void;
  onOpenBooking: (booking: Booking) => void;
  onOpenList: (filter: BookingFilter) => void;
  onToggleCheckIn: (booking: Booking) => Promise<void>;
}

/** "Now", "in 2 h 10 min", "tomorrow": how far the shoot is. */
export function countdownText(b: { sessionDateMillis: number; hasExplicitTime: boolean }, nowMillis: number, lang: AppLanguage): string {
  const en = lang === 'en';
  const days = daysUntil(b.sessionDateMillis, nowMillis);
  if (days === 0) {
    if (!b.hasExplicitTime) return en ? 'Today' : 'النهارده';
    const mins = Math.floor((b.sessionDateMillis - nowMillis) / 60_000);
    if (mins <= 0) return en ? 'Now' : 'دلوقتي';
    const h = Math.floor(mins / 60);
    if (h === 0) return en ? `In ${mins} min` : `بعد ${mins} دقيقة`;
    return en ? `In ${h} h ${mins % 60} min` : `بعد ${h} س و ${mins % 60} د`;
  }
  if (days === 1) return en ? 'Tomorrow' : 'بكرة';
  if (days === 2) return en ? 'In 2 days' : 'بعد بكرة';
  return en ? `In ${days} days` : days <= 10 ? `بعد ${days} أيام` : `بعد ${days} يوم`;
}

export function HomeTab({
  bookings,
  profile,
  members,
  localDeviceId,
  nowMillis,
  lang,
  onCreateBooking,
  onOpenBooking,
  onOpenList,
  onToggleCheckIn,
}: HomeTabProps) {
  const perms = usePermissions();
  const en = lang === 'en';
  const locale = en ? 'en-GB' : 'ar-EG-u-nu-latn';
  const [busyBookingId, setBusyBookingId] = useState<string | null>(null);
  const [messageFor, setMessageFor] = useState<Booking | null>(null);
  const today = dayKey(nowMillis);
  const [pickedDay, setPickedDay] = useState<string | null>(null);
  const currency = profile.currency || 'ج.م';
  const myKey = sanitizeMemberKey(localDeviceId);
  const minute = Math.floor(nowMillis / 60_000);

  const { next, week, attention, month } = useMemo(() => {
    const now = minute * 60_000;
    const start = new Date(now).setHours(12, 0, 0, 0);
    const days = Array.from({ length: 7 }, (_, i) => {
      const d = new Date(start);
      d.setDate(d.getDate() + i);
      const millis = d.getTime();
      return {
        key: dayKey(millis),
        millis,
        sessions: bookings
          .filter((b) => b.status !== 'CANCELLED' && b.sessionDateMillis > 0 && isSameLocalDay(b.sessionDateMillis, millis))
          .sort((a, b) => a.sessionDateMillis - b.sessionDateMillis),
      };
    });
    const live = bookings.filter((b) => b.status !== 'CANCELLED');
    const overdue = live.filter(
      (b) => b.sessionDateMillis > 0 && daysUntil(b.sessionDateMillis, now) < 0 && calculateFinancials(b).remaining > 0
    );
    return {
      next: findNextSession(bookings, now),
      week: days,
      attention: {
        deliveries: pendingDeliveries(bookings, now).length,
        deposits: live.filter((b) => b.status === 'PENDING').length,
        overdueCount: overdue.length,
        overdueMoney: overdue.reduce((sum, b) => sum + calculateFinancials(b).remaining, 0),
      },
      month: financeReport(bookings, [], periodOf(now)),
    };
  }, [bookings, minute]);

  const selected = week.find((d) => d.key === pickedDay) ?? week[0];
  const Chevron = en ? ChevronRight : ChevronLeft;

  const checkIn = async (booking: Booking) => {
    setBusyBookingId(booking.id);
    try {
      await onToggleCheckIn(booking);
    } finally {
      setBusyBookingId(null);
    }
  };

  const nameOf = (email: string) =>
    members.find((m) => m.memberEmail.toLowerCase() === email.toLowerCase())?.label.trim() || email.split('@')[0];

  const dayTitle = (key: string, millis: number) => {
    const n = daysUntil(millis, nowMillis);
    if (key === today) return en ? 'Today' : 'النهارده';
    if (n === 1) return en ? 'Tomorrow' : 'بكرة';
    return new Intl.DateTimeFormat(locale, { weekday: 'long', day: 'numeric', month: 'long' }).format(millis);
  };

  const timeOf = (b: Booking) =>
    b.hasExplicitTime
      ? new Intl.DateTimeFormat(locale, { hour: 'numeric', minute: '2-digit' }).format(b.sessionDateMillis)
      : en ? 'No time yet' : 'الوقت لسه ما اتحددش';

  const tasks = [
    {
      show: attention.deliveries > 0,
      filter: 'TO_DELIVER' as BookingFilter,
      icon: <Images size={20} />,
      title: en ? 'Photos to deliver' : 'صور مستنية التسليم',
      value: en ? `${attention.deliveries} order(s)` : `${attention.deliveries} أوردر`,
    },
    {
      show: perms.canSeeBookingMoney && attention.overdueCount > 0,
      filter: 'BALANCE_DUE' as BookingFilter,
      icon: <HandCoins size={20} />,
      title: en ? 'Unpaid after the shoot' : 'فلوس باقية بعد التصوير',
      value: en
        ? `${formatMoney(attention.overdueMoney, currency, lang)} from ${attention.overdueCount} client(s)`
        : `${formatMoney(attention.overdueMoney, currency, lang)} عند ${attention.overdueCount} عميل`,
    },
    {
      show: attention.deposits > 0,
      filter: 'PENDING' as BookingFilter,
      icon: <AlertCircle size={20} />,
      title: en ? 'Waiting for a deposit' : 'مستنيين العربون',
      value: en ? `${attention.deposits} booking(s)` : `${attention.deposits} حجز`,
    },
  ].filter((x) => x.show);

  return (
    <div className="screen-body">
      <IosInstallBanner lang={lang} />

      <section className="hero-card" data-testid="home-hero">
        {next ? (
          <NextSession
            booking={next}
            nowMillis={nowMillis}
            lang={lang}
            currency={currency}
            showMoney={perms.canSeeBookingMoney}
            onSite={Boolean(next.locationSessions?.[myKey]?.isOnSite)}
            busy={busyBookingId === next.id}
            when={`${new Intl.DateTimeFormat(locale, { weekday: 'long', day: 'numeric', month: 'long' }).format(next.sessionDateMillis)}${en ? ', ' : '، '}${timeOf(next)}`}
            onOpen={() => onOpenBooking(next)}
            onMessage={() => setMessageFor(next)}
            onCheckIn={() => void checkIn(next)}
          />
        ) : (
          <>
            <div className="hero-title" style={{ marginTop: 0 }}>{en ? 'No sessions coming up' : 'مفيش تصوير جاي'}</div>
            <div className="hero-sub">
              {en ? 'New bookings show up here with their time and place.' : 'أول ما تضيف حجز هيظهر هنا بميعاده ومكانه.'}
            </div>
            {perms.canCreateAndEditBookings && (
              <div className="hero-actions">
                <button type="button" className="btn btn-primary" onClick={onCreateBooking}>
                  <CalendarPlus size={18} />
                  {en ? 'Add a booking' : 'ضيف حجز'}
                </button>
              </div>
            )}
          </>
        )}

        <div className="film">
          <div className="film-frames" role="group" aria-label={en ? 'This week' : 'الأسبوع ده'}>
            {week.map((d) => (
              <button
                key={d.key}
                type="button"
                className="film-frame"
                data-busy={d.sessions.length > 0}
                data-testid={`week-${d.key}`}
                aria-pressed={d.key === selected.key}
                aria-label={`${dayTitle(d.key, d.millis)}: ${d.sessions.length}`}
                onClick={() => setPickedDay(d.key)}
              >
                <small>{d.key === today ? (en ? 'Today' : 'اليوم') : new Intl.DateTimeFormat(locale, { weekday: 'short' }).format(d.millis)}</small>
                <strong>{new Intl.DateTimeFormat(locale, { day: 'numeric' }).format(d.millis)}</strong>
                <i>{d.sessions.length > 0 ? (d.sessions.length > 4 ? d.sessions.length : '●'.repeat(d.sessions.length)) : ''}</i>
              </button>
            ))}
          </div>
        </div>
      </section>

      <section className="stack" data-testid="home-day">
        <div className="row-between">
          <h2 className="section-title">{dayTitle(selected.key, selected.millis)}</h2>
          {selected.sessions.length > 0 && perms.canCreateAndEditBookings && (
            <button
              type="button"
              className="btn btn-sm btn-soft"
              data-testid="share-schedule"
              onClick={() => void shareText(dayScheduleText(bookings, selected.millis, nameOf))}
            >
              <Send size={15} />
              {en ? 'Send to the team' : 'ابعت الجدول للفريق'}
            </button>
          )}
        </div>
        {selected.sessions.length === 0 ? (
          <div className="card muted-text">{en ? 'Nothing booked on this day.' : 'اليوم ده فاضي، مفيش تصوير.'}</div>
        ) : (
          selected.sessions.map((b) => {
            const mine = b.locationSessions?.[myKey];
            const onSite = Object.values(b.locationSessions || {}).filter((s) => s.isOnSite);
            return (
              <div key={b.id} className="card card-press stack" onClick={() => onOpenBooking(b)}>
                <div className="row-between" style={{ alignItems: 'flex-start' }}>
                  <div className="booking-main">
                    <span style={{ color: 'var(--accent-ink)', fontWeight: 800, fontSize: 14 }}>{timeOf(b)}</span>
                    <span className="booking-name">{b.clientName}</span>
                    <span className="muted-text">{b.location || b.packageName}</span>
                  </div>
                  {selected.key === today && b.status !== 'COMPLETED' && (
                    <button
                      type="button"
                      className={`btn btn-sm ${mine?.isOnSite ? 'btn-danger' : 'btn-soft'}`}
                      disabled={busyBookingId === b.id}
                      onClick={(e) => {
                        e.stopPropagation();
                        void checkIn(b);
                      }}
                    >
                      {mine?.isOnSite ? <Square size={13} /> : <MapPin size={15} />}
                      {mine?.isOnSite ? (en ? 'Leave' : 'انصراف') : en ? 'Arrived' : 'وصلت'}
                    </button>
                  )}
                </div>
                {onSite.length > 0 && (
                  <div className="row-wrap">
                    {onSite.map((s) => (
                      <span key={s.deviceId} className="pill pill-emerald">
                        <span className="live-dot online" />
                        {s.memberName || (en ? 'Photographer' : 'مصور')} {formatElapsedDuration(computeLiveElapsedMillis(s, nowMillis), lang)}
                      </span>
                    ))}
                  </div>
                )}
              </div>
            );
          })
        )}
      </section>

      {tasks.length > 0 && (
        <section className="stack" data-testid="home-attention">
          <h2 className="section-title">{en ? 'Needs your attention' : 'محتاج متابعة'}</h2>
          <div className="card list-card">
            {tasks.map((x) => (
              <button key={x.filter} type="button" className="list-row" data-testid={`attention-${x.filter}`} onClick={() => onOpenList(x.filter)}>
                <span className="list-icon">{x.icon}</span>
                <div>
                  <strong>{x.title}</strong>
                  <span className="muted-text">{x.value}</span>
                </div>
                <Chevron size={18} style={{ color: 'var(--muted)' }} />
              </button>
            ))}
          </div>
        </section>
      )}

      {perms.canSeeBookingMoney && month.bookingsCount > 0 && (
        <section className="stack" data-testid="home-month">
          <h2 className="section-title">
            {new Intl.DateTimeFormat(locale, { month: 'long' }).format(nowMillis)}
          </h2>
          <div className="card stack">
            <div className="row-between" style={{ alignItems: 'flex-end' }}>
              <div>
                <div className="muted-text">{en ? 'Collected' : 'اتحصّل'}</div>
                <div className="money-headline mono">{formatMoney(month.collected, currency, lang)}</div>
              </div>
              <strong style={{ color: 'var(--emerald)', fontSize: 18 }}>{month.collectedPercent}%</strong>
            </div>
            <div className="progress-track">
              <div className="progress-fill" style={{ width: `${month.collectedPercent}%` }} />
            </div>
            <div className="row-between muted-text">
              <span>
                {en ? `Of ${formatMoney(month.revenue, currency, lang)}` : `من ${formatMoney(month.revenue, currency, lang)}`}
              </span>
              <span>{en ? `${month.bookingsCount} booking(s)` : `${month.bookingsCount} حجز`}</span>
            </div>
          </div>
        </section>
      )}

      {bookings.length === 0 && (
        <EmptyState
          icon={<CalendarClock size={30} />}
          title={en ? 'No bookings yet' : 'لسه مفيش حجوزات'}
          hint={en ? 'Bookings from the Android app show up here too.' : 'الحجوزات اللي على الأندرويد بتظهر هنا كمان.'}
        />
      )}

      {messageFor && (
        <ClientMessageSheet
          booking={messageFor}
          profile={profile}
          phone={extractPhones(messageFor.clientPhone, messageFor.clientPhone2)[0] ?? ''}
          nowMillis={nowMillis}
          lang={lang}
          onClose={() => setMessageFor(null)}
        />
      )}
    </div>
  );
}

function NextSession({
  booking: b,
  nowMillis,
  lang,
  currency,
  showMoney,
  onSite,
  busy,
  when,
  onOpen,
  onMessage,
  onCheckIn,
}: {
  booking: Booking;
  nowMillis: number;
  lang: AppLanguage;
  currency: string;
  showMoney: boolean;
  onSite: boolean;
  busy: boolean;
  when: string;
  onOpen: () => void;
  onMessage: () => void;
  onCheckIn: () => void;
}) {
  const en = lang === 'en';
  const phone = extractPhones(b.clientPhone, b.clientPhone2)[0] ?? '';
  const remaining = calculateFinancials(b).remaining;
  // "I arrived" leads only when they could really be on the way; earlier in the day it is one tap away below.
  const canArrive =
    daysUntil(b.sessionDateMillis, nowMillis) === 0 && (!b.hasExplicitTime || b.sessionDateMillis - nowMillis < 4 * 3_600_000);
  return (
    <div style={{ cursor: 'pointer' }} onClick={onOpen}>
      <div className="hero-top">
        <span className="hero-count">{countdownText(b, nowMillis, lang)}</span>
        {showMoney && (
          <span className="pill pill-hero mono">
            {remaining > 0
              ? en ? `${formatMoney(remaining, currency, lang)} left` : `باقي ${formatMoney(remaining, currency, lang)}`
              : en ? 'Fully paid' : 'خالص'}
          </span>
        )}
      </div>
      <div className="hero-title">{b.clientName}</div>
      <div className="hero-sub">{[b.occasionType, b.packageName].filter((v, i, a) => v && a.indexOf(v) === i).join(en ? ', ' : '، ')}</div>
      <div className="hero-facts">
        <div>
          <CalendarClock size={17} />
          <span>{when}</span>
        </div>
        {b.location && (
          <div>
            <MapPin size={17} />
            <span>{b.location}</span>
          </div>
        )}
      </div>
      <div className="hero-actions" onClick={(e) => e.stopPropagation()}>
        {canArrive || onSite ? (
          <button type="button" className={`btn ${onSite ? 'btn-danger' : 'btn-primary'}`} disabled={busy} onClick={onCheckIn}>
            {onSite ? <Square size={15} /> : <Play size={15} />}
            {onSite ? (en ? 'I left the venue' : 'خلصت ومشيت') : en ? 'I arrived' : 'وصلت المكان'}
          </button>
        ) : (
          <button type="button" className="btn btn-primary" onClick={onOpen}>
            {en ? 'Open the booking' : 'افتح الحجز'}
          </button>
        )}
        {phone && (
          <>
            <a href={`tel:${phone}`} className="btn btn-on-hero" aria-label={en ? 'Call the client' : 'اتصل بالعميل'}>
              <Phone size={19} />
            </a>
            <button type="button" className="btn btn-on-hero" aria-label={en ? 'WhatsApp the client' : 'واتساب للعميل'} onClick={onMessage}>
              <MessageCircle size={19} />
            </button>
          </>
        )}
        {b.location && (
          <a
            href={mapsLink(b)}
            target="_blank"
            rel="noreferrer"
            className="btn btn-on-hero"
            aria-label={en ? 'Open the map' : 'افتح الخريطة'}
          >
            <Navigation size={19} />
          </a>
        )}
      </div>
    </div>
  );
}

/** The saved pin when there is one, otherwise a search for the place's name. */
export function mapsLink(b: Pick<Booking, 'venueLat' | 'venueLng' | 'location'>): string {
  const pinned = b.venueLat != null && b.venueLng != null && !(b.venueLat === 0 && b.venueLng === 0);
  const q = pinned ? `${b.venueLat},${b.venueLng}` : b.location;
  return `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(q)}`;
}
