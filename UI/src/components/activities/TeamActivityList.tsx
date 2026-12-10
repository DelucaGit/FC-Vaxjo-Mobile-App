import { useCallback, useMemo, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { listMatches } from '../../api/matches';
import type { ActivityWhen } from '../../api/request';
import { listMyTeams, listTeams } from '../../api/teams';
import { listTrainings } from '../../api/trainings';
import { useAuth } from '../../auth/AuthContext';
import { isClubWide } from '../../auth/permissions';
import { useRefresh } from '../../hooks/useRefresh';
import { useScreenData, useScreenDataOnMount } from '../../hooks/useScreenData';
import { activityAdapter } from '../../lib/activities/activityAdapter';
import {
  cancelledLabel,
  fromMatch,
  fromTraining,
  groupByWeek,
  placeLabel,
  type Aktivitet,
} from '../../lib/activities/aktivitet';
import {
  isPartlyMarked,
  unmarkedLabel,
  type AttendanceCount,
} from '../../lib/activities/attendanceCount';
import { attendanceCountsFor, countKey } from '../../lib/activities/attendanceCounts';
import type { AppStackParamList } from '../../navigation/types';
import { colors, spacing, type } from '../../theme';
import {
  DateText,
  Empty,
  ErrorText,
  FAB_SPACE,
  FabMenu,
  List,
  Row,
  RowMeta,
  RowTitle,
  Screen,
  Segmented,
  SkeletonList,
  WeekLabel,
} from '../ui';

type Props = {
  title: string;
  when: ActivityWhen;
  navigation: Pick<NativeStackNavigationProp<AppStackParamList>, 'navigate'>;
  canCreate?: boolean;
  onBack?: () => void;
};

async function loadTeamActivities(teamId: number, when: ActivityWhen): Promise<Aktivitet[]> {
  const [trainings, matches] = await Promise.all([
    listTrainings(teamId, when),
    listMatches(teamId, when),
  ]);
  return [...trainings.map(fromTraining), ...matches.map(fromMatch)];
}

function loadAttendanceCounts(items: Aktivitet[]) {
  return attendanceCountsFor(items, new Date(), (item) =>
    activityAdapter(item.kind).listAttendance(item.id),
  );
}

export function TeamActivityList({ title, when, navigation, canCreate = false, onBack }: Props) {
  const { session } = useAuth();
  const role = session?.roleName;
  const [chosenTeamId, setChosenTeamId] = useState<number | null>(null);

  const loadTeams = useCallback(() => (isClubWide(role) ? listTeams() : listMyTeams()), [role]);
  const teams = useScreenDataOnMount(loadTeams);
  const teamId = chosenTeamId ?? teams.data?.[0]?.id ?? null;

  const loadActivities = useMemo(
    () => (teamId == null ? null : () => loadTeamActivities(teamId, when)),
    [teamId, when],
  );
  const activities = useScreenData(loadActivities);

  const loadCounts = useMemo(() => {
    const loaded = activities.data;
    return loaded ? () => loadAttendanceCounts(loaded) : null;
  }, [activities.data]);
  const counts = useScreenDataOnMount(loadCounts);

  const reloadTeams = teams.reload;
  const reloadActivities = activities.reload;
  const refresh = useRefresh(
    useCallback(
      () => Promise.all([reloadTeams(), reloadActivities()]),
      [reloadTeams, reloadActivities],
    ),
  );

  const teamList = teams.data;
  const items = activities.data;
  const error = teams.error ?? activities.error;
  const showSkeleton = !error && (teamList === null || (teamId != null && items === null));
  const showCreate = canCreate && teamId != null;

  const chooseTeam = (id: number) => {
    setChosenTeamId(id);
    activities.setData(null);
    counts.setData(null);
  };

  const openActivity = (item: Aktivitet) => {
    navigation.navigate('ActivityDetail', { kind: item.kind, id: item.id });
  };

  return (
    <Screen
      title={title}
      onBack={onBack}
      refresh={refresh}
      overlay={
        canCreate && teamId != null ? (
          <FabMenu
            actions={[
              {
                label: 'Lägg till fotbollsträning',
                onPress: () => navigation.navigate('NewTraining', { teamId, type: 'FOOTBALL' }),
              },
              {
                label: 'Lägg till fysträning',
                onPress: () => navigation.navigate('NewTraining', { teamId, type: 'FITNESS' }),
              },
              { label: 'Ny match', onPress: () => navigation.navigate('NewMatch', { teamId }) },
            ]}
          />
        ) : undefined
      }
    >
      <ErrorText message={error} />

      {teamList && teamList.length > 1 ? (
        <View style={styles.picker}>
          <Segmented
            accessibilityLabel="Lag"
            options={teamList.map((t) => ({ label: t.name, value: t.id }))}
            value={teamId}
            onChange={chooseTeam}
          />
        </View>
      ) : null}
      {teamList && teamList.length === 1 ? (
        <Text style={[type.sectionLabel, styles.teamName]}>{teamList[0].name}</Text>
      ) : null}
      {teamList && teamList.length === 0 ? <Empty text="Inga lag" /> : null}

      {showSkeleton ? <SkeletonList /> : null}

      {items && items.length === 0 ? <Empty text="Inga aktiviteter" /> : null}
      {items
        ? groupByWeek(items, when === 'past').map((group) => (
            <View key={group.key}>
              <WeekLabel date={group.items[0].startsAt} />
              <List>
                {group.items.map((item) => (
                  <ActivityRow
                    key={countKey(item)}
                    item={item}
                    count={counts.data?.[countKey(item)]}
                    onPress={() => openActivity(item)}
                  />
                ))}
              </List>
            </View>
          ))
        : null}
      {showCreate ? <View style={styles.fabSpace} /> : null}
    </Screen>
  );
}

type RowProps = {
  item: Aktivitet;
  count: AttendanceCount | undefined;
  onPress: () => void;
};

function ActivityRow({ item, count, onPress }: RowProps) {
  const place = placeLabel(item);
  return (
    <Row
      onPress={onPress}
      testID={`activity-${countKey(item)}`}
      right={item.result ? <RowTitle>{item.result}</RowTitle> : undefined}
    >
      <RowTitle style={item.cancelled ? styles.struck : undefined}>{item.title}</RowTitle>
      <DateText start={item.startsAt} end={item.endsAt} />
      {place ? <RowMeta>{place}</RowMeta> : null}
      <ActivityStatus item={item} count={count} />
    </Row>
  );
}

type StatusProps = {
  item: Aktivitet;
  count: AttendanceCount | undefined;
};

function ActivityStatus({ item, count }: StatusProps) {
  if (item.cancelled) {
    return <RowMeta style={styles.warning}>{cancelledLabel(item.cancelReason)}</RowMeta>;
  }
  if (item.attendanceLockedAt) {
    return <RowMeta>Närvaro låst</RowMeta>;
  }
  if (count && isPartlyMarked(count)) {
    return <RowMeta style={styles.warning}>{unmarkedLabel(count)}</RowMeta>;
  }
  return null;
}

const styles = StyleSheet.create({
  fabSpace: { height: FAB_SPACE },
  picker: { paddingHorizontal: spacing.page, paddingTop: spacing.page },
  teamName: { paddingHorizontal: spacing.page, paddingTop: spacing.page },
  struck: { textDecorationLine: 'line-through', color: colors.textMuted },
  warning: { color: colors.warning },
});
