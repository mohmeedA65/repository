import { MessageCircle, Phone, Search } from 'lucide-react';
import { useDeferredValue, useEffect, useMemo, useRef, useState } from 'react';
import { MonthCalendar } from './MonthCalendar';
import { DateBadge, EmptyState, Segments } from './ui';
import { usePermissions } from '../lib/roles';
import {
  aggregateClients,
  calculateFinancials,
  extractPhones,
  formatMoney,
  getBookingStatusLabel,
  normalizeArabicSearch,
  pendingDeliveries,
  toWhatsAppDigits,
} from '../lib/studioLogic';
import type { AppLanguage, Booking, StudioProfile } from '../types/studio';

export type BookingFilter = 'ALL' | 'UPCOMING' | 'PENDING' | 'BALANCE_DUE' | 'TO_DELIVER' | 'COMPLETED' | 'CANCELLED';

const PAGE = 60;

/** Draws a long list a page at a time as the person scrolls; the search and the counts still cover all of it. */
function usePaged<T>(items: T[], resetKey: string) {
  const [shown, setShown] = useState({ key: resetKey, count: PAGE });
  const count = shown.key === resetKey ? shown.count : PAGE;
  const more = items.length > count;
  const showMore = () => setShown({ key: resetKey, count: count + PAGE });
  const end = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    const el = end.current;
    if (!el || typeof IntersectionObserver === 'undefined') return undefined;
    const watcher = new IntersectionObserver((seen) => seen.some((e) => e.isIntersecting) && showMore(), { rootMargin: '900px' });
    watcher.observe(el);
    return () => watcher.disconnect();
  });
  return { visible: more ? items.slice(0, count) : items, left: Math.max(0, items.length - count), showMore, end };
}

/** A line break between the fields: a query never holds one, so it can't match across two of them. */
const searchWords = (fields: Array<string | undefined>) => fields.map((f) => normalizeArabicSearch(f)).join('\n');

interface BookingsTabProps {
  bookings: Booking[];
  profile: StudioProfile;
  nowMillis: number;
  lang: AppLanguage;
  /** The filter to open on, when another screen sent the person here. */
  initialFilter?: BookingFilter;
  onOpenBooking: (booking: Booking) => void;
}

export function BookingsTab({
  bookings,
  profile,
  nowMillis,
  lang,
  initialFilter = 'UPCOMING',
  onOpenBooking,
}: BookingsTabProps) {
  const perms = usePermissions();
  const [viewMode, setViewMode] = useState<'BOOKINGS' | 'CALENDAR' | 'CLIENTS'>('BOOKINGS');
  const [query, setQuery] = useState('');
  const [filter, setFilter] = useState<BookingFilter>(initialFilter);
  useEffect(() => setFilter(initialFilter), [initialFilter]);
  const today = new Date(nowMillis).setHours(0, 0, 0, 0);
  const currency = profile.currency || 'ج.م';

  const normalizedQuery = useDeferredValue(useMemo(() => normalizeArabicSearch(query), [query]));
  const words = useMemo(
    () =>
      new Map(
        bookings.map((b) => [
          b.id,
          searchWords([b.clientName, b.receiptNumber, b.clientPhone, b.clientPhone2, b.packageName, b.location, b.photographerName]),
        ])
      ),
    [bookings]
  );

  const filteredBookings = useMemo(() => {
    const toDeliver = new Set(filter === 'TO_DELIVER' ? pendingDeliveries(bookings, today).map((b) => b.id) : []);
    const isAhead = (b: Booking) =>
      (b.sessionDateMillis <= 0 || b.sessionDateMillis >= today) && b.status !== 'CANCELLED' && b.status !== 'COMPLETED';
    const list = bookings.filter((b) => {
      if (filter === 'PENDING' && b.status !== 'PENDING') return false;
      if (filter === 'COMPLETED' && b.status !== 'COMPLETED') return false;
      if (filter === 'CANCELLED' && b.status !== 'CANCELLED') return false;
      if (filter === 'BALANCE_DUE' && (calculateFinancials(b).remaining <= 0 || b.status === 'CANCELLED')) return false;
      if (filter === 'TO_DELIVER' && !toDeliver.has(b.id)) return false;
      if (filter === 'UPCOMING' && !isAhead(b)) return false;
      if (!normalizedQuery) return true;
      return (words.get(b.id) ?? '').includes(normalizedQuery);
    });
    // What comes next is read nearest first (a booking with no date goes last); history newest first.
    const nearestFirst = filter === 'UPCOMING' || filter === 'PENDING' || filter === 'TO_DELIVER';
    const key = (b: Booking) => b.sessionDateMillis || (nearestFirst ? Number.MAX_SAFE_INTEGER : 0);
    return list.sort((a, b) => (nearestFirst ? key(a) - key(b) : key(b) - key(a)));
  }, [bookings, words, filter, normalizedQuery, today]);

  const showClients = viewMode === 'CLIENTS';
  const allClients = useMemo(
    () =>
      showClients
        ? aggregateClients(bookings).map((client) => ({ client, words: searchWords([client.name, client.primaryPhone, client.secondaryPhone]) }))
        : [],
    [bookings, showClients]
  );
  const clients = useMemo(
    () => allClients.filter((c) => c.words.includes(normalizedQuery)).map((c) => c.client),
    [allClients, normalizedQuery]
  );
  const bookingPages = usePaged(filteredBookings, `${filter}|${normalizedQuery}`);
  const clientPages = usePaged(clients, normalizedQuery);
  const dayFormats = useMemo(() => {
    const locale = lang === 'en' ? 'en-GB' : 'ar-EG-u-nu-latn';
    return {
      day: new Intl.DateTimeFormat(locale, { weekday: 'long' }),
      time: new Intl.DateTimeFormat(locale, { weekday: 'long', hour: 'numeric', minute: '2-digit' }),
    };
  }, [lang]);
  const moreButton = (pages: { left: number; showMore: () => void; end: React.RefObject<HTMLButtonElement | null> }) =>
    pages.left > 0 && (
      <button ref={pages.end} type="button" className="btn btn-soft" data-testid="show-more" onClick={pages.showMore}>
        {lang === 'en' ? `Show more (${pages.left} left)` : `اعرض أكتر (باقي ${pages.left})`}
      </button>
    );

  const filterChips: Array<{ id: BookingFilter; ar: string; en: string }> = [
    { id: 'UPCOMING', ar: 'الجاي', en: 'Upcoming' },
    { id: 'ALL', ar: 'الكل', en: 'All' },
    { id: 'PENDING', ar: 'مستني العربون', en: 'Waiting for deposit' },
    { id: 'BALANCE_DUE', ar: 'عليه باقي', en: 'Balance due' },
    { id: 'TO_DELIVER', ar: 'مستني التسليم', en: 'To deliver' },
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
      <Segments
        value={viewMode}
        onChange={setViewMode}
        options={[
          { id: 'BOOKINGS', label: lang === 'en' ? 'Bookings' : 'الحجوزات' },
          { id: 'CALENDAR', label: lang === 'en' ? 'Calendar' : 'التقويم', testId: 'bookings-calendar-toggle' },
          ...(perms.canSeeClientsDirectory ? [{ id: 'CLIENTS' as const, label: lang === 'en' ? 'Clients' : 'العملاء' }] : []),
        ]}
      />

      {viewMode === 'CALENDAR' && (
        <MonthCalendar
          items={bookings.map((b) => ({
            id: b.id,
            dateMillis: b.sessionDateMillis,
            hasTime: b.hasExplicitTime,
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
        <div className="search-field">
          <Search size={18} />
          <input
            type="search"
            className="field-input"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder={
              viewMode === 'BOOKINGS'
                ? lang === 'en' ? 'Client, phone, receipt number or place' : 'اسم العميل أو موبايله أو رقم الإيصال'
                : lang === 'en' ? 'Client name or phone' : 'اسم العميل أو موبايله'
            }
          />
        </div>
      )}

      {viewMode === 'BOOKINGS' && (
        <>
          <div className="chips-scroll">
            {filterChips
              .filter((chip) => chip.id !== 'BALANCE_DUE' || perms.canSeeBookingMoney)
              .map((chip) => (
                <button
                  key={chip.id}
                  type="button"
                  className={`chip ${filter === chip.id ? 'active' : ''}`}
                  aria-pressed={filter === chip.id}
                  data-testid={`filter-${chip.id}`}
                  onClick={() => setFilter(chip.id)}
                >
                  {lang === 'en' ? chip.en : chip.ar}
                </button>
              ))}
          </div>

          {filteredBookings.length === 0 ? (
            <EmptyState
              title={lang === 'en' ? 'No bookings here' : 'مفيش حجوزات هنا'}
              hint={
                normalizedQuery
                  ? lang === 'en' ? 'Try another name or number, or search in "All".' : 'جرّب اسم أو رقم تاني، أو دوّر في «الكل».'
                  : undefined
              }
            />
          ) : (
            bookingPages.visible.map((b) => {
              const fin = calculateFinancials(b);
              const pct = fin.finalTotal > 0 ? Math.min(100, Math.round((fin.depositAmount / fin.finalTotal) * 100)) : 0;
              const when = b.sessionDateMillis
                ? (b.hasExplicitTime ? dayFormats.time : dayFormats.day).format(b.sessionDateMillis)
                : '';
              const onSite = Object.values(b.locationSessions || {}).some((s) => s.isOnSite);
              return (
                <div key={b.id} className="card card-press stack" data-testid={`booking-${b.id}`} onClick={() => onOpenBooking(b)}>
                  <div className="booking-row">
                    <DateBadge millis={b.sessionDateMillis} lang={lang} past={b.sessionDateMillis < today || b.status === 'CANCELLED'} />
                    <div className="booking-main">
                      <div className="booking-name">{b.clientName}</div>
                      <div className="muted-text">{[when, b.location || b.packageName].filter(Boolean).join(lang === 'en' ? ', ' : '، ')}</div>
                      <div className="row-wrap" style={{ marginTop: 4, gap: 6 }}>
                        <span className={`pill ${statusPillClass(b.status)}`}>{getBookingStatusLabel(b.status, lang)}</span>
                        {onSite && (
                          <span className="pill pill-emerald">
                            <span className="live-dot online" />
                            {lang === 'en' ? 'On site' : 'في المكان'}
                          </span>
                        )}
                      </div>
                    </div>
                  </div>
                  {perms.canSeeBookingMoney && fin.finalTotal > 0 && b.status !== 'CANCELLED' && (
                    <>
                      <div className="progress-track">
                        <div className="progress-fill" style={{ width: `${pct}%` }} />
                      </div>
                      <div className="row-between muted-text">
                        <span>
                          {lang === 'en' ? 'Paid ' : 'اتدفع '}
                          <strong className="mono" style={{ color: 'var(--ink)' }}>{formatMoney(fin.depositAmount, currency, lang)}</strong>
                        </span>
                        {fin.remaining > 0 ? (
                          <span>
                            {lang === 'en' ? 'Left ' : 'باقي '}
                            <strong className="mono" style={{ color: 'var(--crimson)' }}>{formatMoney(fin.remaining, currency, lang)}</strong>
                          </span>
                        ) : (
                          <strong style={{ color: 'var(--emerald)' }}>{lang === 'en' ? 'Fully paid' : 'خالص'}</strong>
                        )}
                      </div>
                    </>
                  )}
                </div>
              );
            })
          )}
          {moreButton(bookingPages)}
        </>
      )}

      {viewMode === 'CLIENTS' && perms.canSeeClientsDirectory && (
        <>
          <div className="muted-text">{lang === 'en' ? `${clients.length} client(s)` : `${clients.length} عميل`}</div>
          {clients.length === 0 ? (
            <EmptyState title={lang === 'en' ? 'No clients here' : 'مفيش عملاء هنا'} />
          ) : (
            clientPages.visible.map((c) => {
              const phone = extractPhones(c.primaryPhone, c.secondaryPhone)[0] ?? '';
              const wa = toWhatsAppDigits(phone);
              return (
                <div key={c.key} className="card row-between">
                  <div style={{ minWidth: 0 }}>
                    <div className="booking-name">{c.name}</div>
                    <div className="muted-text">
                      {lang === 'en' ? `${c.bookingsCount} booking(s)` : `${c.bookingsCount} حجز`}
                      {lang === 'en' ? ', ' : '، '}
                      {c.remaining > 0 ? (
                        <strong style={{ color: 'var(--crimson)' }}>
                          {lang === 'en' ? 'owes ' : 'باقي عليه '}
                          {formatMoney(c.remaining, currency, lang)}
                        </strong>
                      ) : (
                        <span>
                          {lang === 'en' ? 'paid ' : 'دفع '}
                          {formatMoney(c.totalPaid, currency, lang)}
                        </span>
                      )}
                    </div>
                  </div>
                  <div style={{ display: 'flex', gap: 8, flex: 'none' }}>
                    {phone && (
                      <a href={`tel:${phone}`} className="btn btn-sm btn-icon btn-soft" aria-label={lang === 'en' ? 'Call' : 'اتصال'}>
                        <Phone size={17} />
                      </a>
                    )}
                    {wa && (
                      <a
                        href={`https://wa.me/${wa}`}
                        target="_blank"
                        rel="noreferrer"
                        className="btn btn-sm btn-icon btn-emerald"
                        aria-label={lang === 'en' ? 'WhatsApp' : 'واتساب'}
                      >
                        <MessageCircle size={17} />
                      </a>
                    )}
                  </div>
                </div>
              );
            })
          )}
          {moreButton(clientPages)}
        </>
      )}
    </div>
  );
}
