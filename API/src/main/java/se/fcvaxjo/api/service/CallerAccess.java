package se.fcvaxjo.api.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.model.Role;
import se.fcvaxjo.api.repository.RoleRepository;
import se.fcvaxjo.api.repository.TeamCoachRepository;
import se.fcvaxjo.api.repository.UserRepository;

/**
 * Caller access (issue #242): who is calling, and may they manage this Lag.
 *
 * This is the team-scope half of ADR 0006. The role half is
 * {@code @PreAuthorize} on the controller.
 *
 * ADMIN and CHAIRMAN may manage every Lag. A COACH may manage only a Lag
 * they are linked to in team_coaches. PLAYER and PARENT manage no Lag.
 *
 * Person scope (issue #244): a Spelare acts on themself, and a Förälder acts
 * on an own, active child (a PLAYER row whose parentId is the Förälder).
 * See {@link #personToActFor(Caller, Long)}.
 *
 * The services decide what to throw and which text to use, so each keeps
 * its own 403 message. They also decide what a missing childId means.
 */
@Component
public class CallerAccess {

    static final String CHILD_ID_REQUIRED = "Välj vilket barn det gäller.";
    static final String CHILD_NOT_LINKED = "Du kan bara se information om dina egna barn.";

    private static final String PLAYER = "PLAYER";

    private final TeamCoachRepository teamCoachRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;

    @Autowired
    public CallerAccess(
            TeamCoachRepository teamCoachRepository,
            UserRepository userRepository,
            RoleRepository roleRepository) {
        this.teamCoachRepository = teamCoachRepository;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
    }

    /**
     * Team scope only, for unit tests that never ask about a person.
     * The person-scope methods throw IllegalStateException on this instance.
     */
    public CallerAccess(TeamCoachRepository teamCoachRepository) {
        this(teamCoachRepository, null, null);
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

    /**
     * The Förälder's own children: active rows with the PLAYER role and
     * parentId = the caller. Same list as GET /api/my/children.
     * Empty for every other role.
     */
    public List<AppUser> ownChildren(Caller caller) {
        if (caller.role() != ClubRole.PARENT) {
            return List.of();
        }
        requirePersonScope();
        List<AppUser> children = new ArrayList<>();
        for (AppUser child : userRepository.findByParentIdAndActiveTrue(caller.userId())) {
            if (isActivePlayer(child)) {
                children.add(child);
            }
        }
        return children;
    }

    /**
     * The person this caller may act for, or empty.
     * A Spelare: only themself, and only while their row is an active PLAYER.
     * A Förälder: only one of {@link #ownChildren(Caller)}.
     * Every other role, and a null person id: empty.
     */
    public Optional<AppUser> personToActFor(Caller caller, Long personId) {
        if (personId == null) {
            return Optional.empty();
        }
        if (caller.role() == ClubRole.PLAYER) {
            if (!personId.equals(caller.userId())) {
                return Optional.empty();
            }
            requirePersonScope();
            return userRepository.findById(personId).filter(this::isActivePlayer);
        }
        for (AppUser child : ownChildren(caller)) {
            if (personId.equals(child.getId())) {
                return Optional.of(child);
            }
        }
        return Optional.empty();
    }

    /**
     * The child a Förälder names in childId (decided in #244): no childId is
     * 400, a childId that is not one of the caller's own children (or does not
     * exist) is 403. One rule for the schedule, my coaches and the leave request list.
     */
    public AppUser childToActFor(Caller caller, Long childId) {
        if (childId == null) {
            throw new BadRequestException(CHILD_ID_REQUIRED);
        }
        return personToActFor(caller, childId)
                .orElseThrow(() -> new AccessDeniedException(CHILD_NOT_LINKED));
    }

    /** True when {@link #personToActFor(Caller, Long)} finds the person. */
    public boolean canActFor(Caller caller, Long personId) {
        return personToActFor(caller, personId).isPresent();
    }

    private boolean isActivePlayer(AppUser user) {
        if (!user.isActive() || user.getRoleId() == null) {
            return false;
        }
        return roleRepository.findById(user.getRoleId())
                .map(Role::getName)
                .filter(PLAYER::equals)
                .isPresent();
    }

    private void requirePersonScope() {
        if (userRepository == null || roleRepository == null) {
            throw new IllegalStateException("This CallerAccess was built for team scope only");
        }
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
