package se.fcvaxjo.api.security.access;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import se.fcvaxjo.api.DTO.CreateUserRequest;
import se.fcvaxjo.api.support.Actor;
import se.fcvaxjo.api.support.ClubApiTest;
import se.fcvaxjo.api.support.SampleRequests;

/** Issue #308: a player without email and parent is found by name and by shirt number. */
class PlayerWithoutEmailSearchTest extends ClubApiTest {

    private static final String NAME = "Test Utan Epost";
    private static final int SHIRT = 71;

    @BeforeEach
    void addPlayerWithoutEmailToTeamAlfa() throws Exception {
        CreateUserRequest player = new CreateUserRequest();
        player.setName(NAME);
        player.setRoleName("PLAYER");
        player.setPlayerNumber(SHIRT);
        player.setTeamId(world.teamAlfaId());
        post(Actor.ADMIN, "/api/users", player).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @EnumSource(value = Actor.class, names = {"COACH_ALFA", "CHAIRMAN"})
    void isFoundByPartOfTheName(Actor actor) throws Exception {
        post(actor, "/api/users/search", SampleRequests.searchByName("utan ep"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value(NAME))
                .andExpect(jsonPath("$[0].playerNumber").value(SHIRT))
                .andExpect(jsonPath("$[0].email").value(nullValue()))
                .andExpect(jsonPath("$[0].parentId").value(nullValue()));
    }

    @ParameterizedTest
    @EnumSource(value = Actor.class, names = {"COACH_ALFA", "CHAIRMAN"})
    void isFoundByShirtNumber(Actor actor) throws Exception {
        post(actor, "/api/users/search", SampleRequests.searchByShirt(SHIRT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(NAME))
                .andExpect(jsonPath("$.email").value(nullValue()))
                .andExpect(jsonPath("$.parentId").value(nullValue()));
    }
}
