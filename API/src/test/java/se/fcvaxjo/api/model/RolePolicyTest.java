package se.fcvaxjo.api.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

import se.fcvaxjo.api.model.RolePolicy.Verdict;

/**
 * Every pair of roles, without Spring (issue #252).
 * The table is shared with the app: UI/src/auth/permissions.test.ts reads the same file.
 * This test reads the "api" column. Maven runs from API/, so the path starts with "..".
 */
class RolePolicyTest {

    @ParameterizedTest(name = "{0} {1} -> {2} as {3} (own={4}): {5}")
    @CsvFileSource(files = "../docs/testing/role-rules.csv", numLinesToSkip = 1)
    void sharedTable(String action, String caller, String target, String newRole, boolean ownAccount,
            boolean api, boolean app) {
        ClubRole callerRole = ClubRole.valueOf(caller);
        Verdict verdict = switch (action) {
            case "create" -> RolePolicy.create(callerRole, ClubRole.valueOf(newRole));
            case "changeRole" -> RolePolicy.changeRole(
                    callerRole, ownAccount, ClubRole.valueOf(target), ClubRole.valueOf(newRole));
            case "resetPassword" -> RolePolicy.resetPassword(callerRole, ownAccount, ClubRole.valueOf(target));
            default -> throw new IllegalArgumentException("Unknown action " + action);
        };
        assertEquals(api, verdict == Verdict.ALLOWED, verdict.toString());
    }

    @Test
    void refusalsSayWhy() {
        assertEquals(Verdict.CLUB_LEAD_ROLE, RolePolicy.create(ClubRole.CHAIRMAN, ClubRole.ADMIN));
        assertEquals(Verdict.PARENT_ONLY_WITH_PLAYER, RolePolicy.create(ClubRole.COACH, ClubRole.PARENT));
        assertEquals(Verdict.DENIED, RolePolicy.create(ClubRole.COACH, ClubRole.COACH));
        assertEquals(Verdict.OWN_ACCOUNT,
                RolePolicy.changeRole(ClubRole.CHAIRMAN, true, ClubRole.CHAIRMAN, ClubRole.ADMIN));
        assertEquals(Verdict.CLUB_LEAD_ROLE,
                RolePolicy.changeRole(ClubRole.CHAIRMAN, false, ClubRole.PLAYER, ClubRole.CHAIRMAN));
        assertEquals(Verdict.ONLY_PLAYER_TO_COACH,
                RolePolicy.changeRole(ClubRole.CHAIRMAN, false, ClubRole.PARENT, ClubRole.COACH));
        assertEquals(Verdict.DENIED, RolePolicy.changeRole(ClubRole.COACH, false, ClubRole.PLAYER, ClubRole.COACH));
        assertEquals(Verdict.OWN_ACCOUNT, RolePolicy.resetPassword(ClubRole.ADMIN, true, ClubRole.ADMIN));
        assertEquals(Verdict.CLUB_LEAD_ROLE, RolePolicy.resetPassword(ClubRole.CHAIRMAN, false, ClubRole.CHAIRMAN));
    }

    @Test
    void unknownRoleNamePassesOnlyForAdminSoTheLookupAnswers400() {
        assertEquals(Verdict.ALLOWED, RolePolicy.create(ClubRole.ADMIN, null));
        assertEquals(Verdict.DENIED, RolePolicy.create(ClubRole.CHAIRMAN, null));
        assertEquals(Verdict.DENIED, RolePolicy.create(null, ClubRole.PLAYER));
        assertEquals(null, ClubRole.fromName("JANITOR"));
        assertEquals(ClubRole.COACH, ClubRole.fromName("COACH"));
    }

    @Test
    void onlyPlayerToCoachClearsPlayerFields() {
        for (ClubRole from : ClubRole.values()) {
            for (ClubRole to : ClubRole.values()) {
                boolean expected = from == ClubRole.PLAYER && to == ClubRole.COACH;
                if (expected) {
                    assertTrue(RolePolicy.clearsPlayerFields(from, to));
                } else {
                    assertFalse(RolePolicy.clearsPlayerFields(from, to), from + " -> " + to);
                }
            }
        }
    }

    @Test
    void onlyLeavingTheCoachRoleStopsBeingCoach() {
        for (ClubRole from : ClubRole.values()) {
            for (ClubRole to : ClubRole.values()) {
                boolean expected = from == ClubRole.COACH && to != ClubRole.COACH;
                if (expected) {
                    assertTrue(RolePolicy.stopsBeingCoach(from, to), from + " -> " + to);
                } else {
                    assertFalse(RolePolicy.stopsBeingCoach(from, to), from + " -> " + to);
                }
            }
        }
    }
}
