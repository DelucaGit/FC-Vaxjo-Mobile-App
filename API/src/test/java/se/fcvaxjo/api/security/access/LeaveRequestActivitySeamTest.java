package se.fcvaxjo.api.security.access;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import se.fcvaxjo.api.repository.LeaveRequestRepository;
import se.fcvaxjo.api.repository.MatchRepository;
import se.fcvaxjo.api.repository.TrainingRepository;
import se.fcvaxjo.api.support.Actor;
import se.fcvaxjo.api.support.ClubApiTest;

/**
 * Ledighetsbegäran through the Aktivitet seam (issue #247): trainings and matches follow
 * the same rules, and the staff list does not make one lookup per row.
 */
@TestPropertySource(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
class LeaveRequestActivitySeamTest extends ClubApiTest {

    private static final String MY_PATH = "/api/my/leave-requests";
    private static final String PATH = "/api/leave-requests";

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private LeaveRequestRepository leaveRequests;

    @Autowired
    private TrainingRepository trainings;

    @Autowired
    private MatchRepository matches;

    @Test
    void staffList_queryCountDoesNotGrowWithTheRows() throws Exception {
        createRequest(Actor.PLAYER_ALFA, "trainingId", world.trainingAlfaId(), null);
        createRequest(Actor.PARENT_BETA, "matchId", world.matchBetaId(), world.playerBetaId());
        long twoRows = staffListQueries(2);

        createRequest(Actor.PARENT_ALFA, "matchId", world.matchAlfaId(), world.extraPlayerId());
        createRequest(Actor.PLAYER_ALFA, "matchId", world.matchAlfaId(), null);
        createRequest(Actor.PARENT_ALFA, "trainingId", world.trainingAlfaId(), world.extraPlayerId());
        long fiveRows = staffListQueries(5);

        assertTrue(twoRows > 0, "statistics must be on, or the comparison proves nothing");
        assertEquals(twoRows, fiveRows);
    }

    @Test
    void trainingPastItsFreezeLimit_isFrozenAndBlocksApprove() throws Exception {
        long id = createRequest(Actor.PLAYER_ALFA, "trainingId", world.trainingAlfaId(), null);
        moveClockTo(FIXTURE_TRAINING_START.plus(Duration.ofDays(2)));

        post(Actor.COACH_ALFA, PATH + "/" + id + "/approve", null).andExpect(status().isBadRequest());

        assertEquals("PENDING", leaveRequests.findById(id).orElseThrow().getStatus().name());
        assertNotNull(trainings.findById(world.trainingAlfaId()).orElseThrow().getAttendanceLockedAt());
    }

    @Test
    void matchPastItsFreezeLimit_isFrozenAndBlocksApprove() throws Exception {
        long id = createRequest(Actor.PARENT_ALFA, "matchId", world.matchAlfaId(), world.extraPlayerId());
        moveClockTo(FIXTURE_MATCH_KICKOFF.plus(Duration.ofDays(2)));

        post(Actor.COACH_ALFA, PATH + "/" + id + "/approve", null).andExpect(status().isBadRequest());

        assertEquals("PENDING", leaveRequests.findById(id).orElseThrow().getStatus().name());
        assertNotNull(matches.findById(world.matchAlfaId()).orElseThrow().getAttendanceLockedAt());
    }

    @Test
    void duplicate_isRejectedForTrainingAndMatch() throws Exception {
        createRequest(Actor.PLAYER_ALFA, "trainingId", world.trainingAlfaId(), null);
        createRequest(Actor.PLAYER_ALFA, "matchId", world.matchAlfaId(), null);

        post(Actor.PLAYER_ALFA, MY_PATH, body("trainingId", world.trainingAlfaId(), null))
                .andExpect(status().isBadRequest());
        post(Actor.PLAYER_ALFA, MY_PATH, body("matchId", world.matchAlfaId(), null))
                .andExpect(status().isBadRequest());
    }

    /** Statements the admin's staff list sends, with an empty persistence context so nothing is cached. */
    private long staffListQueries(int expectedRows) throws Exception {
        entityManager.flush();
        entityManager.clear();
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        get(Actor.ADMIN, PATH).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(expectedRows)));
        return statistics.getPrepareStatementCount();
    }

    private long createRequest(Actor actor, String activityField, long activityId, Long playerUserId)
            throws Exception {
        String response = post(actor, MY_PATH, body(activityField, activityId, playerUserId))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("id").asLong();
    }

    private static Map<String, Object> body(String activityField, long activityId, Long playerUserId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(activityField, activityId);
        if (playerUserId != null) {
            body.put("playerUserId", playerUserId);
        }
        body.put("reasonType", "SICK");
        return body;
    }
}
