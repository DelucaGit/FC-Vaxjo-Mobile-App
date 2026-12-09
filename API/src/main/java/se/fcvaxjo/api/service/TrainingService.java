package se.fcvaxjo.api.service;

import static se.fcvaxjo.api.text.Text.trimToNull;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.exception.NotFoundException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.Training;
import se.fcvaxjo.api.model.TrainingStatus;
import se.fcvaxjo.api.model.TrainingType;
import se.fcvaxjo.api.repository.LeaveRequestRepository;
import se.fcvaxjo.api.repository.TrainingAttendanceRepository;
import se.fcvaxjo.api.repository.TrainingRepository;
import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.activity.ActivityStartRule;
import se.fcvaxjo.api.activity.ActivityWhen;
import se.fcvaxjo.api.activity.AttendanceRoster;
import se.fcvaxjo.api.activity.AttendanceRow;
import se.fcvaxjo.api.activity.ClubTime;
import se.fcvaxjo.api.activity.TrainingActivity;
import se.fcvaxjo.api.security.Caller;
import se.fcvaxjo.api.security.CallerAccess;

@Service
public class TrainingService {

    public static final String MANAGE_DENIED =
            "Only ADMIN, CHAIRMAN, or a coach of this team can manage trainings";

    /** Most trainings one series call may create (issue #129). More gives 400. */
    static final int MAX_SERIES_TRAININGS = 60;

    private final TrainingRepository trainingRepository;
    private final TrainingAttendanceRepository attendanceRepository;
    private final TeamService teamService;
    private final CallerAccess callerAccess;
    private final UserRepository userRepository;
    private final AttendanceRoster attendance;
    private final ClubTime clubTime;
    private final ActivityStartRule startRule;
    private final LeaveRequestRepository leaveRequestRepository;

    public TrainingService(
            TrainingRepository trainingRepository,
            TrainingAttendanceRepository attendanceRepository,
            TeamService teamService,
            CallerAccess callerAccess,
            UserRepository userRepository,
            AttendanceRoster attendance,
            ClubTime clubTime,
            ActivityStartRule startRule,
            LeaveRequestRepository leaveRequestRepository) {
        this.trainingRepository = trainingRepository;
        this.attendanceRepository = attendanceRepository;
        this.teamService = teamService;
        this.callerAccess = callerAccess;
        this.userRepository = userRepository;
        this.attendance = attendance;
        this.clubTime = clubTime;
        this.startRule = startRule;
        this.leaveRequestRepository = leaveRequestRepository;
    }

    @Transactional
    public Training createTraining(
            Long teamId, LocalDateTime startsAt, LocalDateTime endsAt, String type, String venue) {
        assertCanManageTeam(teamId);

        if (teamId == null) {
            throw new BadRequestException("teamId is required");
        }
        if (startsAt == null || endsAt == null) {
            throw new BadRequestException("startsAt and endsAt are required");
        }
        if (!endsAt.isAfter(startsAt)) {
            throw new BadRequestException("endsAt must be after startsAt");
        }
        startRule.assertNotInPast(callerAccess.current().role(), startsAt);

        assertTeamExists(teamId);

        TrainingType resolvedType = TrainingType.fromRequest(type);

        Training training = new Training();
        training.setTeamId(teamId);
        training.setStartsAt(startsAt);
        training.setEndsAt(endsAt);
        setType(training, resolvedType);
        training.setVenue(trimToNull(venue));
        training.setStatus(TrainingStatus.SCHEDULED);
        training.setCreatedByUserId(callerAccess.current().userId());
        return trainingRepository.save(training);
    }

    @Transactional
    public List<Training> createTrainingSeries(
            Long teamId,
            String type,
            List<String> weekdays,
            LocalTime startTime,
            LocalTime endTime,
            String venue,
            LocalDate fromDate,
            LocalDate toDate) {
        assertCanManageTeam(teamId);

        if (teamId == null) {
            throw new BadRequestException("teamId is required");
        }
        if (fromDate == null || toDate == null) {
            throw new BadRequestException("fromDate and toDate are required");
        }
        if (toDate.isBefore(fromDate)) {
            throw new BadRequestException("toDate must not be before fromDate");
        }
        if (startTime == null || endTime == null) {
            throw new BadRequestException("startTime and endTime are required");
        }
        if (!endTime.isAfter(startTime)) {
            throw new BadRequestException("endTime must be after startTime");
        }
        Set<DayOfWeek> days = parseWeekdays(weekdays);
        TrainingType.fromRequest(type);
        assertTeamExists(teamId);

        List<LocalDateTime> starts = new ArrayList<>();
        for (LocalDate date = fromDate; !date.isAfter(toDate); date = date.plusDays(1)) {
            if (!days.contains(date.getDayOfWeek())) {
                continue;
            }
            LocalDateTime startsAt = date.atTime(startTime);
            if (startRule.isInPast(startsAt)) {
                continue;
            }
            starts.add(startsAt);
            if (starts.size() > MAX_SERIES_TRAININGS) {
                throw new BadRequestException(
                        "A series may create at most " + MAX_SERIES_TRAININGS + " trainings");
            }
        }

        List<Training> created = new ArrayList<>();
        for (LocalDateTime startsAt : starts) {
            LocalDateTime endsAt = startsAt.toLocalDate().atTime(endTime);
            created.add(createTraining(teamId, startsAt, endsAt, type, venue));
        }
        return created;
    }

    public List<Training> listByTeam(Long teamId, ActivityWhen when) {
        if (teamId == null) {
            throw new BadRequestException("teamId is required");
        }
        assertCanManageTeam(teamId);
        assertTeamExists(teamId);
        List<Training> trainings = new ArrayList<>();
        for (Training training : trainingRepository.listForTeam(teamId, when, clubTime)) {
            trainings.add(freezeIfDue(training));
        }
        return trainings;
    }

    public Training getById(Long id) {
        return freezeIfDue(findAllowed(id));
    }

    @Transactional
    public Training updateTraining(
            Long id, LocalDateTime startsAt, LocalDateTime endsAt, String type, String venue) {
        Training training = getById(id);
        if (startsAt == null || endsAt == null) {
            throw new BadRequestException("startsAt and endsAt are required");
        }
        if (!endsAt.isAfter(startsAt)) {
            throw new BadRequestException("endsAt must be after startsAt");
        }
        if (!startsAt.equals(training.getStartsAt())) {
            startRule.assertNotInPast(callerAccess.current().role(), startsAt);
        }
        training.setStartsAt(startsAt);
        training.setEndsAt(endsAt);
        setType(training, TrainingType.fromRequest(type));
        training.setVenue(trimToNull(venue));
        return trainingRepository.save(training);
    }

    @Transactional
    public Training cancelTraining(Long id, String reason) {
        Training training = getById(id);
        training.setStatus(TrainingStatus.CANCELLED);
        training.setCancelReason(trimToNull(reason));
        return trainingRepository.save(training);
    }

    /**
     * Undoes a cancel: SCHEDULED again and the reason is cleared, so attendance can be marked.
     * Calling it on a training that is not cancelled changes nothing (idempotent, 200).
     */
    @Transactional
    public Training reactivateTraining(Long id) {
        Training training = getById(id);
        training.setStatus(TrainingStatus.SCHEDULED);
        training.setCancelReason(null);
        return trainingRepository.save(training);
    }

    /**
     * Open: the team's active players now, with saved status or null.
     * Frozen: only the saved rows (a player who has left stays, a new player is not shown).
     */
    @Transactional
    public List<AttendanceRow> listAttendance(Long trainingId) {
        return attendance.currentList(activity(getById(trainingId)));
    }

    /**
     * "Klar": freezes the attendance list. Calling it again changes nothing (200).
     * Every player on the live list must be marked first, otherwise 400.
     * The rules live in AttendanceRoster (issue #245).
     */
    @Transactional
    public Training lockAttendance(Long trainingId) {
        TrainingActivity activity = activity(getById(trainingId));
        attendance.lock(activity);
        return activity.training();
    }

    /** Marks one player. The team check (getById) runs first. The rules live in AttendanceRoster. */
    @Transactional
    public AttendanceRow updateAttendance(Long trainingId, Long playerUserId, String statusName) {
        return attendance.mark(activity(getById(trainingId)), playerUserId, statusName);
    }

    public String getTeamName(Long teamId) {
        return teamService.getTeamName(teamId);
    }

    public AppUser getPlayer(Long playerUserId) {
        return userRepository.findById(playerUserId)
                .orElseThrow(() -> new NotFoundException("Player not found"));
    }

    private Training findAllowed(Long id) {
        Caller caller = callerAccess.current();
        if (callerAccess.managesEveryTeam(caller)) {
            return trainingRepository.findById(id)
                    .orElseThrow(() -> new NotFoundException("Training not found"));
        }
        Training training = trainingRepository.findById(id).orElse(null);
        if (training == null || !callerAccess.canManageTeam(caller, training.getTeamId())) {
            throw new AccessDeniedException(MANAGE_DENIED);
        }
        return training;
    }

    private void assertCanManageTeam(Long teamId) {
        if (!callerAccess.canManageTeam(callerAccess.current(), teamId)) {
            throw new AccessDeniedException(MANAGE_DENIED);
        }
    }

    private void assertTeamExists(Long teamId) {
        teamService.getTeamById(teamId);
    }

    private Training freezeIfDue(Training training) {
        TrainingActivity activity = activity(training);
        attendance.freezeIfDue(activity);
        return activity.training();
    }

    private TrainingActivity activity(Training training) {
        return new TrainingActivity(
                training, trainingRepository, attendanceRepository, leaveRequestRepository);
    }

    private Set<DayOfWeek> parseWeekdays(List<String> weekdays) {
        if (weekdays == null || weekdays.isEmpty()) {
            throw new BadRequestException("weekdays must contain at least one day");
        }
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (String name : weekdays) {
            try {
                days.add(DayOfWeek.valueOf(name == null ? "" : name.trim()));
            } catch (IllegalArgumentException ex) {
                throw new BadRequestException("Unknown weekday. Use MONDAY to SUNDAY");
            }
        }
        return days;
    }

    private void setType(Training training, TrainingType type) {
        training.setType(type);
        training.setTitle(type.swedishName());
    }
}
