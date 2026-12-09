import { requestJson, requestVoid, withJson } from './request';
import { ClubUser } from './users';

export type Team = {
  id: number;
  name: string;
};

export function listTeams(): Promise<Team[]> {
  return requestJson('/teams');
}

export function listMyTeams(): Promise<Team[]> {
  return requestJson('/my/teams');
}

export function getTeam(id: number): Promise<Team> {
  return requestJson(`/teams/${id}`);
}

export function createTeam(name: string): Promise<Team> {
  return requestJson('/teams', withJson('POST', { name }));
}

export function listTeamCoaches(teamId: number): Promise<ClubUser[]> {
  return requestJson(`/teams/${teamId}/coaches`);
}

export function listTeamPlayers(teamId: number): Promise<ClubUser[]> {
  return requestJson(`/teams/${teamId}/players`);
}

export function addTeamCoach(teamId: number, userId: number): Promise<ClubUser> {
  return requestJson(`/teams/${teamId}/coaches`, withJson('POST', { userId }));
}

export function removeTeamCoach(teamId: number, userId: number): Promise<void> {
  return requestVoid(`/teams/${teamId}/coaches/${userId}`, { method: 'DELETE' });
}
