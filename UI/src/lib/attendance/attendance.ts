import type { AttendanceRow, AttendanceStatus } from '../../api/trainings';

const STATUS_LABELS: Record<AttendanceStatus, string> = {
  PRESENT: 'Närvarande',
  ABSENT: 'Frånvarande',
  EXCUSED: 'Ursäktad',
};

export function statusLabel(status: AttendanceStatus | null): string {
  return status ? STATUS_LABELS[status] : '–';
}

export function withDefaultPresent(rows: AttendanceRow[]): AttendanceRow[] {
  return rows.map((row) => (row.status === null ? { ...row, status: 'PRESENT' } : row));
}

export function toggled(status: AttendanceRow['status']): AttendanceRow['status'] {
  if (status === 'EXCUSED') return status;
  return status === 'ABSENT' ? 'PRESENT' : 'ABSENT';
}

export function marksToSave(
  rows: AttendanceRow[],
): { playerId: number; status: 'PRESENT' | 'ABSENT' }[] {
  return rows
    .filter((row) => row.status !== 'EXCUSED')
    .map((row) => ({
      playerId: row.playerUserId,
      status: row.status === 'ABSENT' ? 'ABSENT' : 'PRESENT',
    }));
}

export type Counts = { present: number; absent: number; excused: number; unmarked: number };

export function countStatuses(rows: AttendanceRow[]): Counts {
  const counts: Counts = { present: 0, absent: 0, excused: 0, unmarked: 0 };
  for (const row of rows) {
    if (row.status === 'PRESENT') counts.present += 1;
    else if (row.status === 'ABSENT') counts.absent += 1;
    else if (row.status === 'EXCUSED') counts.excused += 1;
    else counts.unmarked += 1;
  }
  return counts;
}

/** True when some player's mark differs between the two lists. */
export function hasChangedMarks(
  before: readonly AttendanceRow[],
  after: readonly AttendanceRow[],
): boolean {
  const statusBefore = new Map(before.map((row) => [row.playerUserId, row.status]));
  return after.some((row) => row.status !== statusBefore.get(row.playerUserId));
}
