import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Calendar, MapPin } from 'lucide-react-native';
import { cancelledLabel, placeLabel, type Aktivitet } from '../../lib/activities/aktivitet';
import { activityDateLabel } from '../../lib/dates';
import { colors, fonts, radii, spacing } from '../../theme';
import { Button } from '../ui';

type Props = {
  activity: Aktivitet;
  /** Shown after the venue, e.g. on the coach start page with several teams. */
  teamName?: string;
  /** The small line at the top, e.g. "Pågår nu". Left out: "Nästa aktivitet". */
  heading?: string;
  /** A parent sees whose activity it is: "Nästa aktivitet för Elsa". */
  forName?: string;
  /** Makes the card a button, e.g. to open the activity's detail page. */
  onPress?: () => void;
  /** Shows the button "Ta närvaro" under the text. */
  onTakeAttendance?: () => void;
};

/**
 * Nästa aktivitet: the large card at the top of the start page (prototype `.heroc`).
 * Red for a training, dark for a match. A cancelled one stays, with "Inställd" and the reason.
 */
export function NextActivityCard({
  activity,
  teamName,
  heading = 'Nästa aktivitet',
  forName,
  onPress,
  onTakeAttendance,
}: Props) {
  const isMatch = activity.kind === 'match';
  const place = placeLabel(activity, teamName ?? activity.teamName);
  const content = (
    <>
      <Text style={styles.kick}>{forName ? `${heading} för ${forName}` : heading}</Text>
      <Text style={[styles.big, activity.cancelled && styles.struck]}>{activity.title}</Text>
      <View style={styles.metaList}>
        <View style={styles.metaRow}>
          <Calendar size={20} color={colors.onPrimary} strokeWidth={2} />
          <Text style={styles.meta}>{activityDateLabel(activity.startsAt, activity.endsAt)}</Text>
        </View>
        {place ? (
          <View style={styles.metaRow}>
            <MapPin size={20} color={colors.onPrimary} strokeWidth={2} />
            <Text style={styles.meta}>{place}</Text>
          </View>
        ) : null}
      </View>
      {activity.cancelled ? (
        <View style={styles.pill}>
          <Text style={styles.pillText}>{cancelledLabel(activity.cancelReason)}</Text>
        </View>
      ) : null}
    </>
  );
  const testID = `next-${activity.key}`;
  return (
    <View style={[styles.card, isMatch ? styles.match : styles.training]}>
      {onPress ? (
        <Pressable testID={testID} accessibilityRole="button" onPress={onPress} style={styles.content}>
          {content}
        </Pressable>
      ) : (
        <View testID={testID} style={styles.content}>
          {content}
        </View>
      )}
      {/* Beside the pressable text, not inside it, so a screen reader finds both buttons. */}
      {onTakeAttendance ? (
        <View style={styles.footer}>
          <Button title="Ta närvaro" variant="secondary" block onPress={onTakeAttendance} />
        </View>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  card: {
    marginHorizontal: spacing.page,
    marginTop: spacing.sm,
    borderRadius: radii.card,
  },
  content: { padding: 18, gap: spacing.xs },
  footer: { paddingHorizontal: 18, paddingBottom: 18 },
  training: { backgroundColor: colors.primary },
  match: { backgroundColor: colors.text },
  kick: {
    fontFamily: fonts.semibold,
    fontSize: 12,
    letterSpacing: 12 * 0.08,
    textTransform: 'uppercase',
    color: colors.onPrimary,
    opacity: 0.85,
  },
  big: { fontFamily: fonts.bold, fontSize: 24, lineHeight: 28, color: colors.onPrimary },
  struck: { textDecorationLine: 'line-through' },
  metaList: { gap: 6, marginTop: 6 },
  metaRow: { flexDirection: 'row', alignItems: 'center', gap: spacing.sm },
  meta: { fontFamily: fonts.medium, fontSize: 15, color: colors.onPrimary, flexShrink: 1 },
  pill: {
    alignSelf: 'flex-start',
    marginTop: spacing.md,
    paddingHorizontal: 11,
    paddingVertical: spacing.xs,
    borderRadius: radii.pill,
    backgroundColor: colors.warningSoft,
  },
  pillText: { fontFamily: fonts.semibold, fontSize: 13, color: colors.warning },
});
