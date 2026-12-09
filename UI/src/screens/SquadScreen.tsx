import { useCallback, useState } from 'react';
import { StyleSheet, View } from 'react-native';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { listMyTeams, type Team } from '../api/teams';
import {
  Button,
  Empty,
  ErrorText,
  Screen,
  SectionLabel,
  Segmented,
  SkeletonList,
} from '../components/ui';
import { useRefresh } from '../hooks/useRefresh';
import { useScreenDataOnMount } from '../hooks/useScreenData';
import { TeamRoster } from '../components/teams/TeamRoster';
import { useTeamRoster } from '../hooks/useTeamRoster';
import type { AppStackParamList } from '../navigation/types';
import { spacing } from '../theme';

type Props = NativeStackScreenProps<AppStackParamList, 'Squad'>;

function keptTeamId(teams: Team[] | null, chosenTeamId: number | null): number | null {
  if (teams === null) {
    return null;
  }
  return teams.some((team) => team.id === chosenTeamId) ? chosenTeamId : (teams[0]?.id ?? null);
}

export default function SquadScreen({ navigation }: Props) {
  const teamsData = useScreenDataOnMount(listMyTeams);
  const { data: teams, error: teamsError, reload: reloadTeams } = teamsData;
  const [chosenTeamId, setChosenTeamId] = useState<number | null>(null);
  const teamId = keptTeamId(teams, chosenTeamId);
  const roster = useTeamRoster(teamId);

  const { reload: reloadRoster } = roster;
  const loadAll = useCallback(
    () => Promise.all([reloadTeams(), reloadRoster()]),
    [reloadTeams, reloadRoster],
  );
  const refresh = useRefresh(loadAll);

  return (
    <Screen
      title="Laget"
      refresh={refresh}
      bottom={
        teamId != null ? (
          <Button
            title="Ny spelare"
            block
            onPress={() => navigation.navigate('NewPlayer', { teamId })}
          />
        ) : undefined
      }
    >
      <ErrorText message={teamsError ?? roster.error} />
      {teams && teams.length === 0 ? <Empty text="Inga lag" /> : null}
      {teams && teams.length > 1 ? (
        <View style={styles.picker}>
          <Segmented
            accessibilityLabel="Välj lag"
            options={teams.map((team) => ({ label: team.name, value: team.id }))}
            value={teamId}
            onChange={setChosenTeamId}
          />
        </View>
      ) : null}
      {teams && teams.length === 1 ? <SectionLabel title={teams[0].name} /> : null}
      {!teamsError && !roster.error && (teams === null || (teamId != null && !roster.loaded)) ? (
        <SkeletonList />
      ) : null}
      {teamId != null && roster.loaded && !roster.error ? (
        <TeamRoster
          coaches={roster.coaches}
          players={roster.players}
          onPlayerPress={(player) => navigation.navigate('PlayerView', { userId: player.id })}
        />
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  picker: { paddingHorizontal: spacing.page, paddingTop: spacing.page },
});
