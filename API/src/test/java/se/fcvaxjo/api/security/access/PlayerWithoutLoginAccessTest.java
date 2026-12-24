package se.fcvaxjo.api.security.access;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

import se.fcvaxjo.api.DTO.CreateUserRequest;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.support.Actor;
import se.fcvaxjo.api.support.ClubApiTest;
import se.fcvaxjo.api.support.SampleRequests;

/**
 * Issue #310: a player without an email can never log in, so their password
 * cannot be reset and their role cannot be changed.
 */
class PlayerWithoutLoginAccessTest extends ClubApiTest {

    private static final String NO_PASSWORD_RESET =
            "Användaren har ingen e-post och kan inte logga in. Lösenordet kan inte återställas.";
    private static final String NO_ROLE_CHANGE =
            "Användaren har ingen e-post och kan inte logga in. Rollen kan inte ändras.";

    @Autowired
    private UserRepository users;

    // ---- password reset ----

    @ParameterizedTest
    @EnumSource(value = Actor.class, names = {"ADMIN", "CHAIRMAN"})
    void passwordReset_isRefused_andNoPasswordIsStored(Actor actor) throws Exception {
        long playerId = createPlayerWithoutEmail();

        post(actor, resetPath(playerId), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(NO_PASSWORD_RESET));

        assertNull(users.findById(playerId).orElseThrow().getPasswordHash());
    }

    @ParameterizedTest
    @EnumSource(value = Actor.class, names = {"COACH_ALFA", "PLAYER_ALFA", "PARENT_ALFA"})
    void passwordReset_byOthers_isStillForbidden(Actor actor) throws Exception {
        post(actor, resetPath(createPlayerWithoutEmail()), null)
                .andExpect(status().isForbidden());
    }

    // ---- role change ----

    @ParameterizedTest
    @EnumSource(value = Actor.class, names = {"ADMIN", "CHAIRMAN"})
    void roleChange_isRefused_andThePlayerIsUnchanged(Actor actor) throws Exception {
        long playerId = createPlayerWithoutEmail();

        put(actor, rolePath(playerId), SampleRequests.role("COACH"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(NO_ROLE_CHANGE));

        get(Actor.ADMIN, "/api/users/" + playerId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roleName").value("PLAYER"))
                .andExpect(jsonPath("$.playerNumber").value(71))
                .andExpect(jsonPath("$.teamId").value(world.teamAlfaId()));
    }

    @ParameterizedTest
    @EnumSource(value = Actor.class, names = {"COACH_ALFA", "PLAYER_ALFA", "PARENT_ALFA"})
    void roleChange_byOthers_isStillForbidden(Actor actor) throws Exception {
        put(actor, rolePath(createPlayerWithoutEmail()), SampleRequests.role("COACH"))
                .andExpect(status().isForbidden());
    }

    @Test
    void chairman_givingAdminRole_getsTheSameAnswerAsForAnyPlayer() throws Exception {
        put(Actor.CHAIRMAN, rolePath(createPlayerWithoutEmail()), SampleRequests.role("ADMIN"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Ordförande kan inte ge rollen admin eller ordförande."));
    }

    // ---- old rows ----

    @Test
    void blankEmailInTheDatabase_countsAsNoEmail() throws Exception {
        AppUser player = users.findById(world.extraPlayerId()).orElseThrow();
        player.setEmail("  ");
        users.saveAndFlush(player);

        post(Actor.ADMIN, resetPath(player.getId()), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(NO_PASSWORD_RESET));
        put(Actor.ADMIN, rolePath(player.getId()), SampleRequests.role("COACH"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(NO_ROLE_CHANGE));
    }

    private long createPlayerWithoutEmail() throws Exception {
        CreateUserRequest request = new CreateUserRequest();
        request.setName("Test Utan Epost");
        request.setRoleName("PLAYER");
        request.setPlayerNumber(71);
        request.setTeamId(world.teamAlfaId());

        String body = post(Actor.ADMIN, "/api/users", request)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    private String resetPath(long userId) {
        return "/api/users/" + userId + "/password-reset";
    }

    private String rolePath(long userId) {
        return "/api/users/" + userId + "/role";
    }
}
