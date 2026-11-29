/**
 * Club roles, same order of power as the API (`ClubRole`, ADR 0006).
 *
 * The number is the rank, not a database id.
 * PLAYER and PARENT share a rank because they are equal.
 *
 * ADMIN (4) > CHAIRMAN (3) > COACH (2) > PLAYER (1) = PARENT (1).
 *
 * This file is the role vocabulary only. Who may do what (also which roles
 * a role may assign) lives in one place: `permissions.ts` (issue #252).
 */
export const CLUB_ROLES = ['ADMIN', 'CHAIRMAN', 'COACH', 'PLAYER', 'PARENT'] as const;

export type ClubRoleName = (typeof CLUB_ROLES)[number];

const RANK: Record<ClubRoleName, number> = {
  ADMIN: 4,
  CHAIRMAN: 3,
  COACH: 2,
  PLAYER: 1,
  PARENT: 1,
};

export function isClubRole(roleName: string | null | undefined): roleName is ClubRoleName {
  return roleName != null && (CLUB_ROLES as readonly string[]).includes(roleName);
}

/** Unknown or missing roles rank below everyone, so they get no staff access. */
export function rankOf(roleName: string | null | undefined): number {
  if (!isClubRole(roleName)) {
    return 0;
  }
  return RANK[roleName];
}

/** True when this role is the same rank or higher. Equal roles do not outrank each other. */
export function isAtLeast(
  roleName: string | null | undefined,
  minimum: ClubRoleName,
): boolean {
  return rankOf(roleName) >= RANK[minimum];
}

/**
 * Screens a coach already has: attendance, create user, edit a roster.
 * Chairman is above coach, so the same checks include CHAIRMAN.
 */
export function isStaff(roleName: string | null | undefined): boolean {
  return isAtLeast(roleName, 'COACH');
}

/** Player and parent stay equal. Chairman is staff, not a member. */
export function isMember(roleName: string | null | undefined): boolean {
  return roleName === 'PLAYER' || roleName === 'PARENT';
}

/** Swedish label for the role badge. Unknown values stay as the API sent them. */
export function roleLabel(roleName: string | null | undefined): string {
  switch (roleName) {
    case 'ADMIN':
      return 'Admin';
    case 'CHAIRMAN':
      return 'Ordförande';
    case 'COACH':
      return 'Tränare';
    case 'PLAYER':
      return 'Spelare';
    case 'PARENT':
      return 'Förälder';
    default:
      return roleName ?? '';
  }
}
