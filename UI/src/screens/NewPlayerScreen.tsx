import { useCallback, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { createUser, type CreateUserInput } from '../api/users';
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

type NewPlayerValues = {
  name: string;
  email: string;
  phone: string;
  shirt: string;
  teamId: number | null;
  parent: ParentChoice;
};

const EMPTY_VALUES: NewPlayerValues = {
  name: '',
  email: '',
  phone: '',
  shirt: '',
  teamId: null,
  parent: EMPTY_PARENT_CHOICE,
};

function toCreateUserInput(
  values: NewPlayerValues,
  teamId: number | null,
): CreateUserInput | null {
  const { name, email, phone, shirt, parent } = values;
  const shirtNumber = parseShirtNumber(shirt);
  const parentLink = parentRequest(parent);
  if (name.trim() === '') return null;
  if (teamId == null || shirtNumber === undefined || parentLink == null) return null;
  return {
    name: name.trim(),
    email: email.trim() || null,
    roleName: 'PLAYER',
    mobilePhoneNumber: phone.trim() || null,
    playerNumber: shirtNumber,
    teamId,
    ...parentLink,
  };
}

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

  const [values, setValues] = useState(EMPTY_VALUES);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [created, setCreated] = useState<CreatedAccount[] | null>(null);

  const startTeamIsVisible = teams.some((team) => team.id === startTeamId);
  const teamId = values.teamId ?? (startTeamIsVisible ? startTeamId : null);
  const error = saveError ?? loadError;
  const request = toCreateUserInput(values, teamId);
  const valid = request != null;

  function update(change: Partial<NewPlayerValues>) {
    setValues((current) => ({ ...current, ...change }));
  }

  async function save() {
    if (request == null) return;
    setSaving(true);
    setSaveError(null);
    try {
      const user = await createUser(request);
      toast.show('Spelaren är tillagd');
      const accounts = createdAccounts(user);
      if (accounts.length === 0) {
        // The user may have left while it was saving. Then goBack would close another screen.
        if (navigation.isFocused()) navigation.goBack();
        return;
      }
      setCreated(accounts);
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
        <Field label="Namn" value={values.name} onChangeText={(name) => update({ name })} />
        <Field
          label="E-post (valfri)"
          value={values.email}
          onChangeText={(email) => update({ email })}
          keyboardType="email-address"
          autoCapitalize="none"
        />
        <Field
          label="Telefon (valfri)"
          value={values.phone}
          onChangeText={(phone) => update({ phone })}
          keyboardType="phone-pad"
        />
        <Field
          label="Tröjnummer (valfritt)"
          value={values.shirt}
          onChangeText={(shirt) => update({ shirt })}
          keyboardType="number-pad"
        />
        <SelectField
          label="Lag"
          value={teamId}
          options={teams.map((t) => ({ label: t.name, value: t.id }))}
          onChange={(teamId) => update({ teamId })}
        />
      </View>

      <SectionLabel title="Förälder (valfri)" />
      <ParentPicker
        parents={parents}
        value={values.parent}
        onChange={(parent) => update({ parent })}
      />

      {error ? <Text style={styles.error}>{error}</Text> : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  fields: { padding: spacing.page, gap: spacing.md },
  error: { ...type.body, color: colors.warning, padding: spacing.page },
});
