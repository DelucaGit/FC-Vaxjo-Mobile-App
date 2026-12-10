package se.fcvaxjo.api.security.access;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import se.fcvaxjo.api.DTO.CreateUserRequest;
import se.fcvaxjo.api.DTO.UpdatePlayerRequest;
import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.security.JwtService;
import se.fcvaxjo.api.support.Actor;
import se.fcvaxjo.api.support.ClubApiTest;
import se.fcvaxjo.api.support.ClubFixture;
import se.fcvaxjo.api.support.SampleRequests;

/**
 * User reads and writes that already match the target.
 * Reads that still leak personal data are in {@link PiiLeakTest}.
 * Coach writes outside the coach's own team are in {@link CoachUserWriteScopeTest}.
 */
class UserDirectoryAccessTest extends ClubApiTest {

    @Autowired
    private UserRepository users;

    @Test
    void admin_seesParentPhonesInTheDirectory() throws Exception {
        // ADMIN has full access (ADR 0006). Parent phone is x-pii and this role may see it.
        get(Actor.ADMIN, "/api/users")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(ClubFixture.PHONE_PARENT_ALFA)))
                .andExpect(content().string(containsString(ClubFixture.PHONE_PARENT_BETA)));
    }

    @Test
    void coach_seesParentPhoneForPlayerOnOwnTeam() throws Exception {
        // A coach needs the parent's phone to run their own team. x-scope allows that.
        get(Actor.COACH_ALFA, "/api/teams/" + world.teamAlfaId() + "/players")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(ClubFixture.PHONE_PARENT_ALFA)));
    }

    @Test
    void coach_ownTeamRosterDoesNotIncludeTheOtherTeam() throws Exception {
        // This URL is already one team. Asking for the other team's URL is refused (S1-10).
        get(Actor.COACH_ALFA, "/api/teams/" + world.teamAlfaId() + "/players")
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(ClubFixture.PHONE_PARENT_BETA))));
    }

    @Test
    void admin_seesParentPhoneOnOnePlayer() throws Exception {
        get(Actor.ADMIN, "/api/users/" + world.playerBetaId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(ClubFixture.EMAIL_PLAYER_BETA))
                .andExpect(jsonPath("$.parentMobilePhoneNumber").value(ClubFixture.PHONE_PARENT_BETA));
    }

    @Test
    void admin_findsPlayerByShirtOnAnyTeam() throws Exception {
        post(Actor.ADMIN, "/api/users/search", SampleRequests.searchByShirt(ClubFixture.SHIRT_BETA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(ClubFixture.EMAIL_PLAYER_BETA));
    }

    @Test
    void coach_findsPlayerOnOwnTeamByName() throws Exception {
        post(Actor.COACH_ALFA, "/api/users/search", SampleRequests.searchByName("Spelare Alfa"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].email", hasItem(ClubFixture.EMAIL_PLAYER_ALFA)));
    }

    @Test
    void coach_findsPlayerOnOwnTeamByPhoneWithParentPhone() throws Exception {
        post(Actor.COACH_ALFA, "/api/users/search", SampleRequests.searchByPhone(ClubFixture.PHONE_PLAYER_ALFA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(ClubFixture.EMAIL_PLAYER_ALFA))
                .andExpect(jsonPath("$.parentMobilePhoneNumber").value(ClubFixture.PHONE_PARENT_ALFA));
    }

    @Test
    void chairman_listsTheWholeClub() throws Exception {
        get(Actor.CHAIRMAN, "/api/users")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].email", hasItem(ClubFixture.EMAIL_PLAYER_ALFA)))
                .andExpect(jsonPath("$[*].email", hasItem(ClubFixture.EMAIL_PLAYER_BETA)));
    }

    @Test
    void chairman_searchFindsPlayersOnEveryTeam() throws Exception {
        post(Actor.CHAIRMAN, "/api/users/search", SampleRequests.searchByName("Spelare Beta"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].email", hasItem(ClubFixture.EMAIL_PLAYER_BETA)));

        post(Actor.CHAIRMAN, "/api/users/search", SampleRequests.searchByShirt(ClubFixture.SHIRT_ALFA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(ClubFixture.EMAIL_PLAYER_ALFA));

        post(Actor.CHAIRMAN, "/api/users/search", SampleRequests.searchByPhone(ClubFixture.PHONE_PLAYER_BETA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parentMobilePhoneNumber").value(ClubFixture.PHONE_PARENT_BETA));
    }

    @Test
    void admin_canCreatePlayer() throws Exception {
        // x-roles: ADMIN may create users.
        post(Actor.ADMIN, "/api/users", alfaPlayer("ny.admin@example.test", "070-0000-0181", 81))
                .andExpect(status().isCreated());
    }

    @Test
    void coach_canCreatePlayerOnOwnTeam() throws Exception {
        // x-scope: COACH may create a PLAYER. Own team is allowed.
        post(Actor.COACH_ALFA, "/api/users", alfaPlayer("ny.tranare@example.test", "070-0000-0182", 82))
                .andExpect(status().isCreated());
    }

    @Test
    void coach_cannotCreateCoachAccount() throws Exception {
        // x-scope today: COACH may only create PLAYER, not another COACH.
        post(Actor.COACH_ALFA, "/api/users", SampleRequests.newCoach("ny.coach.roll@example.test"))
                .andExpect(status().isForbidden());
    }

    @Test
    void player_cannotCreateUser() throws Exception {
        // PLAYER is not in x-roles for POST /api/users.
        post(Actor.PLAYER_ALFA, "/api/users", alfaPlayer("blockerad.spelare@example.test", "070-0000-0183", 83))
                .andExpect(status().isForbidden());
    }

    @Test
    void parent_cannotCreateUser() throws Exception {
        post(Actor.PARENT_ALFA, "/api/users", alfaPlayer("blockerad.foralder@example.test", "070-0000-0185", 85))
                .andExpect(status().isForbidden());
    }

    @Test
    void admin_canUpdatePlayer() throws Exception {
        put(Actor.ADMIN, "/api/users/" + world.playerAlfaId() + "/player", keepAlfaPlayer())
                .andExpect(status().isOk());
    }

    @Test
    void coach_canUpdatePlayerOnOwnTeam() throws Exception {
        put(Actor.COACH_ALFA, "/api/users/" + world.playerAlfaId() + "/player", keepAlfaPlayer())
                .andExpect(status().isOk());
    }

    @Test
    void player_cannotUpdatePlayer() throws Exception {
        put(Actor.PLAYER_ALFA, "/api/users/" + world.playerAlfaId() + "/player", keepAlfaPlayer())
                .andExpect(status().isForbidden());
    }

    @Test
    void parent_cannotUpdatePlayer() throws Exception {
        put(Actor.PARENT_ALFA, "/api/users/" + world.playerAlfaId() + "/player", keepAlfaPlayer())
                .andExpect(status().isForbidden());
    }

    @Test
    void coach_canRemovePlayerOnOwnTeam() throws Exception {
        // Soft-delete sets active=false. Own-team COACH is allowed (x-roles ADMIN, COACH).
        delete(Actor.COACH_ALFA, "/api/users/" + world.extraPlayerId())
                .andExpect(status().isNoContent());
    }

    @Test
    void admin_canRemovePlayerOnAnyTeam() throws Exception {
        delete(Actor.ADMIN, "/api/users/" + world.playerBetaId())
                .andExpect(status().isNoContent());

        assertFalse(users.findById(world.playerBetaId()).orElseThrow().isActive());
    }

    @Test
    void player_cannotRemovePlayer() throws Exception {
        delete(Actor.PLAYER_ALFA, "/api/users/" + world.extraPlayerId())
                .andExpect(status().isForbidden());
    }

    @Test
    void parent_cannotRemovePlayer() throws Exception {
        delete(Actor.PARENT_ALFA, "/api/users/" + world.extraPlayerId())
                .andExpect(status().isForbidden());
    }

    @Test
    void admin_canChangeRole() throws Exception {
        // x-roles today: only ADMIN. Keeping the same role is enough to show the call is allowed.
        put(Actor.ADMIN, "/api/users/" + world.extraPlayerId() + "/role", SampleRequests.role("PLAYER"))
                .andExpect(status().isOk());
    }

    @Test
    void coach_cannotChangeRole() throws Exception {
        put(Actor.COACH_ALFA, "/api/users/" + world.extraPlayerId() + "/role", SampleRequests.role("PLAYER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void player_cannotChangeRole() throws Exception {
        put(Actor.PLAYER_ALFA, "/api/users/" + world.extraPlayerId() + "/role", SampleRequests.role("COACH"))
                .andExpect(status().isForbidden());
    }

    @Test
    void parent_cannotChangeRole() throws Exception {
        put(Actor.PARENT_BETA, "/api/users/" + world.extraPlayerId() + "/role", SampleRequests.role("COACH"))
                .andExpect(status().isForbidden());
    }

    // ---- POST /api/users/{id}/password-reset (#128) ----

    @Autowired
    private JwtService jwtService;

    private String resetPath(long userId) {
        return "/api/users/" + userId + "/password-reset";
    }

    @Test
    void admin_canResetCoachPassword() throws Exception {
        post(Actor.ADMIN, resetPath(world.coachAlfaId()), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(world.coachAlfaId()))
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty());
    }

    @Test
    void admin_canResetChairmanPassword() throws Exception {
        post(Actor.ADMIN, resetPath(world.chairmanId()), null)
                .andExpect(status().isOk());
    }

    @Test
    void admin_cannotResetOwnPassword() throws Exception {
        // Own password goes through change-password, which asks for the current one.
        post(Actor.ADMIN, resetPath(world.adminId()), null)
                .andExpect(status().isForbidden());
    }

    @Test
    void chairman_canResetCoachPassword() throws Exception {
        post(Actor.CHAIRMAN, resetPath(world.coachAlfaId()), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.temporaryPassword").isNotEmpty());
    }

    @Test
    void chairman_canResetPlayerPassword() throws Exception {
        post(Actor.CHAIRMAN, resetPath(world.playerAlfaId()), null)
                .andExpect(status().isOk());
    }

    @Test
    void chairman_cannotResetAdminPassword() throws Exception {
        // Same rule as role change: a chairman may not act on ADMIN or CHAIRMAN.
        post(Actor.CHAIRMAN, resetPath(world.adminId()), null)
                .andExpect(status().isForbidden());
    }

    @Test
    void chairman_cannotResetOwnPassword() throws Exception {
        post(Actor.CHAIRMAN, resetPath(world.chairmanId()), null)
                .andExpect(status().isForbidden());
    }

    @Test
    void coach_cannotResetPassword() throws Exception {
        post(Actor.COACH_ALFA, resetPath(world.playerAlfaId()), null)
                .andExpect(status().isForbidden());
    }

    @Test
    void player_cannotResetPassword() throws Exception {
        post(Actor.PLAYER_ALFA, resetPath(world.parentAlfaId()), null)
                .andExpect(status().isForbidden());
    }

    @Test
    void parent_cannotResetPassword() throws Exception {
        post(Actor.PARENT_ALFA, resetPath(world.playerAlfaId()), null)
                .andExpect(status().isForbidden());
    }

    @Test
    void anon_cannotResetPassword() throws Exception {
        post(Actor.ANON, resetPath(world.coachAlfaId()), null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void admin_resetUnknownUser_isNotFound() throws Exception {
        post(Actor.ADMIN, resetPath(999_999L), null)
                .andExpect(status().isNotFound());
    }

    @Test
    void reset_stopsOldTokenAndNewPasswordMustBeChanged() throws Exception {
        // The token check compares whole seconds (S1-9). Wait until a later
        // second than the fixture token, so the reset is clearly after it.
        waitUntilALaterSecondThan(jwtService.getIssuedAt(token(Actor.COACH_ALFA)));

        String body = post(Actor.CHAIRMAN, resetPath(world.coachAlfaId()), null)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String temporaryPassword = json.readTree(body).get("temporaryPassword").asString();

        get(Actor.COACH_ALFA, "/api/teams")
                .andExpect(status().isUnauthorized());

        post(Actor.ANON, "/api/auth/login",
                SampleRequests.login(ClubFixture.EMAIL_COACH_ALFA, sharedLogin))
                .andExpect(status().isUnauthorized());

        post(Actor.ANON, "/api/auth/login",
                SampleRequests.login(ClubFixture.EMAIL_COACH_ALFA, temporaryPassword))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true));
    }

    private void waitUntilALaterSecondThan(Instant issuedAt) throws InterruptedException {
        long nextSecondStart = (issuedAt.getEpochSecond() + 1) * 1000L;
        long pauseMs = nextSecondStart - System.currentTimeMillis() + 50;
        if (pauseMs > 0) {
            Thread.sleep(pauseMs);
        }
    }

    @Test
    @DisplayName("F10: dubblett av tröjnummer ger 400 utan stacktrace")
    void admin_duplicateShirt_isBadRequestWithoutSql() throws Exception {
        var response = post(Actor.ADMIN, "/api/users",
                alfaPlayer("ny.troja@example.test", "070-0000-0193", ClubFixture.SHIRT_ALFA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Tröjnumret används redan."));
        assertBodyHides(response, "SQL", "constraint", "Exception", "stack");
    }

    private CreateUserRequest alfaPlayer(String email, String phone, int shirt) {
        return SampleRequests.newPlayer(email, phone, shirt, world.parentAlfaId(), world.teamAlfaId());
    }

    private UpdatePlayerRequest keepAlfaPlayer() {
        return SampleRequests.keepPlayer(
                ClubFixture.NAME_PLAYER_ALFA,
                ClubFixture.EMAIL_PLAYER_ALFA,
                ClubFixture.PHONE_PLAYER_ALFA,
                ClubFixture.SHIRT_ALFA,
                world.teamAlfaId());
    }
}
