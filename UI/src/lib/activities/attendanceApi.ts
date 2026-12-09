import type { AttendanceRow, AttendanceStatus } from '../../api/trainings';
import type { ActivityKind } from '../../navigation/types';
import { activityAdapter } from './activityAdapter';

export type ActivityHeader = {
  start: string;
  end: string | null;
  title: string;
  lockedAt: string | null;
};

export type AttendanceApi = {
  loadHeader: () => Promise<ActivityHeader>;
  list: () => Promise<AttendanceRow[]>;
  mark: (playerId: number, status: AttendanceStatus) => Promise<AttendanceRow>;
  lock: () => Promise<string | null>;
};

export function attendanceApi(kind: ActivityKind, id: number): AttendanceApi {
  const adapter = activityAdapter(kind);
  return {
    loadHeader: async () => {
      const a = await adapter.load(id);
      return { start: a.startsAt, end: a.endsAt, title: a.title, lockedAt: a.attendanceLockedAt };
    },
    list: () => adapter.listAttendance(id),
    mark: (playerId, status) => adapter.markAttendance(id, playerId, status),
    lock: () => adapter.lockAttendance(id),
  };
}
