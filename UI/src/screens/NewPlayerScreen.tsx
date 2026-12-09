import { useCallback, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { createUser } from '../api/users';
import { useAuth } from '../auth/AuthContext';
import {
  CreatedAccounts,
  createdAccounts,
  type CreatedAccount,
} from '../components/players/CreatedAccounts';
import {
  EMPTY_PARENT_CHOICE,
  loadParentOptions,
  ParentPicker,
  parentRequest,
  type ParentChoice,
} from '../components/players/ParentPicker';
import { Button, Field, Screen, SectionLabel, SelectField, useToast } from '../components/ui';
import { useScreenDataOnMount } from '../hooks/useScreenData';
import { parseShirtNumber } from '../lib/players/errors';
import { loadVisibleTeams } from '../lib/players/teams';
import type { AppStackParamList } from '../navigation/types';
import { colors, spacing, type } from '../theme';

type Props = NativeStackScreenProps<AppStackParamList, 'NewPlayer'>;

export default function NewPlayerScreen({ navigation, route }: Props) {
  const toast = useToast();
  const role = useAuth().session?.roleName;
  const startTeamId = route.params?.teamId ?? null;

  const load = useCallback(async () => {
    const teams = await loadVisibleTeams(role);
    const parents = await loadParentOptions(role, teams);
    return { teams, parents };
  }, [role]);
  const { data: options, error: loadError } = useScreenDataOnMount(load);
  const teams = options?.teams ?? [];
  const parents = options?.parents ?? [];

  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [phone, setPhone] = useState('');
  const [shirt, setShirt] = useState('');
  const [pickedTeamId, setTeamId] = useState<number | null>(null);
  const [parent, setParent] = useState<ParentChoice>(EMPTY_PARENT_CHOICE);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [created, setCreated] = useState<CreatedAccount[] | null>(null);

  const startTeamIsVisible = teams.some((team) => team.id === startTeamId);
  const teamId = pickedTeamId ?? (startTeamIsVisible ? startTeamId : null);
  const error = saveError ?? loadError;

  const shirtNumber = parseShirtNumber(shirt);
  const parentLink = parentRequest(parent);
  const valid =
    name.trim() !== '' &&
    email.trim() !== '' &&
    teamId != null &&
    shirtNumber !== undefined &&
    parentLink != null;

  async function save() {
    if (!valid || teamId == null || parentLink == null) return;
    setSaving(true);
    setSaveError(null);
    try {
      const user = await createUser({
        name: name.trim(),
        email: email.trim(),
        roleName: 'PLAYER',
        mobilePhoneNumber: phone.trim() || null,
        playerNumber: shirtNumber ?? null,
        teamId,
        ...parentLink,
      });
      setCreated(createdAccounts(user));
      toast.show('Spelaren är tillagd');
    } catch (e) {
      setSaveError(e instanceof Error ? e.message : String(e));
      setSaving(false);
    }
  }

  if (created) {
    return <CreatedAccounts accounts={created} onDone={() => navigation.goBack()} />;
  }

  return (
    <Screen
      title="Ny spelare"
      onBack={() => navigation.goBack()}
      bottom={<Button title="Spara" block disabled={!valid || saving} onPress={save} />}
    >
      <View style={styles.fields}>
        <Field label="Namn" value={name} onChangeText={setName} />
        <Field
          label="E-post"
          value={email}
          onChangeText={setEmail}
          keyboardType="email-address"
          autoCapitalize="none"
        />
        <Field label="Telefon (valfri)" value={phone} onChangeText={setPhone} keyboardType="phone-pad" />
        <Field
          label="Tröjnummer (valfritt)"
          value={shirt}
          onChangeText={setShirt}
          keyboardType="number-pad"
        />
        <SelectField
          label="Lag"
          value={teamId}
          options={teams.map((t) => ({ label: t.name, value: t.id }))}
          onChange={setTeamId}
        />
      </View>

      <SectionLabel title="Förälder" />
      <ParentPicker parents={parents} value={parent} onChange={setParent} />

      {error ? <Text style={styles.error}>{error}</Text> : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  fields: { padding: spacing.page, gap: spacing.md },
  error: { ...type.body, color: colors.warning, padding: spacing.page },
});
