// Jest runs in Node. Only this test reads a file (the table shared with the API).
/// <reference types="node" />
import { readFileSync } from 'fs';
import { join } from 'path';
import {
  assignableRoles,
  canChangeRole,
  canEditOrDeleteUser,
  canMakeCoach,
  canResetPassword,
  isClubWide,
  TargetUser,
  Viewer,
} from './permissions';
import { ClubRoleName } from './roles';

// Team 1 = P12 Alfa (the viewer's own team), team 2 = P12 Beta.
const ALFA = { id: 1, name: 'P12 Alfa' };
const BETA = { id: 2, name: 'P12 Beta' };

function viewer(role: ClubRoleName): Viewer {
  return { userId: 100, role, teamIds: [ALFA.id] };
}

const playerInAlfa: TargetUser = { id: 1, roleName: 'PLAYER', teamId: ALFA.id, email: 'playerInAlfa@example.test' };
const playerInBeta: TargetUser = { id: 2, roleName: 'PLAYER', teamId: BETA.id, email: 'playerInBeta@example.test' };
const coach: TargetUser = { id: 3, roleName: 'COACH', teamId: null, email: 'coach@example.test' };
const parent: TargetUser = { id: 4, roleName: 'PARENT', teamId: null, email: 'parent@example.test' };

// One row per role: the expected answer for each rule.
const table: {
  role: ClubRoleName;
  clubWide: boolean;
  assignable: ClubRoleName[];
  changeRole: boolean;
  makeCoach: boolean;
  editAlfa: boolean;
  editBeta: boolean;
}[] = [
  {
    role: 'ADMIN',
    clubWide: true,
    assignable: ['ADMIN', 'CHAIRMAN', 'COACH', 'PLAYER', 'PARENT'],
    changeRole: true,
    makeCoach: true,
    editAlfa: true,
    editBeta: true,
  },
  {
    role: 'CHAIRMAN',
    clubWide: true,
    assignable: ['PLAYER', 'PARENT', 'COACH'],
    changeRole: false,
    makeCoach: true,
    editAlfa: true,
    editBeta: true,
  },
  {
    role: 'COACH',
    clubWide: false,
    assignable: ['PLAYER'],
    changeRole: false,
    makeCoach: false,
    editAlfa: true,
    editBeta: false,
  },
  {
    role: 'PLAYER',
    clubWide: false,
    assignable: [],
    changeRole: false,
    makeCoach: false,
    editAlfa: false,
    editBeta: false,
  },
  {
    role: 'PARENT',
    clubWide: false,
    assignable: [],
    changeRole: false,
    makeCoach: false,
    editAlfa: false,
    editBeta: false,
  },
];

describe.each(table)('$role', (row) => {
  const me = viewer(row.role);

  test('isClubWide', () => {
    expect(isClubWide(row.role)).toBe(row.clubWide);
  });

  test('assignableRoles', () => {
    expect([...assignableRoles(row.role)].sort()).toEqual([...row.assignable].sort());
  });

  test('canChangeRole on another user', () => {
    expect(canChangeRole(me, playerInAlfa)).toBe(row.changeRole);
  });

  test('canChangeRole is false on their own account', () => {
    expect(canChangeRole(me, { ...coach, id: me.userId, roleName: row.role })).toBe(false);
  });

  test('canMakeCoach on a player, never on a coach or parent', () => {
    expect(canMakeCoach(me, playerInAlfa)).toBe(row.makeCoach);
    expect(canMakeCoach(me, coach)).toBe(false);
    expect(canMakeCoach(me, parent)).toBe(false);
  });

  test('canEditOrDeleteUser on players in each team', () => {
    expect(canEditOrDeleteUser(me, playerInAlfa)).toBe(row.editAlfa);
    expect(canEditOrDeleteUser(me, playerInBeta)).toBe(row.editBeta);
  });

  test('canEditOrDeleteUser is false for anyone who is not a player', () => {
    expect(canEditOrDeleteUser(me, coach)).toBe(false);
    expect(canEditOrDeleteUser(me, parent)).toBe(false);
  });
});

/**
 * The same table as the API's RolePolicyTest (issue #252). This test reads the "app" column.
 * The columns differ on one rule only: ADMIN may change their own role in the API,
 * but the app hides it so an admin cannot lock themselves out.
 */
type RuleRow = {
  action: 'create' | 'changeRole' | 'resetPassword';
  caller: ClubRoleName;
  target: string;
  newRole: string;
  ownAccount: boolean;
  api: boolean;
  app: boolean;
};

function readRoleRules(): RuleRow[] {
  const csv = readFileSync(join(__dirname, '../../../docs/testing/role-rules.csv'), 'utf8');
  const [, ...lines] = csv.trim().split(/\r?\n/);
  return lines.map((line) => {
    const [action, caller, target, newRole, ownAccount, api, app] = line.split(',');
    return {
      action: action as RuleRow['action'],
      caller: caller as ClubRoleName,
      target,
      newRole,
      ownAccount: ownAccount === 'true',
      api: api === 'true',
      app: app === 'true',
    };
  });
}

/** What the app shows: the role picker (ADMIN) or "Gör till tränare" (PLAYER to COACH). */
function appAllows(row: RuleRow): boolean {
  const me = viewer(row.caller);
  const target: TargetUser = {
    id: row.ownAccount ? me.userId : 1,
    roleName: row.target,
    teamId: ALFA.id,
    email: 'target@example.test',
  };
  const assignable = assignableRoles(row.caller) as readonly string[];
  switch (row.action) {
    case 'create':
      return assignable.includes(row.newRole);
    case 'changeRole':
      return (
        (canChangeRole(me, target) && assignable.includes(row.newRole)) ||
        (canMakeCoach(me, target) && row.newRole === 'COACH')
      );
    case 'resetPassword':
      return canResetPassword(me, target);
  }
}

describe('shared role table (docs/testing/role-rules.csv)', () => {
  const rows = readRoleRules();

  test('covers every action', () => {
    expect(rows.length).toBe(205);
  });

  test.each(rows)('$action $caller on $target to $newRole (own: $ownAccount)', (row) => {
    expect(appAllows(row)).toBe(row.app);
  });

  test('app and API differ only on ADMIN changing their own role', () => {
    const differ = rows.filter((row) => row.api !== row.app);
    expect(differ.every((row) => row.action === 'changeRole' && row.caller === 'ADMIN' && row.ownAccount)).toBe(
      true,
    );
  });
});

test('unknown or missing role is not club-wide and may assign nothing', () => {
  expect(isClubWide(undefined)).toBe(false);
  expect(assignableRoles('JANITOR')).toEqual([]);
});

describe('canResetPassword', () => {
  const admin: TargetUser = { id: 5, roleName: 'ADMIN', teamId: null, email: 'admin@example.test' };
  const chairman: TargetUser = { id: 6, roleName: 'CHAIRMAN', teamId: null, email: 'chairman@example.test' };

  test('ADMIN may reset everyone else, also ADMIN and CHAIRMAN', () => {
    for (const target of [playerInAlfa, coach, parent, admin, chairman]) {
      expect(canResetPassword(viewer('ADMIN'), target)).toBe(true);
    }
  });

  test('CHAIRMAN may reset PLAYER, PARENT and COACH, not ADMIN or CHAIRMAN', () => {
    expect(canResetPassword(viewer('CHAIRMAN'), playerInAlfa)).toBe(true);
    expect(canResetPassword(viewer('CHAIRMAN'), parent)).toBe(true);
    expect(canResetPassword(viewer('CHAIRMAN'), coach)).toBe(true);
    expect(canResetPassword(viewer('CHAIRMAN'), admin)).toBe(false);
    expect(canResetPassword(viewer('CHAIRMAN'), chairman)).toBe(false);
  });

  test('nobody may reset their own password here', () => {
    const self: TargetUser = { id: 100, roleName: 'PLAYER', teamId: null, email: 'self@example.test' };
    for (const role of ['ADMIN', 'CHAIRMAN'] as const) {
      expect(canResetPassword(viewer(role), self)).toBe(false);
    }
  });

  test('COACH, PLAYER and PARENT may never reset', () => {
    for (const role of ['COACH', 'PLAYER', 'PARENT'] as const) {
      expect(canResetPassword(viewer(role), playerInAlfa)).toBe(false);
    }
  });
});

describe.each([null, '', '  '])('a player with email %p cannot log in', (email) => {
  const playerWithoutEmail: TargetUser = { ...playerInAlfa, email };

  test.each(['ADMIN', 'CHAIRMAN'] as const)('%s gets no login actions, but may edit', (role) => {
    expect(canResetPassword(viewer(role), playerWithoutEmail)).toBe(false);
    expect(canMakeCoach(viewer(role), playerWithoutEmail)).toBe(false);
    expect(canChangeRole(viewer(role), playerWithoutEmail)).toBe(false);
    expect(canEditOrDeleteUser(viewer(role), playerWithoutEmail)).toBe(true);
  });
});
