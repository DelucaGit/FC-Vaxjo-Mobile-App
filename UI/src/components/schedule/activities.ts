import type { MyTraining } from '../../api/mySchedule';

const STATUS_LABELS = {
  PRESENT: 'Närvarande',
  ABSENT: 'Frånvarande',
  EXCUSED: 'Ursäktad',
} as const;

/** The player's own mark in Swedish, "–" when the coach has not marked it. */
export function statusLabel(status: MyTraining['status']): string {
  return status ? STATUS_LABELS[status] : '–';
}
