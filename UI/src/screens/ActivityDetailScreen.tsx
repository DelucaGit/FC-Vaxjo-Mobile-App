import { useCallback, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { listMyLeaveRequests } from '../api/leaveRequests';
import { listMyCoaches } from '../api/mySchedule';
import { listTeamCoaches } from '../api/teams';
import type { AttendanceRow } from '../api/trainings';
import { useAuth } from '../auth/AuthContext';
import { isMember } from '../auth/roles';
import {
  Button,
  DateText,
  ErrorText,
  InfoRow,
  List,
  Row,
  RowMeta,
  RowTitle,
  Screen,
  SectionLabel,
  SkeletonList,
  useToast,
} from '../components/ui';
import { errorMessage } from '../lib/errorMessage';
import { useScreenData } from '../hooks/useScreenData';
import {
  countAttendance,
  needsAttendanceCount,
  unmarkedLabel,
  type AttendanceCount,
} from '../lib/activities/attendanceCount';
import { CoachList, type Coach } from '../components/activities/CoachList';
import { MemberActivityInfo, type MemberDetail } from '../components/activities/MemberActivityInfo';
import {
  activityAdapter,
  type ActivityAdapter,
  type DetailAction,
} from '../lib/activities/activityAdapter';
import { leaveRequestFor } from '../lib/leave/leaveForActivity';
import { cancelledLabel, type Aktivitet } from '../lib/activities/aktivitet';
import { lockedLabel } from '../lib/dates';
import type { AppStackParamList } from '../navigation/types';
import { colors, spacing, type } from '../theme';

type Props = NativeStackScreenProps<AppStackParamList, 'ActivityDetail'>;

type Attendance = {
  players: AttendanceRow[] | null;
  count: AttendanceCount | null;
  attendanceError: string | null;
};

type Detail = Attendance & {
  item: Aktivitet;
  coaches: Coach[] | null;
  member: MemberDetail | null;
};

const noAttendance: Attendance = { players: null, count: null, attendanceError: null };

function coachesOrNull(coaches: Promise<Coach[]>): Promise<Coach[] | null> {
  return coaches.catch(() => null);
}

async function loadForMember(adapter: ActivityAdapter, id: number, childId?: number): Promise<Detail> {
  const [item, coaches, requests] = await Promise.all([
    adapter.loadForMember(id, childId),
    coachesOrNull(listMyCoaches(childId)),
    listMyLeaveRequests(childId),
  ]);
  return {
    ...noAttendance,
    item,
    coaches,
    member: { request: leaveRequestFor(requests, item), now: new Date() },
  };
}

async function loadAttendance(
  adapter: ActivityAdapter,
  id: number,
  item: Aktivitet,
  canManage: boolean,
): Promise<Attendance> {
  if (!canManage || item.cancelled) {
    return noAttendance;
  }
  try {
    const rows = await adapter.listAttendance(id);
    return {
      ...noAttendance,
      players: item.attendanceLockedAt ? rows.filter((r) => r.status !== null) : rows,
      count: needsAttendanceCount(item, new Date()) ? countAttendance(rows) : null,
    };
  } catch (e) {
    return { ...noAttendance, attendanceError: errorMessage(e) };
  }
}

async function loadForStaff(adapter: ActivityAdapter, id: number, canManage: boolean): Promise<Detail> {
  const item = await adapter.load(id);
  const [coaches, attendance] = await Promise.all([
    coachesOrNull(listTeamCoaches(item.teamId)),
    loadAttendance(adapter, id, item, canManage),
  ]);
  return { ...attendance, item, coaches, member: null };
}

function attendanceLabelFor(
  canManage: boolean,
  lockedAt: string | null,
  count: AttendanceCount | null,
): string | null {
  if (canManage && lockedAt) {
    return lockedLabel(lockedAt);
  }
  if (count && count.marked < count.total) {
    return unmarkedLabel(count);
  }
  return null;
}

export default function ActivityDetailScreen({ navigation, route }: Props) {
  const { kind, id, childId, forName } = route.params;
  const { session } = useAuth();
  const toast = useToast();
  const member = isMember(session?.roleName);
  const adapter = activityAdapter(kind);
  const canManage = adapter.canManage(session?.roleName);

  const load = useCallback(
    () => (member ? loadForMember(adapter, id, childId) : loadForStaff(adapter, id, canManage)),
    [adapter, id, childId, member, canManage],
  );
  const screen = useScreenData(load);

  const [actionError, setActionError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const data = screen.data?.item ?? null;
  const players = screen.data?.players ?? null;
  const count = screen.data?.count ?? null;
  const memberDetail = screen.data?.member ?? null;
  const coaches = screen.data ? screen.data.coaches : [];
  const error = actionError ?? screen.error ?? screen.data?.attendanceError ?? null;
  const cancelled = data?.cancelled ?? false;
  const actions = data && canManage ? adapter.detailActions(data) : [];
  const attendanceLabel = attendanceLabelFor(canManage, data?.attendanceLockedAt ?? null, count);

  const reactivate = async () => {
    setBusy(true);
    setActionError(null);
    try {
      await adapter.setCancelled(id, false);
      toast.show(adapter.reactivatedMessage);
      await screen.reload();
    } catch (e) {
      setActionError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  const openAttendance = () => navigation.navigate('Attendance', { kind, id });

  const requestLeave = (activity: Aktivitet) =>
    navigation.navigate('RequestLeave', {
      kind,
      id,
      playerUserId: childId,
      title: activity.title,
      startsAt: activity.startsAt,
      endsAt: activity.endsAt,
      forName,
    });

  const openAction = (action: DetailAction) => action.open(navigation);

  return (
    <Screen
      title={adapter.screenTitle}
      onBack={() => navigation.goBack()}
      bottom={
        data && canManage ? (
          <ManageButton
            cancelled={cancelled}
            busy={busy}
            onReactivate={reactivate}
            onOpenAttendance={openAttendance}
          />
        ) : undefined
      }
    >
      <ErrorText message={error} />
      {!data && !error ? <SkeletonList /> : null}

      {data ? (
        <ActivityDetails
          activity={data}
          adapter={adapter}
          attendanceLabel={attendanceLabel}
          memberDetail={memberDetail}
          coaches={coaches}
          players={players}
          actions={actions}
          onRequestLeave={requestLeave}
          onOpenAction={openAction}
        />
      ) : null}
    </Screen>
  );
}

type ActivityDetailsProps = {
  activity: Aktivitet;
  adapter: ActivityAdapter;
  attendanceLabel: string | null;
  memberDetail: MemberDetail | null;
  coaches: Coach[] | null;
  players: AttendanceRow[] | null;
  actions: DetailAction[];
  onRequestLeave: (activity: Aktivitet) => void;
  onOpenAction: (action: DetailAction) => void;
};

function ActivityDetails({
  activity,
  adapter,
  attendanceLabel,
  memberDetail,
  coaches,
  players,
  actions,
  onRequestLeave,
  onOpenAction,
}: ActivityDetailsProps) {
  return (
    <>
      <View style={styles.head}>
        <Text style={[type.heading, activity.cancelled && styles.struck]}>{activity.title}</Text>
        <DateText start={activity.startsAt} end={activity.endsAt} />
      </View>
      <List>
        {adapter.detailRows(activity).map((row) => (
          <InfoRow key={row.label} label={row.label} value={row.value} />
        ))}
        {activity.cancelled ? (
          <CancelledStatusRow reason={activity.cancelReason ?? null} />
        ) : (
          <AttendanceInfoRow label={attendanceLabel} />
        )}
      </List>
      {memberDetail ? (
        <MemberActivityInfo
          activity={activity}
          detail={memberDetail}
          onRequestLeave={() => onRequestLeave(activity)}
        />
      ) : null}
      <CoachList coaches={coaches} />
      {players ? <PlayerList players={players} /> : null}
      {actions.length > 0 ? <ActionList actions={actions} onOpen={onOpenAction} /> : null}
    </>
  );
}

type ManageButtonProps = {
  cancelled: boolean;
  busy: boolean;
  onReactivate: () => void;
  onOpenAttendance: () => void;
};

function ManageButton({ cancelled, busy, onReactivate, onOpenAttendance }: ManageButtonProps) {
  if (cancelled) {
    return <Button title="Återaktivera" block style={styles.grow} disabled={busy} onPress={onReactivate} />;
  }
  return <Button title="Närvaro" block style={styles.grow} onPress={onOpenAttendance} />;
}

function CancelledStatusRow({ reason }: { reason: string | null }) {
  return (
    <InfoRow
      label="Status"
      value={<Text style={[type.body, styles.warning]}>{cancelledLabel(reason)}</Text>}
    />
  );
}

function AttendanceInfoRow({ label }: { label: string | null }) {
  if (!label) {
    return null;
  }
  return <InfoRow label="Närvaro" value={label} />;
}

function PlayerList({ players }: { players: AttendanceRow[] }) {
  return (
    <>
      <SectionLabel title={`Spelare (${players.length})`} />
      <List>
        {players.map((p) => (
          <Row
            key={p.playerUserId}
            right={p.playerNumber != null ? <RowMeta>#{p.playerNumber}</RowMeta> : undefined}
          >
            <RowTitle>{p.playerName}</RowTitle>
          </Row>
        ))}
      </List>
    </>
  );
}

function ActionList({ actions, onOpen }: { actions: DetailAction[]; onOpen: (action: DetailAction) => void }) {
  return (
    <>
      <SectionLabel title="Åtgärder" />
      <List>
        {actions.map((action) => (
          <Row key={action.title} onPress={() => onOpen(action)}>
            <RowTitle style={action.danger ? styles.danger : undefined}>{action.title}</RowTitle>
          </Row>
        ))}
      </List>
    </>
  );
}

const styles = StyleSheet.create({
  head: { gap: spacing.xs, padding: spacing.page },
  grow: { flex: 1 },
  struck: { textDecorationLine: 'line-through', color: colors.textMuted },
  warning: { color: colors.warning },
  danger: { color: colors.primary },
});
