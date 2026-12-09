import { useCallback, useState } from 'react';
import { StyleSheet } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { getMatch, updateMatch, type Match } from '../api/matches';
import { useAuth } from '../auth/AuthContext';
import { canSetPastActivityTime } from '../auth/permissions';
import { Button, ErrorText, Screen, SkeletonList, useToast } from '../components/ui';
import { useScreenDataOnMount } from '../hooks/useScreenData';
import {
  MatchForm,
  matchValuesFrom,
  toMatchPayload,
} from '../components/activities/MatchForm';
import { PAST_START_MESSAGE, isPastStart } from '../lib/activities/startTime';
import type { AppStackParamList } from '../navigation/types';

type Props = NativeStackScreenProps<AppStackParamList, 'EditMatch'>;

const TITLE = 'Ändra match';

export default function EditMatchScreen({ navigation, route }: Props) {
  const { matchId } = route.params;
  const loadMatch = useCallback(() => getMatch(matchId), [matchId]);
  const { data: match, error } = useScreenDataOnMount(loadMatch);

  const goBack = () => navigation.goBack();

  if (!match) {
    return (
      <Screen
        title={TITLE}
        onBack={goBack}
        bottom={<Button title="Spara" block style={styles.grow} disabled />}
      >
        {error ? <ErrorText message={error} /> : <SkeletonList rows={5} />}
      </Screen>
    );
  }

  return <EditMatchForm match={match} goBack={goBack} />;
}

type FormProps = {
  match: Match;
  goBack: () => void;
};

function EditMatchForm({ match, goBack }: FormProps) {
  const toast = useToast();
  const { session } = useAuth();
  const [values, setValues] = useState(() => matchValuesFrom(match));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const payload = toMatchPayload(values);
  const kickoffPassed =
    payload !== null &&
    payload.kickoffAt.slice(0, 16) !== match.kickoffAt.slice(0, 16) &&
    !canSetPastActivityTime(session?.roleName) &&
    isPastStart(payload.kickoffAt);

  const save = async () => {
    if (!payload || kickoffPassed) return;
    setSaving(true);
    setError(null);
    try {
      await updateMatch(match.id, { ...payload, endsAt: match.endsAt ?? null });
      toast.show('Matchen är sparad');
      goBack();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Kunde inte spara matchen.');
      setSaving(false);
    }
  };

  return (
    <Screen
      title={TITLE}
      onBack={goBack}
      bottom={
        <Button
          title="Spara"
          block
          style={styles.grow}
          disabled={!payload || kickoffPassed || saving}
          onPress={save}
        />
      }
    >
      <MatchForm values={values} onChange={setValues}>
        <ErrorText message={kickoffPassed ? PAST_START_MESSAGE : null} />
        <ErrorText message={error} />
      </MatchForm>
    </Screen>
  );
}

const styles = StyleSheet.create({ grow: { flex: 1 } });
