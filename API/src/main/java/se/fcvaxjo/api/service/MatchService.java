package se.fcvaxjo.api.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.exception.NotFoundException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.HomeAway;
import se.fcvaxjo.api.model.Match;
import se.fcvaxjo.api.model.MatchStatus;
import se.fcvaxjo.api.repository.MatchAttendanceRepository;
import se.fcvaxjo.api.repository.MatchRepository;
import se.fcvaxjo.api.repository.LeaveRequestRepository;
import se.fcvaxjo.api.repository.UserRepository;

/**
 * Staff matches. ADMIN and CHAIRMAN may write every team.
 * A coach may write only a team they are linked to in team_coaches.
 * A player or parent does not use these methods. They read /api/my/matches.
 */
@Service
public class MatchService {

    /**
     * One sentence for "not your team" and for "no such match" when the caller
     * is a coach. Two different texts would tell the coach that the id exists.
     */
    public static final String MANAGE_DENIED =
            "Only ADMIN, CHAIRMAN, or a coach of this team can manage matches";

    private final MatchRepository matchRepository;
    private final TeamService teamService;
    private final CallerAccess callerAccess;
    private final MatchAttendanceRepository attendanceRepository;
    private final UserRepository userRepository;
    private final AttendanceRoster attendance;
    private final Clock clock;
    private final ActivityStartRule startRule;
    private final LeaveRequestRepository leaveRequestRepository;

    public MatchService(
            MatchRepository matchRepository,
            TeamService teamService,
            CallerAccess callerAccess,
            MatchAttendanceRepository attendanceRepository,
            UserRepository userRepository,
            AttendanceRoster attendance,
            Clock clock,
            ActivityStartRule startRule,
            LeaveRequestRepository leaveRequestRepository) {
        this.matchRepository = matchRepository;
        this.teamService = teamService;
        this.callerAccess = callerAccess;
        this.attendanceRepository = attendanceRepository;
        this.userRepository = userRepository;
        this.attendance = attendance;
        this.clock = clock;
        this.startRule = startRule;
        this.leaveRequestRepository = leaveRequestRepository;
    }

    public Match createMatch(
            Long teamId,
            String opponent,
            LocalDateTime kickoffAt,
            String venue,
            String homeAwayName,
            Integer goalsFor,
            Integer goalsAgainst) {
        return createMatch(teamId, opponent, kickoffAt, null, venue, homeAwayName, goalsFor, goalsAgainst);
    }

    /**
     * @param endsAt optional (issue #219). When set it must be after kickoffAt.
     */
    @Transactional
    public Match createMatch(
            Long teamId,
            String opponent,
            LocalDateTime kickoffAt,
            LocalDateTime endsAt,
            String venue,
            String homeAwayName,
            Integer goalsFor,
            Integer goalsAgainst) {
        assertCanManageTeam(teamId);

        if (teamId == null) {
            throw new BadRequestException("teamId is required");
        }
        if (opponent == null || opponent.isBlank()) {
            throw new BadRequestException("opponent is required");
        }
        if (kickoffAt == null) {
            throw new BadRequestException("kickoffAt is required");
        }
        startRule.assertNotInPast(callerAccess.current().role(), kickoffAt);
        assertEndsAfterKickoff(kickoffAt, endsAt);
        if (venue == null || venue.isBlank()) {
            throw new BadRequestException("venue is required");
        }

        HomeAway homeAway = parseHomeAway(homeAwayName);
        assertScorePair(goalsFor, goalsAgainst);

        teamService.getTeamById(teamId);

        Match match = new Match();
        match.setTeamId(teamId);
        match.setOpponent(opponent.trim());
        match.setKickoffAt(kickoffAt);
        match.setEndsAt(endsAt);
        match.setVenue(venue.trim());
        match.setHomeAway(homeAway);
        match.setGoalsFor(goalsFor);
        match.setGoalsAgainst(goalsAgainst);
        match.setCreatedByUserId(callerAccess.current().userId());
        return matchRepository.save(match);
    }

    public List<Match> listByTeam(Long teamId) {
        return listByTeam(teamId, null);
    }

    /**
     * @param when null lists everything, otherwise only upcoming or past (issue #116).
     *             The team check runs first, so the filter can only narrow the list.
     */
    public List<Match> listByTeam(Long teamId, ActivityWhen when) {
        if (teamId == null) {
            throw new BadRequestException("teamId is required");
        }
        // Team check first, same as trainings. An unknown team is 403 for a coach.
        assertCanManageTeam(teamId);
        teamService.getTeamById(teamId);
        List<Match> matches = new ArrayList<>();
        for (Match match : matchRepository.listForTeam(teamId, when, clock)) {
            matches.add(freezeIfDue(match));
        }
        return matches;
    }

    /**
     * ADMIN and CHAIRMAN get 404 when the id is missing. They may see every team,
     * so 404 does not hide a match from them.
     * A coach gets the same 403 for a missing id and for another team's match.
     * The match is auto-frozen first if its time has come (see AttendanceRoster).
     */
    @Transactional
    public Match getById(Long id) {
        return freezeIfDue(findAllowed(id));
    }

    /** Lazy auto-freeze (ADR 0010). The rule lives in AttendanceRoster and MatchActivity. */
    private Match freezeIfDue(Match match) {
        MatchActivity activity = activity(match);
        attendance.freezeIfDue(activity);
        return activity.match();
    }

    /** The Match adapter for the Närvaro module (issue #245). */
    private MatchActivity activity(Match match) {
        return new MatchActivity(match, matchRepository, attendanceRepository, leaveRequestRepository);
    }

    private Match findAllowed(Long id) {
        Caller caller = callerAccess.current();
        if (callerAccess.managesEveryTeam(caller)) {
            return matchRepository.findById(id)
                    .orElseThrow(() -> new NotFoundException("Match not found"));
        }
        Match match = matchRepository.findById(id).orElse(null);
        if (match == null || !callerAccess.canManageTeam(caller, match.getTeamId())) {
            throw new AccessDeniedException(MANAGE_DENIED);
        }
        return match;
    }

    /**
     * Changes opponent, kickoff, place, and home/away (issue #127).
     * The team stays, so the attendance rows and the result stay too.
     * Same rules as create. A new kickoff may not be in the past, except for ADMIN (#115).
     * Only a new kickoff is checked, so fixing the place on an old match still works.
     * PUT replaces the details, so a null endsAt clears the end time (issue #219).
     */
    @Transactional
    public Match updateMatch(
            Long id,
            String opponent,
            LocalDateTime kickoffAt,
            LocalDateTime endsAt,
            String venue,
            String homeAwayName) {
        Match match = getById(id);
        if (opponent == null || opponent.isBlank()) {
            throw new BadRequestException("opponent is required");
        }
        if (kickoffAt == null) {
            throw new BadRequestException("kickoffAt is required");
        }
        if (!kickoffAt.equals(match.getKickoffAt())) {
            startRule.assertNotInPast(callerAccess.current().role(), kickoffAt);
        }
        assertEndsAfterKickoff(kickoffAt, endsAt);
        if (venue == null || venue.isBlank()) {
            throw new BadRequestException("venue is required");
        }
        HomeAway homeAway = parseHomeAway(homeAwayName);

        match.setOpponent(opponent.trim());
        match.setKickoffAt(kickoffAt);
        match.setEndsAt(endsAt);
        match.setVenue(venue.trim());
        match.setHomeAway(homeAway);
        return matchRepository.save(match);
    }

    /**
     * Calls the match off (issue #133). The row, the attendance and the result stay.
     * reason may be empty. A cancelled match can still be edited.
     */
    @Transactional
    public Match cancelMatch(Long id, String reason) {
        Match match = getById(id);
        match.setStatus(MatchStatus.CANCELLED);
        match.setCancelReason(blankToNull(reason));
        return matchRepository.save(match);
    }

    /**
     * Undoes a cancel: SCHEDULED again and the reason is cleared.
     * Calling it on a match that is not cancelled changes nothing (idempotent, 200).
     */
    @Transactional
    public Match reactivateMatch(Long id) {
        Match match = getById(id);
        match.setStatus(MatchStatus.SCHEDULED);
        match.setCancelReason(null);
        return matchRepository.save(match);
    }

    /**
     * Sets the score, or clears it when both numbers are null
     * (for a result that was typed in wrong). One number alone is 400.
     * Blocked (400) while the match is cancelled (issue #133).
     */
    @Transactional
    public Match setResult(Long id, Integer goalsFor, Integer goalsAgainst) {
        Match match = getById(id);
        assertNotCancelled(match);
        assertScorePair(goalsFor, goalsAgainst);
        match.setGoalsFor(goalsFor);
        match.setGoalsAgainst(goalsAgainst);
        return matchRepository.save(match);
    }

    /**
     * Open: the team's active players now, with saved status or null.
     * Frozen: only the saved rows (a player who has left stays, a new player is not shown).
     */
    @Transactional
    public List<AttendanceRow> listAttendance(Long matchId) {
        return attendance.currentList(activity(getById(matchId)));
    }

    /**
     * "Klar": freezes the attendance list. Calling it again changes nothing (200).
     * Every player on the live list must be marked first, otherwise 400.
     * The rules live in AttendanceRoster (issue #245).
     */
    @Transactional
    public Match lockAttendance(Long matchId) {
        MatchActivity activity = activity(getById(matchId));
        attendance.lock(activity);
        return activity.match();
    }

    /**
     * Marks one player on an open match. The first mark creates the row.
     * The team check (getById) runs first, so a coach of another team gets 403
     * and never learns anything about the player.
     */
    @Transactional
    public AttendanceRow updateAttendance(Long matchId, Long playerUserId, String statusName) {
        return attendance.mark(activity(getById(matchId)), playerUserId, statusName);
    }

    public AppUser getPlayer(Long playerUserId) {
        return userRepository.findById(playerUserId)
                .orElseThrow(() -> new NotFoundException("Player not found"));
    }

    public String getTeamName(Long teamId) {
        return teamService.getTeamName(teamId);
    }

    /**
     * Both numbers empty means "no result" (on create, and to clear a result).
     * One number without the other is always rejected.
     */
    /** The end time is optional. When it is set it must be after kickoff (issue #219). */
    private static void assertEndsAfterKickoff(LocalDateTime kickoffAt, LocalDateTime endsAt) {
        if (endsAt != null && !endsAt.isAfter(kickoffAt)) {
            throw new BadRequestException("Sluttiden måste vara efter avsparken.");
        }
    }

    private void assertScorePair(Integer goalsFor, Integer goalsAgainst) {
        if (goalsFor == null && goalsAgainst == null) {
            return;
        }
        if (goalsFor == null || goalsAgainst == null) {
            throw new BadRequestException("goalsFor and goalsAgainst must both be set, or both left empty");
        }
        if (goalsFor < 0 || goalsAgainst < 0) {
            throw new BadRequestException("goalsFor and goalsAgainst cannot be negative");
        }
    }

    /** Attendance, "Klar" and result are blocked while the match is called off (issue #133). */
    private void assertNotCancelled(Match match) {
        if (match.statusOrScheduled() == MatchStatus.CANCELLED) {
            throw new BadRequestException("This match is cancelled");
        }
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private HomeAway parseHomeAway(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BadRequestException("homeAway is required (HOME or AWAY)");
        }
        try {
            return HomeAway.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("homeAway must be HOME or AWAY");
        }
    }

    /** ADMIN, CHAIRMAN, or a coach of this team. The rule lives in CallerAccess (issue #242). */
    private void assertCanManageTeam(Long teamId) {
        if (!callerAccess.canManageTeam(callerAccess.current(), teamId)) {
            throw new AccessDeniedException(MANAGE_DENIED);
        }
    }
}
