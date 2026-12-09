package se.fcvaxjo.api.model;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ClubRoleTest {

    @Test
    void onlyAdminAndChairmanCanManageEveryTeam() {
        assertTrue(ClubRole.ADMIN.canManageEveryTeam());
        assertTrue(ClubRole.CHAIRMAN.canManageEveryTeam());
        assertFalse(ClubRole.COACH.canManageEveryTeam());
        assertFalse(ClubRole.PLAYER.canManageEveryTeam());
        assertFalse(ClubRole.PARENT.canManageEveryTeam());
    }

    @Test
    void onlyAdminAndChairmanAreClubLeads() {
        assertTrue(ClubRole.ADMIN.isClubLead());
        assertTrue(ClubRole.CHAIRMAN.isClubLead());
        assertFalse(ClubRole.COACH.isClubLead());
        assertFalse(ClubRole.PLAYER.isClubLead());
        assertFalse(ClubRole.PARENT.isClubLead());
    }

    @Test
    void onlyAdminAndChairmanCanReadEveryTeam() {
        assertTrue(ClubRole.ADMIN.canReadEveryTeam());
        assertTrue(ClubRole.CHAIRMAN.canReadEveryTeam());
        assertFalse(ClubRole.COACH.canReadEveryTeam());
        assertFalse(ClubRole.PLAYER.canReadEveryTeam());
        assertFalse(ClubRole.PARENT.canReadEveryTeam());
    }
}
