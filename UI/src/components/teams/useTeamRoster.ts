import { useMemo } from 'react';
import { listTeamCoaches, listTeamPlayers } from '../../api/teams';
import type { ClubUser } from '../../api/users';
import { useScreenData } from '../ui/useScreenData';

const NONE: ClubUser[] = [];

export type TeamRosterState = {
  coaches: ClubUser[];
  players: ClubUser[];
  /**
   * True once this team's coaches and players have arrived. Stays true during a
   * pull-to-refresh, so the list stays on screen; false again for a new team.
   */
  loaded: boolean;
  error: string | null;
  reload: () => Promise<void>;
};

/**
 * Loads the coaches and players of one team, and again each time the screen
 * comes back into view (e.g. after Lägg till tränare or Ny spelare).
 * teamId null means no team is chosen yet, so nothing is loaded.
 */
export function useTeamRoster(teamId: number | null): TeamRosterState {
  const load = useMemo(() => {
    if (teamId == null) {
      return null;
    }
    return async () => {
      const [coaches, players] = await Promise.all([
        listTeamCoaches(teamId),
        listTeamPlayers(teamId),
      ]);
      // Which team the lists belong to. Another team means "not loaded yet".
      return { teamId, coaches, players };
    };
  }, [teamId]);

  const { data, error, reload } = useScreenData(load);

  const loaded = teamId != null && data?.teamId === teamId;
  return {
    coaches: data?.coaches ?? NONE,
    players: data?.players ?? NONE,
    loaded,
    error,
    reload,
  };
}
