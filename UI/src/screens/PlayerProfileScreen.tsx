import { useCallback, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import type { Team } from '../api/teams';
import { deletePlayer, getUser, updatePlayer, type ClubUser } from '../api/users';
import { useAuth } from '../auth/AuthContext';
import {
  Button,
  Confirm,
  Field,
  Screen,
  SectionLabel,
  SelectField,
  SkeletonList,
  useToast,
} from '../components/ui';
import { useScreenDataOnMount } from '../hooks/useScreenData';
import { isShirtTaken, parseShirtNumber } from '../lib/players/errors';
import { loadVisibleTeams } from '../lib/players/teams';
import type { AppStackParamList } from '../navigation/types';
import { colors, spacing, type } from '../theme';

type Props = NativeStackScreenProps<AppStackParamList, 'PlayerProfile'>;

type PlayerValues = {
  name: string;
  email: string;
  phone: string;
  shirt: string;
  teamId: number | null;
  parentName: string;
  parentPhone: string;
  parentEmail: string;
};

function valuesFrom(player: ClubUser): PlayerValues {
  return {
    name: player.name,
    email: player.email ?? '',
    phone: player.mobilePhoneNumber ?? '',
    shirt: player.playerNumber == null ? '' : String(player.playerNumber),
    teamId: player.teamId,
    parentName: player.parentName ?? '',
    parentPhone: player.parentMobilePhoneNumber ?? '',
    parentEmail: player.parentEmail ?? '',
  };
}

export default function PlayerProfileScreen({ navigation, route }: Props) {
  const { userId } = route.params;
  const role = useAuth().session?.roleName;

  const load = useCallback(async () => {
    const [player, teams] = await Promise.all([getUser(userId), loadVisibleTeams(role)]);
    return { player, teams };
  }, [userId, role]);
  const { data, error } = useScreenDataOnMount(load);

  if (data) {
    return <PlayerProfileForm player={data.player} teams={data.teams} navigation={navigation} />;
  }

  return (
    <Screen
      title="Spelare"
      onBack={() => navigation.goBack()}
      bottom={<Button title="Spara" block disabled />}
    >
      {error ? <Text style={styles.error}>{error}</Text> : <SkeletonList rows={5} />}
    </Screen>
  );
}

type FormProps = {
  player: ClubUser;
  teams: Team[];
  navigation: Props['navigation'];
};

function PlayerProfileForm({ player, teams, navigation }: FormProps) {
  const toast = useToast();
  const userId = player.id;

  const [values, setValues] = useState(() => valuesFrom(player));
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);

  function update(change: Partial<PlayerValues>) {
    setValues((current) => ({ ...current, ...change }));
  }

  const { name, email, phone, shirt, teamId, parentName, parentPhone, parentEmail } = values;
  const hasEmail = player.email != null;
  const hasParent = player.parentId != null;
  const shirtNumber = parseShirtNumber(shirt);
  const emailOk = !hasEmail || email.trim() !== '';
  const valid = name.trim() !== '' && emailOk && teamId != null && shirtNumber !== undefined;

  async function save() {
    if (!valid || teamId == null) return;
    setBusy(true);
    setError(null);
    try {
      await updatePlayer(userId, {
        name: name.trim(),
        email: hasEmail ? email.trim() : null,
        mobilePhoneNumber: phone.trim() || null,
        playerNumber: shirtNumber ?? null,
        teamId,
        ...(hasParent
          ? {
              parentName: parentName.trim() || null,
              parentEmail: parentEmail.trim() || null,
              parentMobilePhoneNumber: parentPhone.trim(),
            }
          : {}),
      });
      toast.show('Spelaren är sparad');
      navigation.goBack();
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
      setBusy(false);
    }
  }

  async function remove() {
    setConfirmDelete(false);
    setBusy(true);
    setError(null);
    try {
      await deletePlayer(userId);
      toast.show('Spelaren är borttagen');
      navigation.goBack();
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
      setBusy(false);
    }
  }

  return (
    <Screen
      title="Spelare"
      onBack={() => navigation.goBack()}
      bottomError={error}
      bottom={<Button title="Spara" block disabled={!valid || busy} onPress={save} />}
    >
      <View style={styles.fields}>
        <Field label="Namn" value={name} onChangeText={(name) => update({ name })} />
        {hasEmail ? (
          <Field
            label="E-post"
            value={email}
            onChangeText={(email) => update({ email })}
            keyboardType="email-address"
            autoCapitalize="none"
          />
        ) : null}
        <Field
          label="Telefon"
          value={phone}
          onChangeText={(phone) => update({ phone })}
          keyboardType="phone-pad"
        />
        <Field
          label="Tröjnummer (valfritt)"
          invalid={isShirtTaken(error)}
          value={shirt}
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

      {hasParent ? (
        <>
          <SectionLabel title="Förälder" />
          <View style={styles.fields}>
            <Field
              label="Namn"
              accessibilityLabel="Förälderns namn"
              value={parentName}
              onChangeText={(parentName) => update({ parentName })}
            />
            <Field
              label="Telefon"
              accessibilityLabel="Förälderns telefon"
              value={parentPhone}
              onChangeText={(parentPhone) => update({ parentPhone })}
              keyboardType="phone-pad"
            />
            <Field
              label="E-post"
              accessibilityLabel="Förälderns e-post"
              value={parentEmail}
              onChangeText={(parentEmail) => update({ parentEmail })}
              keyboardType="email-address"
              autoCapitalize="none"
            />
          </View>
        </>
      ) : null}

      <View style={styles.fields}>
        <Button
          title="Ta bort spelare"
          variant="danger"
          block
          disabled={busy}
          onPress={() => setConfirmDelete(true)}
        />
      </View>

      <Confirm
        visible={confirmDelete}
        title="Ta bort spelare?"
        message="Spelaren blir inaktiv. Gammal närvaro sparas."
        confirmLabel="Ta bort"
        onConfirm={remove}
        onCancel={() => setConfirmDelete(false)}
      />
    </Screen>
  );
}

const styles = StyleSheet.create({
  fields: { padding: spacing.page, gap: spacing.md },
  error: { ...type.body, color: colors.warning, paddingHorizontal: spacing.page },
});
