package se.fcvaxjo.api.security.access;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import se.fcvaxjo.api.DTO.CreateUserRequest;
import se.fcvaxjo.api.DTO.NewParentRequest;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.support.Actor;
import se.fcvaxjo.api.support.ClubApiTest;

class ParentCreationAccessTest extends ClubApiTest {

    private static final String STANDALONE_PARENT_DENIED =
            "En tränare kan inte skapa en förälder ensam. "
                    + "Skapa föräldern tillsammans med en spelare i ett lag du är tränare för.";

    @Autowired
    private UserRepository users;

    @Test
    void coach_cannotCreateStandaloneParent() throws Exception {
        post(Actor.COACH_ALFA, "/api/users", standaloneParent("ny.foralder.tranare@example.test", "070-0000-0301"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(STANDALONE_PARENT_DENIED));

        assertTrue(users.findByEmail("ny.foralder.tranare@example.test").isEmpty());
    }

    @Test
    void admin_canCreateStandaloneParent() throws Exception {
        post(Actor.ADMIN, "/api/users", standaloneParent("ny.foralder.admin@example.test", "070-0000-0302"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roleName").value("PARENT"))
                .andExpect(jsonPath("$.teamId").value(nullValue()));

        AppUser created = users.findByEmail("ny.foralder.admin@example.test").orElseThrow();
        assertNull(created.getParentId());
    }

    @Test
    void chairman_canCreateStandaloneParent() throws Exception {
        post(Actor.CHAIRMAN, "/api/users", standaloneParent("ny.foralder.ordf@example.test", "070-0000-0303"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roleName").value("PARENT"))
                .andExpect(jsonPath("$.teamId").value(nullValue()));
    }

    @Test
    void coach_createsPlayerAndParentOnOwnTeam() throws Exception {
        CreateUserRequest request = playerWithNewParent(
                "ny.spelare.med.foralder@example.test", 86, world.teamAlfaId(),
                "ny.foralder.med.spelare@example.test", "070-0000-0304");

        post(Actor.COACH_ALFA, "/api/users", request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.teamId").value(world.teamAlfaId()))
                .andExpect(jsonPath("$.parentTemporaryPassword").isNotEmpty());

        AppUser player = users.findByEmail("ny.spelare.med.foralder@example.test").orElseThrow();
        AppUser parent = users.findByEmail("ny.foralder.med.spelare@example.test").orElseThrow();
        assertEquals(parent.getId(), player.getParentId());
        assertEquals(world.teamAlfaId(), player.getTeamId());
    }

    @Test
    void coach_cannotCreateParentThroughPlayerOnOtherTeam() throws Exception {
        CreateUserRequest request = playerWithNewParent(
                "ny.spelare.fel.lag@example.test", 87, world.teamBetaId(),
                "ny.foralder.fel.lag@example.test", "070-0000-0305");

        post(Actor.COACH_ALFA, "/api/users", request)
                .andExpect(status().isForbidden());

        assertTrue(users.findByEmail("ny.spelare.fel.lag@example.test").isEmpty());
        assertTrue(users.findByEmail("ny.foralder.fel.lag@example.test").isEmpty());
    }

    private CreateUserRequest standaloneParent(String email, String phone) {
        CreateUserRequest request = new CreateUserRequest();
        request.setName("Test Ny Foralder");
        request.setEmail(email);
        request.setRoleName("PARENT");
        request.setMobilePhoneNumber(phone);
        return request;
    }

    private CreateUserRequest playerWithNewParent(
            String playerEmail, int shirt, long teamId, String parentEmail, String parentPhone) {
        CreateUserRequest request = new CreateUserRequest();
        request.setName("Test Ny Spelare");
        request.setEmail(playerEmail);
        request.setRoleName("PLAYER");
        request.setPlayerNumber(shirt);
        request.setTeamId(teamId);
        NewParentRequest parent = new NewParentRequest();
        parent.setName("Test Ny Foralder");
        parent.setEmail(parentEmail);
        parent.setMobilePhoneNumber(parentPhone);
        request.setNewParent(parent);
        return request;
    }
}
