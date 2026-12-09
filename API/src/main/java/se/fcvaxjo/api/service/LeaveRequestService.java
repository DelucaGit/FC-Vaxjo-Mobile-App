package se.fcvaxjo.api.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import se.fcvaxjo.api.DTO.CreateLeaveRequestRequest;
import se.fcvaxjo.api.DTO.LeaveRequestResponse;
import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.exception.NotFoundException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.model.LeaveReasonType;
import se.fcvaxjo.api.model.LeaveRequest;
import se.fcvaxjo.api.model.LeaveRequestStatus;
import se.fcvaxjo.api.model.Team;
import se.fcvaxjo.api.model.TeamCoach;
import se.fcvaxjo.api.repository.LeaveRequestRepository;
import se.fcvaxjo.api.repository.TeamCoachRepository;
import se.fcvaxjo.api.repository.TeamRepository;
import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.activity.Activity;
import se.fcvaxjo.api.activity.ActivityKind;
import se.fcvaxjo.api.activity.ActivityLookup;
import se.fcvaxjo.api.activity.ActivityStartRule;
import se.fcvaxjo.api.activity.AttendanceRoster;
import se.fcvaxjo.api.activity.ClubTime;
import se.fcvaxjo.api.security.Caller;
import se.fcvaxjo.api.security.CallerAccess;

/**
 * Leave requests for PLAYER (self) and PARENT (own children), issue #210.
 * The controller only lets PLAYER and PARENT in; this class checks which player.
 * Staff (ADMIN, CHAIRMAN, COACH) list and answer requests, issue #213. Team scope is the same
 * as for trainings and matches: a coach only for teams in team_coaches (ADR 0006).
 *
 * Trainings and matches are handled the same way, through the Activity seam (issue #247).
 * The only place that tells them apart is ActivityRef, which maps the stored ids to a kind.
 * Approving writes Ursäktad through Närvaro (AttendanceRoster).
 */
@Service
public class LeaveRequestService {

    static final int OTHER_TEXT_MIN_LENGTH = 5;

    static final String NEED_ONE_ACTIVITY = "Ange antingen en träning eller en match.";
    static final String NEED_REASON_TYPE =
            "Välj en orsak: SICK, SCHOOL, FAMILY, INJURY eller OTHER.";
    static final String OTHER_NEEDS_TEXT = "Skriv en orsak med minst 5 tecken när du väljer Annat.";
    static final String NEED_PLAYER = "Ange vilket barn ledigheten gäller.";
    static final String NOT_YOUR_PLAYER = "Du kan bara begära ledigt för dig själv eller dina egna barn.";
    static final String WRONG_TEAM = "Spelaren hör inte till aktivitetens lag.";
    static final String CANCELLED = "Aktiviteten är inställd.";
    static final String ALREADY_STARTED = "Aktiviteten har redan börjat. Ledighet kan bara begäras före start.";
    static final String DUPLICATE = "Det finns redan en ledighetsbegäran för den här aktiviteten.";
    static final String NOT_FOUND = "Ledighetsbegäran hittades inte.";
    static final String ALREADY_ANSWERED = "Begäran är redan besvarad och kan inte dras tillbaka.";
    static final String ALREADY_DECIDED = "Begäran är redan besvarad.";
    static final String ATTENDANCE_LOCKED =
            "Närvarolistan är redan låst. Ledigheten kan inte godkännas.";
    static final String UNKNOWN_STATUS = "Okänd status. Använd PENDING, APPROVED eller DENIED.";
    static final String TEAM_DENIED = "Du kan bara se ledighetsbegäran för lag du är tränare för.";

    private final LeaveRequestRepository leaveRequestRepository;
    private final UserRepository userRepository;
    private final TeamRepository teamRepository;
    private final TeamCoachRepository teamCoachRepository;
    private final ActivityLookup activities;
    private final AttendanceRoster attendance;
    private final ActivityStartRule startRule;
    private final ClubTime clubTime;
    private final CallerAccess callerAccess;

    public LeaveRequestService(
            LeaveRequestRepository leaveRequestRepository,
            UserRepository userRepository,
            TeamRepository teamRepository,
            TeamCoachRepository teamCoachRepository,
            ActivityLookup activities,
            AttendanceRoster attendance,
            ActivityStartRule startRule,
            ClubTime clubTime,
            CallerAccess callerAccess) {
        this.leaveRequestRepository = leaveRequestRepository;
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.teamCoachRepository = teamCoachRepository;
        this.activities = activities;
        this.attendance = attendance;
        this.startRule = startRule;
        this.clubTime = clubTime;
        this.callerAccess = callerAccess;
    }

    @Transactional
    public LeaveRequestResponse create(CreateLeaveRequestRequest request) {
        if ((request.getTrainingId() == null) == (request.getMatchId() == null)) {
            throw new BadRequestException(NEED_ONE_ACTIVITY);
        }
        LeaveReasonType reasonType = parseReasonType(request.getReasonType());
        String reasonText = request.getReasonText() == null ? null : request.getReasonText().trim();
        if (reasonText != null && reasonText.isEmpty()) {
            reasonText = null;
        }
        if (reasonType == LeaveReasonType.OTHER
                && (reasonText == null || reasonText.length() < OTHER_TEXT_MIN_LENGTH)) {
            throw new BadRequestException(OTHER_NEEDS_TEXT);
        }

        Caller caller = callerAccess.current();
        AppUser player = resolvePlayerForCreate(caller, request.getPlayerUserId());
        Activity activity = find(ActivityRef.of(request.getTrainingId(), request.getMatchId()));

        if (player.getTeamId() == null || !player.getTeamId().equals(activity.teamId())) {
            throw new AccessDeniedException(WRONG_TEAM);
        }
        if (activity.isCancelled()) {
            throw new BadRequestException(CANCELLED);
        }
        if (startRule.hasStarted(activity.startsAt())) {
            throw new BadRequestException(ALREADY_STARTED);
        }
        if (activity.hasLeaveRequest(player.getId())) {
            throw new BadRequestException(DUPLICATE);
        }

        LeaveRequest row = new LeaveRequest();
        row.setPlayerUserId(player.getId());
        row.setRequestedByUserId(caller.userId());
        row.setTrainingId(request.getTrainingId());
        row.setMatchId(request.getMatchId());
        row.setReasonType(reasonType);
        row.setReasonText(reasonText);
        row.setStatus(LeaveRequestStatus.PENDING);
        row.setCreatedAt(clubTime.now());
        return toResponse(leaveRequestRepository.save(row));
    }

    /** PLAYER: own requests (no childId). PARENT: childId is required (400 without it, 403 if not an own child). */
    public List<LeaveRequestResponse> listMine(Long childId) {
        Caller caller = callerAccess.current();
        Long me = caller.userId();
        List<Long> playerIds = new ArrayList<>();
        if (caller.role() == ClubRole.PLAYER) {
            if (childId != null) {
                throw new AccessDeniedException(NOT_YOUR_PLAYER);
            }
            playerIds.add(me);
        } else if (caller.role() == ClubRole.PARENT) {
            playerIds.add(callerAccess.childToActFor(caller, childId).getId());
        } else {
            throw new AccessDeniedException(NOT_YOUR_PLAYER);
        }
        if (playerIds.isEmpty()) {
            return List.of();
        }
        return toResponses(leaveRequestRepository.findByPlayerUserIdInOrderByCreatedAtDescIdDesc(playerIds));
    }

    /** Deletes a PENDING request for self or own child. Someone else's request looks like a missing one (404). */
    @Transactional
    public void withdraw(Long id) {
        Caller caller = callerAccess.current();
        LeaveRequest row = leaveRequestRepository.findById(id)
                .orElseThrow(() -> new NotFoundException(NOT_FOUND));
        if (!mayAct(caller, row.getPlayerUserId())) {
            throw new NotFoundException(NOT_FOUND);
        }
        if (row.getStatus() != LeaveRequestStatus.PENDING) {
            throw new BadRequestException(ALREADY_ANSWERED);
        }
        leaveRequestRepository.delete(row);
    }

    /**
     * Staff list, newest first. ADMIN and CHAIRMAN see every team, a COACH only own teams.
     * teamId narrows the list; a coach asking for another team gets 403. status filters by status.
     * The number of queries does not grow with the number of rows (see toResponses).
     */
    public List<LeaveRequestResponse> listForStaff(String statusName, Long teamId) {
        LeaveRequestStatus status = parseStatus(statusName);
        Set<Long> coachTeams = null;
        Caller caller = callerAccess.current();
        if (!callerAccess.managesEveryTeam(caller)) {
            if (caller.role() != ClubRole.COACH) {
                throw new AccessDeniedException(TEAM_DENIED);
            }
            coachTeams = new HashSet<>();
            for (TeamCoach link : teamCoachRepository.findByUserId(caller.userId())) {
                coachTeams.add(link.getTeamId());
            }
            if (teamId != null && !coachTeams.contains(teamId)) {
                throw new AccessDeniedException(TEAM_DENIED);
            }
        }
        List<LeaveRequest> rows = new ArrayList<>();
        for (LeaveRequest row : leaveRequestRepository.findAllByOrderByCreatedAtDescIdDesc()) {
            if (status == null || row.getStatus() == status) {
                rows.add(row);
            }
        }
        List<LeaveRequestResponse> responses = new ArrayList<>();
        for (LeaveRequestResponse response : toResponses(rows)) {
            Long rowTeam = response.getTeamId();
            if (teamId != null && !teamId.equals(rowTeam)) {
                continue;
            }
            if (coachTeams != null && !coachTeams.contains(rowTeam)) {
                continue;
            }
            responses.add(response);
        }
        return responses;
    }

    /**
     * Approves a PENDING request and marks the player EXCUSED on that training or match
     * (the attendance row is created if missing). Not allowed once the attendance list is locked.
     * The attendance window (30 minutes before start) does not apply: approving is done in advance.
     */
    @Transactional
    public LeaveRequestResponse approve(Long id) {
        LeaveRequest row = findForStaff(id);
        Activity activity = activityForStaff(row);
        // A list whose time has come is frozen first, so it counts as locked below.
        attendance.freezeIfDue(activity);
        assertPending(row);
        if (activity.attendanceLockedAt() != null) {
            throw new BadRequestException(ATTENDANCE_LOCKED);
        }
        attendance.excuseForApprovedLeave(activity, row.getPlayerUserId());
        return toResponse(decide(row, LeaveRequestStatus.APPROVED, null));
    }

    /** Denies a PENDING request with an optional note. Attendance is not touched. */
    @Transactional
    public LeaveRequestResponse deny(Long id, String note) {
        LeaveRequest row = findForStaff(id);
        activityForStaff(row);
        assertPending(row);
        String trimmed = note == null ? null : note.trim();
        return toResponse(decide(row, LeaveRequestStatus.DENIED,
                trimmed == null || trimmed.isEmpty() ? null : trimmed));
    }

    private LeaveRequest findForStaff(Long id) {
        return leaveRequestRepository.findById(id).orElseThrow(() -> new NotFoundException(NOT_FOUND));
    }

    /**
     * The request's activity, if the caller may manage its team: the same team rule as the
     * activity's own endpoints, with the same 403 text for a coach of another team.
     */
    private Activity activityForStaff(LeaveRequest row) {
        ActivityRef ref = ActivityRef.of(row);
        Activity activity = find(ref);
        if (!callerAccess.canManageTeam(callerAccess.current(), activity.teamId())) {
            throw new AccessDeniedException(ref.kind().manageDeniedMessage());
        }
        return activity;
    }

    private Activity find(ActivityRef ref) {
        return activities.find(ref.kind(), ref.id())
                .orElseThrow(() -> new NotFoundException(ref.kind().notFoundMessage()));
    }

    private void assertPending(LeaveRequest row) {
        if (row.getStatus() != LeaveRequestStatus.PENDING) {
            throw new BadRequestException(ALREADY_DECIDED);
        }
    }

    private LeaveRequest decide(LeaveRequest row, LeaveRequestStatus status, String note) {
        row.setStatus(status);
        row.setCoachNote(note);
        row.setDecidedByUserId(callerAccess.current().userId());
        row.setDecidedAt(clubTime.now());
        return leaveRequestRepository.save(row);
    }

    private LeaveRequestStatus parseStatus(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LeaveRequestStatus.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(UNKNOWN_STATUS);
        }
    }

    private boolean mayAct(Caller caller, Long playerUserId) {
        return callerAccess.canActFor(caller, playerUserId);
    }

    /** Person scope comes from Caller access (issue #244). */
    private AppUser resolvePlayerForCreate(Caller caller, Long playerUserId) {
        if (caller.role() == ClubRole.PLAYER) {
            if (playerUserId != null && !playerUserId.equals(caller.userId())) {
                throw new AccessDeniedException(NOT_YOUR_PLAYER);
            }
            return callerAccess.personToActFor(caller, caller.userId())
                    .orElseThrow(() -> new AccessDeniedException(NOT_YOUR_PLAYER));
        }
        if (caller.role() == ClubRole.PARENT) {
            if (playerUserId == null) {
                throw new BadRequestException(NEED_PLAYER);
            }
            return callerAccess.personToActFor(caller, playerUserId)
                    .orElseThrow(() -> new AccessDeniedException(NOT_YOUR_PLAYER));
        }
        throw new AccessDeniedException(NOT_YOUR_PLAYER);
    }

    private LeaveReasonType parseReasonType(String value) {
        if (value == null) {
            throw new BadRequestException(NEED_REASON_TYPE);
        }
        try {
            return LeaveReasonType.valueOf(value.trim());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(NEED_REASON_TYPE);
        }
    }

    private LeaveRequestResponse toResponse(LeaveRequest row) {
        return toResponses(List.of(row)).get(0);
    }

    private List<LeaveRequestResponse> toResponses(List<LeaveRequest> rows) {
        Map<ActivityKind, Map<Long, Activity>> activitiesByKind = loadActivities(rows);
        Map<Long, String> playerNames = loadPlayerNames(rows);
        Map<Long, String> teamNames = loadTeamNames(activitiesByKind);

        List<LeaveRequestResponse> responses = new ArrayList<>();
        for (LeaveRequest row : rows) {
            Activity activity = activityOf(row, activitiesByKind);
            responses.add(responseFor(row, activity, playerNames, teamNames));
        }
        return responses;
    }

    private Map<ActivityKind, Map<Long, Activity>> loadActivities(List<LeaveRequest> rows) {
        Map<ActivityKind, Set<Long>> idsByKind = new EnumMap<>(ActivityKind.class);
        for (LeaveRequest row : rows) {
            ActivityRef ref = ActivityRef.of(row);
            idsByKind.computeIfAbsent(ref.kind(), kind -> new HashSet<>()).add(ref.id());
        }
        Map<ActivityKind, Map<Long, Activity>> activitiesByKind = new EnumMap<>(ActivityKind.class);
        for (Map.Entry<ActivityKind, Set<Long>> entry : idsByKind.entrySet()) {
            activitiesByKind.put(entry.getKey(), activities.findAll(entry.getKey(), entry.getValue()));
        }
        return activitiesByKind;
    }

    private Map<Long, String> loadPlayerNames(List<LeaveRequest> rows) {
        Set<Long> playerIds = new HashSet<>();
        for (LeaveRequest row : rows) {
            playerIds.add(row.getPlayerUserId());
        }
        Map<Long, String> playerNames = new HashMap<>();
        if (playerIds.isEmpty()) {
            return playerNames;
        }
        for (AppUser user : userRepository.findAllById(playerIds)) {
            playerNames.put(user.getId(), user.getName());
        }
        return playerNames;
    }

    private Map<Long, String> loadTeamNames(Map<ActivityKind, Map<Long, Activity>> activitiesByKind) {
        Set<Long> teamIds = new HashSet<>();
        for (Map<Long, Activity> found : activitiesByKind.values()) {
            for (Activity activity : found.values()) {
                if (activity.teamId() != null) {
                    teamIds.add(activity.teamId());
                }
            }
        }
        Map<Long, String> teamNames = new HashMap<>();
        if (teamIds.isEmpty()) {
            return teamNames;
        }
        for (Team team : teamRepository.findAllById(teamIds)) {
            teamNames.put(team.getId(), team.getName());
        }
        return teamNames;
    }

    private Activity activityOf(LeaveRequest row, Map<ActivityKind, Map<Long, Activity>> activitiesByKind) {
        ActivityRef ref = ActivityRef.of(row);
        return activitiesByKind.getOrDefault(ref.kind(), Map.of()).get(ref.id());
    }

    private LeaveRequestResponse responseFor(
            LeaveRequest row, Activity activity, Map<Long, String> playerNames, Map<Long, String> teamNames) {
        ActivityRef ref = ActivityRef.of(row);
        Long teamId = activity == null ? null : activity.teamId();
        return new LeaveRequestResponse(
                row.getId(),
                row.getPlayerUserId(),
                playerNames.get(row.getPlayerUserId()),
                ref.kind().name(),
                ref.id(),
                activity == null ? null : activity.startsAt(),
                teamId,
                teamId == null ? null : teamNames.get(teamId),
                row.getReasonType().name(),
                row.getReasonText(),
                row.getStatus().name(),
                row.getCoachNote(),
                row.getCreatedAt());
    }

    /**
     * Which activity a request points to. A request stores either a training id or a
     * match id. This is the only place that maps them to a kind (issue #247).
     */
    private record ActivityRef(ActivityKind kind, Long id) {

        static ActivityRef of(LeaveRequest row) {
            return of(row.getTrainingId(), row.getMatchId());
        }

        static ActivityRef of(Long trainingId, Long matchId) {
            return trainingId != null
                    ? new ActivityRef(ActivityKind.TRAINING, trainingId)
                    : new ActivityRef(ActivityKind.MATCH, matchId);
        }
    }
}
