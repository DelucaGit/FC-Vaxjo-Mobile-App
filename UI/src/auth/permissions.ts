import { ClubRoleName } from './roles';

/**
 * Who may do what, as pure functions (design spec section 6).
 * The API still decides. These rules only hide buttons the API would refuse,
 * so the user never taps something that ends in a 403.
 *
 * Role names are the API's: ADMIN, CHAIRMAN, COACH, PLAYER, PARENT.
 */

/** The logged-in person, plus the teams they are linked to. */
export type Viewer = {
  userId: number;
  role: ClubRoleName;
  /**
   * COACH: teams they train (GET /my/teams).
   * PLAYER: their own team. PARENT: their children's teams (GET /my/children).
   * ADMIN and CHAIRMAN: not needed, they see every team.
   */
  teamIds: readonly number[];
};

/** The person a screen is about. Fields match ClubUser from the API. */
export type TargetUser = {
  id: number;
  roleName: string;
  teamId: number | null;
  /** Null for a player added without an email. That player has no login (#306). */
  email: string | null;
};

const ALL_ROLES: readonly ClubRoleName[] = ['ADMIN', 'CHAIRMAN', 'COACH', 'PLAYER', 'PARENT'];
const CHAIRMAN_ROLES: readonly ClubRoleName[] = ['PLAYER', 'PARENT', 'COACH'];
const COACH_ROLES: readonly ClubRoleName[] = ['PLAYER'];
const NO_ROLES: readonly ClubRoleName[] = [];

/** ADMIN and CHAIRMAN look after the whole club, not one team. */
export function isClubWide(role: string | null | undefined): boolean {
  return role === 'ADMIN' || role === 'CHAIRMAN';
}

/**
 * Change a training or match (e.g. "Ändra match"): ADMIN, CHAIRMAN or COACH.
 * A COACH only reaches activities of their own teams: the API answers 403 when
 * they open another team's activity, so the role is enough here.
 */
export function canManageActivities(role: string | null | undefined): boolean {
  return isClubWide(role) || role === 'COACH';
}

/**
 * A training or match start that has already passed (issue #115).
 * Only ADMIN, so old history can be fixed. Same rule as the API.
 */
export function canSetPastActivityTime(role: string | null | undefined): boolean {
  return role === 'ADMIN';
}

/**
 * Roles this role may create (issue #252). Same rule as the API (`RolePolicy.create`),
 * pinned by `docs/testing/role-rules.csv`:
 * ADMIN every role, CHAIRMAN Spelare, Förälder and Tränare, COACH only Spelare.
 * A coach makes the player on "Ny spelare" (with a new Förälder in the same call)
 * and never reaches "Ny användare", so the list there is ADMIN's or CHAIRMAN's.
 * The role picker on a user's page also uses this list, and only ADMIN sees it.
 */
export function assignableRoles(role: string | null | undefined): readonly ClubRoleName[] {
  if (role === 'ADMIN') {
    return ALL_ROLES;
  }
  if (role === 'CHAIRMAN') {
    return CHAIRMAN_ROLES;
  }
  if (role === 'COACH') {
    return COACH_ROLES;
  }
  return NO_ROLES;
}

/**
 * Without an email a person can never log in. The API then refuses a role change
 * and a password reset (#310), so the app hides those buttons.
 */
function hasEmail(target: TargetUser): boolean {
  return target.email != null && target.email.trim() !== '';
}

/**
 * Only ADMIN, never on their own account, and only on a user with an email.
 * The API would let admin change their own role, but the app hides it so admin
 * cannot lock themselves out.
 */
export function canChangeRole(viewer: Viewer, target: TargetUser): boolean {
  return viewer.role === 'ADMIN' && viewer.userId !== target.id && hasEmail(target);
}

/** "Gör till tränare": ADMIN or CHAIRMAN, and only on a player with an email. */
export function canMakeCoach(viewer: Viewer, target: TargetUser): boolean {
  return isClubWide(viewer.role) && target.roleName === 'PLAYER' && hasEmail(target);
}

/**
 * Only players can be edited or removed (the API has no call for anyone else).
 * Staff only: a PLAYER or PARENT can see a team but may not edit it.
 * A COACH only on the teams they train.
 */
export function canEditOrDeleteUser(viewer: Viewer, target: TargetUser): boolean {
  if (target.roleName !== 'PLAYER' || target.teamId == null) {
    return false;
  }
  if (isClubWide(viewer.role)) {
    return true;
  }
  return viewer.role === 'COACH' && viewer.teamIds.includes(target.teamId);
}

/**
 * "Återställ lösenord" (#131). Same rule as the API (#128):
 * ADMIN on everyone except themselves. CHAIRMAN on everyone except themselves,
 * ADMIN and CHAIRMAN. Everyone else never. Nobody on a user without an email (#310).
 */
export function canResetPassword(viewer: Viewer, target: TargetUser): boolean {
  if (viewer.userId === target.id || !hasEmail(target)) {
    return false;
  }
  if (viewer.role === 'ADMIN') {
    return true;
  }
  return viewer.role === 'CHAIRMAN' && !isClubWide(target.roleName);
}
