package se.fcvaxjo.api.config;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;

import se.fcvaxjo.api.support.Actor;
import se.fcvaxjo.api.support.ClubApiTest;

/**
 * Issue #253: every time in a response carries Sweden's UTC offset, and requests are read
 * as Swedish wall-clock time with or without an offset.
 *
 * Summer time starts 2026-03-29 at 02:00 (+01:00 -> +02:00)
 * and ends 2026-10-25 at 03:00 (+02:00 -> +01:00).
 */
class ClubTimeJsonTest extends ClubApiTest {

    private static final String TRAININGS = "/api/trainings";

    private Map<String, Object> training(String startsAt, String endsAt) {
        return Map.of(
                "teamId", world.teamAlfaId(),
                "startsAt", startsAt,
                "endsAt", endsAt,
                "type", "FOOTBALL",
                "venue", "Konstgräset");
    }

    @Test
    void wallClockRequest_onDaySummerTimeStarts_getsWinterThenSummerOffset() throws Exception {
        post(Actor.COACH_ALFA, TRAININGS, training("2026-03-29T01:30:00", "2026-03-29T18:00:00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.startsAt").value("2026-03-29T01:30:00+01:00"))
                .andExpect(jsonPath("$.endsAt").value("2026-03-29T18:00:00+02:00"));
    }

    @Test
    void wallClockRequest_onDaySummerTimeEnds_getsSummerThenWinterOffset() throws Exception {
        post(Actor.COACH_ALFA, TRAININGS, training("2026-10-25T01:30:00", "2026-10-25T18:00:00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.startsAt").value("2026-10-25T01:30:00+02:00"))
                .andExpect(jsonPath("$.endsAt").value("2026-10-25T18:00:00+01:00"));
    }

    @Test
    void requestWithoutSeconds_isReadAsBefore() throws Exception {
        post(Actor.COACH_ALFA, TRAININGS, training("2026-03-30T17:30", "2026-03-30T19:00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.startsAt").value("2026-03-30T17:30:00+02:00"));
    }

    @Test
    void requestWithStockholmOffset_keepsTheWallClockTime() throws Exception {
        // What the app gets back from a response may be sent again unchanged.
        post(Actor.COACH_ALFA, TRAININGS, training("2026-03-30T17:30:00+02:00", "2026-03-30T19:00:00+02:00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.startsAt").value("2026-03-30T17:30:00+02:00"))
                .andExpect(jsonPath("$.endsAt").value("2026-03-30T19:00:00+02:00"));
    }

    @Test
    void requestWithOtherOffset_isTurnedIntoSwedishTime() throws Exception {
        post(Actor.COACH_ALFA, TRAININGS, training("2026-03-30T15:30:00Z", "2026-03-30T12:00:00-05:00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.startsAt").value("2026-03-30T17:30:00+02:00"))
                .andExpect(jsonPath("$.endsAt").value("2026-03-30T19:00:00+02:00"));
    }

    @Test
    void notADateTime_isBadRequest() throws Exception {
        post(Actor.COACH_ALFA, TRAININGS, training("2026-03-30T25:00:00+02:00", "2026-03-30T19:00:00"))
                .andExpect(status().isBadRequest());
        post(Actor.COACH_ALFA, TRAININGS, training("tomorrow", "2026-03-30T19:00:00"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void readResponses_carryTheOffset() throws Exception {
        // The fixture training starts 2026-11-06 18:00 Swedish winter time.
        get(Actor.COACH_ALFA, TRAININGS + "/" + world.trainingAlfaId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startsAt").value("2026-11-06T18:00:00+01:00"));
    }
}
