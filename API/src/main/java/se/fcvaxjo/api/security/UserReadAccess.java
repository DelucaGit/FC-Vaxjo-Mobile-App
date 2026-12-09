package se.fcvaxjo.api.security;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import se.fcvaxjo.api.exception.NotFoundException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.model.TeamCoach;
import se.fcvaxjo.api.repository.TeamCoachRepository;
import se.fcvaxjo.api.repository.UserRepository;

@Component
public class UserReadAccess {

    private static final String READ_OWN_RECORD =
            "Du kan bara se dina egna uppgifter.";

    private static final String READ_OWN_TEAMS_ONLY =
            "Du kan bara se användare i lag du är tränare för.";

    private static final String READ_ROSTER_DENIED =
            "Bara admin, ordförande eller lagets tränare kan se lagets spelare och tränare.";

    private final UserRepository userRepository;
    private final TeamCoachRepository teamCoachRepository;
    private final CallerAccess callerAccess;

    public UserReadAccess(
            UserRepository userRepository,
            TeamCoachRepository teamCoachRepository,
            CallerAccess callerAccess) {
        this.userRepository = userRepository;
        this.teamCoachRepository = teamCoachRepository;
        this.callerAccess = callerAccess;
    }

    public static NotFoundException userNotFound() {
        return new NotFoundException("Användaren hittades inte.");
    }

    public AppUser readActiveUser(Long id) {
        AppUser stored = userRepository.findById(id).orElse(null);
        if (callerReadsEveryTeam()) {
            if (stored == null || !stored.isActive()) {
                throw userNotFound();
            }
            return stored;
        }
        if (stored == null || !stored.isActive()) {
            throw readDenied();
        }
        assertCallerMayReadUser(id);
        return stored;
    }

    public void assertCallerMayReadUser(Long userId) {
        Caller caller = callerAccess.current();
        if (callerReadsEveryTeam(caller)) {
            return;
        }
        if (caller.userId().equals(userId)) {
            return;
        }
        if (caller.role() == ClubRole.COACH && coachMayReadUser(caller, userId)) {
            return;
        }
        throw readDenied();
    }

    public void assertCallerMayReadTeam(Long teamId) {
        if (!callerAccess.canManageTeam(callerAccess.current(), teamId)) {
            throw new AccessDeniedException(READ_ROSTER_DENIED);
        }
    }

    public boolean callerReadsEveryTeam() {
        return callerReadsEveryTeam(callerAccess.current());
    }

    public List<Long> teamIdsThisCoachTrains() {
        List<Long> teamIds = new ArrayList<>();
        for (TeamCoach link : teamCoachRepository.findByUserId(callerAccess.current().userId())) {
            if (link.getTeamId() != null && !teamIds.contains(link.getTeamId())) {
                teamIds.add(link.getTeamId());
            }
        }
        return teamIds;
    }

    public String parentNameForCaller(Long parentId) {
        if (callerAccess.current().role() == ClubRole.PLAYER) {
            return null;
        }
        return getParentName(parentId);
    }

    public String parentEmailForCaller(Long parentId) {
        if (callerAccess.current().role() == ClubRole.PLAYER) {
            return null;
        }
        return getParentEmail(parentId);
    }

    public String parentPhoneForCaller(Long parentId) {
        if (callerAccess.current().role() == ClubRole.PLAYER) {
            return null;
        }
        return getParentMobilePhoneNumber(parentId);
    }

    public LocalDate memberSinceForCaller(AppUser user) {
        return mayReadMemberDates() ? user.getMemberSince() : null;
    }

    public LocalDate memberUntilForCaller(AppUser user) {
        return mayReadMemberDates() ? user.getMemberUntil() : null;
    }

    private static boolean callerReadsEveryTeam(Caller caller) {
        return caller.role() != null && caller.role().canReadEveryTeam();
    }

    private boolean coachMayReadUser(Caller caller, Long userId) {
        AppUser user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            return false;
        }
        if (user.getTeamId() != null && callerAccess.canManageTeam(caller, user.getTeamId())) {
            return true;
        }
        List<Long> teamIds = teamIdsThisCoachTrains();
        if (teamIds.isEmpty() || user.getId() == null) {
            return false;
        }
        if (teamCoachRepository.existsByTeamIdInAndUserId(teamIds, user.getId())) {
            return true;
        }
        return userRepository.existsByParentIdAndTeamIdInAndActiveTrue(user.getId(), teamIds);
    }

    private AccessDeniedException readDenied() {
        if (callerAccess.current().role() == ClubRole.COACH) {
            return new AccessDeniedException(READ_OWN_TEAMS_ONLY);
        }
        return new AccessDeniedException(READ_OWN_RECORD);
    }

    private String getParentName(Long parentId) {
        return fieldOnActiveParent(parentId, AppUser::getName);
    }

    private String getParentEmail(Long parentId) {
        return fieldOnActiveParent(parentId, AppUser::getEmail);
    }

    private String getParentMobilePhoneNumber(Long parentId) {
        return fieldOnActiveParent(parentId, AppUser::getMobilePhoneNumber);
    }

    private boolean mayReadMemberDates() {
        ClubRole callerRole = callerAccess.current().role();
        return callerRole == ClubRole.ADMIN || callerRole == ClubRole.CHAIRMAN || callerRole == ClubRole.COACH;
    }

    private String fieldOnActiveParent(Long parentId, Function<AppUser, String> field) {
        AppUser parent = activeParentOrNull(parentId);
        if (parent == null) {
            return null;
        }
        return field.apply(parent);
    }

    private AppUser activeParentOrNull(Long parentId) {
        if (parentId == null) {
            return null;
        }
        AppUser parent = userRepository.findById(parentId).orElse(null);
        if (parent == null || !parent.isActive()) {
            return null;
        }
        return parent;
    }
}
