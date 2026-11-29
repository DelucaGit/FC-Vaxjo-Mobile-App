/**
 * The club-time module (#250): the one place for the app's time rules.
 * Pure functions: same input, same output. "Now" is never read here, callers pass it in.
 *
 * Time zone decision (#250, #253): the club's time zone is Stockholm. The API sends every
 * date-time as the club's wall clock plus Sweden's offset at that moment
 * ("2026-11-12T17:30:00+01:00"), so the app needs no time-zone rules of its own:
 * - `startInstant` reads the moment straight from the offset. It is the single place that
 *   turns API date-time text into a moment. Text without an offset is read in the phone's
 *   own time zone, as the app always did.
 * - Labels show the wall-clock part as written ("17:30"), whatever zone the phone is in.
 *
 * Swedish date labels from the design spec (section 5, "Datumformat").
 *
 * Input is a Date or the API's date-time string ("2026-11-12T17:30:00+01:00").
 * A date-only string ("2026-11-12") is read as local midnight, not UTC midnight,
 * so it never slides to the day before.
 */

/** "2026-11-12T17:30:00+01:00": the wall-clock parts and the offset (null when there is none). */
const DATE_TIME = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2})(?:\.\d+)?)?(Z|[+-]\d{2}:\d{2})?$/;

const MONTHS = ['jan', 'feb', 'mar', 'apr', 'maj', 'jun', 'jul', 'aug', 'sep', 'okt', 'nov', 'dec'];
const DAYS = ['Sön', 'Mån', 'Tis', 'Ons', 'Tor', 'Fre', 'Lör'];

export type DateInput = Date | string;

export function toDate(value: DateInput): Date {
  if (value instanceof Date) {
    return value;
  }
  const dateOnly = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
  if (dateOnly) {
    return new Date(Number(dateOnly[1]), Number(dateOnly[2]) - 1, Number(dateOnly[3]));
  }
  // With an offset, keep the club's wall clock as written, so labels do not shift on a
  // phone set to another time zone.
  const m = DATE_TIME.exec(value);
  if (m && m[7] && m[7] !== 'Z') {
    const [year, month, day, hour, minute, second] = m.slice(1, 7).map((part) => Number(part ?? 0));
    return new Date(year, month - 1, day, hour, minute, second);
  }
  return new Date(value);
}

/** 5 -> "05" */
export function pad2(n: number): string {
  return String(n).padStart(2, '0');
}

/**
 * "2026-11-12" as local midnight, or null when it is not written like that.
 * Like `new Date`, a day that does not exist (2026-02-31) rolls over; use `isValidDay` to reject it.
 */
export function parseDay(text: string): Date | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(text.trim());
  return m ? new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3])) : null;
}

/** True for a real calendar day written "2026-11-12". */
export function isValidDay(text: string): boolean {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(text.trim());
  if (!m) {
    return false;
  }
  const [year, month, day] = [Number(m[1]), Number(m[2]), Number(m[3])];
  const d = new Date(year, month - 1, day);
  return d.getFullYear() === year && d.getMonth() === month - 1 && d.getDate() === day;
}

export type Clock = { hour: number; minute: number };

/**
 * "17:30" -> { hour: 17, minute: 30 }. Null when it is not a time of day (hour 0-23, minute 0-59).
 * `lenientMinute` also accepts a one-digit minute ("7:5"), which the time wheel snaps.
 */
export function parseClock(text: string, lenientMinute = false): Clock | null {
  const m = (lenientMinute ? /^(\d{1,2}):(\d{1,2})$/ : /^(\d{1,2}):(\d{2})$/).exec(text.trim());
  if (!m) {
    return null;
  }
  const [hour, minute] = [Number(m[1]), Number(m[2])];
  return hour > 23 || minute > 59 ? null : { hour, minute };
}

/** 7, 5 -> "07:05" */
export function clockLabel(hour: number, minute: number): string {
  return `${pad2(hour)}:${pad2(minute)}`;
}

/** Day "2026-11-12" plus minutes after midnight -> "2026-11-12T17:30:00". */
export function localDateTime(day: string, minutesAfterMidnight: number): string {
  const hour = Math.floor(minutesAfterMidnight / 60);
  return `${day.trim()}T${clockLabel(hour, minutesAfterMidnight % 60)}:00`;
}

/**
 * The moment (ms since epoch) of the API's date-time "2026-11-12T17:30:00+01:00".
 * Seconds are ignored. Null when the text is not a date-time. This is the one place
 * that decides which moment the text means: the offset when there is one ("Z" = UTC),
 * otherwise the phone's own time zone.
 */
export function startInstant(startsAt: string): number | null {
  const m = DATE_TIME.exec(startsAt);
  if (!m) {
    return null;
  }
  const [year, month, day, hour, minute] = m.slice(1, 6).map(Number);
  const offset = m[7];
  if (!offset) {
    return new Date(year, month - 1, day, hour, minute).getTime();
  }
  const sign = offset.startsWith('-') ? -1 : 1;
  const offsetMinutes =
    offset === 'Z' ? 0 : sign * (Number(offset.slice(1, 3)) * 60 + Number(offset.slice(4, 6)));
  return Date.UTC(year, month - 1, day, hour, minute) - offsetMinutes * 60_000;
}

/** A calendar day as "2026-11-22". `month` is 0-11, like `Date.getMonth()`. */
export function dayKey(year: number, month: number, day: number): string {
  return `${year}-${pad2(month + 1)}-${pad2(day)}`;
}

/** The day a moment falls on, as "2026-11-22". */
export function dayKeyOf(value: Date): string {
  return dayKey(value.getFullYear(), value.getMonth(), value.getDate());
}

/** "17:30" */
export function timeLabel(value: DateInput): string {
  const d = toDate(value);
  return clockLabel(d.getHours(), d.getMinutes());
}

/** "Tis 12 nov" */
export function dayLabel(value: DateInput): string {
  const d = toDate(value);
  return `${DAYS[d.getDay()]} ${d.getDate()} ${MONTHS[d.getMonth()]}`;
}

/**
 * The date row on an activity.
 * Training (start and end): "Tis 12 nov · 17:30–19:00".
 * Match (start only): "Tis 12 nov · 10:00".
 */
export function activityDateLabel(start: DateInput, end?: DateInput | null): string {
  const times = end ? `${timeLabel(start)}–${timeLabel(end)}` : timeLabel(start);
  return `${dayLabel(start)} · ${times}`;
}

/** "12 nov 19:05" */
export function stampLabel(value: DateInput): string {
  const d = toDate(value);
  return `${d.getDate()} ${MONTHS[d.getMonth()]} ${timeLabel(d)}`;
}

/** "Låst 12 nov 19:05" */
export function lockedLabel(value: DateInput): string {
  return `Låst ${stampLabel(value)}`;
}

/** ISO 8601 week number: weeks start on Monday, week 1 holds the first Thursday. */
export function isoWeek(value: DateInput): number {
  const d = toDate(value);
  // Work in UTC on the calendar date so daylight saving time cannot shift the day.
  const date = new Date(Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()));
  const dayOfWeek = date.getUTCDay() || 7; // Sunday = 7
  date.setUTCDate(date.getUTCDate() + 4 - dayOfWeek); // Thursday of this week
  const yearStart = new Date(Date.UTC(date.getUTCFullYear(), 0, 1));
  return Math.ceil(((date.getTime() - yearStart.getTime()) / 86_400_000 + 1) / 7);
}

/**
 * The year an ISO week belongs to: the year of its Thursday.
 * Mon 29 Dec 2025 is in week 1 of 2026, so it must group with 2 Jan 2026.
 */
export function isoWeekYear(value: DateInput): number {
  const d = toDate(value);
  const dayOfWeek = d.getDay() || 7; // Sunday = 7
  return new Date(d.getFullYear(), d.getMonth(), d.getDate() + 4 - dayOfWeek).getFullYear();
}

/**
 * "2026-46": the ISO week-year and week. The week-year (not the calendar year) keeps a week
 * that spans New Year together, and still keeps week 1 of two years apart (#241).
 */
export function weekKey(value: DateInput): string {
  return `${isoWeekYear(value)}-${isoWeek(value)}`;
}

/** "Vecka 46" */
export function weekLabel(value: DateInput): string {
  return `Vecka ${isoWeek(value)}`;
}
