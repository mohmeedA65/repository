import type { ReactNode } from 'react';
import type { BusinessWords } from '../lib/businessWords';

/** One card of the analysis: what it is about, the numbers, then which days and records they come from. */
export function AnalysisCard({ title, hint, source, testId, children }: { title: string; hint?: string; source?: string; testId?: string; children?: ReactNode }) {
  return (
    <section className="card stack" data-testid={testId}>
      <div>
        <strong>{title}</strong>
        {hint && <div className="muted-text">{hint}</div>}
      </div>
      {children}
      {source && <p className="source-line">{source}</p>}
    </section>
  );
}

/** A small number under its name. */
export function Figure({ name, value, hint, tone }: { name: string; value: string; hint?: string; tone?: 'BAD' }) {
  return (
    <div>
      <span className="muted-text">{name}</span>
      <strong className="mono" style={{ color: tone === 'BAD' ? 'var(--crimson)' : undefined }}>{value}</strong>
      {hint && <span className="small-text">{hint}</span>}
    </div>
  );
}

export function Key({ items }: { items: Array<{ color: string; name: string; value?: string }> }) {
  return (
    <div className="chart-key">
      {items.map((k) => (
        <span key={k.name}>
          <i style={{ background: k.color }} />
          {k.name}
          {k.value !== undefined && <strong className="mono">{k.value}</strong>}
        </span>
      ))}
    </div>
  );
}

/** Round lines for the scale, three or four of them, always with zero. */
export function scaleOf(values: number[]): number[] {
  const top = Math.max(0, ...values);
  const bottom = Math.min(0, ...values);
  if (top === bottom) return [0, 1];
  const rough = (top - bottom) / 3;
  const power = 10 ** Math.floor(Math.log10(rough));
  const step = [1, 2, 2.5, 5, 10].map((m) => m * power).find((s) => s >= rough * 0.999) ?? 10 * power;
  const first = Math.floor(bottom / step);
  return Array.from({ length: Math.ceil(top / step) - first + 1 }, (_, i) => (first + i) * step);
}

/** "80 ألف", "1.2 مليون" on the side of a chart. */
export function shortMoney(value: number, t: BusinessWords): string {
  const size = Math.abs(value);
  if (size >= 1_000_000) return t.say(`${t.number(value / 1_000_000)} مليون`, `${t.number(value / 1_000_000)}M`);
  return size >= 1000 ? t.say(`${t.number(value / 1000)} ألف`, `${t.number(value / 1000)}K`) : t.number(value);
}

/** Under a column: the number of the month in Arabic, three letters in English. */
export const shortMonth = (month: number, t: BusinessWords): string => t.say(String((month % 12) + 1), t.monthName(month % 12).slice(0, 3));

export interface Column {
  id: number;
  /** Short, under the column. */
  name: string;
  /** For people who listen to the screen: the full name and the numbers. */
  spoken: string;
  values: Array<{ value: number; color: string }>;
}

/** Columns above and below one zero line. Tapping one shows its numbers beside the key. */
export function ColumnChart({ columns, selected, onSelect, tick, height = 116 }: { columns: Column[]; selected: number | null; onSelect: (id: number) => void; tick: (value: number) => string; height?: number }) {
  const lines = scaleOf(columns.flatMap((c) => c.values.map((v) => v.value)));
  const [bottom, top] = [lines[0], lines[lines.length - 1]];
  const at = (value: number) => ((value - bottom) / (top - bottom)) * height;
  // The scale has its own room beside the columns, as wide as its longest number.
  const scale = Math.max(...lines.map((line) => tick(line).length)) * 6.4 + 8;
  return (
    <div className="columns" style={{ paddingTop: 8, paddingInlineStart: scale }}>
      {lines.map((line) => (
        <div key={line} className="columns-line" data-zero={line === 0} style={{ top: 8 + height - at(line), insetInlineStart: scale }}>
          <span className="mono" style={{ width: scale }}>{tick(line)}</span>
        </div>
      ))}
      {columns.map((c) => (
        <button key={c.id} type="button" aria-pressed={c.id === selected} aria-label={c.spoken} onClick={() => onSelect(c.id)}>
          <span className="columns-plot" style={{ height }}>
            {c.values.map((v, i) => (
              <span key={i}>
                {v.value !== 0 && (
                  <i
                    data-below={v.value < 0}
                    style={{ background: v.color, height: Math.max(2, at(Math.abs(v.value)) - at(0)), bottom: v.value < 0 ? undefined : at(0), top: v.value < 0 ? height - at(0) : undefined }}
                  />
                )}
              </span>
            ))}
          </span>
          <span className="columns-name">{c.name}</span>
        </button>
      ))}
    </div>
  );
}

/** "أجور المصورين ...... 12,000" over a bar of its share. */
export function Part({ name, hint, value, share, color, strong = false }: { name: string; hint?: string; value: string; share: number | null; color?: string; strong?: boolean }) {
  return (
    <div className="part">
      <div className="row-between">
        <span style={{ fontWeight: strong ? 800 : undefined, overflowWrap: 'anywhere' }}>{name}</span>
        <strong className="mono" style={{ flex: 'none' }}>{value}</strong>
      </div>
      {share !== null && (
        <div className="progress-track">
          <div className="progress-fill" style={{ width: `${Math.min(100, Math.max(share > 0 ? 1.5 : 0, share * 100))}%`, background: color }} />
        </div>
      )}
      {hint && <div className="muted-text">{hint}</div>}
    </div>
  );
}
