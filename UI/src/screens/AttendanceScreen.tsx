import { useCallback, useMemo, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { usePreventRemove } from '@react-navigation/native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { Lock } from 'lucide-react-native';
import type { AttendanceRow } from '../api/trainings';
import { attendanceApi, type ActivityHeader } from '../lib/activities/attendanceApi';
import {
  countStatuses,
  hasChangedMarks,
  marksToSave,
  toggled,
  withDefaultPresent,
} from '../lib/attendance/attendance';
import { PlayerAttendanceRow } from '../components/attendance/PlayerAttendanceRow';
import {
  Button,
  Confirm,
  DateText,
  Empty,
  List,
  Screen,
  SkeletonList,
  useToast,
} from '../components/ui';
import { useScreenDataOnMount } from '../hooks/useScreenData';
import {
  ATTENDANCE_NOT_OPEN_MESSAGE,
  isAttendanceOpen,
} from '../lib/activities/attendanceWindow';
import { lockedLabel } from '../lib/dates';
import type { AppStackParamList } from '../navigation/types';
import { colors, spacing, type } from '../theme';

type Props = NativeStackScreenProps<AppStackParamList, 'Attendance'>;

type Loaded = {
  header: ActivityHeader;
  rows: AttendanceRow[];
  /** The rows as they were when the list was loaded, to see if the coach has changed anything. */
  loadedRows: AttendanceRow[];
  /**
   * Issue #124: marking opens 30 min before start. The API has the same rule and decides.
   * Checked once when the screen loads; reopening the screen checks again.
   */
  windowOpen: boolean;
};

/**
 * Närvaro (spec section 7). Every player starts as Närvarande; the coach taps those who
 * did not come. Nothing is sent until "Spara", which writes every mark and then locks the list.
 */
export default function AttendanceScreen({ navigation, route }: Props) {
  const toast = useToast();
  const { kind, id } = route.params;
  const api = useMemo(() => attendanceApi(kind, id), [kind, id]);

  const [error, setError] = useState<string | null>(null);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [saving, setSaving] = useState(false);

  /** What the coach tried to do with unsaved marks. Runs if they choose to drop the marks. */
  const [afterDiscard, setAfterDiscard] = useState<(() => void) | null>(null);

  const load = useCallback(async (): Promise<Loaded> => {
    const [header, loadedRows] = await Promise.all([api.loadHeader(), api.list()]);
    // Open list: unmarked players are shown (and later saved) as Närvarande.
    const rows = header.lockedAt == null ? withDefaultPresent(loadedRows) : loadedRows;
    return {
      header,
      rows,
      loadedRows: rows,
      windowOpen: isAttendanceOpen(header.start),
    };
  }, [api]);

  // Pulling down loads the list again, e.g. to see marks another coach just made.
  const { data, error: loadError, refresh, setData } = useScreenDataOnMount(load);
  const header = data?.header ?? null;
  const rows = data?.rows ?? [];
  const windowOpen = data?.windowOpen ?? true;

  const locked = header?.lockedAt != null;
  // A locked list only holds saved rows. After an automatic lock, unmarked players are left out.
  const visibleRows = locked ? rows.filter((row) => row.status !== null) : rows;
  const counts = countStatuses(visibleRows);
  const unsaved = !locked && data != null && hasChangedMarks(data.loadedRows, data.rows);

  // The header arrow, Android's back button and the back swipe all end up here.
  usePreventRemove(unsaved, ({ data: leaving }) => {
    setAfterDiscard(() => () => navigation.dispatch(leaving.action));
  });
  const guardedRefresh = {
    refreshing: refresh.refreshing,
    onRefresh: () =>
      unsaved ? setAfterDiscard(() => refresh.onRefresh) : refresh.onRefresh(),
  };

  /** Local only. Nothing is sent until "Spara". */
  function toggle(playerId: number) {
    setError(null);
    setData((current) =>
      current
        ? {
            ...current,
            rows: current.rows.map((row) =>
              row.playerUserId === playerId ? { ...row, status: toggled(row.status) } : row,
            ),
          }
        : current,
    );
  }

  /**
   * Writes every mark, then locks. The lock is only sent when every write worked,
   * so a failed write leaves the list open and the local marks as they are.
   */
  async function saveAndLock() {
    setConfirmOpen(false);
    setError(null);
    setSaving(true);
    try {
      try {
        await Promise.all(marksToSave(rows).map((m) => api.mark(m.playerId, m.status)));
      } catch {
        setError('Närvaron kunde inte sparas. Försök igen.');
        return;
      }
      try {
        const lockedAt = await api.lock();
        setData((current) =>
          current ? { ...current, header: { ...current.header, lockedAt } } : current,
        );
        toast.show('Närvaron är sparad och låst');
      } catch {
        setError('Närvaron kunde inte låsas. Försök igen.');
      }
    } finally {
      setSaving(false);
    }
  }

  const back = () => navigation.goBack();

  if (loadError) {
    return (
      <Screen title="Närvaro" onBack={back} refresh={refresh}>
        <Text style={[type.body, styles.error]}>{loadError}</Text>
      </Screen>
    );
  }
  if (!header) {
    return (
      <Screen title="Närvaro" onBack={back} refresh={refresh}>
        <SkeletonList rows={6} />
      </Screen>
    );
  }

  const notOpenYet = !locked && !windowOpen;
  // Nothing to tap when the list is locked or not open yet.
  const readOnly = locked || notOpenYet;
  const bottom = readOnly ? undefined : (
    <Button
      title="Spara"
      disabled={saving}
      onPress={() => setConfirmOpen(true)}
      block
      style={styles.grow}
    />
  );

  return (
    <Screen title="Närvaro" onBack={back} bottom={bottom} refresh={guardedRefresh}>
      <View style={styles.head}>
        <DateText start={header.start} end={header.end} />
        <Text style={type.heading}>{header.title}</Text>
        <Text style={type.meta}>
          {counts.present} närvarande · {counts.absent} frånvarande · {counts.excused} ursäktad
        </Text>
        {locked ? (
          <View style={styles.locked}>
            <Lock size={16} color={colors.textMuted} strokeWidth={2} />
            <Text style={type.body}>Närvaro låst</Text>
            <Text style={type.meta}>{lockedLabel(header.lockedAt as string)}</Text>
          </View>
        ) : notOpenYet ? (
          <Text style={type.meta}>{ATTENDANCE_NOT_OPEN_MESSAGE}</Text>
        ) : null}
        {error ? <Text style={[type.body, styles.warning]}>{error}</Text> : null}
      </View>

      {visibleRows.length === 0 ? (
        <Empty text="Inga spelare" />
      ) : (
        <List>
          {visibleRows.map((row) => (
            <PlayerAttendanceRow
              key={row.playerUserId}
              row={row}
              locked={readOnly}
              onToggle={() => toggle(row.playerUserId)}
            />
          ))}
        </List>
      )}

      <Confirm
        visible={confirmOpen}
        title="Spara och låsa närvaron?"
        message="Den går inte att ändra efteråt."
        confirmLabel="Spara"
        onConfirm={() => void saveAndLock()}
        onCancel={() => setConfirmOpen(false)}
      />
      <Confirm
        visible={afterDiscard !== null}
        title="Fortsätta utan att spara?"
        message="Dina markeringar är inte sparade och försvinner."
        confirmLabel="Fortsätt utan att spara"
        onConfirm={() => {
          setAfterDiscard(null);
          afterDiscard?.();
        }}
        onCancel={() => setAfterDiscard(null)}
      />
    </Screen>
  );
}

const styles = StyleSheet.create({
  head: { gap: spacing.sm, padding: spacing.page },
  locked: { flexDirection: 'row', alignItems: 'center', gap: spacing.xs },
  warning: { color: colors.warning },
  error: { color: colors.warning, padding: spacing.page },
  grow: { flex: 1 },
});
