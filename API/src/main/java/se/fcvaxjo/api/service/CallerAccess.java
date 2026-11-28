package se.fcvaxjo.api.service;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.repository.TeamCoachRepository;

/**
 * Caller access (issue #242): who is calling, and may they manage this Lag.
 *
 * This is the team-scope half of ADR 0006. The role half is
 * {@code @PreAuthorize} on the controller.
 *
 * ADMIN and CHAIRMAN may manage every Lag. A COACH may manage only a Lag
 * they are linked to in team_coaches. PLAYER and PARENT manage no Lag.
 *
 * The services decide what to throw and which text to use, so each keeps
 * its own 403 message.
 */
@Component
public class CallerAccess {

    private final TeamCoachRepository teamCoachRepository;

    public CallerAccess(TeamCoachRepository teamCoachRepository) {
        this.teamCoachRepository = teamCoachRepository;
    }

    /**
     * The caller of this request, read from the security context.
     * The token carries one club role (ADR 0006). Spring stores it as ROLE_NAME.
     * An unknown role name gives a caller with no role.
     *
     * @throws AccessDeniedException when nobody is logged in
     */
    public Caller current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Long userId)) {
            throw new AccessDeniedException("Not logged in");
        }
        return new Caller(userId, roleOf(auth));
    }

    /** ADMIN and CHAIRMAN. They need no row in team_coaches. */
    public boolean managesEveryTeam(Caller caller) {
        return caller.role() != null && caller.role().canManageEveryTeam();
    }

    /**
     * True when the caller may manage this Lag.
     * A coach needs a row in team_coaches. A null team id is never a coach's Lag.
     */
    public boolean canManageTeam(Caller caller, Long teamId) {
        if (managesEveryTeam(caller)) {
            return true;
        }
        if (caller.role() != ClubRole.COACH || teamId == null) {
            return false;
        }
        return teamCoachRepository.existsByTeamIdAndUserId(teamId, caller.userId());
    }

    private static ClubRole roleOf(Authentication auth) {
        for (GrantedAuthority authority : auth.getAuthorities()) {
            ClubRole role = clubRoleFromAuthority(authority.getAuthority());
            if (role != null) {
                return role;
            }
        }
        return null;
    }

    private static ClubRole clubRoleFromAuthority(String authority) {
        if (authority == null || !authority.startsWith("ROLE_")) {
            return null;
        }
        try {
            return ClubRole.valueOf(authority.substring("ROLE_".length()));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
