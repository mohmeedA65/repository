import { describe, expect, it } from 'vitest';
import { dayKey, groupByDay, monthGrid } from '../calendar';

describe('calendar', () => {
  it('starts weeks on Saturday', () => {
    // 1 December 2026 is a Tuesday: Sat, Sun, Mon are blank.
    const grid = monthGrid(2026, 11);
    expect(grid.slice(0, 4)).toEqual([null, null, null, 1]);
    expect(grid.length % 7).toBe(0);
    expect(grid.filter((d) => d !== null)).toHaveLength(31);
  });

  it('groups orders by their day, earliest first', () => {
    const at = (day: number, hour: number) => new Date(2026, 11, day, hour).getTime();
    const groups = groupByDay(
      [{ id: 'b', t: at(18, 19) }, { id: 'a', t: at(18, 10) }, { id: 'c', t: at(20, 18) }, { id: 'none', t: 0 }],
      (x) => x.t
    );
    expect(groups.get(dayKey(at(18, 0)))?.map((x) => x.id)).toEqual(['a', 'b']);
    expect(groups.get('2026-12-20')?.map((x) => x.id)).toEqual(['c']);
    expect(groups.size).toBe(2);
  });
});
