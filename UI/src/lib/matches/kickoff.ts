import { isValidDay, localDateTime, parseClock } from '../dates';

/**
 * Turns the two text fields "Datum" (ÅÅÅÅ-MM-DD) and "Avspark" (TT:MM) into the
 * local "yyyy-MM-ddTHH:mm:ss" string the API wants. Returns null when either is
 * not a real date or time, so the screen can keep "Spara" locked.
 */
export function toKickoffAt(date: string, time: string): string | null {
  const clock = parseClock(time);
  if (!clock || !isValidDay(date)) {
    return null;
  }
  return localDateTime(date, clock.hour * 60 + clock.minute);
}

/** "3" -> 3. Empty, negative or not a whole number -> null. */
export function toGoals(text: string): number | null {
  const trimmed = text.trim();
  return /^\d{1,3}$/.test(trimmed) ? Number(trimmed) : null;
}
