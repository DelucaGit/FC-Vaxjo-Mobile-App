import { useCallback, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { createUser, type CreateUserInput } from '../api/users';
import { useAuth } from '../auth/AuthContext';
import { assignableRoles } from '../auth/permissions';
import { roleLabel, type ClubRoleName } from '../auth/roles';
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
import {
  Button,
  Field,
  Screen,
  SectionLabel,
  Segmented,
  SelectField,
  useToast,
} from '../components/ui';
import { useScreenDataOnMount } from '../hooks/useScreenData';
import { isShirtTaken, parseShirtNumber } from '../lib/players/errors';
import { loadVisibleTeams } from '../lib/players/teams';
import type { AppStackParamList } from '../navigation/types';
import { colors, spacing, type } from '../theme';

type Props = NativeStackScreenProps<AppStackParamList, 'NewUser'>;

/** Up to this many roles fit side by side; more become a dropdown (spec section 7). */
const MAX_SEGMENTS = 3;

type NewUserValues = {
  name: string;
  email: string;
  phone: string;
  role: ClubRoleName | null;
  shirt: string;
  teamId: number | null;
  parent: ParentChoice;
};

const EMPTY_VALUES: NewUserValues = {
  name: '',
  email: '',
  phone: '',
  role: null,
  shirt: '',
  teamId: null,
  parent: EMPTY_PARENT_CHOICE,
};

function toCreateUserInput(values: NewUserValues): CreateUserInput | null {
  const { name, email, phone, role, shirt, teamId, parent } = values;
  if (name.trim() === '' || role == null) return null;
  if (email.trim() === '' && role !== 'PLAYER') return null;
  const base = {
    name: name.trim(),
    email: email.trim() || null,
    roleName: role,
    mobilePhoneNumber: phone.trim() || null,
  };
  if (role !== 'PLAYER') return base;
  const shirtNumber = parseShirtNumber(shirt);
  const parentLink = parentRequest(parent);
  if (teamId == null || shirtNumber === undefined || parentLink == null) return null;
  return { ...base, playerNumber: shirtNumber, teamId, ...parentLink };
}

export default function NewUserScreen({ navigation }: Props) {
  const toast = useToast();
  const role = useAuth().session?.roleName;
  const roles = assignableRoles(role);
  const roleOptions = roles.map((r) => ({ label: roleLabel(r), value: r }));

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

  const error = saveError ?? loadError;
  const isPlayer = values.role === 'PLAYER';
  const request = toCreateUserInput(values);
  const valid = request != null;

  function update(change: Partial<NewUserValues>) {
    setValues((current) => ({ ...current, ...change }));
  }

  /** From the menu this is the first page, so there is nothing to go back to. */
  function leave() {
    if (navigation.canGoBack()) {
      navigation.goBack();
    } else {
      navigation.replace('Users');
    }
  }

  async function save() {
    if (request == null) return;
    setSaving(true);
    setSaveError(null);
    try {
      const user = await createUser(request);
      toast.show('Användaren är skapad');
      const accounts = createdAccounts(user);
      if (accounts.length === 0) {
        // The user may have left while it was saving. Then leave would close another screen.
        if (navigation.isFocused()) leave();
        return;
      }
      setCreated(accounts);
    } catch (e) {
      setSaveError(e instanceof Error ? e.message : String(e));
      setSaving(false);
    }
  }

  if (created) {
    return <CreatedAccounts accounts={created} onDone={leave} />;
  }

  return (
    <Screen
      title="Ny användare"
      onBack={() => navigation.goBack()}
      bottomError={error}
      bottom={<Button title="Spara" block disabled={!valid || saving} onPress={save} />}
    >
      <View style={styles.fields}>
        <Field label="Namn" value={values.name} onChangeText={(name) => update({ name })} />
        <Field
          label={isPlayer ? 'E-post (valfri)' : 'E-post'}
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
        {roles.length <= MAX_SEGMENTS ? (
          <View style={styles.field}>
            <Text style={styles.label}>Roll</Text>
            <Segmented
              accessibilityLabel="Roll"
              options={roleOptions}
              value={values.role}
              onChange={(role) => update({ role })}
            />
          </View>
        ) : (
          <SelectField
            label="Roll"
            value={values.role}
            options={roleOptions}
            onChange={(role) => update({ role })}
          />
        )}
        {isPlayer ? (
          <>
            <SelectField
              label="Lag"
              value={values.teamId}
              options={teams.map((t) => ({ label: t.name, value: t.id }))}
              onChange={(teamId) => update({ teamId })}
            />
            <Field
              label="Tröjnummer (valfritt)"
              invalid={isShirtTaken(error)}
              value={values.shirt}
              onChangeText={(shirt) => update({ shirt })}
              keyboardType="number-pad"
            />
          </>
        ) : null}
      </View>

      {isPlayer ? (
        <>
          <SectionLabel title="Förälder (valfri)" />
          <ParentPicker
            parents={parents}
            value={values.parent}
            onChange={(parent) => update({ parent })}
          />
        </>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  fields: { padding: spacing.page, gap: spacing.md },
  // Same look as the label inside Field.
  field: { gap: spacing.xs },
  label: { ...type.meta, color: colors.text },
});
