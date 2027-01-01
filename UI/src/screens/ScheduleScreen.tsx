import { Fragment, useMemo, useState } from 'react';
import { StyleSheet, Text } from 'react-native';
import type {
  NativeStackNavigationProp,
  NativeStackScreenProps,
} from '@react-navigation/native-stack';
import { listMyMatches, listMyTrainings } from '../api/mySchedule';
import type { ActivityWhen } from '../api/request';
import { useAuth } from '../auth/AuthContext';
import { HomeTimelineView } from '../components/home';
import { ChildPicker, firstName, useChildPicker } from '../components/schedule/ChildPicker';
import { statusLabel } from '../lib/attendance/attendance';
import {
  DateText,
  Empty,
  List,
  Row,
  RowMeta,
  RowTitle,
  Screen,
  SkeletonList,
  WeekLabel,
} from '../components/ui';
import { useScreenData, useScreenDataOnMount } from '../hooks/useScreenData';
import {
  cancelledLabel,
  fromMyMatch,
  fromMyTraining,
  groupByWeek,
  placeLabel,
  type Aktivitet,
} from '../lib/activities/aktivitet';
import { homeTimeline } from '../lib/activities/homeTimeline';
import { startInstant } from '../lib/dates';
import type { AppStackParamList } from '../navigation/types';
import { colors, spacing, type } from '../theme';

/** `now` is when the data arrived; it decides which trainings are "past". */
type Data = { activities: Aktivitet[]; now: number };

type HomeData = {
  activities: Aktivitet[];
  now: Date;
};

type Props = NativeStackScreenProps<AppStackParamList, 'Schedule'>;

export default function ScheduleScreen({ navigation }: Props) {
  const { session } = useAuth();
  const picker = useChildPicker(session?.roleName);
  const isParent = session?.roleName === 'PARENT';
  const childId = picker.child?.id;

  // "Visa fler" counts per child, so a new child starts at one week again.
  const [more, setMore] = useState<{ childId: number | undefined; weeks: number }>({
    childId: undefined,
    weeks: 0,
  });
  const extraWeeks = more.childId === childId ? more.weeks : 0;

  const noChild = isParent && !picker.loading && childId == null;

  /** null while the picker loads or there is no child to ask about. */
  const load = useMemo(() => {
    if (picker.loading || noChild) {
      return null;
    }
    return async (): Promise<HomeData> => {
      const [trainings, matches] = await Promise.all([
        listMyTrainings(childId, 'upcoming'),
        listMyMatches(childId, 'upcoming'),
      ]);
      return {
        activities: [...trainings.map(fromMyTraining), ...matches.map(fromMyMatch)],
        now: new Date(),
      };
    };
  }, [picker.loading, noChild, childId]);

  const { data, error, refresh } = useScreenData(load);

  const shownError = picker.error ?? error;
  const loaded = noChild || data != null;
  const timeline =
    data && !noChild
      ? homeTimeline(data.activities, data.now, { extraWeeks })
      : { started: [], next: null, comingWeek: [], hasMore: false };
  const forName =
    isParent && picker.children.length > 1 && picker.child ? firstName(picker.child.name) : undefined;

  const openActivity = (activity: Aktivitet) =>
    navigation.navigate('ActivityDetail', {
      kind: activity.kind,
      id: activity.id,
      childId,
      forName: isParent && picker.child ? firstName(picker.child.name) : undefined,
    });

  return (
    <Screen title="Schema" refresh={refresh}>
      <ChildPicker state={picker} />
      {shownError ? <Text style={styles.error}>{shownError}</Text> : null}
      {!shownError && !loaded ? <SkeletonList /> : null}
      {!shownError && loaded ? (
        <HomeTimelineView
          {...timeline}
          extraWeeks={extraWeeks}
          onShowMore={() => setMore({ childId, weeks: extraWeeks + 1 })}
          forName={forName}
          onPressActivity={openActivity}
        />
      ) : null}
    </Screen>
  );
}

type ListProps = {
  title: string;
  /** upcoming: the schedule (soonest first). past: "Tidigare aktiviteter" (newest first). */
  when: ActivityWhen;
  onBack?: () => void;
  navigation: Pick<NativeStackNavigationProp<AppStackParamList>, 'navigate'>;
};

/**
 * The player's or parent's own trainings and matches, per week.
 * Used by "Tidigare aktiviteter" (the start page above has its own layout).
 */
export function MyActivityList({ title, when, onBack, navigation }: ListProps) {
  const { session } = useAuth();
  const picker = useChildPicker(session?.roleName);
  const isParent = session?.roleName === 'PARENT';
  const childId = picker.child?.id;


  // A parent without children has nothing to ask for (the API would answer an empty list).
  const noChild = isParent && !picker.loading && childId == null;

  /** null while the picker loads or there is no child to ask about. */
  const load = useMemo(() => {
    if (picker.loading || noChild) {
      return null;
    }
    return async (): Promise<Data> => {
      const [trainings, matches] = await Promise.all([
        listMyTrainings(childId, when),
        listMyMatches(childId, when),
      ]);
      return {
        activities: [...trainings.map(fromMyTraining), ...matches.map(fromMyMatch)],
        now: Date.now(),
      };
    };
  }, [picker.loading, noChild, childId, when]);

  // An answer for a child that is no longer chosen is ignored.
  // Pulling the list down runs the same load again.
  const { data, error, refresh } = useScreenDataOnMount(load);

  const shownError = picker.error ?? error;
  const groups = data && !noChild ? groupByWeek(data.activities, when === 'past') : [];
  const loaded = noChild || data != null;
  const now = data?.now ?? 0;

  const openActivity = (activity: Aktivitet) =>
    navigation.navigate('ActivityDetail', {
      kind: activity.kind,
      id: activity.id,
      childId,
      forName: isParent && picker.child ? firstName(picker.child.name) : undefined,
    });

  return (
    <Screen title={title} onBack={onBack} refresh={refresh}>
      <ChildPicker state={picker} />
      {shownError ? <Text style={styles.error}>{shownError}</Text> : null}
      {!shownError && !loaded ? <SkeletonList /> : null}
      {!shownError && loaded && groups.length === 0 ? <Empty text="Inga aktiviteter" /> : null}
      {groups.map((group) => (
        <Fragment key={group.key}>
          <WeekLabel date={group.items[0].startsAt} />
          <List>
            {group.items.map((activity) =>
              activity.kind === 'training' ? (
                <TrainingRow
                  key={activity.key}
                  training={activity}
                  now={now}
                  onPress={() => openActivity(activity)}
                />
              ) : (
                <MatchRow key={activity.key} match={activity} onPress={() => openActivity(activity)} />
              ),
            )}
          </List>
        </Fragment>
      ))}
    </Screen>
  );
}

function TrainingRow({
  training,
  now,
  onPress,
}: {
  training: Aktivitet;
  now: number;
  onPress: () => void;
}) {
  const cancelled = training.cancelled;
  const past = (startInstant(training.endsAt ?? training.startsAt) ?? Infinity) < now;
  return (
    <Row testID={`training-${training.id}`} onPress={onPress}>
      <RowTitle style={cancelled ? styles.cancelledTitle : undefined}>{training.title}</RowTitle>
      <DateText start={training.startsAt} end={training.endsAt} />
      {training.venue ? <RowMeta>{training.venue}</RowMeta> : null}
      {cancelled ? (
        <RowMeta style={styles.warning}>{cancelledLabel(training.cancelReason)}</RowMeta>
      ) : past ? (
        <RowMeta>{statusLabel(training.playerStatus)}</RowMeta>
      ) : null}
    </Row>
  );
}

function MatchRow({ match, onPress }: { match: Aktivitet; onPress: () => void }) {
  const cancelled = match.cancelled;
  return (
    <Row
      testID={`match-${match.id}`}
      onPress={onPress}
      right={match.result ? <Text style={type.rowTitle}>{match.result}</Text> : undefined}
    >
      <RowTitle style={cancelled ? styles.cancelledTitle : undefined}>{match.title}</RowTitle>
      <DateText start={match.startsAt} end={match.endsAt} />
      <RowMeta>{placeLabel(match)}</RowMeta>
      {cancelled ? (
        <RowMeta style={styles.warning}>{cancelledLabel(match.cancelReason)}</RowMeta>
      ) : null}
    </Row>
  );
}

const styles = StyleSheet.create({
  cancelledTitle: { color: colors.textMuted, textDecorationLine: 'line-through' },
  warning: { color: colors.warning },
  error: { ...type.meta, color: colors.warning, padding: spacing.page },
});
