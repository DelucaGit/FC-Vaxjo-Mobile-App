import { useCallback, useState } from 'react';
import { StyleSheet } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { getTraining, updateTraining, type Training } from '../api/trainings';
import { trainingTypeName } from '../api/trainingTypes';
import { useAuth } from '../auth/AuthContext';
import { canSetPastActivityTime } from '../auth/permissions';
import { Button, ErrorText, Screen, SkeletonList, useToast } from '../components/ui';
import { errorMessage } from '../lib/errorMessage';
import { useScreenDataOnMount } from '../hooks/useScreenData';
import { TrainingForm } from '../components/activities/TrainingForm';
import { formValuesFrom, toTrainingPayload } from '../lib/activities/trainingValues';
import { PAST_START_MESSAGE, isPastStart } from '../lib/activities/startTime';
import type { AppStackParamList } from '../navigation/types';

type Props = NativeStackScreenProps<AppStackParamList, 'EditTraining'>;

export default function EditTrainingScreen({ navigation, route }: Props) {
  const { trainingId } = route.params;
  const loadTraining = useCallback(() => getTraining(trainingId), [trainingId]);
  const { data: training, error } = useScreenDataOnMount(loadTraining);

  const goBack = () => navigation.goBack();

  if (!training) {
    return (
      <Screen
        title="Redigera träning"
        onBack={goBack}
        bottom={<Button title="Spara" style={styles.grow} disabled />}
      >
        <ErrorText message={error} />
        {error ? null : <SkeletonList rows={5} />}
      </Screen>
    );
  }

  return <EditTrainingForm training={training} goBack={goBack} />;
}

type FormProps = {
  training: Training;
  goBack: () => void;
};

function EditTrainingForm({ training, goBack }: FormProps) {
  const toast = useToast();
  const { session } = useAuth();
  const [values, setValues] = useState(() => formValuesFrom(training));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const payload = toTrainingPayload(values);
  const startPassed =
    payload !== null &&
    payload.startsAt.slice(0, 16) !== training.startsAt.slice(0, 16) &&
    !canSetPastActivityTime(session?.roleName) &&
    isPastStart(payload.startsAt);

  const save = async () => {
    if (!payload || startPassed) return;
    setSaving(true);
    setError(null);
    try {
      await updateTraining(training.id, { type: training.type, ...payload });
      toast.show('Träningen är sparad');
      goBack();
    } catch (e) {
      setError(errorMessage(e));
      setSaving(false);
    }
  };

  return (
    <Screen
      title={`Redigera ${trainingTypeName(training.type).toLowerCase()}`}
      onBack={goBack}
      bottom={
        <Button
          title="Spara"
          style={styles.grow}
          disabled={!payload || startPassed || saving}
          onPress={save}
        />
      }
    >
      <ErrorText message={error ?? (startPassed ? PAST_START_MESSAGE : null)} />
      <TrainingForm values={values} onChange={setValues} />
    </Screen>
  );
}

const styles = StyleSheet.create({ grow: { flex: 1 } });
