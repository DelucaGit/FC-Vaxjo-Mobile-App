import { useCallback, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { ChevronRight, Mail } from 'lucide-react-native';
import { listLeaveRequests } from '../api/leaveRequests';
import { listMatches } from '../api/matches';
import { listMyTeams, listTeams, type Team } from '../api/teams';
import { listTrainings } from '../api/trainings';
import { useAuth } from '../auth/AuthContext';
import { isClubWide } from '../auth/permissions';
import { HomeTimelineView } from '../components/home';
import {
  Empty,
  ErrorText,
  FAB_SPACE,
  FabMenu,
  Screen,
  Segmented,
  SkeletonList,
} from '../components/ui';
import { useRefresh } from '../hooks/useRefresh';
import { useScreenData } from '../hooks/useScreenData';
import { fromMatch, fromTraining, type Aktivitet } from '../lib/activities/aktivitet';
import { homeTimeline } from '../lib/activities/homeTimeline';
import type { AppStackParamList } from '../navigation/types';
import { colors, fonts, radii, sizes, spacing } from '../theme';

type Props = NativeStackScreenProps<AppStackParamList, 'Activities'>;

type TeamChoice = 'all' | number;

type HomeEntry = { teamId: number; activity: Aktivitet };

type HomeData = { entries: HomeEntry[]; now: Date };

const EMPTY_TIMELINE = { started: [], next: null, comingWeek: [], hasMore: false };

function loadPendingLeave(): Promise<number> {
  return listLeaveRequests({ status: 'PENDING' }).then((list) => list.length);
}

async function loadTeamEntries(team: Team): Promise<HomeEntry[]> {
  const [trainings, matches] = await Promise.all([
    listTrainings(team.id, 'upcoming'),
    listMatches(team.id, 'upcoming'),
  ]);
  return [
    ...trainings.map((t) => ({ teamId: team.id, activity: fromTraining(t) })),
    ...matches.map((m) => ({ teamId: team.id, activity: fromMatch(m) })),
  ];
}

async function loadHome(role: string | undefined): Promise<{ teams: Team[]; home: HomeData }> {
  const teams = await (isClubWide(role) ? listTeams() : listMyTeams());
  const perTeam = await Promise.all(teams.map(loadTeamEntries));
  return { teams, home: { entries: perTeam.flat(), now: new Date() } };
}

function teamToCreateFor(teams: Team[] | null, choice: TeamChoice): number | null {
  if (teams?.length === 1) return teams[0].id;
  return choice === 'all' ? null : choice;
}

export default function ActivitiesScreen({ navigation }: Props) {
  const { session } = useAuth();
  const role = session?.roleName;

  const loadActivities = useCallback(() => loadHome(role), [role]);
  const activities = useScreenData(loadActivities);
  const leave = useScreenData(loadPendingLeave);

  const [choice, setChoice] = useState<TeamChoice>('all');
  const [more, setMore] = useState<{ choice: TeamChoice; weeks: number }>({
    choice: 'all',
    weeks: 0,
  });

  const teams = activities.data?.teams ?? null;
  const data = activities.data?.home ?? null;
  const error = activities.error;
  const pendingLeave = leave.error ? null : leave.data;
  const extraWeeks = more.choice === choice ? more.weeks : 0;
  const shown = data
    ? data.entries.filter((entry) => choice === 'all' || entry.teamId === choice)
    : [];
  const timeline = data
    ? homeTimeline(
        shown.map((entry) => entry.activity),
        data.now,
        { extraWeeks, forStaff: true },
      )
    : EMPTY_TIMELINE;
  const createTeamId = teamToCreateFor(teams, choice);

  const reloadActivities = activities.reload;
  const reloadLeave = leave.reload;
  const refresh = useRefresh(
    useCallback(() => Promise.all([reloadActivities(), reloadLeave()]), [reloadActivities, reloadLeave]),
  );

  const open = (activity: Aktivitet) => {
    navigation.navigate('ActivityDetail', { kind: activity.kind, id: activity.id });
  };
  const takeAttendance = (activity: Aktivitet) => {
    navigation.navigate('Attendance', { kind: activity.kind, id: activity.id });
  };
  const showMore = () => setMore({ choice, weeks: extraWeeks + 1 });

  return (
    <Screen
      title="Aktiviteter"
      refresh={refresh}
      overlay={
        createTeamId != null ? (
          <FabMenu
            actions={[
              {
                label: 'Lägg till fotbollsträning',
                onPress: () =>
                  navigation.navigate('NewTraining', { teamId: createTeamId, type: 'FOOTBALL' }),
              },
              {
                label: 'Lägg till fysträning',
                onPress: () =>
                  navigation.navigate('NewTraining', { teamId: createTeamId, type: 'FITNESS' }),
              },
              {
                label: 'Ny match',
                onPress: () => navigation.navigate('NewMatch', { teamId: createTeamId }),
              },
            ]}
          />
        ) : undefined
      }
    >
      <ErrorText message={error} />
      {pendingLeave ? (
        <LeaveBanner
          pendingLeave={pendingLeave}
          onPress={() => navigation.navigate('LeaveRequests')}
        />
      ) : null}
      {teams && teams.length > 1 ? (
        <View style={styles.picker}>
          <Segmented<TeamChoice>
            accessibilityLabel="Lag"
            options={[
              { label: 'Alla lag', value: 'all' },
              ...teams.map((t) => ({ label: t.name, value: t.id })),
            ]}
            value={choice}
            onChange={setChoice}
          />
        </View>
      ) : null}
      {!error && data === null ? <SkeletonList /> : null}
      {teams && teams.length === 0 ? <Empty text="Inga lag" /> : null}
      {data && teams && teams.length > 0 ? (
        <HomeTimelineView
          {...timeline}
          extraWeeks={extraWeeks}
          onShowMore={showMore}
          onPressActivity={open}
          onTakeAttendance={takeAttendance}
        />
      ) : null}
      {createTeamId != null ? <View style={styles.fabSpace} /> : null}
    </Screen>
  );
}

type LeaveBannerProps = {
  pendingLeave: number;
  onPress: () => void;
};

function LeaveBanner({ pendingLeave, onPress }: LeaveBannerProps) {
  return (
    <Pressable
      accessibilityRole="button"
      testID="leave-banner"
      onPress={onPress}
      style={({ pressed }) => [styles.banner, pressed && styles.pressed]}
    >
      <Mail size={24} color={colors.warning} strokeWidth={2} />
      <Text style={styles.bannerText}>{`${pendingLeave} ledighetsbegäran väntar på svar`}</Text>
      <ChevronRight size={20} color={colors.warning} strokeWidth={2} />
    </Pressable>
  );
}

const styles = StyleSheet.create({
  banner: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    minHeight: sizes.touch,
    marginHorizontal: spacing.page,
    marginTop: spacing.page,
    padding: 14,
    borderRadius: radii.control,
    backgroundColor: colors.warningSoft,
  },
  bannerText: { flex: 1, fontFamily: fonts.semibold, fontSize: 15, color: colors.warning },
  pressed: { opacity: 0.8 },
  fabSpace: { height: FAB_SPACE },
  picker: { paddingHorizontal: spacing.page, paddingTop: spacing.page },
});
