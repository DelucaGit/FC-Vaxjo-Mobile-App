import { useCallback, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useFocusEffect } from '@react-navigation/native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import type { AttendanceRow } from '../api/trainings';
import { useAuth } from '../auth/AuthContext';
import {
  Button,
  DateText,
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
import {
  countAttendance,
  needsAttendanceCount,
  unmarkedLabel,
  type AttendanceCount,
} from '../components/activities/attendanceCount';
import { ErrorText } from '../components/activities/TrainingForm';
import { activityAdapter } from '../lib/activities/activityAdapter';
import { cancelledLabel, type Aktivitet } from '../lib/activities/aktivitet';
import { lockedLabel } from '../lib/dates';
import type { AppStackParamList } from '../navigation/types';
import { colors, spacing, type } from '../theme';

type Props = NativeStackScreenProps<AppStackParamList, 'ActivityDetail'>;

/** "Aktivitetsdetalj" (spec section 7) for one training or one match. */
export default function ActivityDetailScreen({ navigation, route }: Props) {
  const toast = useToast();
  const { kind, id } = route.params;
  const { session } = useAuth();
  const [data, setData] = useState<Aktivitet | null>(null);
  const [count, setCount] = useState<AttendanceCount | null>(null);
  /** "Spelare (N)": the players on the attendance list. null when not shown. */
  const [players, setPlayers] = useState<AttendanceRow[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const adapter = activityAdapter(kind);
  const canManage = adapter.canManage(session?.roleName);

  const load = useCallback(async () => {
    try {
      const item = await adapter.load(id);
      setData(item);
      setError(null);

      // The attendance list is also the list of players. The API refuses it while cancelled
      // and for PLAYER/PARENT, so it is only loaded for staff on an active activity.
      if (canManage && !item.cancelled) {
        const rows = await adapter.listAttendance(id);
        // A locked list only holds saved rows; unmarked players were left out when it locked.
        setPlayers(item.attendanceLockedAt ? rows.filter((r) => r.status !== null) : rows);
        setCount(needsAttendanceCount(item, new Date()) ? countAttendance(rows) : null);
      } else {
        setPlayers(null);
        setCount(null);
      }
    } catch (e) {
      setError((e as Error).message);
    }
  }, [adapter, id, canManage]);

  // Reload on focus, so the screen is up to date after "Redigera" or "Ställ in".
  useFocusEffect(
    useCallback(() => {
      load();
    }, [load]),
  );

  const reactivate = async () => {
    setBusy(true);
    try {
      await adapter.setCancelled(id, false);
      toast.show(adapter.reactivatedMessage);
      await load();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  };

  const cancelled = data?.cancelled ?? false;
  const lockedAt = data?.attendanceLockedAt ?? null;

  let attendance: string | null = null;
  if (lockedAt) {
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
        data ? (
          cancelled ? (
            canManage ? (
              <Button title="Återaktivera" block style={styles.grow} disabled={busy} onPress={reactivate} />
            ) : undefined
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
          {playerList}
          <SectionLabel title="Åtgärder" />
          <List>
            {adapter.detailActions(data, canManage).map((action) => (
              <Row key={action.title} onPress={() => action.open(navigation)}>
                <RowTitle style={action.danger ? styles.danger : undefined}>{action.title}</RowTitle>
              </Row>
            ))}
          </List>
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
