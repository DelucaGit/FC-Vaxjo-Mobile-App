import type { ReactNode } from 'react';
import { Pressable, StyleSheet, Text } from 'react-native';
import { colors, fonts, spacing, type } from '../../theme';
import { Empty } from '../ui';
import { ActivityCard } from './ActivityCard';
import type { Aktivitet } from '../../lib/activities/aktivitet';
import { NextActivityCard } from './NextActivityCard';

type Props = {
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
  canOpen?: (activity: Aktivitet) => boolean;
  /**
   * Extra content at the bottom of each card, e.g. "Begär ledigt" on the player's page.
   * `onColor` is true for the red or dark Nästa aktivitet card.
   */
  renderAction?: (activity: Aktivitet, onColor: boolean) => ReactNode;
};

/**
 * The start page body: Nästa aktivitet, then Kommande vecka and "Visa fler".
 * Takes the result of `homeTimeline`, so player, parent and coach pages look the same.
 */
export function HomeTimelineView({
  next,
  comingWeek,
  hasMore,
  extraWeeks,
  onShowMore,
  teamName,
  forName,
  onPressActivity,
  canOpen = () => true,
  renderAction,
}: Props) {
  const pressFor = (activity: Aktivitet) =>
    onPressActivity && canOpen(activity) ? () => onPressActivity(activity) : undefined;
  if (!next) {
    return <Empty text="Inga kommande aktiviteter" />;
  }
  return (
    <>
      <NextActivityCard
        activity={next}
        teamName={teamName}
        forName={forName}
        onPress={pressFor(next)}
        action={renderAction?.(next, true)}
      />
      <Text style={styles.heading}>
        {extraWeeks === 0 ? 'Kommande vecka' : 'Kommande aktiviteter'}
      </Text>
      {comingWeek.length === 0 ? <Text style={styles.hint}>Inget mer inplanerat just nu.</Text> : null}
      {comingWeek.map((activity) => (
        <ActivityCard
          key={activity.key}
          activity={activity}
          teamName={teamName}
          onPress={pressFor(activity)}
          action={renderAction?.(activity, false)}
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
