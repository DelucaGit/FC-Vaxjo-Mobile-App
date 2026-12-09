package se.fcvaxjo.api.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.model.Match;
import se.fcvaxjo.api.model.TeamCoach;
import se.fcvaxjo.api.model.Training;
import se.fcvaxjo.api.repository.LeaveRequestRepository;
import se.fcvaxjo.api.repository.MatchAttendanceRepository;
import se.fcvaxjo.api.repository.MatchRepository;
import se.fcvaxjo.api.repository.TeamCoachRepository;
import se.fcvaxjo.api.repository.TrainingAttendanceRepository;
import se.fcvaxjo.api.repository.TrainingRepository;
import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.activity.ActivityWhen;
import se.fcvaxjo.api.activity.AttendanceRoster;
import se.fcvaxjo.api.activity.ClubTime;
import se.fcvaxjo.api.activity.MatchActivity;
import se.fcvaxjo.api.activity.TrainingActivity;
import se.fcvaxjo.api.security.Caller;
import se.fcvaxjo.api.security.CallerAccess;

/**
 * Read-only schedule for PLAYER (own team) and PARENT (linked child).
 */
@Service
public class MyScheduleService {

    public static final String ACTIVITY_DENIED = "Du kan bara öppna aktiviteter i ditt eget lag.";

    private final UserRepository userRepository;
    private final TrainingRepository trainingRepository;
    private final TrainingAttendanceRepository attendanceRepository;
    private final MatchRepository matchRepository;
    private final TeamCoachRepository teamCoachRepository;
    private final TeamService teamService;
    private final MatchAttendanceRepository matchAttendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final AttendanceRoster attendance;
    private final ClubTime clubTime;
    private final CallerAccess callerAccess;

    public MyScheduleService(
            UserRepository userRepository,
            TrainingRepository trainingRepository,
            TrainingAttendanceRepository attendanceRepository,
            MatchRepository matchRepository,
            MatchAttendanceRepository matchAttendanceRepository,
            LeaveRequestRepository leaveRequestRepository,
            TeamCoachRepository teamCoachRepository,
            TeamService teamService,
            AttendanceRoster attendance,
            ClubTime clubTime,
            CallerAccess callerAccess) {
        this.userRepository = userRepository;
        this.trainingRepository = trainingRepository;
        this.attendanceRepository = attendanceRepository;
        this.matchRepository = matchRepository;
        this.matchAttendanceRepository = matchAttendanceRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.teamCoachRepository = teamCoachRepository;
        this.teamService = teamService;
        this.attendance = attendance;
        this.clubTime = clubTime;
        this.callerAccess = callerAccess;
    }

    public List<AppUser> listMyChildren() {
        Caller caller = callerAccess.current();
        if (caller.role() != ClubRole.PARENT) {
            throw new AccessDeniedException("Bara en förälder kan se det här.");
        }
        return callerAccess.ownChildren(caller);
    }

    /**
     * PLAYER: trainings for own team + own status.
     * PARENT: must pass childId of a linked child (empty list if no children).
     * Status follows the same rules as the coach's list (issue #86): a training that is due
     * is frozen first, then the player's saved row (if any) gives the status.
     * when: null lists everything, otherwise only upcoming or past (issue #116).
     * The person check runs first, so the filter can only narrow the list.
     */
    @Transactional
    public List<ScheduleRow> listMyTrainings(Long childId, ActivityWhen when) {
        AppUser target = resolveTargetPlayer(childId);
        if (target == null) {
            return List.of();
        }

        if (target.getTeamId() == null) {
            return List.of();
        }

        List<Training> trainings =
                trainingRepository.listForTeam(target.getTeamId(), when, clubTime);
        List<ScheduleRow> rows = new ArrayList<>();
        for (Training listed : trainings) {
            rows.add(scheduleRowFor(listed, target));
        }
        return rows;
    }

    @Transactional
    public ScheduleRow getMyTraining(Long id, Long childId) {
        AppUser target = resolveTargetPlayer(childId);
        Training training = requireInTargetTeam(trainingRepository.findById(id), Training::getTeamId, target);
        return scheduleRowFor(training, target);
    }

    private <T> T requireInTargetTeam(Optional<T> found, Function<T, Long> teamIdOf, AppUser target) {
        return found
                .filter(activity -> isInTargetTeam(target, teamIdOf.apply(activity)))
                .orElseThrow(() -> new AccessDeniedException(ACTIVITY_DENIED));
    }

    private boolean isInTargetTeam(AppUser target, Long teamId) {
        return target != null && target.getTeamId() != null && target.getTeamId().equals(teamId);
    }

    private ScheduleRow scheduleRowFor(Training listed, AppUser target) {
        TrainingActivity activity = new TrainingActivity(
                listed, trainingRepository, attendanceRepository, leaveRequestRepository);
        attendance.freezeIfDue(activity);
        Training training = activity.training();
        String status = attendanceRepository
                .findByTrainingIdAndPlayerUserId(training.getId(), target.getId())
                .filter(saved -> saved.getStatus() != null)
                .map(saved -> saved.getStatus().name())
                .orElse(null);
        return new ScheduleRow(training, target, status);
    }

    /**
     * Same person check as {@link #listMyTrainings(Long, ActivityWhen)}.
     * PLAYER sees matches for their own team. PARENT must pass a linked child.
     */
    public List<Match> listMyMatches(Long childId, ActivityWhen when) {
        AppUser target = resolveTargetPlayer(childId);
        if (target == null || target.getTeamId() == null) {
            return List.of();
        }
        List<Match> matches = new ArrayList<>();
        for (Match listed : matchRepository.listForTeam(target.getTeamId(), when, clubTime)) {
            matches.add(frozenIfDue(listed));
        }
        return matches;
    }

    @Transactional
    public Match getMyMatch(Long id, Long childId) {
        AppUser target = resolveTargetPlayer(childId);
        Match match = requireInTargetTeam(matchRepository.findById(id), Match::getTeamId, target);
        return frozenIfDue(match);
    }

    private Match frozenIfDue(Match listed) {
        MatchActivity activity = new MatchActivity(
                listed, matchRepository, matchAttendanceRepository, leaveRequestRepository);
        attendance.freezeIfDue(activity);
        return activity.match();
    }

    /**
     * Same person check as {@link #listMyTrainings(Long, ActivityWhen)}.
     * Returns the active coaches (team_coaches) of the player's own team, so the family
     * can reach the coach. Never another team's coaches (ADR 0009).
     */
    public List<AppUser> listMyCoaches(Long childId) {
        AppUser target = resolveTargetPlayer(childId);
        if (target == null || target.getTeamId() == null) {
            return List.of();
        }
        List<AppUser> coaches = new ArrayList<>();
        for (TeamCoach link : teamCoachRepository.findByTeamId(target.getTeamId())) {
            userRepository.findById(link.getUserId()).ifPresent(user -> {
                if (user.isActive()) {
                    coaches.add(user);
                }
            });
        }
        return coaches;
    }

    public String getTeamName(Long teamId) {
        return teamService.getTeamName(teamId);
    }

    /**
     * Person scope comes from Caller access (issue #244). This method only
     * keeps the empty schedule for a Förälder without children.
     *
     * @return target player, or null when a parent has no children (empty schedule)
     */
    private AppUser resolveTargetPlayer(Long childId) {
        Caller caller = callerAccess.current();

        if (caller.role() == ClubRole.PLAYER) {
            if (childId != null) {
                throw new AccessDeniedException("En spelare kan bara se sitt eget schema.");
            }
            return callerAccess.personToActFor(caller, caller.userId())
                    .orElseThrow(() -> new AccessDeniedException("Användaren är inte en spelare."));
        }

        if (caller.role() == ClubRole.PARENT) {
            if (callerAccess.ownChildren(caller).isEmpty()) {
                if (childId != null) {
                    throw new AccessDeniedException(CallerAccess.CHILD_NOT_LINKED);
                }
                return null;
            }
            return callerAccess.childToActFor(caller, childId);
        }

        throw new AccessDeniedException("Bara spelare och föräldrar kan se det här schemat.");
    }

    public record ScheduleRow(Training training, AppUser player, String status) {
    }
}
