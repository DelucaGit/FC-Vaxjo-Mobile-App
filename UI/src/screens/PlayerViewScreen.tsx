import { useCallback } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { listMyTeams } from '../api/teams';
import { getUser } from '../api/users';
import { useAuth } from '../auth/AuthContext';
import { canEditOrDeleteUser } from '../auth/permissions';
import {
  Button,
  InfoRow,
  List,
  MailLink,
  Screen,
  SectionLabel,
  SkeletonList,
  TelLink,
} from '../components/ui';
import { useScreenData } from '../hooks/useScreenData';
import { viewerFromSession } from '../lib/users/userHelpers';
import type { AppStackParamList } from '../navigation/types';
import { colors, spacing } from '../theme';

type Props = NativeStackScreenProps<AppStackParamList, 'PlayerView'>;

/**
 * A player's details, read only (issue #117). Tapping a player lands here first,
 * so nothing is changed by mistake. "Redigera" opens Spelarprofil, the edit form.
 */
export default function PlayerViewScreen({ navigation, route }: Props) {
  const { userId } = route.params;
  const session = useAuth().session;

  const isCoach = session?.roleName === 'COACH';

  const load = useCallback(async () => {
    // If this fails the coach just sees no "Redigera"; the details still show.
    const myTeams = isCoach ? listMyTeams().catch(() => []) : Promise.resolve([]);
    const [user, teams] = await Promise.all([getUser(userId), myTeams]);
    // Teams the logged-in coach trains. Only fetched for a COACH.
    return { player: user, myTeamIds: teams.map((team) => team.id) };
  }, [userId, isCoach]);

  // Reloads when coming back from Spelarprofil, where the player may have been edited.
  const { data, error } = useScreenData(load);
  const player = data?.player ?? null;
  const myTeamIds = data?.myTeamIds ?? [];

  const viewer = viewerFromSession(session);
  const canEdit =
    viewer != null &&
    player != null &&
    canEditOrDeleteUser({ ...viewer, teamIds: myTeamIds }, player);

  const goBack = () => navigation.goBack();

  if (!player) {
    return (
      <Screen title="Spelare" onBack={goBack}>
        {error ? (
          <Text style={[styles.error, styles.pad]}>{error}</Text>
        ) : (
          <View style={styles.info}>
            <SkeletonList rows={5} />
          </View>
        )}
      </Screen>
    );
  }

  return (
    <Screen
      title={player.name}
      onBack={goBack}
      right={
        canEdit ? (
          <Button
            title="Redigera"
            variant="link"
            onPress={() => navigation.navigate('PlayerProfile', { userId: player.id })}
          />
        ) : undefined
      }
    >
      <View style={styles.info}>
        <List>
          <InfoRow label="Namn" value={player.name} />
          <InfoRow label="Lag" value={player.teamName ?? '–'} />
          <InfoRow
            label="Tröjnummer"
            value={player.playerNumber == null ? '–' : String(player.playerNumber)}
          />
          <InfoRow
            label="Telefon"
            value={player.mobilePhoneNumber ? <TelLink phone={player.mobilePhoneNumber} /> : '–'}
          />
          <InfoRow
            label="E-post"
            value={player.email ? <MailLink email={player.email} /> : 'Ingen e-post'}
          />
        </List>
      </View>

      {player.parentId != null ? (
        <>
          <SectionLabel title="Förälder" />
          <List>
            <InfoRow label="Namn" value={player.parentName ?? '–'} />
            <InfoRow
              label="Telefon"
              value={
                player.parentMobilePhoneNumber ? (
                  <TelLink phone={player.parentMobilePhoneNumber} />
                ) : (
                  '–'
                )
              }
            />
          </List>
        </>
      ) : null}

      {error ? <Text style={[styles.error, styles.pad]}>{error}</Text> : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  info: { paddingTop: spacing.lg, paddingBottom: spacing.lg },
  pad: { padding: spacing.page },
  error: { color: colors.warning },
});
