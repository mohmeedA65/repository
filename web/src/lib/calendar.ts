/** A local calendar day, e.g. "2026-12-18". */
export function dayKey(millis: number): string {
  const d = new Date(millis);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/**
 * The days shown for one month, in weeks that start on Saturday (as Egyptian calendars do).
 * Leading and trailing cells are null.
 */
export function monthGrid(year: number, month: number): Array<number | null> {
  const first = new Date(year, month, 1);
  const daysInMonth = new Date(year, month + 1, 0).getDate();
  const lead = (first.getDay() + 1) % 7; // Saturday = 0
  const cells: Array<number | null> = Array.from({ length: lead }, () => null);
  for (let day = 1; day <= daysInMonth; day += 1) cells.push(day);
  while (cells.length % 7 !== 0) cells.push(null);
  return cells;
}

/** Groups items by their local day. */
export function groupByDay<T>(items: T[], dateOf: (item: T) => number): Map<string, T[]> {
  const out = new Map<string, T[]>();
  for (const item of items) {
    const millis = dateOf(item);
    if (!millis) continue;
    const key = dayKey(millis);
    const list = out.get(key);
    if (list) list.push(item);
    else out.set(key, [item]);
  }
  for (const list of out.values()) list.sort((a, b) => dateOf(a) - dateOf(b));
  return out;
}
