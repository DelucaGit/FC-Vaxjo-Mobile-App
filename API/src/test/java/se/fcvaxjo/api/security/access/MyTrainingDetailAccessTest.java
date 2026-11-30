package se.fcvaxjo.api.security.access;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import se.fcvaxjo.api.repository.TrainingRepository;
import se.fcvaxjo.api.service.MyScheduleService;
import se.fcvaxjo.api.support.Actor;
import se.fcvaxjo.api.support.ClubApiTest;

class MyTrainingDetailAccessTest extends ClubApiTest {

    @Autowired
    private TrainingRepository trainings;

    private String pathFor(Long trainingId) {
        return "/api/my/trainings/" + trainingId;
    }

    private Long trainingBetaId() {
        return trainings.findByTeamIdOrderByStartsAtDesc(world.teamBetaId()).get(0).getId();
    }

    @Test
    void player_opensTrainingInOwnTeam() throws Exception {
        get(Actor.PLAYER_ALFA, pathFor(world.trainingAlfaId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(world.trainingAlfaId()))
                .andExpect(jsonPath("$.teamId").value(world.teamAlfaId()))
                .andExpect(jsonPath("$.teamName").value("Lag Alfa"))
                .andExpect(jsonPath("$.type").value("FOOTBALL"))
                .andExpect(jsonPath("$.playerUserId").value(world.playerAlfaId()))
                .andExpect(jsonPath("$.status").value("PRESENT"))
                .andExpect(jsonPath("$.trainingStatus").value("SCHEDULED"));
    }

    @Test
    void player_cannotOpenTrainingInAnotherTeam() throws Exception {
        get(Actor.PLAYER_ALFA, pathFor(trainingBetaId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(MyScheduleService.ACTIVITY_DENIED));
    }

    @Test
    void player_getsTheSameAnswerForAnUnknownTraining() throws Exception {
        get(Actor.PLAYER_ALFA, pathFor(999999L))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(MyScheduleService.ACTIVITY_DENIED));
    }

    @Test
    void player_cannotAskForAChild() throws Exception {
        get(Actor.PLAYER_ALFA, pathFor(world.trainingAlfaId()), "childId", String.valueOf(world.playerAlfaId()))
                .andExpect(status().isForbidden());
    }

    @Test
    void coach_cannotOpenMyTraining() throws Exception {
        get(Actor.COACH_ALFA, pathFor(world.trainingAlfaId())).andExpect(status().isForbidden());
    }

    @Test
    void admin_cannotOpenMyTraining() throws Exception {
        get(Actor.ADMIN, pathFor(world.trainingAlfaId())).andExpect(status().isForbidden());
    }

    @Test
    void chairman_cannotOpenMyTraining() throws Exception {
        get(Actor.CHAIRMAN, pathFor(world.trainingAlfaId())).andExpect(status().isForbidden());
    }

    @Test
    void anonymous_isTurnedAway() throws Exception {
        get(Actor.ANON, pathFor(world.trainingAlfaId())).andExpect(status().isUnauthorized());
    }

    @Test
    void staffTrainingRead_staysClosedForPlayer() throws Exception {
        get(Actor.PLAYER_ALFA, "/api/trainings/" + world.trainingAlfaId())
                .andExpect(status().isForbidden());
    }

    @Test
    void parent_opensTrainingOfOwnChild() throws Exception {
        get(Actor.PARENT_ALFA, pathFor(world.trainingAlfaId()), "childId", String.valueOf(world.playerAlfaId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(world.trainingAlfaId()))
                .andExpect(jsonPath("$.teamId").value(world.teamAlfaId()))
                .andExpect(jsonPath("$.playerUserId").value(world.playerAlfaId()))
                .andExpect(jsonPath("$.status").value("PRESENT"));
    }

    @Test
    void parent_mustSendChildId() throws Exception {
        get(Actor.PARENT_ALFA, pathFor(world.trainingAlfaId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Välj vilket barn det gäller."));
    }

    @Test
    void parent_cannotOpenTrainingOfAnotherChild() throws Exception {
        get(Actor.PARENT_ALFA, pathFor(trainingBetaId()), "childId", String.valueOf(world.playerBetaId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Du kan bara se information om dina egna barn."));
    }

    @Test
    void parent_unknownChildIsForbidden() throws Exception {
        get(Actor.PARENT_ALFA, pathFor(world.trainingAlfaId()), "childId", "999999")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Du kan bara se information om dina egna barn."));
    }

    @Test
    void parent_cannotOpenTrainingInAnotherTeamThanTheChild() throws Exception {
        get(Actor.PARENT_ALFA, pathFor(trainingBetaId()), "childId", String.valueOf(world.playerAlfaId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(MyScheduleService.ACTIVITY_DENIED));
    }
}
