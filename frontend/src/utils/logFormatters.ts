/**
 * Shared utility functions for formatting and manipulating log timestamps and calendar dates.
 */

const MONTH_NAMES = [
  'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
  'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec',
];

/**
 * Returns formatted date string, e.g. "27 Oct 2026".
 */
export function formatLogDate(isoString: string | null | undefined): string {
  if (!isoString) return '--';
  try {
    const d = new Date(isoString);
    if (isNaN(d.getTime())) return isoString;
    const day = d.getDate();
    const month = MONTH_NAMES[d.getMonth()];
    const year = d.getFullYear();
    return `${day} ${month} ${year}`;
  } catch {
    return String(isoString);
  }
}

/**
 * Returns formatted time string with milliseconds, e.g. "07:09:12.345".
 */
export function formatLogTime(isoString: string | null | undefined, includeMillis = true): string {
  if (!isoString) return '--';
  try {
    const d = new Date(isoString);
    if (isNaN(d.getTime())) return isoString;
    const hours = String(d.getHours()).padStart(2, '0');
    const minutes = String(d.getMinutes()).padStart(2, '0');
    const seconds = String(d.getSeconds()).padStart(2, '0');
    if (!includeMillis) {
      return `${hours}:${minutes}:${seconds}`;
    }
    const millis = String(d.getMilliseconds()).padStart(3, '0');
    return `${hours}:${minutes}:${seconds}.${millis}`;
  } catch {
    return String(isoString);
  }
}

/**
 * Returns full readable date and time, e.g. "27 Oct 2026, 07:09:12.345".
 */
export function formatFullDateTime(isoString: string | null | undefined): string {
  if (!isoString) return '--';
  try {
    const d = new Date(isoString);
    if (isNaN(d.getTime())) return isoString;
    return `${formatLogDate(isoString)}, ${formatLogTime(isoString, true)}`;
  } catch {
    return String(isoString);
  }
}

/**
 * Returns user-friendly browser timezone identifier (e.g. "UTC", "PST (UTC-8)", "IST (UTC+5:30)").
 */
export function getBrowserTimezone(): string {
  try {
    const tz = Intl.DateTimeFormat().resolvedOptions().timeZone || 'Local';
    const offsetMin = -new Date().getTimezoneOffset();
    const sign = offsetMin >= 0 ? '+' : '-';
    const absMin = Math.abs(offsetMin);
    const hours = Math.floor(absMin / 60);
    const mins = absMin % 60;
    const offsetStr = mins > 0 ? `UTC${sign}${hours}:${String(mins).padStart(2, '0')}` : `UTC${sign}${hours}`;
    return `${tz} (${offsetStr})`;
  } catch {
    return 'UTC';
  }
}

/**
 * Derives start and end ISO strings for a given local calendar date ("YYYY-MM-DD").
 */
export function getCalendarDayRange(dateYmd: string): { from: string; to: string } {
  const parts = dateYmd.split('-').map(Number);
  if (parts.length !== 3 || isNaN(parts[0]) || isNaN(parts[1]) || isNaN(parts[2])) {
    const now = new Date();
    const from = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 0, 0, 0, 0).toISOString();
    const to = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 23, 59, 59, 999).toISOString();
    return { from, to };
  }

  const [year, month, day] = parts;
  const startDate = new Date(year, month - 1, day, 0, 0, 0, 0);
  const endDate = new Date(year, month - 1, day, 23, 59, 59, 999);

  return {
    from: startDate.toISOString(),
    to: endDate.toISOString(),
  };
}

/**
 * Shifts a "YYYY-MM-DD" string by N days (+1 or -1).
 */
export function shiftDateYmd(dateYmd: string, days: number): string {
  const parts = dateYmd.split('-').map(Number);
  if (parts.length !== 3) return dateYmd;
  const d = new Date(parts[0], parts[1] - 1, parts[2] + days);
  return getTodayYmd(d);
}

/**
 * Returns "YYYY-MM-DD" for a Date object (defaults to today).
 */
export function getTodayYmd(d = new Date()): string {
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

/**
 * Formats a histogram bucket start and end time.
 */
export function formatBucketRange(startIso: string, endIso: string): string {
  try {
    const s = new Date(startIso);
    const e = new Date(endIso);
    const isSameDay = s.toDateString() === e.toDateString();

    const sTime = `${String(s.getHours()).padStart(2, '0')}:${String(s.getMinutes()).padStart(2, '0')}`;
    const eTime = `${String(e.getHours()).padStart(2, '0')}:${String(e.getMinutes()).padStart(2, '0')}`;

    if (isSameDay) {
      return `${formatLogDate(startIso)} ${sTime} – ${eTime}`;
    } else {
      return `${formatLogDate(startIso)} ${sTime} – ${formatLogDate(endIso)} ${eTime}`;
    }
  } catch {
    return `${startIso} – ${endIso}`;
  }
}

