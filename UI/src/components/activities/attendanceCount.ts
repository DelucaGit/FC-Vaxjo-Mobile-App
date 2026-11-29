import type { AttendanceRow } from '../../api/trainings';
import type { Aktivitet } from '../../lib/activities/aktivitet';
import { startInstant } from '../../lib/dates';

/**
 * Only an activity that has started, is not locked and is not cancelled can have
 * players left to mark. Asking the API about the others would be wasted calls.
 */
export function needsAttendanceCount(item: Aktivitet, now: Date): boolean {
  return (
    !item.cancelled &&
    item.attendanceLockedAt == null &&
    (startInstant(item.startsAt) ?? Infinity) <= now.getTime()
  );
}

export type AttendanceCount = { marked: number; total: number };

export function countAttendance(rows: readonly AttendanceRow[]): AttendanceCount {
  return { marked: rows.filter((r) => r.status != null).length, total: rows.length };
}

export function unmarkedLabel(count: AttendanceCount): string {
  return `${count.total - count.marked} ej markerade`;
}

/** The list shows "N ej markerade" only when someone, but not everyone, is marked. */
export function isPartlyMarked(count: AttendanceCount): boolean {
  return count.marked > 0 && count.marked < count.total;
}
