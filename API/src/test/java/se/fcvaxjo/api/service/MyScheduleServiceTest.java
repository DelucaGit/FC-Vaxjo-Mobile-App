package se.fcvaxjo.api.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.Role;
import se.fcvaxjo.api.model.AttendanceStatus;
import se.fcvaxjo.api.model.Training;
import se.fcvaxjo.api.model.TrainingAttendance;
import se.fcvaxjo.api.repository.MatchRepository;
import se.fcvaxjo.api.repository.RoleRepository;
import se.fcvaxjo.api.repository.TrainingAttendanceRepository;
import se.fcvaxjo.api.repository.TeamCoachRepository;
import se.fcvaxjo.api.repository.TrainingRepository;
import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.service.MyScheduleService.ScheduleRow;

@ExtendWith(MockitoExtension.class)
class MyScheduleServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private TrainingRepository trainingRepository;

    @Mock
    private TrainingAttendanceRepository attendanceRepository;

    @Mock
    private MatchRepository matchRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private TeamCoachRepository teamCoachRepository;

    @Mock
    private TeamService teamService;

    @Mock
    private TrainingAttendanceRoster roster;

    private MyScheduleService myScheduleService;

    @BeforeEach
    void setUp() {
        // Real caller access on the same mocked tables, so the person rule (#244) runs for real.
        CallerAccess callerAccess = new CallerAccess(teamCoachRepository, userRepository, roleRepository);
        myScheduleService = new MyScheduleService(
                userRepository, trainingRepository, attendanceRepository, matchRepository,
                teamCoachRepository, teamService, roster, null, null, callerAccess);
        // The auto-freeze rule is tested over HTTP with a controllable clock.
        lenient().when(roster.freezeIfDue(any(Training.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void playerSeesOwnTeamTrainingsWithStatus() {
        setAuth(20L, "PLAYER");

        AppUser player = player(20L, 10L, null);
        Training training = training(100L, 10L);

        when(userRepository.findById(20L)).thenReturn(Optional.of(player));
        when(roleRepository.findById(2L)).thenReturn(Optional.of(playerRole()));
        when(trainingRepository.listForTeam(10L, null, null))
                .thenReturn(List.of(training));

        TrainingAttendance row = new TrainingAttendance();
        row.setStatus(AttendanceStatus.PRESENT);
        when(attendanceRepository.findByTrainingIdAndPlayerUserId(100L, 20L))
                .thenReturn(Optional.of(row));

        List<ScheduleRow> rows = myScheduleService.listMyTrainings(null);

        assertEquals(1, rows.size());
        assertEquals(100L, rows.get(0).training().getId());
        assertEquals("PRESENT", rows.get(0).status());
    }

    @Test
    void playerCannotPassChildId() {
        setAuth(20L, "PLAYER");

        assertThrows(AccessDeniedException.class,
                () -> myScheduleService.listMyTrainings(99L));
    }

    @Test
    void parentSeesLinkedChildSchedule() {
        setAuth(50L, "PARENT");

        AppUser child = player(20L, 10L, 50L);
        Training training = training(100L, 10L);

        when(userRepository.findByParentIdAndActiveTrue(50L)).thenReturn(List.of(child));
        when(roleRepository.findById(2L)).thenReturn(Optional.of(playerRole()));
        when(trainingRepository.listForTeam(10L, null, null))
                .thenReturn(List.of(training));
        when(attendanceRepository.findByTrainingIdAndPlayerUserId(100L, 20L))
                .thenReturn(Optional.empty());

        List<ScheduleRow> rows = myScheduleService.listMyTrainings(20L);

        assertEquals(1, rows.size());
        assertEquals(20L, rows.get(0).player().getId());
        assertEquals(null, rows.get(0).status());
    }

    @Test
    void parentBlockedOnStrangerChild() {
        setAuth(50L, "PARENT");

        AppUser ownChild = player(20L, 10L, 50L);

        when(userRepository.findByParentIdAndActiveTrue(50L)).thenReturn(List.of(ownChild));
        when(roleRepository.findById(2L)).thenReturn(Optional.of(playerRole()));
        when(userRepository.existsById(99L)).thenReturn(true);

        assertThrows(AccessDeniedException.class,
                () -> myScheduleService.listMyTrainings(99L));
    }

    @Test
    void parentRequiresChildIdWhenHasChildren() {
        setAuth(50L, "PARENT");

        AppUser child = player(20L, 10L, 50L);

        when(userRepository.findByParentIdAndActiveTrue(50L)).thenReturn(List.of(child));
        when(roleRepository.findById(2L)).thenReturn(Optional.of(playerRole()));

        assertThrows(BadRequestException.class,
                () -> myScheduleService.listMyTrainings(null));
    }

    @Test
    void parentWithNoChildrenGetsEmptySchedule() {
        setAuth(50L, "PARENT");

        when(userRepository.findByParentIdAndActiveTrue(50L)).thenReturn(List.of());

        List<ScheduleRow> rows = myScheduleService.listMyTrainings(null);

        assertTrue(rows.isEmpty());
    }

    @Test
    void listMyChildren_returnsLinkedPlayers() {
        setAuth(50L, "PARENT");

        AppUser child = player(20L, 10L, 50L);
        when(userRepository.findByParentIdAndActiveTrue(50L)).thenReturn(List.of(child));
        when(roleRepository.findById(2L)).thenReturn(Optional.of(playerRole()));

        List<AppUser> children = myScheduleService.listMyChildren();

        assertEquals(1, children.size());
        assertEquals(20L, children.get(0).getId());
    }

    private void setAuth(Long userId, String role) {
        var auth = new UsernamePasswordAuthenticationToken(
                userId,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private AppUser player(Long id, Long teamId, Long parentId) {
        AppUser user = new AppUser();
        user.setId(id);
        user.setName("Player " + id);
        user.setRoleId(2L);
        user.setTeamId(teamId);
        user.setParentId(parentId);
        user.setActive(true);
        return user;
    }

    private Role playerRole() {
        Role role = new Role();
        role.setId(2L);
        role.setName("PLAYER");
        return role;
    }

    private Training training(Long id, Long teamId) {
        Training training = new Training();
        training.setId(id);
        training.setTeamId(teamId);
        training.setTitle("Training");
        training.setStartsAt(LocalDateTime.of(2026, 10, 28, 18, 0));
        training.setEndsAt(LocalDateTime.of(2026, 10, 28, 19, 30));
        training.setCreatedByUserId(1L);
        return training;
    }
}
