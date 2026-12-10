import type { AttendanceRow } from '../../api/trainings';
import type { Aktivitet } from './aktivitet';
import { countAttendance, needsAttendanceCount, type AttendanceCount } from './attendanceCount';

export type AttendanceCounts = Record<string, AttendanceCount>;

export type ListAttendance = (item: Aktivitet) => Promise<AttendanceRow[]>;

export function countKey(item: Aktivitet): string {
  return `${item.kind}-${item.id}`;
}

async function countOne(item: Aktivitet, listAttendance: ListAttendance) {
  try {
    const rows = await listAttendance(item);
    return [countKey(item), countAttendance(rows)] as const;
  } catch {
    return null;
  }
}

export async function attendanceCountsFor(
  items: readonly Aktivitet[],
  now: Date,
  listAttendance: ListAttendance,
): Promise<AttendanceCounts> {
  const entries = await Promise.all(
    items
      .filter((item) => needsAttendanceCount(item, now))
      .map((item) => countOne(item, listAttendance)),
  );
  return Object.fromEntries(entries.filter((entry) => entry != null));
}
