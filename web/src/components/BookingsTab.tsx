import { CalendarDays, MessageCircle, Phone, Plus, Search, Users } from 'lucide-react';
import { MonthCalendar } from './MonthCalendar';
import { useMemo, useState } from 'react';
import { usePermissions } from '../lib/roles';
import {
  aggregateClients,
  calculateFinancials,
  containsArabicQuery,
  extractPhones,
  formatMoney,
  getBookingStatusLabel,
  normalizeArabicSearch,
  toWhatsAppDigits,
} from '../lib/studioLogic';
import type { AppLanguage, Booking, StudioProfile } from '../types/studio';

type FilterChip = 'ALL' | 'UPCOMING' | 'CONFIRMED' | 'PENDING' | 'BALANCE_DUE' | 'COMPLETED' | 'CANCELLED';

interface BookingsTabProps {
  bookings: Booking[];
  profile: StudioProfile;
  nowMillis: number;
  lang: AppLanguage;
  onOpenBooking: (booking: Booking) => void;
  onCreateBooking: () => void;
}

export function BookingsTab({
  bookings,
  profile,
  nowMillis,
  lang,
  onOpenBooking,
  onCreateBooking,
}: BookingsTabProps) {
  const perms = usePermissions();
  const [viewMode, setViewMode] = useState<'BOOKINGS' | 'CALENDAR' | 'CLIENTS'>('BOOKINGS');
  const [query, setQuery] = useState('');
  const [filter, setFilter] = useState<FilterChip>('ALL');
  const currency = profile.currency || 'ج.م';

  const normalizedQuery = useMemo(() => normalizeArabicSearch(query), [query]);

  const filteredBookings = useMemo(() => {
    const startOfToday = new Date(nowMillis);
    startOfToday.setHours(0, 0, 0, 0);
    const todayMs = startOfToday.getTime();

    return bookings
      .filter((b) => {
        const fin = calculateFinancials(b);
        if (filter === 'CONFIRMED' && b.status !== 'CONFIRMED') return false;
        if (filter === 'PENDING' && b.status !== 'PENDING') return false;
        if (filter === 'COMPLETED' && b.status !== 'COMPLETED') return false;
        if (filter === 'CANCELLED' && b.status !== 'CANCELLED') return false;
        if (filter === 'BALANCE_DUE' && (fin.remaining <= 0 || b.status === 'CANCELLED')) return false;
        if (filter === 'UPCOMING' && (b.sessionDateMillis < todayMs || b.status === 'CANCELLED' || b.status === 'COMPLETED')) {
          return false;
        }

        if (!normalizedQuery) return true;
        return (
          containsArabicQuery(b.clientName, normalizedQuery) ||
          containsArabicQuery(b.receiptNumber, normalizedQuery) ||
          containsArabicQuery(b.clientPhone, normalizedQuery) ||
          containsArabicQuery(b.clientPhone2, normalizedQuery) ||
          containsArabicQuery(b.packageName, normalizedQuery) ||
          containsArabicQuery(b.location, normalizedQuery) ||
          containsArabicQuery(b.photographerName, normalizedQuery)
        );
      })
      .sort((a, b) => b.sessionDateMillis - a.sessionDateMillis);
  }, [bookings, filter, normalizedQuery, nowMillis]);

  const clients = useMemo(() => {
    const all = aggregateClients(bookings);
    if (!normalizedQuery) return all;
    return all.filter(
      (c) =>
        containsArabicQuery(c.name, normalizedQuery) ||
        containsArabicQuery(c.primaryPhone, normalizedQuery) ||
        containsArabicQuery(c.secondaryPhone, normalizedQuery)
    );
  }, [bookings, normalizedQuery]);

  const filterChips: Array<{ id: FilterChip; ar: string; en: string }> = [
    { id: 'ALL', ar: 'الكل', en: 'All' },
    { id: 'UPCOMING', ar: 'قادم', en: 'Upcoming' },
    { id: 'CONFIRMED', ar: 'مؤكد', en: 'Confirmed' },
    { id: 'PENDING', ar: 'بانتظار العربون', en: 'Pending' },
    { id: 'BALANCE_DUE', ar: 'عليه متبقي', en: 'Balance Due' },
    { id: 'COMPLETED', ar: 'مكتمل', en: 'Completed' },
    { id: 'CANCELLED', ar: 'ملغي', en: 'Cancelled' },
  ];

  const statusPillClass = (status: Booking['status']) => {
    switch (status) {
      case 'COMPLETED':
        return 'pill-emerald';
      case 'PENDING':
        return 'pill-amber';
      case 'CANCELLED':
        return 'pill-crimson';
      case 'IN_PROGRESS':
        return 'pill-indigo';
      default:
        return 'pill-accent';
    }
  };

  return (
    <div className="screen-body">
      <div className="row-between">
        <div
          style={{
            display: 'grid',
            gridTemplateColumns: '1fr 1fr',
            gap: 4,
            background: 'var(--surface-2)',
            padding: 4,
            borderRadius: 13,
            flex: 1,
          }}
        >
          <button
            type="button"
            className={`btn btn-sm ${viewMode === 'BOOKINGS' ? 'btn-primary' : ''}`}
            style={{ background: viewMode === 'BOOKINGS' ? undefined : 'transparent' }}
            onClick={() => setViewMode('BOOKINGS')}
          >
            {lang === 'en' ? `Bookings (${bookings.length})` : `الحجوزات (${bookings.length})`}
          </button>
          <button
            type="button"
            data-testid="bookings-calendar-toggle"
            className={`btn btn-sm ${viewMode === 'CALENDAR' ? 'btn-primary' : ''}`}
            style={{ background: viewMode === 'CALENDAR' ? undefined : 'transparent' }}
            onClick={() => setViewMode('CALENDAR')}
          >
            <CalendarDays size={14} />
            <span>{lang === 'en' ? 'Calendar' : 'التقويم'}</span>
          </button>
          {perms.canSeeClientsDirectory && (
          <button
            type="button"
            className={`btn btn-sm ${viewMode === 'CLIENTS' ? 'btn-primary' : ''}`}
            style={{ background: viewMode === 'CLIENTS' ? undefined : 'transparent' }}
            onClick={() => setViewMode('CLIENTS')}
          >
            <Users size={14} />
            <span>{lang === 'en' ? `Clients (${clients.length})` : `العملاء (${clients.length})`}</span>
          </button>
          )}
        </div>
        {perms.canCreateAndEditBookings && (
          <button type="button" className="btn btn-primary btn-sm" onClick={onCreateBooking}>
            <Plus size={16} />
            <span>{lang === 'en' ? 'New' : 'جديد'}</span>
          </button>
        )}
      </div>

      {viewMode === 'CALENDAR' && (
        <MonthCalendar
          items={bookings.map((b) => ({
            id: b.id,
            dateMillis: b.sessionDateMillis,
            title: b.clientName || (lang === 'en' ? 'Client' : 'عميل'),
            subtitle: [b.occasionType, b.packageName, b.location].filter(Boolean).join(' • '),
            cancelled: b.status === 'CANCELLED',
          }))}
          nowMillis={nowMillis}
          lang={lang}
          onOpen={(id) => {
            const b = bookings.find((x) => x.id === id);
            if (b) onOpenBooking(b);
          }}
        />
      )}

      {viewMode !== 'CALENDAR' && (
      <div style={{ position: 'relative' }}>
        <Search
          size={17}
          style={{
            position: 'absolute',
            top: '50%',
            insetInlineStart: 12,
            transform: 'translateY(-50%)',
            color: 'var(--muted)',
            pointerEvents: 'none',
          }}
        />
        <input
          type="search"
          className="field-input"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder={
            viewMode === 'BOOKINGS'
              ? lang === 'en'
                ? 'Search client, receipt #, phone, venue...'
                : 'ابحث باسم العميل، رقم الإيصال، الموبايل، المكان...'
              : lang === 'en'
                ? 'Search clients...'
                : 'ابحث في العملاء بالاسم أو الرقم...'
          }
          style={{ paddingInlineStart: 38 }}
        />
      </div>
      )}

      {viewMode === 'BOOKINGS' && (
        <>
          <div className="chips-scroll">
            {filterChips.filter((chip) => chip.id !== 'BALANCE_DUE' || perms.canSeeBookingMoney).map((chip) => (
              <button
                key={chip.id}
                type="button"
                className={`chip ${filter === chip.id ? 'active' : ''}`}
                onClick={() => setFilter(chip.id)}
              >
                {lang === 'en' ? chip.en : chip.ar}
              </button>
            ))}
          </div>

          {filteredBookings.length === 0 ? (
            <div className="card" style={{ textAlign: 'center', padding: 24 }}>
              <div style={{ fontWeight: 700 }}>{lang === 'en' ? 'No matching bookings' : 'لا توجد حجوزات مطابقة'}</div>
            </div>
          ) : (
            filteredBookings.map((b) => {
              const fin = calculateFinancials(b);
              const pct = fin.finalTotal > 0 ? Math.min(100, Math.round((fin.depositAmount / fin.finalTotal) * 100)) : 100;
              const dateText =
                b.sessionDateMillis > 0
                  ? new Intl.DateTimeFormat(lang === 'en' ? 'en-GB' : 'ar-EG', {
                      weekday: 'short',
                      year: 'numeric',
                      month: 'short',
                      day: 'numeric',
                      ...(b.hasExplicitTime ? { hour: '2-digit', minute: '2-digit' } : {}),
                    }).format(new Date(b.sessionDateMillis))
                  : '—';
              const activeSessions = Object.values(b.locationSessions || {}).filter((s) => s.isOnSite);

              return (
                <div
                  key={b.id}
                  className="card card-press"
                  onClick={() => onOpenBooking(b)}
                  style={{ cursor: 'pointer', display: 'flex', flexDirection: 'column', gap: 9 }}
                >
                  <div className="row-between">
                    <span className="pill pill-muted mono" style={{ fontSize: 11.5 }}>
                      #{b.receiptNumber || '—'}
                    </span>
                    <div className="row-wrap">
                      {activeSessions.length > 0 && (
                        <span className="pill pill-emerald">
                          <span className="live-dot online" />
                          {lang === 'en' ? 'On-Site' : 'بالموقع'}
                        </span>
                      )}
                      <span className={`pill ${statusPillClass(b.status)}`}>
                        {getBookingStatusLabel(b.status, lang)}
                      </span>
                    </div>
                  </div>

                  <div>
                    <div style={{ fontWeight: 800, fontSize: 16 }}>{b.clientName}</div>
                    <div className="muted-text" style={{ marginTop: 2 }}>
                      {b.packageName}
                      {b.photographerName ? ` • ${b.photographerName}` : ''}
                    </div>
                  </div>

                  <div className="muted-text" style={{ fontSize: 12.5 }}>
                    {dateText}
                    {b.location ? ` • ${b.location}` : ''}
                  </div>

                  {perms.canSeeBookingMoney && (<>
                  <div className="progress-track">
                    <div className="progress-fill" style={{ width: `${pct}%` }} />
                  </div>

                  <div className="row-between" style={{ fontSize: 12.5 }}>
                    <span>
                      <span className="muted-text">{lang === 'en' ? 'Paid: ' : 'المدفوع: '}</span>
                      <strong className="mono" style={{ color: 'var(--emerald)' }}>
                        {formatMoney(fin.depositAmount, currency, lang)}
                      </strong>
                    </span>
                    <span>
                      <span className="muted-text">{lang === 'en' ? 'Remaining: ' : 'المتبقي: '}</span>
                      <strong
                        className="mono"
                        style={{ color: fin.remaining > 0 ? 'var(--crimson)' : 'var(--emerald)' }}
                      >
                        {formatMoney(fin.remaining, currency, lang)}
                      </strong>
                    </span>
                  </div>
                  </>)}
                </div>
              );
            })
          )}
        </>
      )}

      {viewMode === 'CLIENTS' && perms.canSeeClientsDirectory && (
        <>
          {clients.length === 0 ? (
            <div className="card" style={{ textAlign: 'center', padding: 24 }}>
              <div style={{ fontWeight: 700 }}>{lang === 'en' ? 'No clients yet' : 'لا يوجد عملاء مسجلون'}</div>
            </div>
          ) : (
            clients.map((c) => {
              const phone = extractPhones(c.primaryPhone, c.secondaryPhone)[0] ?? '';
              const wa = toWhatsAppDigits(phone);
              return (
                <div key={c.key} className="card" style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                  <div className="row-between">
                    <div>
                      <div style={{ fontWeight: 800, fontSize: 15.5 }}>{c.name}</div>
                      <div className="muted-text mono" style={{ fontSize: 12.5 }}>
                        {phone || '—'} • {c.bookingsCount} {lang === 'en' ? 'session(s)' : 'حجز'}
                      </div>
                    </div>
                    <div className="row-wrap">
                      {phone && (
                        <a href={`tel:${phone}`} className="btn btn-sm btn-soft" aria-label="Call">
                          <Phone size={15} />
                        </a>
                      )}
                      {wa && (
                        <a
                          href={`https://wa.me/${wa}`}
                          target="_blank"
                          rel="noreferrer"
                          className="btn btn-sm btn-emerald"
                          aria-label="WhatsApp"
                        >
                          <MessageCircle size={15} />
                        </a>
                      )}
                    </div>
                  </div>
                  <div className="row-between" style={{ fontSize: 12.5 }}>
                    <span>
                      <span className="muted-text">{lang === 'en' ? 'Paid: ' : 'المدفوع: '}</span>
                      <strong className="mono" style={{ color: 'var(--emerald)' }}>
                        {formatMoney(c.totalPaid, currency, lang)}
                      </strong>
                    </span>
                    <span>
                      <span className="muted-text">{lang === 'en' ? 'Due: ' : 'المتبقي: '}</span>
                      <strong className="mono" style={{ color: c.remaining > 0 ? 'var(--crimson)' : 'var(--emerald)' }}>
                        {formatMoney(c.remaining, currency, lang)}
                      </strong>
                    </span>
                  </div>
                </div>
              );
            })
          )}
        </>
      )}
    </div>
  );
}
