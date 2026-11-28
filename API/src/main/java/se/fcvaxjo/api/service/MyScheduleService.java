package se.fcvaxjo.api.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.exception.NotFoundException;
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

/**
 * Read-only schedule for PLAYER (own team) and PARENT (linked child).
 */
@Service
public class MyScheduleService {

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
            throw new AccessDeniedException("Requires role PARENT");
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
    public List<ScheduleRow> listMyTrainings(Long childId) {
        return listMyTrainings(childId, null);
    }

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
            TrainingActivity activity = new TrainingActivity(
                    listed, trainingRepository, attendanceRepository, leaveRequestRepository);
            attendance.freezeIfDue(activity);
            Training training = activity.training();
            String status = null;
            var attendance = attendanceRepository.findByTrainingIdAndPlayerUserId(
                    training.getId(), target.getId());
            if (attendance.isPresent() && attendance.get().getStatus() != null) {
                status = attendance.get().getStatus().name();
            }
            rows.add(new ScheduleRow(training, target, status));
        }
        return rows;
    }

    /**
     * Same person check as {@link #listMyTrainings(Long)}.
     * PLAYER sees matches for their own team. PARENT must pass a linked child.
     */
    public List<Match> listMyMatches(Long childId) {
        return listMyMatches(childId, null);
    }

    /** Same as {@link #listMyMatches(Long)}, narrowed by the ?when= filter (issue #116). */
    public List<Match> listMyMatches(Long childId, ActivityWhen when) {
        AppUser target = resolveTargetPlayer(childId);
        if (target == null || target.getTeamId() == null) {
            return List.of();
        }
        List<Match> matches = new ArrayList<>();
        for (Match listed : matchRepository.listForTeam(target.getTeamId(), when, clubTime)) {
            MatchActivity activity = new MatchActivity(
                    listed, matchRepository, matchAttendanceRepository, leaveRequestRepository);
            attendance.freezeIfDue(activity);
            matches.add(activity.match());
        }
        return matches;
    }

    /**
     * Same person check as {@link #listMyTrainings(Long)}.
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
     * decides what a missing or unknown childId means for the schedule.
     *
     * @return target player, or null when a parent has no children (empty schedule)
     */
    private AppUser resolveTargetPlayer(Long childId) {
        Caller caller = callerAccess.current();

        if (caller.role() == ClubRole.PLAYER) {
            if (childId != null) {
                throw new AccessDeniedException("Players can only view their own schedule");
            }
            return callerAccess.personToActFor(caller, caller.userId())
                    .orElseThrow(() -> new AccessDeniedException("Not a player"));
        }

        if (caller.role() == ClubRole.PARENT) {
            if (callerAccess.ownChildren(caller).isEmpty()) {
                if (childId != null) {
                    throw new AccessDeniedException("That child is not linked to you");
                }
                return null;
            }
            // #244 open decision: the schedule says 400 here, the leave request list
            // gives every own child instead. Kept as it was until Marcel decides.
            if (childId == null) {
                throw new BadRequestException("childId is required for parents");
            }
            return callerAccess.personToActFor(caller, childId).orElseThrow(() -> {
                // #244 open decision: an unknown id is 404 here but 403 on leave requests.
                if (!userRepository.existsById(childId)) {
                    return new NotFoundException("Player not found");
                }
                return new AccessDeniedException("That child is not linked to you");
            });
        }

        throw new AccessDeniedException("Only PLAYER or PARENT can view this schedule");
    }

    public record ScheduleRow(Training training, AppUser player, String status) {
    }
}
