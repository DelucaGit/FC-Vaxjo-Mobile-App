package se.fcvaxjo.api.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.exception.NotFoundException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.model.Team;
import se.fcvaxjo.api.model.TeamCoach;
import se.fcvaxjo.api.repository.TeamCoachRepository;
import se.fcvaxjo.api.repository.TeamRepository;
import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.security.Caller;
import se.fcvaxjo.api.security.CallerAccess;
import se.fcvaxjo.api.security.RoleLookup;
import se.fcvaxjo.api.security.UserReadAccess;

@Service
public class TeamService {

    private final TeamRepository teamRepository;
    private final TeamCoachRepository teamCoachRepository;
    private final UserRepository userRepository;
    private final UserReadAccess userReadAccess;
    private final CallerAccess callerAccess;
    private final RoleLookup roleLookup;

    public TeamService(
            TeamRepository teamRepository,
            TeamCoachRepository teamCoachRepository,
            UserRepository userRepository,
            UserReadAccess userReadAccess,
            CallerAccess callerAccess,
            RoleLookup roleLookup) {
        this.teamRepository = teamRepository;
        this.teamCoachRepository = teamCoachRepository;
        this.userRepository = userRepository;
        this.userReadAccess = userReadAccess;
        this.callerAccess = callerAccess;
        this.roleLookup = roleLookup;
    }

    public Team createTeam(String name) {
        if (name == null || name.isBlank()) {
            throw new BadRequestException("Ange ett namn på laget.");
        }
        String trimmed = name.trim();
        if (teamRepository.findByName(trimmed).isPresent()) {
            throw new BadRequestException("Laget finns redan.");
        }
        Team team = new Team();
        team.setName(trimmed);
        return teamRepository.save(team);
    }

    public List<Team> getAllTeams() {
        return teamRepository.findAll();
    }

    public Team getTeamById(Long id) {
        return teamRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Laget hittades inte."));
    }

    public String getTeamName(Long teamId) {
        if (teamId == null) {
            return null;
        }
        return teamRepository.findById(teamId)
                .map(Team::getName)
                .orElse(null);
    }

    @Transactional
    public TeamCoach addCoach(Long teamId, Long userId) {
        getTeamById(teamId);

        if (userId == null) {
            throw new BadRequestException("Välj en användare.");
        }

        AppUser user = userRepository.findById(userId)
                .orElseThrow(() -> new BadRequestException("Användaren hittades inte."));

        if (roleLookup.roleOf(user) != ClubRole.COACH) {
            throw new BadRequestException("Bara en tränare kan läggas till i ett lag.");
        }

        if (teamCoachRepository.existsByTeamIdAndUserId(teamId, userId)) {
            throw new BadRequestException("Tränaren finns redan i laget.");
        }

        TeamCoach link = new TeamCoach();
        link.setTeamId(teamId);
        link.setUserId(userId);
        return teamCoachRepository.save(link);
    }

    public List<AppUser> listCoaches(Long teamId) {
        // Before "team not found", same idea as trainings. A coach of another team
        // gets 403, not a 404 that confirms the id.
        userReadAccess.assertCallerMayReadTeam(teamId);
        getTeamById(teamId);
        List<TeamCoach> links = teamCoachRepository.findByTeamId(teamId);
        List<AppUser> coaches = new ArrayList<>();
        for (TeamCoach link : links) {
            userRepository.findById(link.getUserId()).ifPresent(user -> {
                if (user.isActive()) {
                    coaches.add(user);
                }
            });
        }
        return coaches;
    }

    /**
     * The Lag the caller may manage (ADR 0006).
     * ADMIN and CHAIRMAN: every Lag. COACH: the Lag linked in team_coaches.
     */
    public List<Team> listTeamsForCaller() {
        Caller caller = callerAccess.current();
        if (callerAccess.managesEveryTeam(caller)) {
            return getAllTeams();
        }
        return listTeamsForCoach(caller.userId());
    }

    /** Teams this coach is linked to via team_coaches. */
    private List<Team> listTeamsForCoach(Long coachUserId) {
        List<TeamCoach> links = teamCoachRepository.findByUserId(coachUserId);
        List<Team> teams = new ArrayList<>();
        for (TeamCoach link : links) {
            teamRepository.findById(link.getTeamId()).ifPresent(teams::add);
        }
        return teams;
    }

    /**
     * Active players on this team: users with team_id set, role PLAYER only.
     */
    public List<AppUser> listPlayers(Long teamId) {
        // A coach who swaps the team id in the URL must not see the other parent's phone.
        // The check stays in the service, on the same team_coaches row as a write.
        userReadAccess.assertCallerMayReadTeam(teamId);
        getTeamById(teamId);
        List<AppUser> onTeam = userRepository.findByTeamIdAndActiveTrue(teamId);
        List<AppUser> players = new ArrayList<>();
        for (AppUser user : onTeam) {
            if (roleLookup.roleOf(user) == ClubRole.PLAYER) {
                players.add(user);
            }
        }
        return players;
    }

    @Transactional
    public void removeCoach(Long teamId, Long userId) {
        getTeamById(teamId);
        TeamCoach link = teamCoachRepository.findByTeamIdAndUserId(teamId, userId)
                .orElseThrow(() -> new NotFoundException("Tränaren finns inte i det här laget."));
        teamCoachRepository.delete(link);
    }
}
