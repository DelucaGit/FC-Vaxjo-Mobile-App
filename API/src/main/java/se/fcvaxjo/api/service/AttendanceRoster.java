package se.fcvaxjo.api.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.AttendanceStatus;
import se.fcvaxjo.api.model.Role;
import se.fcvaxjo.api.repository.RoleRepository;
import se.fcvaxjo.api.repository.UserRepository;

/**
 * Närvaro for any Aktivitet (issue #245): the live list, marking, "Spara" and lock,
 * auto-freeze, and keeping Ledig for approved leave. The rules are in ADR 0010.
 * It replaces the two copies that were in TrainingAttendanceRoster and MatchAttendanceRoster.
 *
 * Open activity: the active players on the team right now, with their saved status.
 * Frozen activity: exactly the saved rows, nothing else.
 *
 * This class does no access checks. TrainingService and MatchService check who may
 * see or change the activity before they call it.
 */
@Service
public class AttendanceRoster {

    /** Issue #213: an approved leave request keeps the player EXCUSED. */
    static final String APPROVED_LEAVE_KEEPS_EXCUSED =
            "Spelaren har godkänd ledighet och står som ledig. Det går inte att ändra.";

    static final String SOMEONE_UNMARKED =
            "All players must be marked before the attendance list can be frozen";

    /** Activity times are club wall-clock times in Sweden, stored without a zone. */
    static final ZoneId CLUB_ZONE = ZoneId.of("Europe/Stockholm");

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final ActivityStartRule startRule;
    private final Clock clock;

    public AttendanceRoster(
            UserRepository userRepository,
            RoleRepository roleRepository,
            ActivityStartRule startRule,
            Clock clock) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.startRule = startRule;
        this.clock = clock;
    }

    /**
     * Lazy auto-freeze. Call this before reading or changing an activity.
     * An activity that is open, not cancelled, and past its freeze limit is frozen
     * with the rows it already has. Nothing is added or removed, because "now" may be
     * days later and today's team is not the team that played.
     */
    @Transactional
    public void freezeIfDue(Activity activity) {
        if (activity.attendanceLockedAt() != null || activity.isCancelled()) {
            return;
        }
        LocalDateTime now = now();
        if (now.isAfter(activity.autoFreezeAt())) {
            activity.lockAttendance(now);
        }
    }

    /**
     * The list to show. Rows with status null are players who are on the live list
     * but have not been marked yet. They are not saved here.
     */
    public List<AttendanceRow> currentList(Activity activity) {
        List<AttendanceRow> saved = activity.savedRows();
        if (activity.attendanceLockedAt() != null) {
            return saved;
        }
        Map<Long, AttendanceRow> savedByPlayer = new HashMap<>();
        for (AttendanceRow row : saved) {
            savedByPlayer.put(row.playerUserId(), row);
        }
        List<AttendanceRow> list = new ArrayList<>();
        for (AppUser player : livePlayers(activity.teamId())) {
            AttendanceRow row = savedByPlayer.get(player.getId());
            list.add(row != null ? row : new AttendanceRow(player.getId(), null));
        }
        return list;
    }

    /**
     * Marks one player on an open list. The first mark creates the row.
     * The checks run in this order, so the error a client sees stays the same.
     */
    @Transactional
    public AttendanceRow mark(Activity activity, Long playerUserId, String statusName) {
        assertNotCancelled(activity);
        if (activity.attendanceLockedAt() != null) {
            throw new BadRequestException("The attendance list for this " + activity.noun()
                    + " is frozen and can no longer be changed");
        }
        startRule.assertAttendanceOpen(activity.startsAt());

        AttendanceStatus status = parseStatus(statusName);
        if (!isLivePlayer(activity.teamId(), playerUserId)) {
            throw new BadRequestException(
                    "This player is not on the attendance list for this " + activity.noun());
        }
        if (status != AttendanceStatus.EXCUSED && activity.hasApprovedLeave(playerUserId)) {
            throw new BadRequestException(APPROVED_LEAVE_KEEPS_EXCUSED);
        }
        return activity.saveRow(playerUserId, status);
    }

    /**
     * "Spara" in the app ends with this ("Klar" in the API): freezes the list.
     * Calling it on a frozen list changes nothing. Every player on the live list must
     * be marked first, otherwise 400. A team with no players can be frozen right away.
     */
    @Transactional
    public void lock(Activity activity) {
        assertNotCancelled(activity);
        if (activity.attendanceLockedAt() != null) {
            return;
        }
        startRule.assertAttendanceOpen(activity.startsAt());
        List<AttendanceRow> list = currentList(activity);
        if (list.stream().anyMatch(row -> row.status() == null)) {
            throw new BadRequestException(SOMEONE_UNMARKED);
        }
        freezeWith(activity, list);
    }

    /**
     * An approved Ledighetsbegäran (issue #213, #247): the player is set to EXCUSED, and the
     * row is created if missing. The attendance window does not apply, because approving is
     * done in advance. The caller checks the lock first, so it can give its own message.
     */
    @Transactional
    public AttendanceRow excuseForApprovedLeave(Activity activity, Long playerUserId) {
        if (activity.attendanceLockedAt() != null) {
            throw new IllegalStateException("The attendance list is locked");
        }
        return activity.saveRow(playerUserId, AttendanceStatus.EXCUSED);
    }

    /**
     * Saves one row per player on the live list, removes rows for players who are no
     * longer on it, and freezes. lock only gets here when every live player is marked,
     * so in practice all rows already exist. The save is a safety net.
     */
    private void freezeWith(Activity activity, List<AttendanceRow> list) {
        Set<Long> saved = new HashSet<>();
        for (AttendanceRow row : activity.savedRows()) {
            saved.add(row.playerUserId());
        }
        Set<Long> keep = new HashSet<>();
        for (AttendanceRow row : list) {
            keep.add(row.playerUserId());
            if (!saved.contains(row.playerUserId())) {
                activity.saveRow(row.playerUserId(), row.status());
            }
        }
        for (Long playerUserId : saved) {
            if (!keep.contains(playerUserId)) {
                activity.deleteRow(playerUserId);
            }
        }
        activity.lockAttendance(now());
    }

    private void assertNotCancelled(Activity activity) {
        if (activity.isCancelled()) {
            throw new BadRequestException("This " + activity.noun() + " is cancelled");
        }
    }

    private static AttendanceStatus parseStatus(String statusName) {
        if (statusName == null || statusName.isBlank()) {
            throw new BadRequestException("status is required (PRESENT, ABSENT, or EXCUSED)");
        }
        try {
            return AttendanceStatus.valueOf(statusName.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("status must be PRESENT, ABSENT, or EXCUSED");
        }
    }

    /** True when the user is an active PLAYER on this team right now. */
    private boolean isLivePlayer(Long teamId, Long userId) {
        if (userId == null) {
            return false;
        }
        for (AppUser player : livePlayers(teamId)) {
            if (userId.equals(player.getId())) {
                return true;
            }
        }
        return false;
    }

    /** Active users with role PLAYER whose team is this team. */
    private List<AppUser> livePlayers(Long teamId) {
        Long playerRoleId = roleRepository.findByName("PLAYER").map(Role::getId).orElse(null);
        if (playerRoleId == null) {
            return List.of();
        }
        List<AppUser> players = new ArrayList<>();
        for (AppUser user : userRepository.findByTeamIdAndActiveTrue(teamId)) {
            if (playerRoleId.equals(user.getRoleId())) {
                players.add(user);
            }
        }
        return players;
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), CLUB_ZONE);
    }
}
