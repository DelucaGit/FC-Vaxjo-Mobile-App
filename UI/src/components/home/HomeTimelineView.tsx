import { Pressable, StyleSheet, Text } from 'react-native';
import { colors, fonts, spacing, type } from '../../theme';
import { Empty } from '../ui';
import { ActivityCard } from './ActivityCard';
import type { Aktivitet } from '../../lib/activities/aktivitet';
import type { StartedActivity } from '../../lib/activities/homeTimeline';
import { NextActivityCard } from './NextActivityCard';

type Props = {
  /** Ongoing activities, and ended ones the coach is not done with. Shown first. */
  started: StartedActivity<Aktivitet>[];
  next: Aktivitet | null;
  comingWeek: Aktivitet[];
  hasMore: boolean;
  /** How many times "Visa fler" has been pressed. The heading changes after the first. */
  extraWeeks: number;
  onShowMore: () => void;
  /** Passed on to the cards. */
  teamName?: string;
  forName?: string;
  onPressActivity?: (activity: Aktivitet) => void;
  /** Coach only: shows "Ta närvaro" on a started activity whose attendance is not saved. */
  onTakeAttendance?: (activity: Aktivitet) => void;
};

/**
 * The start page body: what is going on now, or else Nästa aktivitet, then Kommande vecka and "Visa fler".
 * Takes the result of `homeTimeline`, so player, parent and coach pages look the same.
 */
export function HomeTimelineView({
  started,
  next,
  comingWeek,
  hasMore,
  extraWeeks,
  onShowMore,
  teamName,
  forName,
  onPressActivity,
  onTakeAttendance,
}: Props) {
  const pressFor = (activity: Aktivitet) =>
    onPressActivity ? () => onPressActivity(activity) : undefined;
  const attendanceFor = (activity: Aktivitet) =>
    onTakeAttendance && activity.attendanceLockedAt === null
      ? () => onTakeAttendance(activity)
      : undefined;
  const hasStarted = started.length > 0;
  // Only one kind of large card at a time: the next activity is a normal card while one is ongoing.
  const cards = hasStarted && next ? [next, ...comingWeek] : comingWeek;

  if (!next && !hasStarted) {
    return <Empty text="Inga kommande aktiviteter" />;
  }
  return (
    <>
      {started.map(({ activity, ended }) => (
        <NextActivityCard
          key={activity.key}
          activity={activity}
          heading={ended ? 'Avslutad i dag' : 'Pågår nu'}
          teamName={teamName}
          forName={forName}
          onPress={pressFor(activity)}
          onTakeAttendance={attendanceFor(activity)}
        />
      ))}
      {next && !hasStarted ? (
        <NextActivityCard
          activity={next}
          teamName={teamName}
          forName={forName}
          onPress={pressFor(next)}
        />
      ) : null}
      <Text style={styles.heading}>
        {extraWeeks === 0 && !hasStarted ? 'Kommande vecka' : 'Kommande aktiviteter'}
      </Text>
      {cards.length === 0 ? <Text style={styles.hint}>Inget mer inplanerat just nu.</Text> : null}
      {cards.map((activity) => (
        <ActivityCard
          key={activity.key}
          activity={activity}
          teamName={teamName}
          onPress={pressFor(activity)}
        />
      ))}
      {hasMore ? (
        <Pressable accessibilityRole="button" onPress={onShowMore} style={styles.more}>
          <Text style={styles.moreText}>Visa fler</Text>
        </Pressable>
      ) : null}
    </>
  );
}

const styles = StyleSheet.create({
  heading: {
    ...type.heading,
    marginTop: 20,
    marginBottom: spacing.sm,
    marginHorizontal: spacing.page + spacing.xs,
  },
  hint: { ...type.meta, marginHorizontal: spacing.page + 2, marginBottom: spacing.md },
  more: {
    alignSelf: 'center',
    minHeight: 48,
    justifyContent: 'center',
    paddingHorizontal: 22,
    marginTop: spacing.sm,
  },
  moreText: {
    fontFamily: fonts.semibold,
    fontSize: 15,
    color: colors.textMuted,
    textDecorationLine: 'underline',
  },
});
