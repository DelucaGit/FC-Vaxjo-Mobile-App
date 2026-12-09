import { HomeAway, MatchResult, MatchStatus } from './matches';
import type { TrainingType } from './trainingTypes';
import { queryString, requestJson, type ActivityWhen } from './request';

export type MyChild = {
  id: number;
  name: string;
  teamId: number | null;
  teamName: string | null;
};

export type MyTraining = {
  id: number;
  teamId: number;
  teamName: string;
  startsAt: string;
  endsAt: string;
  type: TrainingType;
  venue?: string | null;
  playerUserId: number;
  playerName: string;
  /** The player's own attendance mark. */
  status: 'PRESENT' | 'ABSENT' | 'EXCUSED' | null;
  /** SCHEDULED or CANCELLED. */
  trainingStatus?: 'SCHEDULED' | 'CANCELLED';
  cancelReason?: string | null;
  attendanceLockedAt?: string | null;
};

/** MyMatchResponse: the team's matches. No attendance row for the player. */
export type MyMatch = {
  id: number;
  teamId: number;
  teamName: string;
  opponent: string;
  kickoffAt: string;
  /** End time (issue #219). null or missing when the match has none. */
  endsAt?: string | null;
  venue: string;
  homeAway: HomeAway;
  result: MatchResult | null;
  /** SCHEDULED or CANCELLED. For matches the field is plain `status` (trainings use trainingStatus). */
  status?: MatchStatus;
  cancelReason?: string | null;
  attendanceLockedAt: string | null;
};

export function listMyChildren(): Promise<MyChild[]> {
  return requestJson('/my/children');
}

/** PLAYER leaves childId out. PARENT must pass the child's id. Without `when` you get everything. */
export function listMyTrainings(childId?: number, when?: ActivityWhen): Promise<MyTraining[]> {
  return requestJson(`/my/trainings${queryString({ childId, when })}`);
}

export function getMyTraining(id: number, childId?: number): Promise<MyTraining> {
  return requestJson(`/my/trainings/${id}${queryString({ childId })}`);
}

export function getMyMatch(id: number, childId?: number): Promise<MyMatch> {
  return requestJson(`/my/matches/${id}${queryString({ childId })}`);
}

export type MyCoach = {
  id: number;
  name: string | null;
  email: string | null;
  mobilePhoneNumber: string | null;
};

export function listMyCoaches(childId?: number): Promise<MyCoach[]> {
  return requestJson(`/my/coaches${queryString({ childId })}`);
}

/** PLAYER leaves childId out. PARENT must pass the child's id. Without `when` you get everything. */
export function listMyMatches(childId?: number, when?: ActivityWhen): Promise<MyMatch[]> {
  return requestJson(`/my/matches${queryString({ childId, when })}`);
}
