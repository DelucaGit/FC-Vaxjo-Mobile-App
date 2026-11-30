import type { NativeStackNavigationProp } from '@react-navigation/native-stack';
import {
  getMatch,
  listMatchAttendance,
  lockMatchAttendance,
  markMatchAttendance,
  setMatchCancelled,
} from '../../api/matches';
import {
  getTraining,
  listTrainingAttendance,
  lockTrainingAttendance,
  markTrainingAttendance,
  setTrainingCancelled,
  type AttendanceRow,
  type AttendanceStatus,
} from '../../api/trainings';
import { getMyMatch, getMyTraining } from '../../api/my';
import { canManageActivities } from '../../auth/permissions';
import type { ActivityKind, AppStackParamList } from '../../navigation/types';
import { fromMatch, fromMyMatch, fromMyTraining, fromTraining, homeAwayLabel, type Aktivitet } from './aktivitet';

type Navigate = Pick<NativeStackNavigationProp<AppStackParamList>, 'navigate'>;

/** One row on the detail screen: "Lag", "Plats" and so on. */
export type DetailRow = { label: string; value: string };

/** One row under "Åtgärder" on the detail screen. */
export type DetailAction = {
  title: string;
  /** Shown in red, like "Ställ in träning". */
  danger?: boolean;
  open: (navigation: Navigate) => void;
};

/**
 * Everything that differs between a training and a match: the API calls, the texts and
 * the routes. Screens pick the adapter for the kind once and never ask "training or match?".
 */
export type ActivityAdapter = {
  kind: ActivityKind;
  /** The detail screen's title: "Träning" or "Match". */
  screenTitle: string;
  /** The toast after "Återaktivera". */
  reactivatedMessage: string;
  /** Whether this role may manage the activity (edit, cancel, reactivate, see the players). */
  canManage: (role: string | null | undefined) => boolean;
  load: (id: number) => Promise<Aktivitet>;
  loadForMember: (id: number, childId?: number) => Promise<Aktivitet>;
  listAttendance: (id: number) => Promise<AttendanceRow[]>;
  markAttendance: (id: number, playerId: number, status: AttendanceStatus) => Promise<AttendanceRow>;
  /** Returns the new lock time. */
  lockAttendance: (id: number) => Promise<string | null>;
  setCancelled: (id: number, cancelled: boolean) => Promise<void>;
  /** The info rows above "Status"/"Närvaro" on the detail screen. */
  detailRows: (activity: Aktivitet) => DetailRow[];
  /** The rows under "Åtgärder" on the detail screen. */
  detailActions: (activity: Aktivitet, canManage: boolean) => DetailAction[];
};

const training: ActivityAdapter = {
  kind: 'training',
  screenTitle: 'Träning',
  reactivatedMessage: 'Träningen är återaktiverad',
  canManage: canManageActivities,
  load: async (id) => fromTraining(await getTraining(id)),
  loadForMember: async (id, childId) => {
    const own = await getMyTraining(id, childId);
    return { ...fromMyTraining(own), teamName: own.teamName };
  },
  listAttendance: (id) => listTrainingAttendance(id),
  markAttendance: (id, playerId, status) => markTrainingAttendance(id, playerId, status),
  lockAttendance: async (id) => (await lockTrainingAttendance(id)).attendanceLockedAt,
  setCancelled: async (id, cancelled) => {
    await setTrainingCancelled(id, cancelled);
  },
  detailRows: (a) => [
    { label: 'Lag', value: a.teamName ?? '' },
    { label: 'Plats', value: a.venue || '–' },
  ],
  detailActions: (a) => [
    {
      title: 'Redigera träning',
      open: (nav) => nav.navigate('EditTraining', { trainingId: a.id }),
    },
    ...(a.cancelled
      ? []
      : [
          {
            title: 'Ställ in träning',
            danger: true,
            open: (nav: Navigate) => nav.navigate('CancelTraining', { trainingId: a.id }),
          },
        ]),
  ],
};

const match: ActivityAdapter = {
  kind: 'match',
  screenTitle: 'Match',
  reactivatedMessage: 'Matchen är återaktiverad',
  canManage: canManageActivities,
  load: async (id) => fromMatch(await getMatch(id)),
  loadForMember: async (id, childId) => {
    const own = await getMyMatch(id, childId);
    return { ...fromMyMatch(own), teamName: own.teamName };
  },
  listAttendance: (id) => listMatchAttendance(id),
  markAttendance: (id, playerId, status) => markMatchAttendance(id, playerId, status),
  lockAttendance: async (id) => (await lockMatchAttendance(id)).attendanceLockedAt,
  setCancelled: async (id, cancelled) => {
    await setMatchCancelled(id, cancelled);
  },
  detailRows: (a) => [
    { label: 'Lag', value: a.teamName ?? '' },
    { label: 'Plats', value: a.venue ?? '' },
    ...(a.homeAway ? [{ label: 'Hemma/Borta', value: homeAwayLabel(a.homeAway) }] : []),
    // While cancelled the API refuses result and attendance, so neither is shown.
    ...(a.cancelled ? [] : [{ label: 'Resultat', value: a.result ?? '–' }]),
  ],
  detailActions: (a, canManage) => {
    const actions: DetailAction[] = [];
    if (canManage) {
      actions.push({ title: 'Ändra', open: (nav) => nav.navigate('EditMatch', { matchId: a.id }) });
    }
    if (canManage && !a.cancelled) {
      actions.push({
        title: 'Ange resultat',
        open: (nav) => nav.navigate('SetResult', { matchId: a.id }),
      });
    }
    if (canManage && !a.cancelled) {
      actions.push({
        title: 'Ställ in match',
        danger: true,
        open: (nav) => nav.navigate('CancelMatch', { matchId: a.id }),
      });
    }
    return actions;
  },
};

const ADAPTERS: Record<ActivityKind, ActivityAdapter> = { training, match };

/** The adapter for one kind of Aktivitet. */
export function activityAdapter(kind: ActivityKind): ActivityAdapter {
  return ADAPTERS[kind];
}
