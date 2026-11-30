package se.fcvaxjo.api.security.access;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import se.fcvaxjo.api.model.Match;
import se.fcvaxjo.api.repository.MatchRepository;
import se.fcvaxjo.api.service.MyScheduleService;
import se.fcvaxjo.api.support.Actor;
import se.fcvaxjo.api.support.ClubApiTest;

class MyMatchDetailAccessTest extends ClubApiTest {

    @Autowired
    private MatchRepository matches;

    private String pathFor(Long matchId) {
        return "/api/my/matches/" + matchId;
    }

    @Test
    void player_opensMatchInOwnTeam() throws Exception {
        get(Actor.PLAYER_ALFA, pathFor(world.matchAlfaId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(world.matchAlfaId()))
                .andExpect(jsonPath("$.teamId").value(world.teamAlfaId()))
                .andExpect(jsonPath("$.teamName").value("Lag Alfa"))
                .andExpect(jsonPath("$.homeAway").value("HOME"))
                .andExpect(jsonPath("$.result").doesNotExist())
                .andExpect(jsonPath("$.status").value("SCHEDULED"));
    }

    @Test
    void player_seesTheResultOnceItIsSet() throws Exception {
        Match match = matches.findById(world.matchAlfaId()).orElseThrow();
        match.setGoalsFor(3);
        match.setGoalsAgainst(2);
        matches.saveAndFlush(match);

        get(Actor.PLAYER_ALFA, pathFor(world.matchAlfaId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.goalsFor").value(3))
                .andExpect(jsonPath("$.result.goalsAgainst").value(2));
    }

    @Test
    void player_cannotOpenMatchInAnotherTeam() throws Exception {
        get(Actor.PLAYER_ALFA, pathFor(world.matchBetaId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(MyScheduleService.ACTIVITY_DENIED));
    }

    @Test
    void player_getsTheSameAnswerForAnUnknownMatch() throws Exception {
        get(Actor.PLAYER_ALFA, pathFor(999999L))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(MyScheduleService.ACTIVITY_DENIED));
    }

    @Test
    void player_cannotAskForAChild() throws Exception {
        get(Actor.PLAYER_ALFA, pathFor(world.matchAlfaId()), "childId", String.valueOf(world.playerAlfaId()))
                .andExpect(status().isForbidden());
    }

    @Test
    void coach_cannotOpenMyMatch() throws Exception {
        get(Actor.COACH_ALFA, pathFor(world.matchAlfaId())).andExpect(status().isForbidden());
    }

    @Test
    void admin_cannotOpenMyMatch() throws Exception {
        get(Actor.ADMIN, pathFor(world.matchAlfaId())).andExpect(status().isForbidden());
    }

    @Test
    void chairman_cannotOpenMyMatch() throws Exception {
        get(Actor.CHAIRMAN, pathFor(world.matchAlfaId())).andExpect(status().isForbidden());
    }

    @Test
    void anonymous_isTurnedAway() throws Exception {
        get(Actor.ANON, pathFor(world.matchAlfaId())).andExpect(status().isUnauthorized());
    }

    @Test
    void staffMatchRead_staysClosedForPlayer() throws Exception {
        get(Actor.PLAYER_ALFA, "/api/matches/" + world.matchAlfaId())
                .andExpect(status().isForbidden());
    }

    @Test
    void parent_opensMatchOfOwnChild() throws Exception {
        get(Actor.PARENT_ALFA, pathFor(world.matchAlfaId()), "childId", String.valueOf(world.playerAlfaId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(world.matchAlfaId()))
                .andExpect(jsonPath("$.teamId").value(world.teamAlfaId()));
    }

    @Test
    void parent_mustSendChildId() throws Exception {
        get(Actor.PARENT_ALFA, pathFor(world.matchAlfaId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Välj vilket barn det gäller."));
    }

    @Test
    void parent_cannotOpenMatchOfAnotherChild() throws Exception {
        get(Actor.PARENT_ALFA, pathFor(world.matchBetaId()), "childId", String.valueOf(world.playerBetaId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Du kan bara se information om dina egna barn."));
    }

    @Test
    void parent_unknownChildIsForbidden() throws Exception {
        get(Actor.PARENT_ALFA, pathFor(world.matchAlfaId()), "childId", "999999")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Du kan bara se information om dina egna barn."));
    }

    @Test
    void parent_cannotOpenMatchInAnotherTeamThanTheChild() throws Exception {
        get(Actor.PARENT_ALFA, pathFor(world.matchBetaId()), "childId", String.valueOf(world.playerAlfaId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(MyScheduleService.ACTIVITY_DENIED));
    }
}
