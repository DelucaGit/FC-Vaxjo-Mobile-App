import { Fragment, useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text } from 'react-native';
import { useFocusEffect } from '@react-navigation/native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { listMyLeaveRequests, type LeaveRequest } from '../api/leaveRequests';
import { listMyMatches, listMyTrainings } from '../api/my';
import type { ActivityWhen } from '../api/request';
import { useAuth } from '../auth/AuthContext';
import { HomeTimelineView, LeaveAction } from '../components/home';
import { ChildPicker, firstName, useChildPicker } from '../components/schedule/ChildPicker';
import { statusLabel } from '../components/schedule/activities';
import {
  DateText,
  Empty,
  List,
  Row,
  RowMeta,
  RowTitle,
  Screen,
  SkeletonList,
  useRefresh,
  WeekLabel,
} from '../components/ui';
import {
  activityKey,
  cancelledLabel,
  fromMyMatch,
  fromMyTraining,
  groupByWeek,
  placeLabel,
  type Aktivitet,
} from '../lib/activities/aktivitet';
import { homeTimeline } from '../lib/activities/homeTimeline';
import { toDate } from '../lib/dates';
import type { AppStackParamList } from '../navigation/types';
import { colors, spacing, type } from '../theme';

/** `now` is when the data arrived; it decides which trainings are "past". */
type Data = { activities: Aktivitet[]; now: number };

/**
 * The upcoming activities as start-page cards, the leave requests for them
 * (key "t12" / "m12" → request), and when they arrived.
 */
type HomeData = {
  activities: Aktivitet[];
  requests: Map<string, LeaveRequest>;
  now: Date;
};

type Props = NativeStackScreenProps<AppStackParamList, 'Schedule'>;

/** The card key of the activity a request is for. */
function requestKey(request: LeaveRequest): string {
  return activityKey(request.activityKind === 'TRAINING' ? 'training' : 'match', request.activityId);
}

/**
 * "Schema", the start page (Startsida) for PLAYER and PARENT: Nästa aktivitet at the top,
 * then Kommande vecka, and "Visa fler" adds seven days at a time (rule in `homeTimeline`).
 * A parent with several children picks one at the top. The player is never asked
 * whether they come, so the page has no attendance control or own status.
 * An upcoming, not cancelled activity has "Begär ledigt" (issue #211); once a request
 * exists, its status is shown instead. A parent asks for the selected child.
 */
export default function ScheduleScreen({ navigation }: Props) {
  const { session } = useAuth();
  const picker = useChildPicker(session?.roleName);
  const isParent = session?.roleName === 'PARENT';
  const childId = picker.child?.id;

  const [data, setData] = useState<HomeData | null>(null);
  const [error, setError] = useState<string | null>(null);
  // "Visa fler" counts per child, so a new child starts at one week again.
  const [more, setMore] = useState<{ childId: number | undefined; weeks: number }>({
    childId: undefined,
    weeks: 0,
  });
  const extraWeeks = more.childId === childId ? more.weeks : 0;

  const noChild = isParent && !picker.loading && childId == null;

  const load = useCallback(
    (isActive: () => boolean = () => true) => {
      if (picker.loading || noChild) {
        return Promise.resolve();
      }
      // The requests load together with the schedule, so the page knows which
      // activities already have one. A parent gets only the selected child's.
      return Promise.all([
        listMyTrainings(childId, 'upcoming'),
        listMyMatches(childId, 'upcoming'),
        listMyLeaveRequests(childId),
      ])
        .then(([trainings, matches, requests]) => {
          if (!isActive()) return;
          setData({
            activities: [...trainings.map(fromMyTraining), ...matches.map(fromMyMatch)],
            requests: new Map(requests.map((r) => [requestKey(r), r])),
            now: new Date(),
          });
          setError(null);
        })
        .catch((e: unknown) => {
          if (isActive()) setError(e instanceof Error ? e.message : 'Något gick fel');
        });
    },
    [picker.loading, noChild, childId],
  );

  // Reload on focus, so a request sent from "Begär ledigt" shows its status at once.
  useFocusEffect(
    useCallback(() => {
      let active = true;
      void load(() => active);
      return () => {
        active = false;
      };
    }, [load]),
  );
  const refresh = useRefresh(load);

  const shownError = picker.error ?? error;
  const loaded = noChild || data != null;
  const timeline =
    data && !noChild
      ? homeTimeline(data.activities, data.now, extraWeeks)
      : { next: null, comingWeek: [], hasMore: false };
  const forName =
    isParent && picker.children.length > 1 && picker.child ? firstName(picker.child.name) : undefined;

  const renderAction = (card: Aktivitet, onColor: boolean) => {
    if (!data) return null;
    const request = data.requests.get(card.key);
    if (request) {
      return <LeaveAction status={request.status} />;
    }
    const activity = data.activities.find((a) => a.key === card.key);
    // Only before the start (the API says no from then on), and never when cancelled.
    if (!activity || activity.cancelled || toDate(activity.startsAt) <= data.now) {
      return null;
    }
    return (
      <LeaveAction
        onColor={onColor}
        onRequest={() =>
          navigation.navigate('RequestLeave', {
            kind: activity.kind,
            id: activity.id,
            playerUserId: isParent ? childId : undefined,
            title: activity.title,
            startsAt: activity.startsAt,
            endsAt: activity.endsAt,
            forName: isParent && picker.child ? firstName(picker.child.name) : undefined,
          })
        }
      />
    );
  };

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
          renderAction={renderAction}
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
};

/**
 * The player's or parent's own trainings and matches, per week.
 * Used by "Tidigare aktiviteter" (the start page above has its own layout).
 */
export function MyActivityList({ title, when, onBack }: ListProps) {
  const { session } = useAuth();
  const picker = useChildPicker(session?.roleName);
  const isParent = session?.roleName === 'PARENT';
  const childId = picker.child?.id;

  const [data, setData] = useState<Data | null>(null);
  const [error, setError] = useState<string | null>(null);

  // A parent without children has nothing to ask for (the API would answer an empty list).
  const noChild = isParent && !picker.loading && childId == null;

  /**
   * `isActive` lets the effect ignore an answer for a child that is no longer chosen.
   * Written with .then (not async/await) so the lint rule can see that setState runs later.
   */
  const load = useCallback(
    (isActive: () => boolean = () => true) => {
      if (picker.loading || noChild) {
        return Promise.resolve();
      }
      return Promise.all([listMyTrainings(childId, when), listMyMatches(childId, when)])
        .then(([trainings, matches]) => {
          if (!isActive()) return;
          setData({
            activities: [...trainings.map(fromMyTraining), ...matches.map(fromMyMatch)],
            now: Date.now(),
          });
          setError(null);
        })
        .catch((e: unknown) => {
          if (isActive()) setError(e instanceof Error ? e.message : 'Något gick fel');
        });
    },
    [picker.loading, noChild, childId, when],
  );

  useEffect(() => {
    let active = true;
    void load(() => active);
    return () => {
      active = false;
    };
  }, [load]);
  // Pulling the list down runs the same load again.
  const refresh = useRefresh(load);

  const shownError = picker.error ?? error;
  const groups = data && !noChild ? groupByWeek(data.activities, when === 'past') : [];
  const loaded = noChild || data != null;
  const now = data?.now ?? 0;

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
                <TrainingRow key={activity.key} training={activity} now={now} />
              ) : (
                <MatchRow key={activity.key} match={activity} />
              ),
            )}
          </List>
        </Fragment>
      ))}
    </Screen>
  );
}

function TrainingRow({ training, now }: { training: Aktivitet; now: number }) {
  const cancelled = training.cancelled;
  // "Past" means the training has ended; only then can the coach have marked it.
  const past = toDate(training.endsAt ?? training.startsAt).getTime() < now;
  return (
    <Row testID={`training-${training.id}`}>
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

function MatchRow({ match }: { match: Aktivitet }) {
  const cancelled = match.cancelled;
  return (
    <Row
      testID={`match-${match.id}`}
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
