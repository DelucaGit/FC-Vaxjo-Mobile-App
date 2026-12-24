package se.fcvaxjo.api.security.access;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

import se.fcvaxjo.api.DTO.CreateUserRequest;
import se.fcvaxjo.api.DTO.UpdatePlayerRequest;
import se.fcvaxjo.api.support.Actor;
import se.fcvaxjo.api.support.ClubApiTest;
import se.fcvaxjo.api.support.ClubFixture;
import se.fcvaxjo.api.support.SampleRequests;

/**
 * Issue #307: a player without an email can be edited, but cannot get an email.
 * The player in these tests is on team Alfa and has no email and no parent.
 */
class EditPlayerWithoutEmailAccessTest extends ClubApiTest {

    private static final String NAME = "Test Utan Epost";
    private static final String NEW_NAME = "Test Nytt Namn";
    private static final int SHIRT = 71;
    private static final int NEW_SHIRT = 72;

    private static final String NOT_THIS_TEAM =
            "Bara admin, ordförande eller lagets tränare kan hantera lagets spelare.";
    private static final String CANNOT_ADD_EMAIL =
            "Det går inte att lägga till en e-postadress på en spelare som saknar en.";

    private long playerId;

    @BeforeEach
    void createPlayerWithoutEmail() throws Exception {
        CreateUserRequest request = new CreateUserRequest();
        request.setName(NAME);
        request.setRoleName("PLAYER");
        request.setPlayerNumber(SHIRT);
        request.setTeamId(world.teamAlfaId());

        String body = post(Actor.COACH_ALFA, "/api/users", request)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        playerId = json.readTree(body).get("id").asLong();
    }

    // ---- who may edit the player ----

    @ParameterizedTest
    @EnumSource(value = Actor.class, names = {"ADMIN", "CHAIRMAN", "COACH_ALFA"})
    void staff_editsNameAndShirtNumber(Actor actor) throws Exception {
        update(actor, playerId, change(NEW_NAME, NEW_SHIRT, world.teamAlfaId()))
                .andExpect(status().isOk());

        getPlayer()
                .andExpect(jsonPath("$.name").value(NEW_NAME))
                .andExpect(jsonPath("$.playerNumber").value(NEW_SHIRT))
                .andExpect(jsonPath("$.teamId").value(world.teamAlfaId()))
                .andExpect(jsonPath("$.email").value(nullValue()))
                .andExpect(jsonPath("$.parentId").value(nullValue()));
    }

    @ParameterizedTest
    @EnumSource(value = Actor.class, names = {"COACH_BETA", "PLAYER_ALFA", "PARENT_ALFA", "PARENT_BETA"})
    void othersAreRefused(Actor actor) throws Exception {
        update(actor, playerId, change(NEW_NAME, NEW_SHIRT, world.teamAlfaId()))
                .andExpect(status().isForbidden());

        assertPlayerIsUnchanged();
    }

    @ParameterizedTest
    @EnumSource(value = Actor.class, names = {"ANON", "INACTIVE_PLAYER"})
    void withoutAValidLogin_isRefused(Actor actor) throws Exception {
        update(actor, playerId, change(NEW_NAME, NEW_SHIRT, world.teamAlfaId()))
                .andExpect(status().isUnauthorized());

        assertPlayerIsUnchanged();
    }

    @Test
    void coachOfAnotherTeam_doesNotLearnThatTheEmailIsMissing() throws Exception {
        UpdatePlayerRequest request = change(NEW_NAME, NEW_SHIRT, world.teamAlfaId());
        request.setEmail("ny.epost@example.test");

        update(Actor.COACH_BETA, playerId, request)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(NOT_THIS_TEAM));
    }

    // ---- shirt number and team ----

    @Test
    void takenShirtNumber_isRefused_andTheCoachIsToldWhy() throws Exception {
        update(Actor.COACH_ALFA, playerId, change(NAME, ClubFixture.SHIRT_BETA, world.teamAlfaId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Tröjnumret används redan."));

        assertPlayerIsUnchanged();
    }

    @Test
    void shirtNumber_canBeCleared() throws Exception {
        update(Actor.COACH_ALFA, playerId, change(NAME, null, world.teamAlfaId()))
                .andExpect(status().isOk());

        getPlayer().andExpect(jsonPath("$.playerNumber").value(nullValue()));
    }

    @Test
    void coach_movesThePlayerBetweenTeamsTheyTrain() throws Exception {
        letCoachAlfaTrainTeamBetaToo();

        update(Actor.COACH_ALFA, playerId, change(NAME, SHIRT, world.teamBetaId()))
                .andExpect(status().isOk());

        getPlayer().andExpect(jsonPath("$.teamId").value(world.teamBetaId()));
    }

    @Test
    void coach_cannotMoveThePlayerToATeamTheyDoNotTrain() throws Exception {
        update(Actor.COACH_ALFA, playerId, change(NAME, SHIRT, world.teamBetaId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(NOT_THIS_TEAM));

        assertPlayerIsUnchanged();
    }

    // ---- email ----

    @ParameterizedTest
    @EnumSource(value = Actor.class, names = {"ADMIN", "CHAIRMAN", "COACH_ALFA"})
    void addingAnEmail_isRefused(Actor actor) throws Exception {
        UpdatePlayerRequest request = change(NEW_NAME, NEW_SHIRT, world.teamAlfaId());
        request.setEmail("ny.epost@example.test");

        update(actor, playerId, request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(CANNOT_ADD_EMAIL));

        assertPlayerIsUnchanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void blankEmail_countsAsMissing(String blank) throws Exception {
        UpdatePlayerRequest request = change(NEW_NAME, SHIRT, world.teamAlfaId());
        request.setEmail(blank);

        update(Actor.COACH_ALFA, playerId, request).andExpect(status().isOk());

        getPlayer()
                .andExpect(jsonPath("$.name").value(NEW_NAME))
                .andExpect(jsonPath("$.email").value(nullValue()));
    }

    @Test
    void playerWithAnEmail_canChangeIt() throws Exception {
        update(Actor.COACH_ALFA, world.playerAlfaId(), changePlayerAlfa("  ny.epost@example.test  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ny.epost@example.test"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void playerWithAnEmail_cannotRemoveIt(String missing) throws Exception {
        update(Actor.COACH_ALFA, world.playerAlfaId(), changePlayerAlfa(missing))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ange en e-postadress."));

        get(Actor.ADMIN, "/api/users/" + world.playerAlfaId())
                .andExpect(jsonPath("$.email").value(ClubFixture.EMAIL_PLAYER_ALFA));
    }

    // ---- attendance ----

    @Test
    void earlierAttendance_isKeptWhenThePlayerIsEditedAndMoved() throws Exception {
        letCoachAlfaTrainTeamBetaToo();
        moveClockTo(FIXTURE_TRAINING_START);
        String attendance = "/api/trainings/" + world.trainingAlfaId() + "/attendance";
        put(Actor.COACH_ALFA, attendance + "/" + playerId, Map.of("status", "PRESENT"))
                .andExpect(status().isOk());

        // An open list shows only the team's players right now, so the player moves back before we look.
        update(Actor.COACH_ALFA, playerId, change(NEW_NAME, null, world.teamBetaId()))
                .andExpect(status().isOk());
        update(Actor.COACH_ALFA, playerId, change(NEW_NAME, null, world.teamAlfaId()))
                .andExpect(status().isOk());

        get(Actor.COACH_ALFA, attendance)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.playerUserId == " + playerId + ")].playerName").value(hasItem(NEW_NAME)))
                .andExpect(jsonPath("$[?(@.playerUserId == " + playerId + ")].status").value(hasItem("PRESENT")));
    }

    private UpdatePlayerRequest change(String name, Integer shirt, long teamId) {
        UpdatePlayerRequest request = new UpdatePlayerRequest();
        request.setName(name);
        request.setPlayerNumber(shirt);
        request.setTeamId(teamId);
        return request;
    }

    private UpdatePlayerRequest changePlayerAlfa(String email) {
        return SampleRequests.keepPlayer(ClubFixture.NAME_PLAYER_ALFA, email,
                ClubFixture.PHONE_PLAYER_ALFA, ClubFixture.SHIRT_ALFA, world.teamAlfaId());
    }

    private ResultActions update(Actor actor, long id, UpdatePlayerRequest request) throws Exception {
        return put(actor, "/api/users/" + id + "/player", request);
    }

    private ResultActions getPlayer() throws Exception {
        return get(Actor.ADMIN, "/api/users/" + playerId).andExpect(status().isOk());
    }

    private void letCoachAlfaTrainTeamBetaToo() throws Exception {
        post(Actor.ADMIN, "/api/teams/" + world.teamBetaId() + "/coaches", SampleRequests.coach(world.coachAlfaId()))
                .andExpect(status().is2xxSuccessful());
    }

    private void assertPlayerIsUnchanged() throws Exception {
        getPlayer()
                .andExpect(jsonPath("$.name").value(NAME))
                .andExpect(jsonPath("$.playerNumber").value(SHIRT))
                .andExpect(jsonPath("$.teamId").value(world.teamAlfaId()))
                .andExpect(jsonPath("$.email").value(nullValue()));
    }
}
