/**
 * Club roles, same order of power as the API (`ClubRole`, ADR 0006).
 *
 * This file is the role vocabulary only. Who may do what (also which roles
 * a role may assign) lives in one place: `permissions.ts` (issue #252).
 */
export const CLUB_ROLES = ['ADMIN', 'CHAIRMAN', 'COACH', 'PLAYER', 'PARENT'] as const;

export type ClubRoleName = (typeof CLUB_ROLES)[number];

export function isClubRole(roleName: string | null | undefined): roleName is ClubRoleName {
  return roleName != null && (CLUB_ROLES as readonly string[]).includes(roleName);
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
