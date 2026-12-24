import { useCallback, useState } from 'react';
import { StyleSheet, View } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { addTeamCoach, listTeamCoaches } from '../api/teams';
import { listUsers, type ClubUser } from '../api/users';
import {
  Empty,
  ErrorText,
  Field,
  List,
  Row,
  RowMeta,
  RowTitle,
  Screen,
  SkeletonList,
  useToast,
} from '../components/ui';
import { errorMessage } from '../lib/errorMessage';
import { useScreenDataOnMount } from '../hooks/useScreenData';
import type { AppStackParamList } from '../navigation/types';
import { spacing } from '../theme';

type Props = NativeStackScreenProps<AppStackParamList, 'AddCoach'>;

function availableCoaches(users: readonly ClubUser[], inTeam: readonly ClubUser[]): ClubUser[] {
  const taken = new Set(inTeam.map((coach) => coach.id));
  return users.filter((user) => user.roleName === 'COACH' && user.active && !taken.has(user.id));
}

export default function AddCoachScreen({ navigation, route }: Props) {
  const toast = useToast();
  const { teamId } = route.params;
  const [query, setQuery] = useState('');
  const [addError, setAddError] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);

  const load = useCallback(async () => {
    const [users, inTeam] = await Promise.all([listUsers(), listTeamCoaches(teamId)]);
    return availableCoaches(users, inTeam);
  }, [teamId]);
  const { data: coaches, error: loadError } = useScreenDataOnMount(load);
  const error = addError ?? loadError;

  async function add(coach: ClubUser) {
    if (adding) {
      return;
    }
    setAdding(true);
    try {
      await addTeamCoach(teamId, coach.id);
      toast.show('Tränaren är tillagd');
      navigation.goBack();
    } catch (e) {
      setAddError(errorMessage(e));
      setAdding(false);
    }
  }

  const needle = query.trim().toLowerCase();
  const shown = (coaches ?? []).filter((coach) => coach.name.toLowerCase().includes(needle));

  return (
    <Screen title="Lägg till tränare" onBack={() => navigation.goBack()}>
      <View style={styles.search}>
        <Field label="Sök" value={query} onChangeText={setQuery} autoCorrect={false} />
      </View>
      <ErrorText message={error} />
      {coaches === null && !error ? <SkeletonList /> : null}
      {coaches && shown.length === 0 ? <Empty text="Inga tränare att lägga till" /> : null}
      {shown.length > 0 ? (
        <List>
          {shown.map((coach) => (
            <Row key={coach.id} onPress={() => void add(coach)}>
              <RowTitle>{coach.name}</RowTitle>
              {coach.email ? <RowMeta>{coach.email}</RowMeta> : null}
            </Row>
          ))}
        </List>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  search: { padding: spacing.page },
});
