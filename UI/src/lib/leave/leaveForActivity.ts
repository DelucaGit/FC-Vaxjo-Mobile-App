import type { LeaveRequest } from '../../api/leaveRequests';
import type { Aktivitet } from '../activities/aktivitet';
import { startInstant } from '../dates';

export function leaveRequestFor(requests: LeaveRequest[], activity: Aktivitet): LeaveRequest | null {
  const activityKind = activity.kind === 'training' ? 'TRAINING' : 'MATCH';
  return requests.find((r) => r.activityKind === activityKind && r.activityId === activity.id) ?? null;
}

export function canRequestLeave(activity: Aktivitet, now: Date): boolean {
  return !activity.cancelled && (startInstant(activity.startsAt) ?? Infinity) > now.getTime();
}
