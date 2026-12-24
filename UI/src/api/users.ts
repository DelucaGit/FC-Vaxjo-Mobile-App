import { requestJson, requestVoid, withJson } from './request';
import { ClubRoleName } from '../auth/roles';

export type ClubUser = {
  id: number;
  name: string;
  /** null for a player without a login. Every other role has an email. */
  email: string | null;
  roleName: string;
  playerNumber: number | null;
  mobilePhoneNumber: string | null;
  parentId: number | null;
  parentName: string | null;
  parentEmail: string | null;
  parentMobilePhoneNumber: string | null;
  teamId: number | null;
  teamName: string | null;
  active: boolean;
  /** Only ADMIN, CHAIRMAN and a COACH of the team see these. Others get null. */
  memberSince?: string | null;
  memberUntil?: string | null;
  temporaryPassword?: string | null;
  parentTemporaryPassword?: string | null;
};

export type NewParentInput = {
  name: string;
  email: string;
  mobilePhoneNumber: string;
};

export type CreateUserInput = {
  name: string;
  /** null only for a PLAYER, who then gets no password and cannot log in. */
  email: string | null;
  roleName: string;
  playerNumber?: number | null;
  mobilePhoneNumber?: string | null;
  parentId?: number | null;
  newParent?: NewParentInput | null;
  teamId?: number | null;
};

export type UpdatePlayerInput = {
  name: string;
  /** null only for a player who has no email. The server refuses to add one. */
  email: string | null;
  mobilePhoneNumber?: string | null;
  playerNumber?: number | null;
  teamId: number;
  parentId?: number | null;
  parentName?: string | null;
  parentEmail?: string | null;
  parentMobilePhoneNumber?: string | null;
};

export function createUser(input: CreateUserInput): Promise<ClubUser> {
  return requestJson('/users', withJson('POST', input));
}

export function updatePlayer(id: number, input: UpdatePlayerInput): Promise<ClubUser> {
  return requestJson(`/users/${id}/player`, withJson('PUT', input));
}

export function deletePlayer(id: number): Promise<void> {
  return requestVoid(`/users/${id}`, { method: 'DELETE' });
}

export function getUser(id: number): Promise<ClubUser> {
  return requestJson(`/users/${id}`);
}

/**
 * One search field. The server rejects a body that has more than one of these.
 * Shirt search uses playerNumber. The old query key was number.
 */
export type UserSearch =
  | { name: string }
  | { playerNumber: number }
  | { phone: string };

function postUserSearch<T>(body: UserSearch): Promise<T> {
  return requestJson('/users/search', withJson('POST', body));
}

export function searchByName(name: string): Promise<ClubUser[]> {
  return postUserSearch({ name });
}

export function searchByShirtNumber(number: number): Promise<ClubUser> {
  return postUserSearch({ playerNumber: number });
}

export function searchByPhone(phone: string): Promise<ClubUser> {
  return postUserSearch({ phone });
}

/** Every user in the club. ADMIN and CHAIRMAN only. */
export function listUsers(): Promise<ClubUser[]> {
  return requestJson('/users');
}

/**
 * One function for all three searches. Name gives a list; shirt number and
 * phone give one user (a miss is 404). The result is always a list here,
 * so a screen does not need to care which kind of search it ran.
 */
export async function searchUsers(search: UserSearch): Promise<ClubUser[]> {
  if ('name' in search) {
    return searchByName(search.name);
  }
  if ('playerNumber' in search) {
    return [await searchByShirtNumber(search.playerNumber)];
  }
  return [await searchByPhone(search.phone)];
}

export type ChangeRoleResult = {
  id: number;
  roleName: ClubRoleName;
};

/**
 * ADMIN may set any role. CHAIRMAN may only turn a PLAYER into a COACH
 * ("Gör till tränare"). PLAYER -> COACH clears team, shirt number and parent.
 */
export function changeUserRole(id: number, roleName: ClubRoleName): Promise<ChangeRoleResult> {
  return requestJson(`/users/${id}/role`, withJson('PUT', { roleName }));
}

export type PasswordResetResult = {
  id: number;
  /** Shown once. The user must change it at the next login. */
  temporaryPassword: string;
};

/**
 * "Återställ lösenord" (#128). ADMIN on anyone but themselves; CHAIRMAN not on
 * ADMIN or CHAIRMAN. An inactive account is 404 "Användaren hittades inte.".
 */
export function resetPassword(id: number): Promise<PasswordResetResult> {
  return requestJson(`/users/${id}/password-reset`, withJson('POST'));
}
