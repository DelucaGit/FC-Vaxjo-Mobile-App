import { Fragment, useMemo, useState } from 'react';
import { StyleSheet, Text } from 'react-native';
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
  useScreenData,
  useScreenDataOnMount,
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
import { startInstant } from '../lib/dates';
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
    // The requests load together with the schedule, so the page knows which
    // activities already have one. A parent gets only the selected child's.
    return async (): Promise<HomeData> => {
      const [trainings, matches, requests] = await Promise.all([
        listMyTrainings(childId, 'upcoming'),
        listMyMatches(childId, 'upcoming'),
        listMyLeaveRequests(childId),
      ]);
      return {
        activities: [...trainings.map(fromMyTraining), ...matches.map(fromMyMatch)],
        requests: new Map(requests.map((r) => [requestKey(r), r])),
        now: new Date(),
      };
    };
  }, [picker.loading, noChild, childId]);

  // Reload on focus, so a request sent from "Begär ledigt" shows its status at once.
  const { data, error, refresh } = useScreenData(load);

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
    if (!activity || activity.cancelled || (startInstant(activity.startsAt) ?? Infinity) <= data.now.getTime()) {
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
  const past = (startInstant(training.endsAt ?? training.startsAt) ?? Infinity) < now;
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
