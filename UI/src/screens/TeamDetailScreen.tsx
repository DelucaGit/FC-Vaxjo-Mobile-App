import { useCallback, useState } from 'react';
import type { NativeStackScreenProps } from '@react-navigation/native-stack';
import { getTeam, removeTeamCoach } from '../api/teams';
import type { ClubUser } from '../api/users';
import { Button, Confirm, ErrorText, Screen, SkeletonList, useToast } from '../components/ui';
import { errorMessage } from '../lib/errorMessage';
import { useRefresh } from '../hooks/useRefresh';
import { useScreenDataOnMount } from '../hooks/useScreenData';
import { TeamRoster } from '../components/teams/TeamRoster';
import { useTeamRoster } from '../hooks/useTeamRoster';
import type { AppStackParamList } from '../navigation/types';

type Props = NativeStackScreenProps<AppStackParamList, 'TeamDetail'>;

export default function TeamDetailScreen({ navigation, route }: Props) {
  const toast = useToast();
  const { teamId } = route.params;
  const [actionError, setActionError] = useState<string | null>(null);
  const [coachToRemove, setCoachToRemove] = useState<ClubUser | null>(null);
  const loadTeam = useCallback(() => getTeam(teamId), [teamId]);
  const team = useScreenDataOnMount(loadTeam);
  const roster = useTeamRoster(teamId);

  const { reload: reloadTeam } = team;
  const { reload: reloadRoster } = roster;
  const loadAll = useCallback(async () => {
    setActionError(null);
    await Promise.all([reloadTeam(), reloadRoster()]);
  }, [reloadTeam, reloadRoster]);
  const refresh = useRefresh(loadAll);

  async function removeCoach() {
    const coach = coachToRemove;
    setCoachToRemove(null);
    if (!coach) {
      return;
    }
    try {
      await removeTeamCoach(teamId, coach.id);
      setActionError(null);
      toast.show('Tränaren är borttagen');
      await roster.reload();
    } catch (e) {
      setActionError(errorMessage(e));
    }
  }

  return (
    <Screen
      title={team.data?.name ?? 'Lag'}
      onBack={() => navigation.goBack()}
      refresh={refresh}
      bottom={
        <Button
          title="Ny spelare"
          block
          onPress={() => navigation.navigate('NewPlayer', { teamId })}
        />
      }
    >
      <ErrorText message={actionError ?? team.error ?? roster.error} />
      {!roster.error && !roster.loaded ? <SkeletonList /> : null}
      {!roster.error && roster.loaded ? (
        <TeamRoster
          coaches={roster.coaches}
          players={roster.players}
          onPlayerPress={(player) => navigation.navigate('PlayerView', { userId: player.id })}
          onAddCoach={() => navigation.navigate('AddCoach', { teamId })}
          onRemoveCoach={setCoachToRemove}
        />
      ) : null}
      <Confirm
        visible={coachToRemove != null}
        title={`Ta bort ${coachToRemove?.name ?? ''} från laget?`}
        confirmLabel="Ta bort"
        onConfirm={() => void removeCoach()}
        onCancel={() => setCoachToRemove(null)}
      />
    </Screen>
  );
}
