package se.fcvaxjo.api.model;

public enum ClubRole {

    ADMIN,
    CHAIRMAN,
    COACH,
    PLAYER,
    PARENT;

    /** The role with this name (as in JSON and the roles table), or null when the name is unknown. */
    public static ClubRole fromName(String roleName) {
        for (ClubRole role : values()) {
            if (role.name().equals(roleName)) {
                return role;
            }
        }
        return null;
    }

    /**
     * Trainings and matches on every Lag, not one Lag.
     * A coach is left out on purpose. A coach may only manage a Lag
     * they are linked to, and that link lives in team_coaches.
     * ClubRole does not know those rows, so the team check is in CallerAccess (#242).
     */
    public boolean canManageEveryTeam() {
        return this == ADMIN || this == CHAIRMAN;
    }

    /**
     * A training or match start that has already passed (issue #115).
     * Only ADMIN, so history can be fixed. A chairman or coach would
     * only put mistakes into the schedule and the attendance numbers.
     */
    public boolean canSetPastActivityTime() {
        return this == ADMIN;
    }

    public boolean canReadEveryTeam() {
        return this == ADMIN || this == CHAIRMAN;
    }

    /**
     * Club-lead roles. A chairman must not hand these out.
     * Only an admin may create or assign ADMIN and CHAIRMAN.
     */
    public boolean isClubLead() {
        return this == ADMIN || this == CHAIRMAN;
    }
}
