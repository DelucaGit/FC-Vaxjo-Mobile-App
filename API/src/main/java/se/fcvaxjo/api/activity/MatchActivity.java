package se.fcvaxjo.api.activity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import se.fcvaxjo.api.model.AttendanceStatus;
import se.fcvaxjo.api.model.LeaveRequestStatus;
import se.fcvaxjo.api.model.Match;
import se.fcvaxjo.api.model.MatchAttendance;
import se.fcvaxjo.api.model.MatchStatus;
import se.fcvaxjo.api.repository.LeaveRequestRepository;
import se.fcvaxjo.api.repository.MatchAttendanceRepository;
import se.fcvaxjo.api.repository.MatchRepository;

/**
 * The Match adapter for the Aktivitet seam (issue #245).
 * A match's end time is optional (issue #219). With one it freezes 6 hours after it,
 * like a training. Without one it freezes 8 hours after kickoff: about 2 hours of match
 * plus the same 6 hours.
 */
public class MatchActivity implements Activity {

    /** An open match with no end time freezes by itself this long after kickoff. */
    public static final long AUTO_FREEZE_HOURS_AFTER_KICKOFF = 8;

    private Match match;
    private final MatchRepository matchRepository;
    private final MatchAttendanceRepository attendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;

    public MatchActivity(
            Match match,
            MatchRepository matchRepository,
            MatchAttendanceRepository attendanceRepository,
            LeaveRequestRepository leaveRequestRepository) {
        this.match = match;
        this.matchRepository = matchRepository;
        this.attendanceRepository = attendanceRepository;
        this.leaveRequestRepository = leaveRequestRepository;
    }

    /** The match, as saved after a freeze. */
    public Match match() {
        return match;
    }

    @Override
    public Long id() {
        return match.getId();
    }

    @Override
    public Long teamId() {
        return match.getTeamId();
    }

    @Override
    public LocalDateTime startsAt() {
        return match.getKickoffAt();
    }

    @Override
    public boolean isCancelled() {
        return match.statusOrScheduled() == MatchStatus.CANCELLED;
    }

    @Override
    public LocalDateTime attendanceLockedAt() {
        return match.getAttendanceLockedAt();
    }

    /** Counts from the end time when there is one, otherwise from kickoff. */
    @Override
    public LocalDateTime autoFreezeAt() {
        if (match.getEndsAt() != null) {
            return match.getEndsAt().plusHours(AUTO_FREEZE_HOURS_AFTER_END);
        }
        return match.getKickoffAt().plusHours(AUTO_FREEZE_HOURS_AFTER_KICKOFF);
    }

    @Override
    public String noun() {
        return "matchen";
    }

    @Override
    public List<AttendanceRow> savedRows() {
        List<AttendanceRow> rows = new ArrayList<>();
        for (MatchAttendance saved : attendanceRepository.findByMatchId(match.getId())) {
            rows.add(new AttendanceRow(saved.getPlayerUserId(), saved.getStatus()));
        }
        return rows;
    }

    @Override
    public AttendanceRow saveRow(Long playerUserId, AttendanceStatus status) {
        MatchAttendance row = attendanceRepository
                .findByMatchIdAndPlayerUserId(match.getId(), playerUserId)
                .orElseGet(() -> {
                    MatchAttendance created = new MatchAttendance();
                    created.setMatchId(match.getId());
                    created.setPlayerUserId(playerUserId);
                    return created;
                });
        row.setStatus(status);
        MatchAttendance saved = attendanceRepository.save(row);
        return new AttendanceRow(saved.getPlayerUserId(), saved.getStatus());
    }

    @Override
    public void deleteRow(Long playerUserId) {
        attendanceRepository.findByMatchIdAndPlayerUserId(match.getId(), playerUserId)
                .ifPresent(attendanceRepository::delete);
    }

    @Override
    public boolean hasApprovedLeave(Long playerUserId) {
        return leaveRequestRepository.existsByPlayerUserIdAndMatchIdAndStatus(
                playerUserId, match.getId(), LeaveRequestStatus.APPROVED);
    }

    @Override
    public boolean hasLeaveRequest(Long playerUserId) {
        return leaveRequestRepository.existsByPlayerUserIdAndMatchId(playerUserId, match.getId());
    }

    @Override
    public void lockAttendance(LocalDateTime at) {
        match.setAttendanceLockedAt(at);
        match = matchRepository.save(match);
    }
}
