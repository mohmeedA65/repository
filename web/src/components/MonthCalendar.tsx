import { ChevronLeft, ChevronRight } from 'lucide-react';
import { useMemo, useState } from 'react';
import { dayKey, groupByDay, monthGrid } from '../lib/calendar';

type Lang = 'ar' | 'en';

export interface CalendarItem {
  id: string;
  dateMillis: number;
  /** False when only the day is known, so no hour is shown. */
  hasTime: boolean;
  title: string;
  subtitle?: string;
  /** Cancelled items are shown struck through and do not mark the day as busy. */
  cancelled?: boolean;
}

/** A month at a glance: busy days are marked, and tapping a day lists its orders. */
export function MonthCalendar({
  items,
  nowMillis,
  lang,
  onOpen,
}: {
  items: CalendarItem[];
  nowMillis: number;
  lang: Lang;
  onOpen: (id: string) => void;
}) {
  const today = new Date(nowMillis);
  const [cursor, setCursor] = useState({ year: today.getFullYear(), month: today.getMonth() });
  const [selected, setSelected] = useState(dayKey(nowMillis));
  const byDay = useMemo(() => groupByDay(items, (i) => i.dateMillis), [items]);
  const grid = useMemo(() => monthGrid(cursor.year, cursor.month), [cursor]);
  const locale = lang === 'en' ? 'en-GB' : 'ar-EG-u-nu-latn';
  const monthTitle = new Intl.DateTimeFormat(locale, { month: 'long', year: 'numeric' }).format(new Date(cursor.year, cursor.month, 1));
  const weekdays = Array.from({ length: 7 }, (_, i) =>
    new Intl.DateTimeFormat(locale, { weekday: 'narrow' }).format(new Date(2026, 11, 19 + i)) // 19 Dec 2026 is a Saturday
  );
  const shift = (delta: number) =>
    setCursor(({ year, month }) => {
      const d = new Date(year, month + delta, 1);
      return { year: d.getFullYear(), month: d.getMonth() };
    });
  const monthCount = items.filter((i) => {
    if (i.cancelled || !i.dateMillis) return false;
    const d = new Date(i.dateMillis);
    return d.getFullYear() === cursor.year && d.getMonth() === cursor.month;
  }).length;
  const dayItems = byDay.get(selected) ?? [];
  const todayKey = dayKey(nowMillis);
  const isRtl = lang !== 'en';
  const Prev = isRtl ? ChevronRight : ChevronLeft;
  const Next = isRtl ? ChevronLeft : ChevronRight;

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }} data-testid="month-calendar">
      <div className="card" style={{ padding: 12 }}>
        <div className="row-between" style={{ marginBottom: 8 }}>
          <button type="button" className="btn btn-soft btn-sm btn-icon" aria-label={lang === 'en' ? 'Previous month' : 'الشهر اللي فات'} onClick={() => shift(-1)}>
            <Prev size={16} />
          </button>
          <div style={{ textAlign: 'center' }}>
            <strong style={{ fontSize: 17 }}>{monthTitle}</strong>
            <div className="muted-text" style={{ fontSize: 12 }}>
              {lang === 'en' ? `${monthCount} order(s) this month` : `${monthCount} أوردر في الشهر ده`}
            </div>
          </div>
          <button type="button" className="btn btn-soft btn-sm btn-icon" aria-label={lang === 'en' ? 'Next month' : 'الشهر الجاي'} onClick={() => shift(1)}>
            <Next size={16} />
          </button>
        </div>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(7, 1fr)', gap: 4, textAlign: 'center' }}>
          {weekdays.map((w, i) => (
            <div key={`w${i}`} className="muted-text" style={{ fontSize: 11.5, fontWeight: 700, padding: '2px 0' }}>{w}</div>
          ))}
          {grid.map((day, i) => {
            if (day === null) return <div key={`e${i}`} />;
            const key = dayKey(new Date(cursor.year, cursor.month, day).getTime());
            const count = (byDay.get(key) ?? []).filter((x) => !x.cancelled).length;
            const isSelected = key === selected;
            const isToday = key === todayKey;
            return (
              <button
                key={key}
                type="button"
                data-testid={`calendar-day-${key}`}
                data-busy={count > 0 ? 'true' : 'false'}
                onClick={() => setSelected(key)}
                style={{
                  position: 'relative',
                  aspectRatio: '1',
                  borderRadius: 13,
                  border: isToday ? '1.5px solid var(--accent)' : '1px solid transparent',
                  background: isSelected ? 'var(--accent)' : count > 0 ? 'var(--accent-soft)' : 'transparent',
                  color: isSelected ? 'var(--on-accent, #111)' : count > 0 ? 'var(--on-accent-soft)' : 'inherit',
                  fontWeight: count > 0 || isToday ? 800 : 500,
                  fontSize: 15.5,
                  cursor: 'pointer',
                  padding: 0,
                }}
              >
                {new Intl.NumberFormat(locale).format(day)}
                {count > 0 && (
                  <span
                    style={{
                      position: 'absolute',
                      bottom: 5,
                      insetInline: 0,
                      textAlign: 'center',
                      fontSize: 10,
                      fontWeight: 800,
                      lineHeight: 1,
                    }}
                  >
                    {count > 1 ? `●${count}` : '●'}
                  </span>
                )}
              </button>
            );
          })}
        </div>
      </div>

      <div className="section-title">
        {new Intl.DateTimeFormat(locale, { weekday: 'long', day: 'numeric', month: 'long' }).format(new Date(`${selected}T12:00:00`))}
      </div>
      {dayItems.length === 0 ? (
        <div className="card muted-text" style={{ textAlign: 'center' }} data-testid="calendar-day-empty">
          {lang === 'en' ? 'No orders on this day ✓ free' : 'مفيش أوردرات اليوم ده ✓ فاضي'}
        </div>
      ) : (
        dayItems.map((item) => (
          <div
            key={item.id}
            className="card card-press row-between"
            style={{ cursor: 'pointer', opacity: item.cancelled ? 0.6 : 1 }}
            onClick={() => onOpen(item.id)}
          >
            <div style={{ minWidth: 0 }}>
              <strong style={{ textDecoration: item.cancelled ? 'line-through' : undefined }}>{item.title}</strong>
              {item.subtitle && <div className="muted-text" style={{ fontSize: 12.5 }}>{item.subtitle}</div>}
            </div>
            <span className="mono" style={{ fontWeight: 700, flex: 'none' }}>
              {item.hasTime ? new Intl.DateTimeFormat(locale, { hour: 'numeric', minute: '2-digit' }).format(new Date(item.dateMillis)) : ''}
            </span>
          </div>
        ))
      )}
    </div>
  );
}
