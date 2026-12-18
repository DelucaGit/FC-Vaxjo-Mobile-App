package se.fcvaxjo.api.model;


/**
 * Who may hand out which club role (issue #252, ADR 0006).
 *
 * Pure rules keyed by {@link ClubRole}, with no Spring and no database.
 * The service asks, then picks the error to throw from the answer.
 * Team scope (a coach's own Lag) is not decided here, see CallerAccess.
 *
 * The app has the same table in {@code UI/src/auth/permissions.ts}.
 * Both sides are tested against {@code docs/testing/role-rules.csv}.
 *
 * A null role means a name the API does not know.
 */
public final class RolePolicy {

    /** The answer. Every value except ALLOWED is a reason to refuse. */
    public enum Verdict {
        ALLOWED,
        /** This caller role may not do this at all. */
        DENIED,
        /** Only an admin may change their own role. Nobody resets their own password. */
        OWN_ACCOUNT,
        /** A chairman may not assign, or reset the password of, ADMIN or CHAIRMAN. */
        CLUB_LEAD_ROLE,
        /** A chairman may change a role only from PLAYER to COACH. */
        ONLY_PLAYER_TO_COACH,
        /** A coach may create a parent only together with a player (newParent), not alone. */
        PARENT_ONLY_WITH_PLAYER
    }

    private RolePolicy() {
    }

    /**
     * Create a user with this role (POST /api/users).
     * ADMIN: any role. An unknown role is let through, so the lookup answers 400.
     * CHAIRMAN: PLAYER, PARENT and COACH.
     * COACH: PLAYER only (on a Lag they train, checked elsewhere).
     * PLAYER and PARENT: nothing.
     */
    public static Verdict create(ClubRole caller, ClubRole newRole) {
        if (caller == ClubRole.ADMIN) {
            return Verdict.ALLOWED;
        }
        if (caller == ClubRole.CHAIRMAN) {
            if (newRole == null) {
                return Verdict.DENIED;
            }
            return newRole.isClubLead() ? Verdict.CLUB_LEAD_ROLE : Verdict.ALLOWED;
        }
        if (caller == ClubRole.COACH) {
            if (newRole == ClubRole.PLAYER) {
                return Verdict.ALLOWED;
            }
            if (newRole == ClubRole.PARENT) {
                return Verdict.PARENT_ONLY_WITH_PLAYER;
            }
        }
        return Verdict.DENIED;
    }

    /**
     * Change a user's role (PUT /api/users/{id}/role).
     * ADMIN: any change, also on their own account.
     * Nobody else may change their own role.
     * CHAIRMAN: only PLAYER to COACH, never to ADMIN or CHAIRMAN.
     * Everyone else: nothing.
     */
    public static Verdict changeRole(ClubRole caller, boolean ownAccount, ClubRole currentRole, ClubRole newRole) {
        if (caller == ClubRole.ADMIN) {
            return Verdict.ALLOWED;
        }
        if (ownAccount) {
            return Verdict.OWN_ACCOUNT;
        }
        if (caller != ClubRole.CHAIRMAN) {
            return Verdict.DENIED;
        }
        if (newRole != null && newRole.isClubLead()) {
            return Verdict.CLUB_LEAD_ROLE;
        }
        if (currentRole == ClubRole.PLAYER && newRole == ClubRole.COACH) {
            return Verdict.ALLOWED;
        }
        return Verdict.ONLY_PLAYER_TO_COACH;
    }

    /**
     * Reset a user's password (POST /api/users/{id}/reset-password).
     * Nobody resets their own, not even ADMIN (use change password).
     * ADMIN: everyone else. CHAIRMAN: everyone except ADMIN and CHAIRMAN.
     * Everyone else: nothing.
     */
    public static Verdict resetPassword(ClubRole caller, boolean ownAccount, ClubRole targetRole) {
        if (ownAccount) {
            return Verdict.OWN_ACCOUNT;
        }
        if (caller == ClubRole.ADMIN) {
            return Verdict.ALLOWED;
        }
        if (caller != ClubRole.CHAIRMAN) {
            return Verdict.DENIED;
        }
        if (targetRole != null && targetRole.isClubLead()) {
            return Verdict.CLUB_LEAD_ROLE;
        }
        return Verdict.ALLOWED;
    }

    /**
     * PLAYER to COACH drops shirt number, parent link and team (a coach is not on a roster).
     * Any other change keeps them.
     */
    public static boolean clearsPlayerFields(ClubRole currentRole, ClubRole newRole) {
        return currentRole == ClubRole.PLAYER && newRole == ClubRole.COACH;
    }

    public static boolean stopsBeingCoach(ClubRole currentRole, ClubRole newRole) {
        return currentRole == ClubRole.COACH && newRole != ClubRole.COACH;
    }
}
