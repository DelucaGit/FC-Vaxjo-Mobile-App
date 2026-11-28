package se.fcvaxjo.api.service;

import org.springframework.stereotype.Service;

import se.fcvaxjo.api.model.Match;
import se.fcvaxjo.api.repository.LeaveRequestRepository;
import se.fcvaxjo.api.repository.MatchAttendanceRepository;
import se.fcvaxjo.api.repository.MatchRepository;

/**
 * Temporary bridge (issue #245). The Närvaro rules now live in AttendanceRoster, behind
 * the Aktivitet seam. Only MyScheduleService still calls this, for the lazy auto-freeze.
 * Delete this class when MyScheduleService uses AttendanceRoster with a MatchActivity.
 */
@Service
public class MatchAttendanceRoster {

    private final AttendanceRoster attendance;
    private final MatchRepository matchRepository;
    private final MatchAttendanceRepository attendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;

    public MatchAttendanceRoster(
            AttendanceRoster attendance,
            MatchRepository matchRepository,
            MatchAttendanceRepository attendanceRepository,
            LeaveRequestRepository leaveRequestRepository) {
        this.attendance = attendance;
        this.matchRepository = matchRepository;
        this.attendanceRepository = attendanceRepository;
        this.leaveRequestRepository = leaveRequestRepository;
    }

    /** See AttendanceRoster.freezeIfDue. Returns the match as saved. */
    public Match freezeIfDue(Match match) {
        MatchActivity activity = new MatchActivity(
                match, matchRepository, attendanceRepository, leaveRequestRepository);
        attendance.freezeIfDue(activity);
        return activity.match();
    }
}
