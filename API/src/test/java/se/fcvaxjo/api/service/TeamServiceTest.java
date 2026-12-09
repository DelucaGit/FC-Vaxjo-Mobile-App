package se.fcvaxjo.api.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.model.Team;
import se.fcvaxjo.api.model.TeamCoach;
import se.fcvaxjo.api.repository.TeamCoachRepository;
import se.fcvaxjo.api.repository.TeamRepository;
import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.security.RoleLookup;
import se.fcvaxjo.api.security.UserReadAccess;

@ExtendWith(MockitoExtension.class)
class TeamServiceTest {

    @Mock
    private TeamRepository teamRepository;

    @Mock
    private TeamCoachRepository teamCoachRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserReadAccess userReadAccess;

    @Mock
    private RoleLookup roleLookup;

    @InjectMocks
    private TeamService teamService;

    @Test
    void addCoach_rejectsNonCoach() {
        Team team = new Team();
        team.setId(1L);
        team.setName("P15");

        AppUser parent = new AppUser();
        parent.setId(5L);
        parent.setRoleId(4L);

        when(teamRepository.findById(1L)).thenReturn(Optional.of(team));
        when(userRepository.findById(5L)).thenReturn(Optional.of(parent));
        when(roleLookup.roleOf(parent)).thenReturn(ClubRole.PARENT);

        assertThrows(BadRequestException.class, () -> teamService.addCoach(1L, 5L));
    }

    @Test
    void addCoach_linksCoachToTeam() {
        Team team = new Team();
        team.setId(1L);
        team.setName("P15");

        AppUser coach = new AppUser();
        coach.setId(5L);
        coach.setRoleId(2L);

        when(teamRepository.findById(1L)).thenReturn(Optional.of(team));
        when(userRepository.findById(5L)).thenReturn(Optional.of(coach));
        when(roleLookup.roleOf(coach)).thenReturn(ClubRole.COACH);
        when(teamCoachRepository.existsByTeamIdAndUserId(1L, 5L)).thenReturn(false);
        when(teamCoachRepository.save(any(TeamCoach.class))).thenAnswer(invocation -> {
            TeamCoach saved = invocation.getArgument(0);
            saved.setId(99L);
            return saved;
        });

        TeamCoach link = teamService.addCoach(1L, 5L);

        assertEquals(1L, link.getTeamId());
        assertEquals(5L, link.getUserId());
    }

    @Test
    void createTeam_rejectsBlankName() {
        assertThrows(BadRequestException.class, () -> teamService.createTeam("  "));
    }

    @Test
    void listPlayers_returnsOnlyPlayersOnTeam() {
        Team team = new Team();
        team.setId(1L);
        team.setName("P15");

        AppUser player = new AppUser();
        player.setId(10L);
        player.setName("Kid");
        player.setRoleId(3L);
        player.setTeamId(1L);

        AppUser wrongRole = new AppUser();
        wrongRole.setId(11L);
        wrongRole.setRoleId(4L);
        wrongRole.setTeamId(1L);

        when(teamRepository.findById(1L)).thenReturn(Optional.of(team));
        when(userRepository.findByTeamIdAndActiveTrue(1L)).thenReturn(List.of(player, wrongRole));
        when(roleLookup.roleOf(player)).thenReturn(ClubRole.PLAYER);
        when(roleLookup.roleOf(wrongRole)).thenReturn(ClubRole.PARENT);

        List<AppUser> players = teamService.listPlayers(1L);

        assertEquals(1, players.size());
        assertEquals("Kid", players.get(0).getName());
    }
}
