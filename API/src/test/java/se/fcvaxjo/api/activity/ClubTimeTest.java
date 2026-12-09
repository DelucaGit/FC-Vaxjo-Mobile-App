package se.fcvaxjo.api.activity;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.support.TestClock;

/**
 * Club time (issue #248) with a fixed UTC clock. Summer time in Sweden starts on
 * 2026-03-29 (02:00 CET becomes 03:00 CEST, at 01:00 UTC) and ends on 2026-10-25
 * (03:00 CEST becomes 02:00 CET, at 01:00 UTC).
 */
class ClubTimeTest {

    private final TestClock clock = new TestClock();
    private final ClubTime clubTime = new ClubTime(clock);
    private final ActivityStartRule startRule = new ActivityStartRule(clubTime);

    // ---- now ----

    @Test
    void now_inWinter_isUtcPlusOne() {
        clock.set(Instant.parse("2026-01-01T12:00:00Z"));
        assertEquals(LocalDateTime.of(2026, 1, 1, 13, 0), clubTime.now());
    }

    @Test
    void now_inSummer_isUtcPlusTwo() {
        clock.set(Instant.parse("2026-07-01T12:00:00Z"));
        assertEquals(LocalDateTime.of(2026, 7, 1, 14, 0), clubTime.now());
    }

    @Test
    void now_whenSummerTimeStarts_jumpsFrom0159To0300() {
        clock.set(Instant.parse("2026-03-29T00:59:00Z"));
        assertEquals(LocalDateTime.of(2026, 3, 29, 1, 59), clubTime.now());
        clock.set(Instant.parse("2026-03-29T01:00:00Z"));
        assertEquals(LocalDateTime.of(2026, 3, 29, 3, 0), clubTime.now());
    }

    @Test
    void now_whenSummerTimeEnds_shows0230Twice() {
        clock.set(Instant.parse("2026-10-25T00:30:00Z"));
        assertEquals(LocalDateTime.of(2026, 10, 25, 2, 30), clubTime.now());
        clock.set(Instant.parse("2026-10-25T01:30:00Z"));
        assertEquals(LocalDateTime.of(2026, 10, 25, 2, 30), clubTime.now());
    }

    // ---- today and start of today (Kommande / Tidigare) ----

    @Test
    void today_isTheSwedishDate_notTheUtcDate() {
        clock.set(Instant.parse("2026-06-30T22:30:00Z"));
        assertEquals(LocalDate.of(2026, 7, 1), clubTime.today());
        assertEquals(LocalDateTime.of(2026, 7, 1, 0, 0), clubTime.startOfToday());
    }

    @Test
    void startOfToday_onTheDaySummerTimeStarts() {
        clock.set(Instant.parse("2026-03-28T23:30:00Z"));
        assertEquals(LocalDateTime.of(2026, 3, 29, 0, 0), clubTime.startOfToday());
        clock.set(Instant.parse("2026-03-29T21:59:00Z"));
        assertEquals(LocalDateTime.of(2026, 3, 29, 0, 0), clubTime.startOfToday());
        clock.set(Instant.parse("2026-03-29T22:00:00Z"));
        assertEquals(LocalDateTime.of(2026, 3, 30, 0, 0), clubTime.startOfToday());
    }

    @Test
    void startOfToday_onTheDaySummerTimeEnds() {
        clock.set(Instant.parse("2026-10-24T22:30:00Z"));
        assertEquals(LocalDateTime.of(2026, 10, 25, 0, 0), clubTime.startOfToday());
        clock.set(Instant.parse("2026-10-25T22:59:00Z"));
        assertEquals(LocalDateTime.of(2026, 10, 25, 0, 0), clubTime.startOfToday());
        clock.set(Instant.parse("2026-10-25T23:00:00Z"));
        assertEquals(LocalDateTime.of(2026, 10, 26, 0, 0), clubTime.startOfToday());
    }

    // ---- isPast ----

    @Test
    void isPast_nowItselfIsNotPast_aMinuteEarlierIs() {
        clock.set(Instant.parse("2026-03-29T01:00:00Z"));
        assertFalse(clubTime.isPast(LocalDateTime.of(2026, 3, 29, 3, 0)));
        assertTrue(clubTime.isPast(LocalDateTime.of(2026, 3, 29, 1, 59)));
    }

    @Test
    void isPast_whenSummerTimeEnds_comparesWallClockTimes() {
        // 02:45 CET, the second time 02:45 happens. 02:30 is behind on the wall clock.
        clock.set(Instant.parse("2026-10-25T01:45:00Z"));
        assertTrue(clubTime.isPast(LocalDateTime.of(2026, 10, 25, 2, 30)));
        assertFalse(clubTime.isPast(LocalDateTime.of(2026, 10, 25, 3, 0)));
    }

    // ---- conversions ----

    @Test
    void toInstant_andBack_inWinterAndSummer() {
        assertEquals(Instant.parse("2026-01-01T12:00:00Z"),
                ClubTime.toInstant(LocalDateTime.of(2026, 1, 1, 13, 0)));
        assertEquals(Instant.parse("2026-07-01T12:00:00Z"),
                ClubTime.toInstant(LocalDateTime.of(2026, 7, 1, 14, 0)));
        assertEquals(LocalDateTime.of(2026, 12, 12, 14, 0),
                ClubTime.toClubTime(Instant.parse("2026-12-12T13:00:00Z")));
    }

    @Test
    void toInstant_aTimeThatDoesNotExist_isMovedAnHourForward() {
        // 02:30 on 2026-03-29 never happens. It becomes 03:30 CEST.
        assertEquals(Instant.parse("2026-03-29T01:30:00Z"),
                ClubTime.toInstant(LocalDateTime.of(2026, 3, 29, 2, 30)));
    }

    @Test
    void toInstant_aTimeThatHappensTwice_isTheSummerTimeOne() {
        assertEquals(Instant.parse("2026-10-25T00:30:00Z"),
                ClubTime.toInstant(LocalDateTime.of(2026, 10, 25, 2, 30)));
    }

    // ---- rules built on club time (ActivityStartRule) ----

    @Test
    void attendanceWindow_opens30WallClockMinutesBeforeStart_whenSummerTimeStarts() {
        LocalDateTime startsAt = LocalDateTime.of(2026, 3, 29, 3, 15);
        // 01:59 CET: earlier than 02:45 on the wall clock, so still closed.
        clock.set(Instant.parse("2026-03-29T00:59:00Z"));
        assertThrows(BadRequestException.class, () -> startRule.assertAttendanceOpen(startsAt));
        // One real minute later it is 03:00 CEST, past 02:45, so open.
        clock.set(Instant.parse("2026-03-29T01:00:00Z"));
        assertDoesNotThrow(() -> startRule.assertAttendanceOpen(startsAt));
    }

    @Test
    void attendanceWindow_whenSummerTimeEnds() {
        LocalDateTime startsAt = LocalDateTime.of(2026, 10, 25, 3, 0);
        clock.set(Instant.parse("2026-10-25T00:29:00Z")); // 02:29 CEST
        assertThrows(BadRequestException.class, () -> startRule.assertAttendanceOpen(startsAt));
        clock.set(Instant.parse("2026-10-25T00:30:00Z")); // 02:30 CEST
        assertDoesNotThrow(() -> startRule.assertAttendanceOpen(startsAt));
    }

    @Test
    void startInPast_usesClubTime_andAdminIsExempt() {
        clock.set(Instant.parse("2026-10-25T01:30:00Z")); // 02:30 CET
        LocalDateTime earlier = LocalDateTime.of(2026, 10, 25, 2, 0);
        assertThrows(BadRequestException.class,
                () -> startRule.assertNotInPast(ClubRole.COACH, earlier));
        assertDoesNotThrow(() -> startRule.assertNotInPast(ClubRole.ADMIN, earlier));
        assertDoesNotThrow(() -> startRule.assertNotInPast(
                ClubRole.COACH, LocalDateTime.of(2026, 10, 25, 2, 30)));
    }
}
