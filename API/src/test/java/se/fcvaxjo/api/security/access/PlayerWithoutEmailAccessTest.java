package se.fcvaxjo.api.security.access;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

import se.fcvaxjo.api.DTO.CreateUserRequest;
import se.fcvaxjo.api.DTO.NewParentRequest;
import se.fcvaxjo.api.support.Actor;
import se.fcvaxjo.api.support.ClubApiTest;
import se.fcvaxjo.api.support.SampleRequests;

/**
 * Issue #306: a player needs only a name and a team. Email and parent are optional,
 * and a player without an email has no login.
 */
class PlayerWithoutEmailAccessTest extends ClubApiTest {

    private static final String NAME = "Test Utan Epost";

    // ---- who may create the player ----

    @ParameterizedTest
    @EnumSource(value = Actor.class, names = {"ADMIN", "CHAIRMAN", "COACH_ALFA"})
    void staff_createsPlayerWithoutEmailAndParent(Actor actor) throws Exception {
        createUser(actor, playerWithoutEmail(71, world.teamAlfaId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(NAME))
                .andExpect(jsonPath("$.playerNumber").value(71))
                .andExpect(jsonPath("$.teamId").value(world.teamAlfaId()))
                .andExpect(jsonPath("$.email").value(nullValue()))
                .andExpect(jsonPath("$.parentId").value(nullValue()))
                .andExpect(jsonPath("$.temporaryPassword").value(nullValue()))
                .andExpect(jsonPath("$.parentTemporaryPassword").value(nullValue()));
    }

    @ParameterizedTest
    @EnumSource(value = Actor.class, names = {"COACH_BETA", "PLAYER_ALFA", "PARENT_ALFA"})
    void othersAreRefused(Actor actor) throws Exception {
        createUser(actor, playerWithoutEmail(71, world.teamAlfaId()))
                .andExpect(status().isForbidden());

        assertPlayersOnTeamAlfa(2);
    }

    @Test
    void anonymous_isRefused() throws Exception {
        createUser(Actor.ANON, playerWithoutEmail(71, world.teamAlfaId()))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void playerWithoutName_isRefused(String blank) throws Exception {
        CreateUserRequest request = playerWithoutEmail(71, world.teamAlfaId());
        request.setName(blank);

        createUser(Actor.COACH_ALFA, request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ange ett namn."));

        assertPlayersOnTeamAlfa(2);
    }

    // ---- the player on the team ----

    @Test
    void player_isOnTheTeamsAttendanceList() throws Exception {
        createUser(Actor.COACH_ALFA, playerWithoutEmail(71, world.teamAlfaId()))
                .andExpect(status().isCreated());

        get(Actor.COACH_ALFA, "/api/trainings/" + world.trainingAlfaId() + "/attendance")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].playerName").value(hasItem(NAME)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void blankEmail_isStoredAsNoValue_soSeveralPlayersCanBeAdded(String blank) throws Exception {
        for (int shirt = 71; shirt <= 72; shirt++) {
            CreateUserRequest request = playerWithoutEmail(shirt, world.teamAlfaId());
            request.setEmail(blank);
            createUser(Actor.COACH_ALFA, request)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.email").value(nullValue()))
                    .andExpect(jsonPath("$.temporaryPassword").value(nullValue()));
        }

        // The fixture has two active players on team Alfa.
        assertPlayersOnTeamAlfa(4);
    }

    // ---- no login ----

    @Test
    void player_cannotLogIn() throws Exception {
        createUser(Actor.COACH_ALFA, playerWithoutEmail(71, world.teamAlfaId()))
                .andExpect(status().isCreated());

        login("", sharedLogin).andExpect(status().isBadRequest());
        login(null, sharedLogin).andExpect(status().isBadRequest());
        login(NAME, sharedLogin).andExpect(status().isUnauthorized());
        login("null", sharedLogin).andExpect(status().isUnauthorized());
    }

    // ---- email and parent do not depend on each other ----

    @Test
    void playerWithEmailButNoParent_getsAPasswordThatWorks() throws Exception {
        CreateUserRequest request = playerWithoutEmail(71, world.teamAlfaId());
        request.setEmail("  bara.epost@example.test  ");

        String body = createUser(Actor.COACH_ALFA, request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("bara.epost@example.test"))
                .andExpect(jsonPath("$.parentId").value(nullValue()))
                .andReturn().getResponse().getContentAsString();

        String temporaryPassword = json.readTree(body).get("temporaryPassword").asString();
        login("bara.epost@example.test", temporaryPassword).andExpect(status().isOk());
    }

    @Test
    void playerWithoutEmail_canHaveAnExistingParent() throws Exception {
        CreateUserRequest request = playerWithoutEmail(71, world.teamAlfaId());
        request.setParentId(world.parentAlfaId());

        createUser(Actor.COACH_ALFA, request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parentId").value(world.parentAlfaId()))
                .andExpect(jsonPath("$.temporaryPassword").value(nullValue()));
    }

    @Test
    void playerWithoutEmail_canHaveANewParent_andOnlyTheParentGetsAPassword() throws Exception {
        CreateUserRequest request = playerWithoutEmail(71, world.teamAlfaId());
        request.setNewParent(newParent("070-0000-0371"));

        createUser(Actor.COACH_ALFA, request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parentId").isNumber())
                .andExpect(jsonPath("$.temporaryPassword").value(nullValue()))
                .andExpect(jsonPath("$.parentTemporaryPassword").isNotEmpty());
    }

    // ---- what is still refused ----

    @Test
    void bothExistingAndNewParent_isRefused() throws Exception {
        CreateUserRequest request = playerWithoutEmail(71, world.teamAlfaId());
        request.setParentId(world.parentAlfaId());
        request.setNewParent(newParent("070-0000-0371"));

        createUser(Actor.COACH_ALFA, request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "En spelare kan bara ha en förälder. "
                                + "Välj en befintlig förälder eller lägg till en ny, inte båda."));
    }

    @Test
    void newParentWithMissingDetails_isRefused() throws Exception {
        CreateUserRequest request = playerWithoutEmail(71, world.teamAlfaId());
        request.setNewParent(newParent(" "));

        createUser(Actor.COACH_ALFA, request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ange förälderns telefonnummer."));

        assertPlayersOnTeamAlfa(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"COACH", "CHAIRMAN", "ADMIN", "PARENT"})
    void otherRoles_stillNeedAnEmail(String roleName) throws Exception {
        CreateUserRequest request = new CreateUserRequest();
        request.setName(NAME);
        request.setRoleName(roleName);

        createUser(Actor.ADMIN, request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ange en e-postadress."));

        request.setEmail("  ");
        createUser(Actor.ADMIN, request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ange en e-postadress."));
    }

    private CreateUserRequest playerWithoutEmail(int shirt, long teamId) {
        CreateUserRequest request = new CreateUserRequest();
        request.setName(NAME);
        request.setRoleName("PLAYER");
        request.setPlayerNumber(shirt);
        request.setTeamId(teamId);
        return request;
    }

    private NewParentRequest newParent(String phone) {
        NewParentRequest parent = new NewParentRequest();
        parent.setName("Test Ny Foralder");
        parent.setEmail("ny.foralder.306@example.test");
        parent.setMobilePhoneNumber(phone);
        return parent;
    }

    private ResultActions createUser(Actor actor, CreateUserRequest request) throws Exception {
        return post(actor, "/api/users", request);
    }

    private ResultActions login(String email, String password) throws Exception {
        return post(Actor.ANON, "/api/auth/login", SampleRequests.login(email, password));
    }

    private void assertPlayersOnTeamAlfa(int count) throws Exception {
        get(Actor.ADMIN, "/api/teams/" + world.teamAlfaId() + "/players")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(count)));
    }
}
