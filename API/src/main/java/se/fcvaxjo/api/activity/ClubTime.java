package se.fcvaxjo.api.activity;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import org.springframework.stereotype.Component;

/**
 * Club time (issue #248): the one place that knows the club's time zone and what "now" is.
 *
 * Activity times are club wall-clock times in Sweden, stored without a zone (ADR 0010).
 * "Now" comes from the injected {@link Clock}, so tests can move it (TestClock).
 * The clock itself is UTC; this class turns its instant into Swedish wall-clock time,
 * so summer time (CEST) and winter time (CET) are handled here and nowhere else.
 */
@Component
public class ClubTime {

    /** The club's time zone. Every activity time is a wall-clock time in this zone. */
    public static final ZoneId ZONE = ZoneId.of("Europe/Stockholm");

    private final Clock clock;

    public ClubTime(Clock clock) {
        this.clock = clock;
    }

    /** Now, as a club wall-clock time. */
    public LocalDateTime now() {
        return toClubTime(clock.instant());
    }

    /** Today's date in Sweden. */
    public LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZONE);
    }

    /** Midnight at the start of today in Sweden. "Kommande" lists start here (issue #116). */
    public LocalDateTime startOfToday() {
        return today().atStartOfDay();
    }

    /** True when the club time is before now. Now itself is not in the past. */
    public boolean isPast(LocalDateTime clubTime) {
        return clubTime.isBefore(now());
    }

    /** An instant as a club wall-clock time. */
    public static LocalDateTime toClubTime(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZONE);
    }

    /**
     * A club wall-clock time as an instant. On the night summer time starts, 02:00-02:59
     * does not exist; such a time is moved one hour forward. On the night it ends,
     * 02:00-02:59 happens twice; the earlier (summer time) one is used.
     */
    public static Instant toInstant(LocalDateTime clubTime) {
        return clubTime.atZone(ZONE).toInstant();
    }

    /**
     * A club wall-clock time with Sweden's UTC offset at that moment (issue #253):
     * +01:00 in winter, +02:00 in summer. This is how the API sends every time in a response,
     * so the app gets the moment without knowing Swedish time-zone rules.
     * Gap and overlap times are resolved as in {@link #toInstant(LocalDateTime)}.
     */
    public static OffsetDateTime withOffset(LocalDateTime clubTime) {
        return clubTime.atZone(ZONE).toOffsetDateTime();
    }

    /** A moment with any offset, as a club wall-clock time. 15:30Z becomes 17:30 in summer. */
    public static LocalDateTime toClubTime(OffsetDateTime moment) {
        return toClubTime(moment.toInstant());
    }
}
