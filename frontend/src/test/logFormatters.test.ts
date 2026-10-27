import { describe, it, expect } from 'vitest';
import {
  formatLogDate,
  formatLogTime,
  formatFullDateTime,
  getCalendarDayRange,
  shiftDateYmd,
  getTodayYmd,
  formatBucketRange,
} from '../utils/logFormatters';

describe('logFormatters', () => {
  const testIso = '2026-10-27T08:30:45.123Z';

  it('formats log date with day, month, year', () => {
    const formatted = formatLogDate(testIso);
    expect(formatted).toMatch(/27 Oct 2026/);
  });

  it('formats log time with and without milliseconds', () => {
    const timeWithMillis = formatLogTime(testIso, true);
    expect(timeWithMillis).toMatch(/\d{2}:\d{2}:\d{2}\.123/);

    const timeWithoutMillis = formatLogTime(testIso, false);
    expect(timeWithoutMillis).toMatch(/\d{2}:\d{2}:\d{2}$/);
  });

  it('formats full date and time', () => {
    const full = formatFullDateTime(testIso);
    expect(full).toContain('27 Oct 2026');
    expect(full).toContain('.123');
  });

  it('handles null and invalid dates gracefully', () => {
    expect(formatLogDate(null)).toBe('--');
    expect(formatLogTime(undefined)).toBe('--');
    expect(formatFullDateTime('')).toBe('--');
    expect(formatLogDate('invalid-date')).toBe('invalid-date');
  });

  it('derives calendar day range in local time', () => {
    const range = getCalendarDayRange('2026-10-26');
    expect(range.from).toBeDefined();
    expect(range.to).toBeDefined();

    const start = new Date(range.from);
    const end = new Date(range.to);
    expect(end.getTime()).toBeGreaterThan(start.getTime());
  });

  it('shifts date correctly', () => {
    expect(shiftDateYmd('2026-10-26', 1)).toBe('2026-10-27');
    expect(shiftDateYmd('2026-10-26', -1)).toBe('2026-10-25');
  });

  it('gets today YMD', () => {
    const today = getTodayYmd();
    expect(today).toMatch(/^\d{4}-\d{2}-\d{2}$/);
  });

  it('formats bucket range for single-day and multi-day', () => {
    const startSame = '2026-10-26T10:00:00.000Z';
    const endSame = '2026-10-26T10:05:00.000Z';
    const rangeStr = formatBucketRange(startSame, endSame);
    expect(rangeStr).toContain('26 Oct 2026');

    const startDiff = '2026-10-24T12:00:00.000Z';
    const endDiff = '2026-10-26T12:00:00.000Z';
    const rangeDiffStr = formatBucketRange(startDiff, endDiff);
    expect(rangeDiffStr).toContain('24 Oct 2026');
    expect(rangeDiffStr).toContain('26 Oct 2026');
  });
});
