package se.fcvaxjo.api.service;

import java.time.LocalDateTime;
import java.time.ZoneId;

import org.springframework.stereotype.Component;

import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.model.ClubRole;

/**
 * A training or match may not be given a start time that has already passed
 * (issue #115). Both date and clock time count, in Swedish time.
 * ADMIN is exempt and may set any time, for example to fix old history.
 *
 * The caller decides when to ask: on create, and on update only when the
 * start time really changes, so fixing the place on an old training still works.
 *
 * It also holds the opening of the attendance window (issue #124): attendance
 * may be marked or frozen ("Klar") only from 30 minutes before start. The window
 * closes by the auto-freeze in AttendanceRoster.
 */
@Component
public class ActivityStartRule {

    /**
     * Kept only for LeaveRequestService until it moves to ClubTime (issue #247).
     * New code uses ClubTime.ZONE.
     */
    static final ZoneId CLUB_ZONE = ClubTime.ZONE;

    static final String START_IN_PAST =
            "Starttiden har redan passerat. Välj en tid som inte har varit.";

    /** Attendance opens this long before a training or match starts. */
    public static final long ATTENDANCE_OPENS_MINUTES_BEFORE_START = 30;

    static final String ATTENDANCE_NOT_OPEN =
            "Närvaron öppnar 30 minuter före start.";

    private final ClubTime clubTime;

    public ActivityStartRule(ClubTime clubTime) {
        this.clubTime = clubTime;
    }

    public void assertNotInPast(ClubRole callerRole, LocalDateTime startsAt) {
        if (callerRole != null && callerRole.canSetPastActivityTime()) {
            return;
        }
        if (isInPast(startsAt)) {
            throw new BadRequestException(START_IN_PAST);
        }
    }

    /** True when startsAt is before now in Swedish time. The training series uses it to skip old dates. */
    public boolean isInPast(LocalDateTime startsAt) {
        return clubTime.isPast(startsAt);
    }

    /**
     * True from the start minute on, in Swedish time: now is not before startsAt.
     * A Ledighetsbegäran may only be made while this is false (issue #247).
     */
    public boolean hasStarted(LocalDateTime startsAt) {
        return !clubTime.now().isBefore(startsAt);
    }

    /**
     * Throws 400 when it is earlier than 30 minutes before startsAt (Swedish time).
     * Applies to every role: attendance for something that has not happened is wrong.
     */
    public void assertAttendanceOpen(LocalDateTime startsAt) {
        LocalDateTime opensAt = startsAt.minusMinutes(ATTENDANCE_OPENS_MINUTES_BEFORE_START);
        if (clubTime.now().isBefore(opensAt)) {
            throw new BadRequestException(ATTENDANCE_NOT_OPEN);
        }
    }
}
