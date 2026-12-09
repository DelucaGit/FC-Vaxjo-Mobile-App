package se.fcvaxjo.api.service;

import static se.fcvaxjo.api.security.UserReadAccess.userNotFound;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.model.TeamCoach;
import se.fcvaxjo.api.repository.TeamCoachRepository;
import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.security.CallerAccess;
import se.fcvaxjo.api.security.UserReadAccess;

@Service
public class UserSearchService {

    private static final String LIST_CLUB_DENIED =
            "Only ADMIN or CHAIRMAN can list every user";

    private final UserRepository userRepository;
    private final TeamCoachRepository teamCoachRepository;
    private final CallerAccess callerAccess;
    private final UserReadAccess userReadAccess;

    public UserSearchService(
            UserRepository userRepository,
            TeamCoachRepository teamCoachRepository,
            CallerAccess callerAccess,
            UserReadAccess userReadAccess) {
        this.userRepository = userRepository;
        this.teamCoachRepository = teamCoachRepository;
        this.callerAccess = callerAccess;
        this.userReadAccess = userReadAccess;
    }

    public List<AppUser> getAllUsers() {
        if (!userReadAccess.callerReadsEveryTeam()) {
            throw new AccessDeniedException(LIST_CLUB_DENIED);
        }
        return userRepository.findByActiveTrue();
    }

    public List<AppUser> searchByName(String name) {
        if (name == null || name.isBlank()) {
            throw new BadRequestException("Name cannot be null or blank");
        }
        if (userReadAccess.callerReadsEveryTeam()) {
            return userRepository.findByNameContainingIgnoreCaseAndActiveTrue(name);
        }
        assertCallerMaySearchAsCoach();
        return searchOwnTeamsByName(name);
    }

    public AppUser searchByPlayerNumber(Integer playerNumber) {
        if (playerNumber == null) {
            throw new BadRequestException("Player number cannot be null");
        }
        if (userReadAccess.callerReadsEveryTeam()) {
            return findActiveUserByPlayerNumber(playerNumber);
        }
        assertCallerMaySearchAsCoach();
        return findShirtOnOwnTeams(playerNumber);
    }

    public AppUser searchByMobilePhoneNumber(String mobilePhoneNumber) {
        if (mobilePhoneNumber == null || mobilePhoneNumber.isBlank()) {
            throw new BadRequestException("Phone number cannot be null or blank");
        }
        if (userReadAccess.callerReadsEveryTeam()) {
            return findActiveUserByPhone(mobilePhoneNumber);
        }
        assertCallerMaySearchAsCoach();
        return findPhoneOnOwnTeams(mobilePhoneNumber);
    }

    private void assertCallerMaySearchAsCoach() {
        if (callerAccess.current().role() == ClubRole.COACH) {
            return;
        }
        throw new AccessDeniedException("You cannot search other people");
    }

    private AppUser findActiveUserByPlayerNumber(Integer playerNumber) {
        AppUser user = userRepository.findByPlayerNumber(playerNumber)
                .orElseThrow(UserReadAccess::userNotFound);
        if (!user.isActive()) {
            throw userNotFound();
        }
        return user;
    }

    private AppUser findActiveUserByPhone(String mobilePhoneNumber) {
        AppUser user = userRepository.findByMobilePhoneNumber(mobilePhoneNumber)
                .orElseThrow(UserReadAccess::userNotFound);
        if (!user.isActive()) {
            throw userNotFound();
        }
        return user;
    }

    private AppUser findShirtOnOwnTeams(Integer playerNumber) {
        List<Long> teamIds = userReadAccess.teamIdsThisCoachTrains();
        if (teamIds.isEmpty()) {
            throw userNotFound();
        }
        return userRepository.findByPlayerNumberAndActiveTrueAndTeamIdIn(playerNumber, teamIds)
                .orElseThrow(UserReadAccess::userNotFound);
    }

    private AppUser findPhoneOnOwnTeams(String mobilePhoneNumber) {
        List<Long> teamIds = userReadAccess.teamIdsThisCoachTrains();
        if (teamIds.isEmpty()) {
            throw userNotFound();
        }
        Optional<AppUser> onTeam = userRepository
                .findByMobilePhoneNumberAndActiveTrueAndTeamIdIn(mobilePhoneNumber, teamIds);
        if (onTeam.isPresent()) {
            return onTeam.get();
        }
        List<Long> coachIds = coachIdsOnTeams(teamIds);
        if (!coachIds.isEmpty()) {
            Optional<AppUser> coach = userRepository
                    .findByMobilePhoneNumberAndActiveTrueAndIdIn(mobilePhoneNumber, coachIds);
            if (coach.isPresent()) {
                return coach.get();
            }
        }
        List<Long> parentIds = parentIdsOfActivePlayers(teamIds);
        if (!parentIds.isEmpty()) {
            Optional<AppUser> parent = userRepository
                    .findByMobilePhoneNumberAndActiveTrueAndIdIn(mobilePhoneNumber, parentIds);
            if (parent.isPresent()) {
                return parent.get();
            }
        }
        throw userNotFound();
    }

    private List<AppUser> searchOwnTeamsByName(String name) {
        List<Long> teamIds = userReadAccess.teamIdsThisCoachTrains();
        if (teamIds.isEmpty()) {
            return List.of();
        }
        List<AppUser> matches = new ArrayList<>(
                userRepository.findByNameContainingIgnoreCaseAndActiveTrueAndTeamIdIn(name, teamIds));
        addUsersNotAlreadyListed(matches, usersWithTheseIdsWhoseNameMatches(coachIdsOnTeams(teamIds), name));
        addUsersNotAlreadyListed(matches, usersWithTheseIdsWhoseNameMatches(parentIdsOfActivePlayers(teamIds), name));
        return matches;
    }

    private List<AppUser> usersWithTheseIdsWhoseNameMatches(List<Long> userIds, String name) {
        if (userIds.isEmpty()) {
            return List.of();
        }
        return userRepository.findByIdInAndNameContainingIgnoreCaseAndActiveTrue(userIds, name);
    }

    private void addUsersNotAlreadyListed(List<AppUser> matches, List<AppUser> more) {
        for (AppUser user : more) {
            if (user.getId() != null && !alreadyListed(matches, user.getId())) {
                matches.add(user);
            }
        }
    }

    private boolean alreadyListed(List<AppUser> matches, Long userId) {
        for (AppUser listed : matches) {
            if (userId.equals(listed.getId())) {
                return true;
            }
        }
        return false;
    }

    private List<Long> coachIdsOnTeams(List<Long> teamIds) {
        List<Long> coachIds = new ArrayList<>();
        for (TeamCoach link : teamCoachRepository.findByTeamIdIn(teamIds)) {
            if (link.getUserId() != null && !coachIds.contains(link.getUserId())) {
                coachIds.add(link.getUserId());
            }
        }
        return coachIds;
    }

    private List<Long> parentIdsOfActivePlayers(List<Long> teamIds) {
        List<Long> parentIds = new ArrayList<>();
        for (AppUser player : userRepository.findByTeamIdInAndActiveTrue(teamIds)) {
            if (player.getParentId() != null && !parentIds.contains(player.getParentId())) {
                parentIds.add(player.getParentId());
            }
        }
        return parentIds;
    }
}
