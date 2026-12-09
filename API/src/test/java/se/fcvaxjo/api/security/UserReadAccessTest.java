package se.fcvaxjo.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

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

import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.repository.RoleRepository;
import se.fcvaxjo.api.repository.TeamCoachRepository;
import se.fcvaxjo.api.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class UserReadAccessTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private TeamCoachRepository teamCoachRepository;

    private UserReadAccess userReadAccess;

    @BeforeEach
    void setAdminAuth() {
        userReadAccess = new UserReadAccess(
                userRepository, teamCoachRepository,
                new CallerAccess(teamCoachRepository, userRepository, new RoleLookup(roleRepository)));
        login(1L, "ADMIN");
    }

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    private void login(Long userId, String roleName) {
        var auth = new UsernamePasswordAuthenticationToken(
                userId,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + roleName)));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @Test
    void readUser_adminMayReadAnyone() {
        userReadAccess.assertCallerMayReadUser(99L);
    }

    @Test
    void readUser_coachMayReadPlayerOnOwnTeam() {
        login(2L, "COACH");
        when(userRepository.findById(30L)).thenReturn(Optional.of(activePlayerOnTeam(30L, 10L)));
        when(teamCoachRepository.existsByTeamIdAndUserId(10L, 2L)).thenReturn(true);

        userReadAccess.assertCallerMayReadUser(30L);
    }

    @Test
    void readUser_coachMayNotReadPlayerOnAnotherTeam() {
        login(2L, "COACH");
        when(userRepository.findById(31L)).thenReturn(Optional.of(activePlayerOnTeam(31L, 11L)));
        when(teamCoachRepository.existsByTeamIdAndUserId(11L, 2L)).thenReturn(false);

        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> userReadAccess.assertCallerMayReadUser(31L));

        assertEquals("Du kan bara se användare i lag du är tränare för.", ex.getMessage());
    }

    @Test
    void readUser_chairmanMayReadAnyone() {
        login(4L, "CHAIRMAN");

        userReadAccess.assertCallerMayReadUser(99L);
    }

    @Test
    void readUser_playerMayReadSelf() {
        login(20L, "PLAYER");

        userReadAccess.assertCallerMayReadUser(20L);
    }

    @Test
    void readUser_playerMayNotReadSomeoneElse() {
        login(20L, "PLAYER");

        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> userReadAccess.assertCallerMayReadUser(21L));

        assertEquals("Du kan bara se dina egna uppgifter.", ex.getMessage());
    }

    @Test
    void readUser_parentMayReadSelfButNotTheirChild() {
        login(50L, "PARENT");

        userReadAccess.assertCallerMayReadUser(50L);

        assertThrows(AccessDeniedException.class,
                () -> userReadAccess.assertCallerMayReadUser(20L));
    }

    @Test
    void readUser_withoutLoginIsDenied() {
        SecurityContextHolder.clearContext();

        assertThrows(AccessDeniedException.class,
                () -> userReadAccess.assertCallerMayReadUser(20L));
    }

    private AppUser activePlayerOnTeam(Long userId, Long teamId) {
        AppUser player = new AppUser();
        player.setId(userId);
        player.setRoleId(3L);
        player.setActive(true);
        player.setTeamId(teamId);
        return player;
    }
}
