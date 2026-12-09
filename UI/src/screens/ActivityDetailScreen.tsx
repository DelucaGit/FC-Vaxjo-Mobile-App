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
import { activityAdapter } from '../lib/activities/activityAdapter';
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

/** "Aktivitetsdetalj" (spec section 7) for one training or one match. */
export default function ActivityDetailScreen({ navigation, route }: Props) {
  const toast = useToast();
  const { kind, id, childId, forName } = route.params;
  const { session } = useAuth();
  const member = isMember(session?.roleName);
  /** An error from "Återaktivera". The load's own error comes from the hook. */
  const [actionError, setActionError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const adapter = activityAdapter(kind);
  const canManage = adapter.canManage(session?.roleName);

  const load = useCallback(async (): Promise<Detail> => {
    const noAttendance: Attendance = { players: null, count: null, attendanceError: null };
    const coachesOrNull = (coaches: Promise<Coach[]>) => coaches.catch(() => null);
    if (member) {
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
    const loadAttendance = async (item: Aktivitet): Promise<Attendance> => {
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
    };
    const item = await adapter.load(id);
    const [coaches, attendance] = await Promise.all([
      coachesOrNull(listTeamCoaches(item.teamId)),
      loadAttendance(item),
    ]);
    return { ...attendance, item, coaches, member: null };
  }, [adapter, id, childId, member, canManage]);

  // Reloads on focus, so the screen is up to date after "Redigera" or "Ställ in".
  const screen = useScreenData(load);
  const data = screen.data?.item ?? null;
  const players = screen.data?.players ?? null;
  const count = screen.data?.count ?? null;
  const memberDetail = screen.data?.member ?? null;
  const coaches = screen.data ? screen.data.coaches : [];
  const error = actionError ?? screen.error ?? screen.data?.attendanceError ?? null;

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

  const cancelled = data?.cancelled ?? false;
  const actions = data && canManage ? adapter.detailActions(data) : [];
  const lockedAt = data?.attendanceLockedAt ?? null;

  let attendance: string | null = null;
  if (canManage && lockedAt) {
    attendance = lockedLabel(lockedAt);
  } else if (count && count.marked < count.total) {
    attendance = unmarkedLabel(count);
  }

  // Name and number only: the marks are on the attendance screen.
  const playerList = players ? (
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
  ) : null;

  const statusRow = (
    <InfoRow
      label="Status"
      value={<Text style={[type.body, styles.warning]}>{cancelledLabel(data?.cancelReason ?? null)}</Text>}
    />
  );

  return (
    <Screen
      title={adapter.screenTitle}
      onBack={() => navigation.goBack()}
      bottom={
        data && canManage ? (
          cancelled ? (
            <Button title="Återaktivera" block style={styles.grow} disabled={busy} onPress={reactivate} />
          ) : (
            <Button
              title="Närvaro"
              block
              style={styles.grow}
              onPress={() => navigation.navigate('Attendance', { kind, id })}
            />
          )
        ) : undefined
      }
    >
      <ErrorText message={error} />
      {!data && !error ? <SkeletonList /> : null}

      {data ? (
        <>
          <View style={styles.head}>
            <Text style={[type.heading, cancelled && styles.struck]}>{data.title}</Text>
            <DateText start={data.startsAt} end={data.endsAt} />
          </View>
          <List>
            {adapter.detailRows(data).map((row) => (
              <InfoRow key={row.label} label={row.label} value={row.value} />
            ))}
            {cancelled ? statusRow : attendance ? <InfoRow label="Närvaro" value={attendance} /> : null}
          </List>
          {memberDetail ? (
            <MemberActivityInfo
              activity={data}
              detail={memberDetail}
              onRequestLeave={() =>
                navigation.navigate('RequestLeave', {
                  kind,
                  id,
                  playerUserId: childId,
                  title: data.title,
                  startsAt: data.startsAt,
                  endsAt: data.endsAt,
                  forName,
                })
              }
            />
          ) : null}
          <CoachList coaches={coaches} />
          {playerList}
          {actions.length > 0 ? (
            <>
              <SectionLabel title="Åtgärder" />
              <List>
                {actions.map((action) => (
                  <Row key={action.title} onPress={() => action.open(navigation)}>
                    <RowTitle style={action.danger ? styles.danger : undefined}>{action.title}</RowTitle>
                  </Row>
                ))}
              </List>
            </>
          ) : null}
        </>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  head: { gap: spacing.xs, padding: spacing.page },
  grow: { flex: 1 },
  struck: { textDecorationLine: 'line-through', color: colors.textMuted },
  warning: { color: colors.warning },
  danger: { color: colors.primary },
});
