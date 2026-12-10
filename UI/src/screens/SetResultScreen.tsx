import { useCallback, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { getMatch, setMatchResult, type Match } from '../api/matches';
import { Button, Field, Screen, SkeletonList, useToast } from '../components/ui';
import { useScreenDataOnMount } from '../hooks/useScreenData';
import { toGoals } from '../lib/matches/kickoff';
import type { AppStackParamList } from '../navigation/types';
import { colors, spacing, type } from '../theme';

type Props = NativeStackScreenProps<AppStackParamList, 'SetResult'>;

const TITLE = 'Ange resultat';

export default function SetResultScreen({ navigation, route }: Props) {
  const { matchId } = route.params;
  const loadMatch = useCallback(() => getMatch(matchId), [matchId]);
  const { data: match, error } = useScreenDataOnMount(loadMatch);

  const goBack = () => navigation.goBack();

  if (!match) {
    return (
      <Screen
        title={TITLE}
        onBack={goBack}
        bottom={<Button title="Spara" style={styles.grow} disabled />}
      >
        {error ? null : <SkeletonList rows={2} />}
        <View style={styles.form}>
          {error ? <Text style={styles.error}>{error}</Text> : null}
        </View>
      </Screen>
    );
  }

  return <SetResultForm match={match} goBack={goBack} />;
}

type ResultValues = { goalsFor: string; goalsAgainst: string };

function valuesFrom(match: Match): ResultValues {
  return {
    goalsFor: goalsText(match.result?.goalsFor),
    goalsAgainst: goalsText(match.result?.goalsAgainst),
  };
}

type FormProps = {
  match: Match;
  goBack: () => void;
};

function SetResultForm({ match, goBack }: FormProps) {
  const toast = useToast();
  const [values, setValues] = useState(() => valuesFrom(match));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const ours = toGoals(values.goalsFor);
  const theirs = toGoals(values.goalsAgainst);
  const canSave = ours !== null && theirs !== null && !saving;

  function update(change: Partial<ResultValues>) {
    setValues((current) => ({ ...current, ...change }));
  }

  async function send(forValue: number | null, againstValue: number | null) {
    setSaving(true);
    setError(null);
    try {
      await setMatchResult(match.id, forValue, againstValue);
      toast.show(forValue === null ? 'Resultatet är borttaget' : 'Resultatet är sparat');
      goBack();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Kunde inte spara resultatet.');
      setSaving(false);
    }
  }

  return (
    <Screen
      title={TITLE}
      onBack={goBack}
      bottom={
        <>
          {match.result ? (
            <Button
              title="Ta bort resultat"
              variant="danger"
              style={styles.grow}
              disabled={saving}
              onPress={() => send(null, null)}
            />
          ) : null}
          <Button
            title="Spara"
            style={styles.grow}
            disabled={!canSave}
            onPress={() => send(ours, theirs)}
          />
        </>
      }
    >
      <View style={styles.form}>
        <View style={styles.scoreRow}>
          <View style={styles.grow}>
            <Field
              label={match.teamName}
              value={values.goalsFor}
              onChangeText={(goalsFor) => update({ goalsFor })}
              keyboardType="number-pad"
              maxLength={3}
            />
          </View>
          <Text style={styles.dash}>–</Text>
          <View style={styles.grow}>
            <Field
              label={match.opponent}
              value={values.goalsAgainst}
              onChangeText={(goalsAgainst) => update({ goalsAgainst })}
              keyboardType="number-pad"
              maxLength={3}
            />
          </View>
        </View>
        {error ? <Text style={styles.error}>{error}</Text> : null}
      </View>
    </Screen>
  );
}

function goalsText(goals: number | undefined): string {
  return goals === undefined ? '' : String(goals);
}

const styles = StyleSheet.create({
  form: { padding: spacing.page, gap: spacing.md },
  scoreRow: { flexDirection: 'row', alignItems: 'flex-end', gap: spacing.sm },
  grow: { flex: 1 },
  dash: { ...type.heading, lineHeight: 48 },
  error: { ...type.body, color: colors.warning },
});
