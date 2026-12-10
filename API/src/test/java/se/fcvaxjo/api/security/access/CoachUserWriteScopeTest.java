package se.fcvaxjo.api.security.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.support.Actor;
import se.fcvaxjo.api.support.ClubApiTest;
import se.fcvaxjo.api.support.ClubFixture;
import se.fcvaxjo.api.support.SampleRequests;

/**
 * Story S1-3: a coach may change users only on a team they train.
 */
class CoachUserWriteScopeTest extends ClubApiTest {

    private static final String NOT_THIS_TEAM =
            "Bara admin, ordförande eller lagets tränare kan hantera lagets spelare.";

    @Autowired
    private UserRepository users;

    @Test
    @DisplayName("S1-3: tränare ska inte skapa spelare i ett annat lag")
    void coachFromOtherTeam_cannotCreatePlayer() throws Exception {
        post(Actor.COACH_ALFA, "/api/users",
                SampleRequests.newPlayer("ny.beta@example.test", "070-0000-0282", 82,
                        world.parentBetaId(), world.teamBetaId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(NOT_THIS_TEAM));

        assertTrue(users.findByEmail("ny.beta@example.test").isEmpty());
    }

    @Test
    @DisplayName("S1-3: tränare ska inte ändra en spelare i ett annat lag")
    void coachFromOtherTeam_cannotUpdatePlayer() throws Exception {
        put(Actor.COACH_ALFA, "/api/users/" + world.playerBetaId() + "/player",
                SampleRequests.keepPlayer(
                        ClubFixture.NAME_PLAYER_BETA,
                        ClubFixture.EMAIL_PLAYER_BETA,
                        ClubFixture.PHONE_PLAYER_BETA,
                        ClubFixture.SHIRT_BETA,
                        world.teamBetaId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(NOT_THIS_TEAM));
    }

    @Test
    @DisplayName("S1-3: tränare ska inte flytta en egen spelare till ett annat lag")
    void coach_cannotMoveOwnPlayerToOtherTeam() throws Exception {
        put(Actor.COACH_ALFA, "/api/users/" + world.playerAlfaId() + "/player",
                SampleRequests.keepPlayer(
                        ClubFixture.NAME_PLAYER_ALFA,
                        ClubFixture.EMAIL_PLAYER_ALFA,
                        ClubFixture.PHONE_PLAYER_ALFA,
                        ClubFixture.SHIRT_ALFA,
                        world.teamBetaId()))
                .andExpect(status().isForbidden());

        assertEquals(world.teamAlfaId(), users.findById(world.playerAlfaId()).orElseThrow().getTeamId());
    }

    @Test
    @DisplayName("S1-3: tränare ska inte ta bort en spelare i ett annat lag")
    void coachFromOtherTeam_cannotRemovePlayer() throws Exception {
        delete(Actor.COACH_BETA, "/api/users/" + world.extraPlayerId())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(NOT_THIS_TEAM));

        assertTrue(users.findById(world.extraPlayerId()).orElseThrow().isActive());
    }

    @Test
    @DisplayName("F7: tränare ska inte få veta att e-posten finns i ett annat lag")
    void coach_duplicateEmailOutsideTheTeam_usesAGenericMessage() throws Exception {
        var response = post(Actor.COACH_ALFA, "/api/users",
                SampleRequests.newPlayer(ClubFixture.EMAIL_PLAYER_BETA, "070-0000-0281", 81,
                        world.parentAlfaId(), world.teamAlfaId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Det gick inte att skapa användaren."));
        assertBodyHides(response, "E-postadressen används redan.", "Telefonnumret används redan.",
                ClubFixture.NAME_PLAYER_BETA);
    }

    @Test
    @DisplayName("F7: tränare ska inte få veta att telefonen finns i ett annat lag")
    void coach_duplicatePhoneOutsideTheTeam_usesAGenericMessage() throws Exception {
        var response = post(Actor.COACH_ALFA, "/api/users",
                SampleRequests.newPlayer("ny.telefon@example.test", ClubFixture.PHONE_PLAYER_BETA, 82,
                        world.parentAlfaId(), world.teamAlfaId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Det gick inte att skapa användaren."));
        assertBodyHides(response, "E-postadressen används redan.", "Telefonnumret används redan.",
                ClubFixture.NAME_PLAYER_BETA);
    }

    @Test
    @DisplayName("F7: samma text när dubbletten ligger i tränarens eget lag")
    void coach_duplicateOnOwnTeam_usesTheSameGenericMessage() throws Exception {
        // A different sentence for "own team" would still show that the other answer means "outside".
        post(Actor.COACH_ALFA, "/api/users",
                SampleRequests.newPlayer(ClubFixture.EMAIL_PLAYER_ALFA, "070-0000-0283", 83,
                        world.parentAlfaId(), world.teamAlfaId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Det gick inte att skapa användaren."));
    }

    @Test
    @DisplayName("F10: tränare ska inte få veta att tröjnumret finns i ett annat lag")
    void coach_duplicateShirtOutsideTheTeam_usesTheGenericMessage() throws Exception {
        var response = post(Actor.COACH_ALFA, "/api/users",
                SampleRequests.newPlayer("ny.troja.tranare@example.test", "070-0000-0285",
                        ClubFixture.SHIRT_BETA, world.parentAlfaId(), world.teamAlfaId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Det gick inte att skapa användaren."));
        assertBodyHides(response, "Tröjnumret används redan.", ClubFixture.NAME_PLAYER_BETA);
    }

    @Test
    @DisplayName("F7: admin får fortfarande den exakta dubbletttexten")
    void admin_duplicateEmail_keepsTheExactMessage() throws Exception {
        post(Actor.ADMIN, "/api/users",
                SampleRequests.newPlayer(ClubFixture.EMAIL_PLAYER_BETA, "070-0000-0284", 84,
                        world.parentBetaId(), world.teamBetaId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("E-postadressen används redan."));
    }
}
