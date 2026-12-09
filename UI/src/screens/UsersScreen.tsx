import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import {
  Button,
  Empty,
  Field,
  List,
  Row,
  RowMeta,
  RowTitle,
  Screen,
  SkeletonList,
} from '../components/ui';
import { useScreenData } from '../hooks/useScreenData';
import { roleAndTeam } from '../lib/users/userHelpers';
import { listUsers } from '../api/users';
import type { AppStackParamList } from '../navigation/types';
import { colors, spacing } from '../theme';

type Props = NativeStackScreenProps<AppStackParamList, 'Users'>;

/** A module-level function, so useScreenData gets the same load on every render. */
function loadUsers() {
  return listUsers();
}

/** "Användare" (spec section 7): Ordförande, Admin. The search filters the loaded list. */
export default function UsersScreen({ navigation }: Props) {
  const [query, setQuery] = useState('');

  // Reloads each time the tab comes back into view, so a changed role shows up.
  const { data: users, error, refresh } = useScreenData(loadUsers);

  const needle = query.trim().toLowerCase();
  const shown = (users ?? []).filter((u) => u.name.toLowerCase().includes(needle));

  return (
    <Screen
      title="Användare"
      refresh={refresh}
      bottom={<Button title="Ny användare" onPress={() => navigation.navigate('NewUser')} block />}
    >
      <View style={styles.form}>
        <Field
          label="Sök"
          value={query}
          onChangeText={setQuery}
          autoCorrect={false}
          returnKeyType="search"
        />
        {error ? <Text style={styles.error}>{error}</Text> : null}
      </View>

      {users === null && !error ? <SkeletonList /> : null}
      {users && shown.length === 0 ? <Empty text="Inga träffar" /> : null}
      {shown.length > 0 ? (
        <List>
          {shown.map((user) => (
            <Row key={user.id} onPress={() => navigation.navigate('UserDetail', { userId: user.id })}>
              <RowTitle>{user.name}</RowTitle>
              <RowMeta>{roleAndTeam(user)}</RowMeta>
            </Row>
          ))}
        </List>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  form: { gap: spacing.md, padding: spacing.page },
  error: { color: colors.warning },
});
