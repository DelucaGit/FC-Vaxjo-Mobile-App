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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.repository.TeamCoachRepository;

/**
 * Caller access with an explicit caller (issue #242). No Spring context.
 * The team_coaches table is a mock, so a test says which links exist.
 */
class CallerAccessTest {

    private static final long TEAM = 10L;
    private static final long COACH_ID = 5L;

    private TeamCoachRepository teamCoaches;
    private CallerAccess access;

    @BeforeEach
    void setUp() {
        teamCoaches = mock(TeamCoachRepository.class);
        access = new CallerAccess(teamCoaches);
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

    private void login(long userId, String authority) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority(authority))));
    }
}
