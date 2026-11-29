package se.fcvaxjo.api.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.model.Role;
import se.fcvaxjo.api.repository.RoleRepository;
import se.fcvaxjo.api.repository.TeamCoachRepository;
import se.fcvaxjo.api.repository.UserRepository;

/**
 * Caller access with an explicit caller (issue #242). No Spring context.
 * The team_coaches table is a mock, so a test says which links exist.
 * The users and roles tables are mocks too, for the person rule (issue #244).
 */
class CallerAccessTest {

    private static final long TEAM = 10L;
    private static final long COACH_ID = 5L;
    private static final long PLAYER_ID = 20L;
    private static final long PARENT_ID = 50L;
    private static final long PLAYER_ROLE_ID = 2L;
    private static final long COACH_ROLE_ID = 4L;

    private TeamCoachRepository teamCoaches;
    private UserRepository users;
    private RoleRepository roles;
    private CallerAccess access;

    @BeforeEach
    void setUp() {
        teamCoaches = mock(TeamCoachRepository.class);
        users = mock(UserRepository.class);
        roles = mock(RoleRepository.class);
        access = new CallerAccess(teamCoaches, users, roles);
        when(roles.findById(PLAYER_ROLE_ID)).thenReturn(Optional.of(role(PLAYER_ROLE_ID, "PLAYER")));
        when(roles.findById(COACH_ROLE_ID)).thenReturn(Optional.of(role(COACH_ROLE_ID, "COACH")));
    }

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @EnumSource(value = ClubRole.class, names = {"ADMIN", "CHAIRMAN"})
    void adminAndChairman_manageEveryTeam_withoutATeamCoachRow(ClubRole role) {
        Caller caller = new Caller(1L, role);

        assertTrue(access.managesEveryTeam(caller));
        assertTrue(access.canManageTeam(caller, TEAM));
        verify(teamCoaches, never()).existsByTeamIdAndUserId(any(), any());
    }

    @Test
    void coach_linkedToTheTeam_mayManageIt() {
        when(teamCoaches.existsByTeamIdAndUserId(TEAM, COACH_ID)).thenReturn(true);
        Caller coach = new Caller(COACH_ID, ClubRole.COACH);

        assertFalse(access.managesEveryTeam(coach));
        assertTrue(access.canManageTeam(coach, TEAM));
    }

    @Test
    void coach_notLinkedToTheTeam_mayNotManageIt() {
        when(teamCoaches.existsByTeamIdAndUserId(TEAM, COACH_ID)).thenReturn(false);
        Caller coach = new Caller(COACH_ID, ClubRole.COACH);

        assertFalse(access.canManageTeam(coach, TEAM));
    }

    @Test
    void coach_noTeamId_mayNotManage_andTheTableIsNotAsked() {
        Caller coach = new Caller(COACH_ID, ClubRole.COACH);

        assertFalse(access.canManageTeam(coach, null));
        verify(teamCoaches, never()).existsByTeamIdAndUserId(any(), any());
    }

    @ParameterizedTest
    @EnumSource(value = ClubRole.class, names = {"PLAYER", "PARENT"})
    void playerAndParent_manageNoTeam_evenWithATeamCoachRow(ClubRole role) {
        when(teamCoaches.existsByTeamIdAndUserId(any(), any())).thenReturn(true);
        Caller caller = new Caller(7L, role);

        assertFalse(access.managesEveryTeam(caller));
        assertFalse(access.canManageTeam(caller, TEAM));
    }

    @Test
    void callerWithNoKnownRole_managesNoTeam() {
        Caller caller = new Caller(7L, null);

        assertFalse(access.managesEveryTeam(caller));
        assertFalse(access.canManageTeam(caller, TEAM));
    }

    @Test
    void current_readsUserIdAndRoleFromTheToken() {
        login(COACH_ID, "ROLE_COACH");

        assertEquals(new Caller(COACH_ID, ClubRole.COACH), access.current());
    }

    @Test
    void current_unknownRoleName_givesNoRole_notAChairman() {
        login(COACH_ID, "ROLE_SUPERUSER");

        assertNull(access.current().role());
    }

    @Test
    void current_nobodyLoggedIn_isDenied() {
        assertThrows(AccessDeniedException.class, access::current);
    }

    // --- Person scope (issue #244) ---

    @Test
    void player_actsForThemself() {
        when(users.findById(PLAYER_ID)).thenReturn(Optional.of(user(PLAYER_ID, PLAYER_ROLE_ID, null, true)));
        Caller player = new Caller(PLAYER_ID, ClubRole.PLAYER);

        assertEquals(PLAYER_ID, access.personToActFor(player, PLAYER_ID).orElseThrow().getId());
        assertTrue(access.canActFor(player, PLAYER_ID));
    }

    @Test
    void player_doesNotActForAnotherPerson_andTheTableIsNotAsked() {
        Caller player = new Caller(PLAYER_ID, ClubRole.PLAYER);

        assertFalse(access.canActFor(player, 99L));
        verify(users, never()).findById(any());
    }

    @Test
    void player_whoseRowIsInactive_doesNotActForThemself() {
        when(users.findById(PLAYER_ID)).thenReturn(Optional.of(user(PLAYER_ID, PLAYER_ROLE_ID, null, false)));

        assertFalse(access.canActFor(new Caller(PLAYER_ID, ClubRole.PLAYER), PLAYER_ID));
    }

    @Test
    void player_whoseRowIsNoLongerAPlayer_doesNotActForThemself() {
        when(users.findById(PLAYER_ID)).thenReturn(Optional.of(user(PLAYER_ID, COACH_ROLE_ID, null, true)));

        assertFalse(access.canActFor(new Caller(PLAYER_ID, ClubRole.PLAYER), PLAYER_ID));
    }

    @Test
    void parent_actsForOwnActiveChild() {
        AppUser child = user(PLAYER_ID, PLAYER_ROLE_ID, PARENT_ID, true);
        when(users.findByParentIdAndActiveTrue(PARENT_ID)).thenReturn(List.of(child));
        Caller parent = new Caller(PARENT_ID, ClubRole.PARENT);

        assertEquals(List.of(child), access.ownChildren(parent));
        assertEquals(child, access.personToActFor(parent, PLAYER_ID).orElseThrow());
    }

    @Test
    void parent_doesNotActForAnotherParentsChild() {
        when(users.findByParentIdAndActiveTrue(PARENT_ID))
                .thenReturn(List.of(user(PLAYER_ID, PLAYER_ROLE_ID, PARENT_ID, true)));

        assertFalse(access.canActFor(new Caller(PARENT_ID, ClubRole.PARENT), 99L));
    }

    @Test
    void parent_doesNotActForThemself() {
        when(users.findByParentIdAndActiveTrue(PARENT_ID)).thenReturn(List.of());

        assertFalse(access.canActFor(new Caller(PARENT_ID, ClubRole.PARENT), PARENT_ID));
    }

    @Test
    void parent_ownChildrenLeaveOutAChildThatIsNoLongerAPlayer() {
        when(users.findByParentIdAndActiveTrue(PARENT_ID))
                .thenReturn(List.of(user(PLAYER_ID, COACH_ROLE_ID, PARENT_ID, true)));
        Caller parent = new Caller(PARENT_ID, ClubRole.PARENT);

        assertTrue(access.ownChildren(parent).isEmpty());
        assertFalse(access.canActFor(parent, PLAYER_ID));
    }

    @ParameterizedTest
    @EnumSource(value = ClubRole.class, names = {"ADMIN", "CHAIRMAN", "COACH"})
    void staff_actForNoPerson_andHaveNoOwnChildren(ClubRole role) {
        Caller staff = new Caller(PARENT_ID, role);

        assertTrue(access.ownChildren(staff).isEmpty());
        assertFalse(access.canActFor(staff, PLAYER_ID));
        verify(users, never()).findByParentIdAndActiveTrue(any());
    }

    @Test
    void nullPersonId_isNobody() {
        assertFalse(access.canActFor(new Caller(PLAYER_ID, ClubRole.PLAYER), null));
        assertFalse(access.canActFor(new Caller(PARENT_ID, ClubRole.PARENT), null));
    }

    @Test
    void teamScopeOnlyInstance_refusesPersonQuestions() {
        CallerAccess teamOnly = new CallerAccess(teamCoaches);

        assertThrows(IllegalStateException.class,
                () -> teamOnly.ownChildren(new Caller(PARENT_ID, ClubRole.PARENT)));
    }

    private static AppUser user(long id, long roleId, Long parentId, boolean active) {
        AppUser user = new AppUser();
        user.setId(id);
        user.setRoleId(roleId);
        user.setParentId(parentId);
        user.setActive(active);
        return user;
    }

    private static Role role(long id, String name) {
        Role role = new Role();
        role.setId(id);
        role.setName(name);
        return role;
    }

    private void login(long userId, String authority) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority(authority))));
    }
}
