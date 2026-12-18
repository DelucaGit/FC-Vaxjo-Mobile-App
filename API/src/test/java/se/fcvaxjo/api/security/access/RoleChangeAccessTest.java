package se.fcvaxjo.api.security.access;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import se.fcvaxjo.api.DTO.CreateUserRequest;
import se.fcvaxjo.api.support.Actor;
import se.fcvaxjo.api.support.ClubApiTest;
import se.fcvaxjo.api.support.ClubFixture;
import se.fcvaxjo.api.support.SampleRequests;

class RoleChangeAccessTest extends ClubApiTest {

    private static final String CANNOT_ASSIGN_CLUB_LEAD =
            "Ordförande kan inte ge rollen admin eller ordförande.";
    private static final String ONLY_PLAYER_TO_COACH =
            "Ordförande kan bara ändra en spelare till tränare.";
    private static final String CANNOT_CHANGE_OWN_ROLE =
            "Du kan inte ändra din egen roll.";

    @Test
    void chairman_createsCoachWithoutShirtNumber() throws Exception {
        long coachId = createUser(Actor.CHAIRMAN, coachWithShirt("ny.tranare.ordf@example.test", 9));

        assertCoachWithoutRoster(Actor.ADMIN, coachId);
    }

    @Test
    void admin_createsCoachWithoutShirtNumber() throws Exception {
        long coachId = createUser(Actor.ADMIN, coachWithShirt("ny.tranare.admin@example.test", 8));

        assertCoachWithoutRoster(Actor.ADMIN, coachId);
    }

    @Test
    void chairman_cannotCreateAdmin() throws Exception {
        post(Actor.CHAIRMAN, "/api/users", newUser("ny.admin.ordf@example.test", "ADMIN"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(CANNOT_ASSIGN_CLUB_LEAD));
    }

    @Test
    void chairman_cannotCreateChairman() throws Exception {
        post(Actor.CHAIRMAN, "/api/users", newUser("ny.ordf.ordf@example.test", "CHAIRMAN"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(CANNOT_ASSIGN_CLUB_LEAD));
    }

    @Test
    void admin_canCreateAdmin() throws Exception {
        long adminId = createUser(Actor.ADMIN, newUser("ny.admin.admin@example.test", "ADMIN"));

        get(Actor.ADMIN, "/api/users/" + adminId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roleName").value("ADMIN"));
    }

    @Test
    void chairman_promotesPlayerToCoachAndClearsRoster() throws Exception {
        put(Actor.CHAIRMAN, rolePath(world.extraPlayerId()), SampleRequests.role("COACH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(world.extraPlayerId()))
                .andExpect(jsonPath("$.roleName").value("COACH"));

        assertCoachWithoutRoster(Actor.ADMIN, world.extraPlayerId());
        get(Actor.ADMIN, "/api/users/" + world.parentAlfaId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roleName").value("PARENT"));
        get(Actor.ADMIN, "/api/teams/" + world.teamAlfaId() + "/players")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + world.extraPlayerId() + ")]").isEmpty());
        get(Actor.ADMIN, "/api/teams/" + world.teamAlfaId() + "/coaches")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + world.extraPlayerId() + ")]").isEmpty());
        post(Actor.ADMIN, "/api/users", SampleRequests.newPlayer("ny.trojan.ledig@example.test",
                "070-0000-0186", ClubFixture.SHIRT_EXTRA, world.parentAlfaId(), world.teamAlfaId()))
                .andExpect(status().isCreated());
    }

    @Test
    void admin_promotesPlayerToCoachAndClearsRoster() throws Exception {
        put(Actor.ADMIN, rolePath(world.extraPlayerId()), SampleRequests.role("COACH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roleName").value("COACH"));

        assertCoachWithoutRoster(Actor.CHAIRMAN, world.extraPlayerId());
    }

    @Test
    void admin_turnsCoachIntoParent_familiesNoLongerSeeThemAsCoach() throws Exception {
        put(Actor.ADMIN, rolePath(world.coachAlfaId()), SampleRequests.role("PARENT"))
                .andExpect(status().isOk());

        get(Actor.PLAYER_ALFA, "/api/my/coaches")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)))
                .andExpect(content().string(not(containsString(ClubFixture.EMAIL_COACH_ALFA))))
                .andExpect(content().string(not(containsString(ClubFixture.PHONE_COACH_ALFA))));
        get(Actor.ADMIN, "/api/teams/" + world.teamAlfaId() + "/coaches")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + world.coachAlfaId() + ")]").isEmpty());
    }

    @Test
    void formerCoach_madeCoachAgain_doesNotGetTheOldTeamBack() throws Exception {
        put(Actor.ADMIN, rolePath(world.coachAlfaId()), SampleRequests.role("PARENT"))
                .andExpect(status().isOk());
        put(Actor.ADMIN, rolePath(world.coachAlfaId()), SampleRequests.role("COACH"))
                .andExpect(status().isOk());

        get(Actor.COACH_ALFA, "/api/my/teams")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        get(Actor.COACH_ALFA, "/api/teams/" + world.teamAlfaId() + "/players")
                .andExpect(status().isForbidden());
    }

    @Test
    void admin_savesCoachRoleAgain_coachKeepsTheirTeam() throws Exception {
        put(Actor.ADMIN, rolePath(world.coachAlfaId()), SampleRequests.role("COACH"))
                .andExpect(status().isOk());

        get(Actor.COACH_ALFA, "/api/my/teams")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(world.teamAlfaId()));
    }

    @Test
    void chairman_cannotGiveAdminRole() throws Exception {
        put(Actor.CHAIRMAN, rolePath(world.coachAlfaId()), SampleRequests.role("ADMIN"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(CANNOT_ASSIGN_CLUB_LEAD));
    }

    @Test
    void chairman_cannotGiveChairmanRole() throws Exception {
        put(Actor.CHAIRMAN, rolePath(world.coachAlfaId()), SampleRequests.role("CHAIRMAN"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(CANNOT_ASSIGN_CLUB_LEAD));
    }

    @Test
    void chairman_canOnlyTurnAPlayerIntoACoach() throws Exception {
        put(Actor.CHAIRMAN, rolePath(world.coachAlfaId()), SampleRequests.role("PLAYER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(ONLY_PLAYER_TO_COACH));
    }

    @Test
    void chairman_cannotChangeOwnRole() throws Exception {
        put(Actor.CHAIRMAN, rolePath(world.chairmanId()), SampleRequests.role("COACH"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(CANNOT_CHANGE_OWN_ROLE));
    }

    @Test
    void admin_canChangeOwnRole() throws Exception {
        put(Actor.ADMIN, rolePath(world.adminId()), SampleRequests.role("COACH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roleName").value("COACH"));
    }

    private long createUser(Actor actor, CreateUserRequest request) throws Exception {
        String body = post(actor, "/api/users", request)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    private void assertCoachWithoutRoster(Actor reader, long userId) throws Exception {
        get(reader, "/api/users/" + userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roleName").value("COACH"))
                .andExpect(jsonPath("$.playerNumber").value(nullValue()))
                .andExpect(jsonPath("$.parentId").value(nullValue()))
                .andExpect(jsonPath("$.teamId").value(nullValue()));
    }

    private CreateUserRequest coachWithShirt(String email, int shirt) {
        CreateUserRequest request = SampleRequests.newCoach(email);
        request.setPlayerNumber(shirt);
        return request;
    }

    private CreateUserRequest newUser(String email, String roleName) {
        CreateUserRequest request = new CreateUserRequest();
        request.setName("Test Ny Medlem");
        request.setEmail(email);
        request.setRoleName(roleName);
        return request;
    }

    private String rolePath(long userId) {
        return "/api/users/" + userId + "/role";
    }
}
