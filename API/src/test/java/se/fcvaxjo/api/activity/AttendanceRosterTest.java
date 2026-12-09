package se.fcvaxjo.api.activity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.HashSet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.AttendanceStatus;
import se.fcvaxjo.api.model.LeaveRequestStatus;
import se.fcvaxjo.api.model.Match;
import se.fcvaxjo.api.model.MatchAttendance;
import se.fcvaxjo.api.model.MatchStatus;
import se.fcvaxjo.api.model.Role;
import se.fcvaxjo.api.model.Training;
import se.fcvaxjo.api.model.TrainingAttendance;
import se.fcvaxjo.api.model.TrainingStatus;
import se.fcvaxjo.api.repository.LeaveRequestRepository;
import se.fcvaxjo.api.repository.MatchAttendanceRepository;
import se.fcvaxjo.api.repository.MatchRepository;
import se.fcvaxjo.api.repository.RoleRepository;
import se.fcvaxjo.api.repository.TrainingAttendanceRepository;
import se.fcvaxjo.api.repository.TrainingRepository;
import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.support.TestClock;

/**
 * The Närvaro rules (ADR 0010) through AttendanceRoster, run against both Aktivitet
 * adapters with a fixed clock (issue #245). The repositories are mocks backed by a map,
 * so a test reads like "mark, then lock, then read".
 *
 * Both activities start 2026-11-06 18:00 Swedish time (17:00 UTC) on team 10.
 * The training ends 19:30. The match has no end time unless a test gives it one.
 */
class AttendanceRosterTest {

    private static final Long TEAM = 10L;
    private static final Long PLAYER_A = 30L;
    private static final Long PLAYER_B = 31L;
    private static final Long PLAYER_LATE = 32L;
    private static final Long PLAYER_ROLE = 3L;

    private static final LocalDateTime START = LocalDateTime.of(2026, 11, 6, 18, 0);
    private static final LocalDateTime TRAINING_END = LocalDateTime.of(2026, 11, 6, 19, 30);

    private final TestClock clock = new TestClock();
    private final UserRepository users = mock(UserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final List<AppUser> team = new ArrayList<>();
    private AttendanceRoster roster;

    @BeforeEach
    void setUp() {
        Role player = new Role();
        player.setId(PLAYER_ROLE);
        player.setName("PLAYER");
        when(roles.findByName("PLAYER")).thenReturn(Optional.of(player));
        when(users.findByTeamIdAndActiveTrue(TEAM)).thenAnswer(call -> List.copyOf(team));
        team.add(player(PLAYER_A));
        team.add(player(PLAYER_B));
        ClubTime clubTime = new ClubTime(clock);
        roster = new AttendanceRoster(users, roles, new ActivityStartRule(clubTime), clubTime);
        moveClockTo(START);
    }

    // ---- the live list ----

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void openList_showsTodaysPlayersUnmarked(String kind) {
        Kind k = kind(kind);

        List<AttendanceRow> list = roster.currentList(k.activity());

        assertEquals(List.of(new AttendanceRow(PLAYER_A, null), new AttendanceRow(PLAYER_B, null)), list);
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void openList_followsTheTeam_frozenListDoesNot(String kind) {
        Kind k = kind(kind);
        roster.mark(k.activity(), PLAYER_A, "PRESENT");
        roster.mark(k.activity(), PLAYER_B, "absent");
        roster.lock(k.activity());

        team.add(player(PLAYER_LATE));
        team.removeIf(user -> user.getId().equals(PLAYER_B));

        assertEquals(
                List.of(new AttendanceRow(PLAYER_A, AttendanceStatus.PRESENT),
                        new AttendanceRow(PLAYER_B, AttendanceStatus.ABSENT)),
                roster.currentList(k.activity()));
    }

    // ---- marking ----

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void mark_savesTheRow(String kind) {
        Kind k = kind(kind);

        AttendanceRow row = roster.mark(k.activity(), PLAYER_A, "PRESENT");

        assertEquals(new AttendanceRow(PLAYER_A, AttendanceStatus.PRESENT), row);
        assertEquals(AttendanceStatus.PRESENT, k.rows.get(PLAYER_A));
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void mark_rejectsPlayerNotOnTheLiveList(String kind) {
        Kind k = kind(kind);

        assertMessage("Spelaren finns inte på närvarolistan för den här " + definiteNoun(kind) + ".",
                () -> roster.mark(k.activity(), 99L, "PRESENT"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void mark_rejectsMissingOrUnknownStatus(String kind) {
        Kind k = kind(kind);

        assertMessage("Välj en status: PRESENT, ABSENT eller EXCUSED.",
                () -> roster.mark(k.activity(), PLAYER_A, " "));
        assertMessage("Okänd status. Använd PRESENT, ABSENT eller EXCUSED.",
                () -> roster.mark(k.activity(), PLAYER_A, "LATE"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void mark_onFrozenList_isRejected(String kind) {
        Kind k = kind(kind);
        roster.mark(k.activity(), PLAYER_A, "PRESENT");
        roster.mark(k.activity(), PLAYER_B, "PRESENT");
        roster.lock(k.activity());

        assertMessage("Närvarolistan för den här " + definiteNoun(kind) + " är låst och kan inte längre ändras.",
                () -> roster.mark(k.activity(), PLAYER_A, "ABSENT"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void markAndLock_onCancelledActivity_areRejected(String kind) {
        Kind k = kind(kind);
        k.cancel();

        assertMessage("Den här " + definiteNoun(kind) + " är inställd.", () -> roster.mark(k.activity(), PLAYER_A, "PRESENT"));
        assertMessage("Den här " + definiteNoun(kind) + " är inställd.", () -> roster.lock(k.activity()));
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void markAndLock_before30MinutesBeforeStart_areRejected(String kind) {
        Kind k = kind(kind);
        moveClockTo(START.minusMinutes(31));

        assertMessage(ActivityStartRule.ATTENDANCE_NOT_OPEN,
                () -> roster.mark(k.activity(), PLAYER_A, "PRESENT"));
        assertMessage(ActivityStartRule.ATTENDANCE_NOT_OPEN, () -> roster.lock(k.activity()));
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void approvedLeave_keepsThePlayerExcused(String kind) {
        Kind k = kind(kind);
        k.approvedLeave.add(PLAYER_A);

        assertMessage(AttendanceRoster.APPROVED_LEAVE_KEEPS_EXCUSED,
                () -> roster.mark(k.activity(), PLAYER_A, "PRESENT"));
        assertEquals(AttendanceStatus.EXCUSED, roster.mark(k.activity(), PLAYER_A, "EXCUSED").status());
    }

    // ---- Spara and lock ----

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void lock_needsEveryLivePlayerMarked(String kind) {
        Kind k = kind(kind);
        roster.mark(k.activity(), PLAYER_A, "PRESENT");

        assertMessage(AttendanceRoster.SOMEONE_UNMARKED, () -> roster.lock(k.activity()));
        assertNull(k.lockedAt());
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void lock_freezesNow_andAgainChangesNothing(String kind) {
        Kind k = kind(kind);
        roster.mark(k.activity(), PLAYER_A, "PRESENT");
        roster.mark(k.activity(), PLAYER_B, "ABSENT");

        roster.lock(k.activity());
        assertEquals(START, k.lockedAt());

        moveClockTo(START.plusMinutes(10));
        roster.lock(k.activity());
        assertEquals(START, k.lockedAt());
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void lock_removesRowsForPlayersWhoLeftTheTeam(String kind) {
        Kind k = kind(kind);
        roster.mark(k.activity(), PLAYER_A, "PRESENT");
        roster.mark(k.activity(), PLAYER_B, "PRESENT");
        team.removeIf(user -> user.getId().equals(PLAYER_B));

        roster.lock(k.activity());

        assertEquals(Set.of(PLAYER_A), k.rows.keySet());
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void lock_teamWithNoPlayers_freezesRightAway(String kind) {
        Kind k = kind(kind);
        team.clear();

        roster.lock(k.activity());

        assertNotNull(k.lockedAt());
    }

    // ---- auto-freeze ----

    @Test
    void training_freezes6HoursAfterItEnds_keepingOnlySavedRows() {
        Kind k = kind("training");
        roster.mark(k.activity(), PLAYER_A, "PRESENT");
        LocalDateTime limit = TRAINING_END.plusHours(6);

        moveClockTo(limit);
        roster.freezeIfDue(k.activity());
        assertNull(k.lockedAt());

        moveClockTo(limit.plusMinutes(1));
        roster.freezeIfDue(k.activity());
        assertEquals(limit.plusMinutes(1), k.lockedAt());
        assertEquals(List.of(new AttendanceRow(PLAYER_A, AttendanceStatus.PRESENT)),
                roster.currentList(k.activity()));
    }

    @Test
    void match_withNoEndTime_freezes8HoursAfterKickoff() {
        Kind k = kind("match");
        LocalDateTime limit = START.plusHours(8);

        moveClockTo(limit);
        roster.freezeIfDue(k.activity());
        assertNull(k.lockedAt());

        moveClockTo(limit.plusMinutes(1));
        roster.freezeIfDue(k.activity());
        assertEquals(limit.plusMinutes(1), k.lockedAt());
    }

    @Test
    void match_withEndTime_freezes6HoursAfterItEnds() {
        MatchKind k = new MatchKind();
        k.match.setEndsAt(START.plusHours(3));
        LocalDateTime limit = START.plusHours(3 + 6);

        moveClockTo(START.plusHours(8).plusMinutes(1));
        roster.freezeIfDue(k.activity());
        assertNull(k.lockedAt());

        moveClockTo(limit.plusMinutes(1));
        roster.freezeIfDue(k.activity());
        assertEquals(limit.plusMinutes(1), k.lockedAt());
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void cancelledActivity_isNeverAutoFrozen(String kind) {
        Kind k = kind(kind);
        k.cancel();

        moveClockTo(START.plusDays(3));
        roster.freezeIfDue(k.activity());

        assertNull(k.lockedAt());
    }

    // ---- approved leave (issue #247) ----

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void excuseForApprovedLeave_createsTheRowBeforeTheWindowOpens(String kind) {
        Kind k = kind(kind);
        moveClockTo(START.minusDays(2));

        AttendanceRow row = roster.excuseForApprovedLeave(k.activity(), PLAYER_A);

        assertEquals(new AttendanceRow(PLAYER_A, AttendanceStatus.EXCUSED), row);
        assertEquals(AttendanceStatus.EXCUSED, k.rows.get(PLAYER_A));
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void excuseForApprovedLeave_overwritesAnEarlierMark(String kind) {
        Kind k = kind(kind);
        roster.mark(k.activity(), PLAYER_A, "ABSENT");

        roster.excuseForApprovedLeave(k.activity(), PLAYER_A);

        assertEquals(AttendanceStatus.EXCUSED, k.rows.get(PLAYER_A));
    }

    @ParameterizedTest
    @ValueSource(strings = { "training", "match" })
    void excuseForApprovedLeave_neverWritesToALockedList(String kind) {
        Kind k = kind(kind);
        roster.mark(k.activity(), PLAYER_A, "PRESENT");
        roster.mark(k.activity(), PLAYER_B, "PRESENT");
        roster.lock(k.activity());

        assertThrows(IllegalStateException.class, () -> roster.excuseForApprovedLeave(k.activity(), PLAYER_A));
        assertEquals(AttendanceStatus.PRESENT, k.rows.get(PLAYER_A));
    }

    // ---- helpers ----

    private void moveClockTo(LocalDateTime swedishTime) {
        Instant instant = ClubTime.toInstant(swedishTime);
        clock.set(instant);
    }

    private static AppUser player(Long id) {
        AppUser user = new AppUser();
        user.setId(id);
        user.setRoleId(PLAYER_ROLE);
        user.setTeamId(TEAM);
        user.setActive(true);
        return user;
    }

    private static void assertMessage(String expected, Runnable call) {
        BadRequestException ex = assertThrows(BadRequestException.class, call::run);
        assertEquals(expected, ex.getMessage());
    }

    private String definiteNoun(String kind) {
        return kind.equals("training") ? "träningen" : "matchen";
    }

    private Kind kind(String name) {
        return name.equals("training") ? new TrainingKind() : new MatchKind();
    }

    /** One activity and its attendance table, kept in a map. A fresh adapter per call, like a new request. */
    private abstract static class Kind {
        final Map<Long, AttendanceStatus> rows = new LinkedHashMap<>();
        final Set<Long> approvedLeave = new HashSet<>();

        abstract Activity activity();

        abstract LocalDateTime lockedAt();

        abstract void cancel();
    }

    private static final class TrainingKind extends Kind {
        final Training training = new Training();
        final TrainingRepository trainings = mock(TrainingRepository.class);
        final TrainingAttendanceRepository table = mock(TrainingAttendanceRepository.class);
        final LeaveRequestRepository leave = mock(LeaveRequestRepository.class);

        TrainingKind() {
            training.setId(100L);
            training.setTeamId(TEAM);
            training.setStartsAt(START);
            training.setEndsAt(TRAINING_END);
            training.setStatus(TrainingStatus.SCHEDULED);
            when(trainings.save(any(Training.class))).thenAnswer(call -> call.getArgument(0));
            when(table.findByTrainingId(100L)).thenAnswer(call -> {
                List<TrainingAttendance> saved = new ArrayList<>();
                rows.forEach((player, status) -> saved.add(row(player, status)));
                return saved;
            });
            when(table.findByTrainingIdAndPlayerUserId(eq(100L), anyLong())).thenAnswer(call -> {
                Long player = call.getArgument(1);
                return rows.containsKey(player) ? Optional.of(row(player, rows.get(player))) : Optional.empty();
            });
            when(table.save(any(TrainingAttendance.class))).thenAnswer(call -> {
                TrainingAttendance row = call.getArgument(0);
                rows.put(row.getPlayerUserId(), row.getStatus());
                return row;
            });
            doAnswer(call -> rows.remove(((TrainingAttendance) call.getArgument(0)).getPlayerUserId()))
                    .when(table).delete(any(TrainingAttendance.class));
            when(leave.existsByPlayerUserIdAndTrainingIdAndStatus(anyLong(), eq(100L), eq(LeaveRequestStatus.APPROVED)))
                    .thenAnswer(call -> approvedLeave.contains(call.getArgument(0)));
        }

        private static TrainingAttendance row(Long player, AttendanceStatus status) {
            TrainingAttendance row = new TrainingAttendance();
            row.setId(1000L + player);
            row.setTrainingId(100L);
            row.setPlayerUserId(player);
            row.setStatus(status);
            return row;
        }

        @Override
        Activity activity() {
            return new TrainingActivity(training, trainings, table, leave);
        }

        @Override
        LocalDateTime lockedAt() {
            return training.getAttendanceLockedAt();
        }

        @Override
        void cancel() {
            training.setStatus(TrainingStatus.CANCELLED);
        }
    }

    private static final class MatchKind extends Kind {
        final Match match = new Match();
        final MatchRepository matches = mock(MatchRepository.class);
        final MatchAttendanceRepository table = mock(MatchAttendanceRepository.class);
        final LeaveRequestRepository leave = mock(LeaveRequestRepository.class);

        MatchKind() {
            match.setId(200L);
            match.setTeamId(TEAM);
            match.setKickoffAt(START);
            match.setStatus(MatchStatus.SCHEDULED);
            when(matches.save(any(Match.class))).thenAnswer(call -> call.getArgument(0));
            when(table.findByMatchId(200L)).thenAnswer(call -> {
                List<MatchAttendance> saved = new ArrayList<>();
                rows.forEach((player, status) -> saved.add(row(player, status)));
                return saved;
            });
            when(table.findByMatchIdAndPlayerUserId(eq(200L), anyLong())).thenAnswer(call -> {
                Long player = call.getArgument(1);
                return rows.containsKey(player) ? Optional.of(row(player, rows.get(player))) : Optional.empty();
            });
            when(table.save(any(MatchAttendance.class))).thenAnswer(call -> {
                MatchAttendance row = call.getArgument(0);
                rows.put(row.getPlayerUserId(), row.getStatus());
                return row;
            });
            doAnswer(call -> rows.remove(((MatchAttendance) call.getArgument(0)).getPlayerUserId()))
                    .when(table).delete(any(MatchAttendance.class));
            when(leave.existsByPlayerUserIdAndMatchIdAndStatus(anyLong(), eq(200L), eq(LeaveRequestStatus.APPROVED)))
                    .thenAnswer(call -> approvedLeave.contains(call.getArgument(0)));
        }

        private static MatchAttendance row(Long player, AttendanceStatus status) {
            MatchAttendance row = new MatchAttendance();
            row.setId(2000L + player);
            row.setMatchId(200L);
            row.setPlayerUserId(player);
            row.setStatus(status);
            return row;
        }

        @Override
        Activity activity() {
            return new MatchActivity(match, matches, table, leave);
        }

        @Override
        LocalDateTime lockedAt() {
            return match.getAttendanceLockedAt();
        }

        @Override
        void cancel() {
            match.setStatus(MatchStatus.CANCELLED);
        }
    }
}
