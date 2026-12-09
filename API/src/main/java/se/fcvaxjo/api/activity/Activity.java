package se.fcvaxjo.api.activity;

import java.time.LocalDateTime;
import java.util.List;

import se.fcvaxjo.api.model.AttendanceStatus;

/**
 * An Aktivitet (GLOSSARY.md): a Träning or a Match, as Närvaro sees it (issue #245).
 *
 * AttendanceRoster holds the Närvaro rules (ADR 0010) once, and works only through
 * this interface. TrainingActivity and MatchActivity are the two adapters. They know
 * the entity and its tables. The rules do not.
 *
 * An adapter does no access checks. The service that built it has already checked
 * who may see or change the activity.
 */
public interface Activity {

    /** An open activity freezes by itself this long after it ends (ADR 0010, issue #219). */
    long AUTO_FREEZE_HOURS_AFTER_END = 6;

    Long id();

    /** The Lag the activity belongs to. Its active players are the live list. */
    Long teamId();

    /** Training start or match kickoff, club wall-clock time. Attendance opens from it. */
    LocalDateTime startsAt();

    /** Inställd. A cancelled activity is never auto-frozen and cannot be marked or locked. */
    boolean isCancelled();

    /** null while the list is open. */
    LocalDateTime attendanceLockedAt();

    /** The freeze limit: an open, not cancelled activity freezes by itself after this time. */
    LocalDateTime autoFreezeAt();

    /** "training" or "match", for the error texts. */
    String noun();

    /** The saved attendance rows, in the order the table gives them. */
    List<AttendanceRow> savedRows();

    /** Creates or updates one player's row. status is null only in the lock safety net. */
    AttendanceRow saveRow(Long playerUserId, AttendanceStatus status);

    void deleteRow(Long playerUserId);

    /** True when the player has an approved Ledighetsbegäran for this activity (issue #213). */
    boolean hasApprovedLeave(Long playerUserId);

    /** True when the player has any Ledighetsbegäran for this activity, whatever its status (issue #247). */
    boolean hasLeaveRequest(Long playerUserId);

    /** Sets attendanceLockedAt and saves the activity. */
    void lockAttendance(LocalDateTime at);
}
