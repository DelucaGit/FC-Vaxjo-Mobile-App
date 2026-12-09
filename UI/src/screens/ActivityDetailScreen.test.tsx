import { fireEvent, render, screen } from '@testing-library/react-native';
import { listMyLeaveRequests, type LeaveRequest } from '../api/leaveRequests';
import { getMatch, listMatchAttendance, setMatchCancelled } from '../api/matches';
import { getMyMatch, getMyTraining, listMyCoaches, type MyMatch, type MyTraining } from '../api/mySchedule';
import { listTeamCoaches } from '../api/teams';
import { getTraining, listTrainingAttendance, setTrainingCancelled } from '../api/trainings';
import type { ClubUser } from '../api/users';
import ActivityDetailScreen from './ActivityDetailScreen';

jest.mock('../api/trainings', () => ({
  getTraining: jest.fn(),
  listTrainingAttendance: jest.fn(),
  setTrainingCancelled: jest.fn(),
}));
jest.mock('../api/matches', () => ({
  getMatch: jest.fn(),
  listMatchAttendance: jest.fn(),
  setMatchCancelled: jest.fn(),
}));
jest.mock('../api/mySchedule', () => ({
  getMyMatch: jest.fn(),
  getMyTraining: jest.fn(),
  listMyCoaches: jest.fn(),
}));
jest.mock('../api/leaveRequests', () => ({ listMyLeaveRequests: jest.fn() }));
jest.mock('../api/teams', () => ({ listTeamCoaches: jest.fn() }));
let mockRole = 'COACH';
jest.mock('../auth/AuthContext', () => ({
  useAuth: () => ({ session: { roleName: mockRole } }),
}));
jest.mock('@react-navigation/native', () => {
  const { useEffect } = jest.requireActual('react');
  return { useFocusEffect: (effect: () => void) => useEffect(effect, [effect]) };
});

beforeEach(() => {
  jest.mocked(listMyCoaches).mockResolvedValue([]);
  jest.mocked(listMyLeaveRequests).mockResolvedValue([]);
  jest.mocked(listTeamCoaches).mockResolvedValue([]);
});

const navigation = { navigate: jest.fn(), goBack: jest.fn() };
type Props = Parameters<typeof ActivityDetailScreen>[0];
const propsFor = (kind: 'training' | 'match', id: number) =>
  ({ navigation, route: { key: 'd', name: 'ActivityDetail', params: { kind, id } } }) as unknown as Props;

const training = {
  id: 5,
  teamId: 10,
  teamName: 'P2014',
  startsAt: '2020-11-10T17:30:00',
  endsAt: '2020-11-10T19:00:00',
  type: 'FOOTBALL' as const,
  venue: null,
  status: 'SCHEDULED' as const,
  cancelReason: null,
  createdByUserId: 1,
  attendanceLockedAt: null,
};

test('training: info rows, actions and the Närvaro button', async () => {
  jest.mocked(getTraining).mockResolvedValue(training);
  jest.mocked(listTrainingAttendance).mockResolvedValue([
    { playerUserId: 1, playerName: 'A', playerNumber: 7, status: null },
  ]);

  await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

  expect(await screen.findByText('1 ej markerade')).toBeTruthy();
  expect(screen.getByText('Fotbollsträning')).toBeTruthy();
  expect(screen.getByText('P2014')).toBeTruthy();

  await fireEvent.press(screen.getByText('Redigera träning'));
  expect(navigation.navigate).toHaveBeenCalledWith('EditTraining', { trainingId: 5 });
  await fireEvent.press(screen.getByText('Ställ in träning'));
  expect(navigation.navigate).toHaveBeenCalledWith('CancelTraining', { trainingId: 5 });
  await fireEvent.press(screen.getByRole('button', { name: 'Närvaro' }));
  expect(navigation.navigate).toHaveBeenCalledWith('Attendance', { kind: 'training', id: 5 });
  expect(screen.queryByText('Återaktivera')).toBeNull();
});

test('cancelled training is struck through and can be reactivated', async () => {
  const cancelled = { ...training, status: 'CANCELLED' as const, cancelReason: 'Snö' };
  jest.mocked(getTraining).mockResolvedValueOnce(cancelled).mockResolvedValueOnce(training);
  jest.mocked(listTrainingAttendance).mockResolvedValue([]);
  jest.mocked(setTrainingCancelled).mockResolvedValue(training);

  await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

  expect(await screen.findByText('Inställd · Snö')).toBeTruthy();
  expect(screen.getByText('Fotbollsträning')).toHaveStyle({ textDecorationLine: 'line-through' });
  expect(screen.queryByText('Ställ in träning')).toBeNull();
  expect(screen.queryByRole('button', { name: 'Närvaro' })).toBeNull();

  await fireEvent.press(screen.getByText('Återaktivera'));

  expect(setTrainingCancelled).toHaveBeenCalledWith(5, false);
  expect(await screen.findByRole('button', { name: 'Närvaro' })).toBeTruthy();
  expect(screen.queryByText('Inställd · Snö')).toBeNull();
});

const match = {
  id: 3,
  teamId: 10,
  teamName: 'P2014',
  opponent: 'Östers IF',
  kickoffAt: '2020-11-21T10:00:00',
  venue: 'Värendsvallen',
  homeAway: 'HOME' as const,
  result: null,
  createdByUserId: 1,
  attendanceLockedAt: '2020-11-21T19:05:00',
};

test('match: result, Hemma/Borta, lock stamp, "Ändra" and "Ange resultat"', async () => {
  mockRole = 'COACH';
  jest.mocked(getMatch).mockResolvedValue(match);
  jest.mocked(listMatchAttendance).mockResolvedValue([]);

  await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

  expect(await screen.findByText('Match mot Östers IF')).toBeTruthy();
  expect(screen.getByText('Hemma')).toBeTruthy();
  expect(screen.getByText('–')).toBeTruthy();
  expect(screen.getByText('Låst 21 nov 19:05')).toBeTruthy();
  expect(screen.queryByText('Redigera träning')).toBeNull();
  expect(screen.queryByText('Ställ in träning')).toBeNull();

  await fireEvent.press(screen.getByText('Ange resultat'));
  expect(navigation.navigate).toHaveBeenCalledWith('SetResult', { matchId: 3 });
  await fireEvent.press(screen.getByText('Ändra'));
  expect(navigation.navigate).toHaveBeenCalledWith('EditMatch', { matchId: 3 });
});

test('match: the end time is shown next to the kick-off when set (#219)', async () => {
  mockRole = 'COACH';
  jest.mocked(getMatch).mockResolvedValue({ ...match, endsAt: '2020-11-21T11:30:00' });
  jest.mocked(listMatchAttendance).mockResolvedValue([]);

  await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

  expect(await screen.findByText(/10:00–11:30$/)).toBeTruthy();
});

test('match: a coach can open "Ställ in match"', async () => {
  mockRole = 'COACH';
  jest.mocked(getMatch).mockResolvedValue(match);

  await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

  await fireEvent.press(await screen.findByText('Ställ in match'));
  expect(navigation.navigate).toHaveBeenCalledWith('CancelMatch', { matchId: 3 });
});

test('cancelled match: struck through, no result or attendance, and can be reactivated', async () => {
  mockRole = 'COACH';
  const open = { ...match, attendanceLockedAt: null, status: 'SCHEDULED' as const };
  const cancelled = { ...open, status: 'CANCELLED' as const, cancelReason: 'Regn' };
  jest.mocked(getMatch).mockResolvedValueOnce(cancelled).mockResolvedValueOnce(open);
  jest.mocked(listMatchAttendance).mockResolvedValue([]);
  jest.mocked(setMatchCancelled).mockResolvedValue(open);

  await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

  expect(await screen.findByText('Inställd · Regn')).toBeTruthy();
  expect(screen.getByText('Match mot Östers IF')).toHaveStyle({ textDecorationLine: 'line-through' });
  expect(screen.queryByRole('button', { name: 'Närvaro' })).toBeNull();
  expect(screen.queryByText('Ange resultat')).toBeNull();
  expect(screen.queryByText('Resultat')).toBeNull();
  expect(screen.queryByText('Ställ in match')).toBeNull();
  // Editing is still allowed while cancelled.
  expect(screen.getByText('Ändra')).toBeTruthy();

  await fireEvent.press(screen.getByText('Återaktivera'));

  expect(setMatchCancelled).toHaveBeenCalledWith(3, false);
  expect(await screen.findByRole('button', { name: 'Närvaro' })).toBeTruthy();
  expect(screen.queryByText('Inställd · Regn')).toBeNull();
  expect(screen.getByText('Ange resultat')).toBeTruthy();
});

describe('Spelare (N)', () => {
  test('training: lists every player with name and number, no status', async () => {
    mockRole = 'COACH';
    jest.mocked(getTraining).mockResolvedValue(training);
    jest.mocked(listTrainingAttendance).mockResolvedValue([
      { playerUserId: 1, playerName: 'Alva Berg', playerNumber: 7, status: 'PRESENT' },
      { playerUserId: 2, playerName: 'Bo Ek', playerNumber: null, status: 'EXCUSED' },
      { playerUserId: 3, playerName: 'Cleo Lind', playerNumber: 12, status: null },
    ]);

    await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

    expect(await screen.findByText('Spelare (3)')).toBeTruthy();
    expect(screen.getByText('Alva Berg')).toBeTruthy();
    expect(screen.getByText('#7')).toBeTruthy();
    expect(screen.getByText('Bo Ek')).toBeTruthy();
    expect(screen.getByText('Cleo Lind')).toBeTruthy();
    expect(screen.getByText('#12')).toBeTruthy();
    expect(screen.queryByText(/Närvarande|Frånvarande|Ledig|Ursäktad/)).toBeNull();
  });

  test('match (coach): lists the players of a locked list', async () => {
    mockRole = 'COACH';
    jest.mocked(getMatch).mockResolvedValue(match);
    jest.mocked(listMatchAttendance).mockResolvedValue([
      { playerUserId: 1, playerName: 'Alva Berg', playerNumber: 7, status: 'ABSENT' },
      // Left out of an automatic lock: not on the list.
      { playerUserId: 2, playerName: 'Bo Ek', playerNumber: 9, status: null },
    ]);

    await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

    expect(await screen.findByText('Spelare (1)')).toBeTruthy();
    expect(screen.getByText('Alva Berg')).toBeTruthy();
    expect(screen.queryByText('Bo Ek')).toBeNull();
    expect(screen.queryByText('Frånvarande')).toBeNull();
  });
});

describe("staff see the Lag's Tränare", () => {
  const coach = (id: number, name: string) => ({ id, name }) as ClubUser;

  afterEach(() => {
    mockRole = 'COACH';
  });

  test.each(['ADMIN', 'CHAIRMAN', 'COACH'])('%s on a training', async (role) => {
    mockRole = role;
    jest.mocked(getTraining).mockResolvedValue(training);
    jest.mocked(listTrainingAttendance).mockResolvedValue([
      { playerUserId: 1, playerName: 'Alva Berg', playerNumber: 7, status: null },
    ]);
    jest.mocked(listTeamCoaches).mockResolvedValue([coach(20, 'Anna Tränare'), coach(21, 'Bo Tränare')]);

    await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

    expect(await screen.findByText('Anna Tränare')).toBeTruthy();
    expect(screen.getByText('Tränare')).toBeTruthy();
    expect(screen.getByText('Bo Tränare')).toBeTruthy();
    expect(listTeamCoaches).toHaveBeenCalledWith(10);
    expect(screen.getByText('Spelare (1)')).toBeTruthy();
    expect(screen.getByText('Redigera träning')).toBeTruthy();
    expect(screen.getByRole('button', { name: 'Närvaro' })).toBeTruthy();
    expect(screen.queryByText('Begär ledigt')).toBeNull();
    expect(listMyCoaches).not.toHaveBeenCalled();
  });

  test.each(['ADMIN', 'CHAIRMAN', 'COACH'])('%s on a match', async (role) => {
    mockRole = role;
    jest.mocked(getMatch).mockResolvedValue(match);
    jest.mocked(listMatchAttendance).mockResolvedValue([]);
    jest.mocked(listTeamCoaches).mockResolvedValue([coach(20, 'Anna Tränare')]);

    await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

    expect(await screen.findByText('Anna Tränare')).toBeTruthy();
    expect(listTeamCoaches).toHaveBeenCalledWith(10);
    expect(screen.getByText('Ange resultat')).toBeTruthy();
    expect(screen.getByText('Ändra')).toBeTruthy();
  });

  test('a cancelled training still shows the Tränare', async () => {
    jest.mocked(getTraining).mockResolvedValue({ ...training, status: 'CANCELLED', cancelReason: 'Snö' });
    jest.mocked(listTeamCoaches).mockResolvedValue([coach(20, 'Anna Tränare')]);

    await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

    expect(await screen.findByText('Anna Tränare')).toBeTruthy();
  });

  test('a failed coach load still shows the activity', async () => {
    jest.mocked(getTraining).mockResolvedValue(training);
    jest.mocked(listTrainingAttendance).mockResolvedValue([]);
    jest.mocked(listTeamCoaches).mockRejectedValue(new Error('Nätverksfel'));

    await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

    expect(await screen.findByText('Kunde inte hämta tränarna')).toBeTruthy();
    expect(screen.getByText('Fotbollsträning')).toBeTruthy();
    expect(screen.getByText('Redigera träning')).toBeTruthy();
  });

  test('a Lag without coaches says so', async () => {
    jest.mocked(getMatch).mockResolvedValue(match);
    jest.mocked(listMatchAttendance).mockResolvedValue([]);

    await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

    expect(await screen.findByText('Inga tränare')).toBeTruthy();
  });
});

describe('a player opens a training', () => {
  const myTraining: MyTraining = {
    id: 5,
    teamId: 10,
    teamName: 'P2014',
    startsAt: '2026-11-24T17:30:00',
    endsAt: '2026-11-24T19:00:00',
    type: 'FITNESS',
    venue: 'Värendsvallen',
    playerUserId: 7,
    playerName: 'Elsa Lind',
    status: null,
    trainingStatus: 'SCHEDULED',
    cancelReason: null,
    attendanceLockedAt: '2026-11-20T10:00:00',
  };

  const request = (overrides: Partial<LeaveRequest>): LeaveRequest => ({
    id: 100,
    playerUserId: 7,
    activityKind: 'TRAINING',
    activityId: 5,
    reasonType: 'SICK',
    status: 'PENDING',
    createdAt: '2026-11-21T09:00:00',
    ...overrides,
  });

  beforeEach(() => {
    mockRole = 'PLAYER';
    jest.clearAllMocks();
    jest.mocked(getMyTraining).mockResolvedValue(myTraining);
    jest.mocked(listMyCoaches).mockResolvedValue([
      { id: 20, name: 'Anna Tränare', email: 'anna@example.test', mobilePhoneNumber: '070-1' },
      { id: 21, name: 'Bo Tränare', email: null, mobilePhoneNumber: null },
    ]);
    jest.mocked(listMyLeaveRequests).mockResolvedValue([]);
    jest.useFakeTimers({ now: new Date(2026, 10, 22, 12, 0), advanceTimers: true });
  });

  afterEach(() => {
    jest.useRealTimers();
    mockRole = 'COACH';
  });

  test("shows type, time, Plats and the Lag's Tränare from the player's own read", async () => {
    await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

    expect(await screen.findByText('Fysträning')).toBeTruthy();
    expect(screen.getByText('Tis 24 nov · 17:30–19:00')).toBeTruthy();
    expect(screen.getByText('Värendsvallen')).toBeTruthy();
    expect(screen.getByText('Anna Tränare')).toBeTruthy();
    expect(screen.getByText('Bo Tränare')).toBeTruthy();
    expect(getMyTraining).toHaveBeenCalledWith(5, undefined);
    expect(listMyCoaches).toHaveBeenCalledWith(undefined);
    expect(getTraining).not.toHaveBeenCalled();
  });

  test('a failed coach load still shows the training', async () => {
    jest.mocked(listMyCoaches).mockRejectedValue(new Error('Nätverksfel'));

    await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

    expect(await screen.findByText('Kunde inte hämta tränarna')).toBeTruthy();
    expect(screen.getByText('Fysträning')).toBeTruthy();
    expect(screen.getByText('Begär ledigt')).toBeTruthy();
  });

  test('never shows Närvaro, the player list or staff actions', async () => {
    await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

    expect(await screen.findByText('Fysträning')).toBeTruthy();
    expect(screen.queryByText('Närvaro')).toBeNull();
    expect(screen.queryByText(/^Spelare/)).toBeNull();
    expect(screen.queryByText('Åtgärder')).toBeNull();
    expect(screen.queryByText('Redigera träning')).toBeNull();
    expect(screen.queryByText('Ställ in träning')).toBeNull();
    expect(listTrainingAttendance).not.toHaveBeenCalled();
  });

  test('"Begär ledigt" opens the form for this training', async () => {
    await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

    await fireEvent.press(await screen.findByText('Begär ledigt'));

    expect(listMyLeaveRequests).toHaveBeenCalledWith(undefined);
    expect(navigation.navigate).toHaveBeenCalledWith('RequestLeave', {
      kind: 'training',
      id: 5,
      playerUserId: undefined,
      title: 'Fysträning',
      startsAt: '2026-11-24T17:30:00',
      endsAt: '2026-11-24T19:00:00',
      forName: undefined,
    });
  });

  test('a sent request shows its status instead of the button', async () => {
    jest.mocked(listMyLeaveRequests).mockResolvedValue([
      request({ id: 101, activityKind: 'MATCH', activityId: 5, status: 'DENIED' }),
      request({ id: 102, status: 'APPROVED' }),
    ]);

    await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

    expect(await screen.findByText('Godkänd')).toBeTruthy();
    expect(screen.queryByText('Nekad')).toBeNull();
    expect(screen.queryByText('Begär ledigt')).toBeNull();
  });

  test('no "Begär ledigt" once the training has started', async () => {
    jest.mocked(getMyTraining).mockResolvedValue({
      ...myTraining,
      startsAt: '2026-11-22T11:00:00',
      endsAt: '2026-11-22T13:00:00',
    });

    await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

    expect(await screen.findByText('Fysträning')).toBeTruthy();
    expect(screen.queryByText('Begär ledigt')).toBeNull();
  });

  test('a cancelled training still opens and shows why, without "Begär ledigt"', async () => {
    jest.mocked(getMyTraining).mockResolvedValue({
      ...myTraining,
      trainingStatus: 'CANCELLED',
      cancelReason: 'Snö',
    });

    await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

    expect(await screen.findByText('Inställd · Snö')).toBeTruthy();
    expect(screen.getByText('Fysträning')).toHaveStyle({ textDecorationLine: 'line-through' });
    expect(screen.queryByText('Begär ledigt')).toBeNull();
    expect(screen.queryByText('Återaktivera')).toBeNull();
  });

  test('a Lag without coaches says so', async () => {
    jest.mocked(listMyCoaches).mockResolvedValue([]);

    await render(<ActivityDetailScreen {...propsFor('training', 5)} />);

    expect(await screen.findByText('Inga tränare')).toBeTruthy();
  });
});

describe('a player opens a match', () => {
  const myMatch: MyMatch = {
    id: 3,
    teamId: 10,
    teamName: 'P2014',
    opponent: 'Östers IF',
    kickoffAt: '2026-11-28T10:00:00',
    endsAt: null,
    venue: 'Värendsvallen',
    homeAway: 'AWAY',
    result: null,
    status: 'SCHEDULED',
    cancelReason: null,
    attendanceLockedAt: null,
  };

  beforeEach(() => {
    mockRole = 'PLAYER';
    jest.clearAllMocks();
    jest.mocked(getMyMatch).mockResolvedValue(myMatch);
    jest.mocked(listMyCoaches).mockResolvedValue([
      { id: 20, name: 'Anna Tränare', email: 'anna@example.test', mobilePhoneNumber: '070-1' },
    ]);
    jest.mocked(listMyLeaveRequests).mockResolvedValue([]);
    jest.useFakeTimers({ now: new Date(2026, 10, 22, 12, 0), advanceTimers: true });
  });

  afterEach(() => {
    jest.useRealTimers();
    mockRole = 'COACH';
  });

  test("shows Motståndare, Hemma/Borta, Plats and the Lag's Tränare from the player's own read", async () => {
    await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

    expect(await screen.findByText('Match mot Östers IF')).toBeTruthy();
    expect(screen.getByText('Borta')).toBeTruthy();
    expect(screen.getByText('Värendsvallen')).toBeTruthy();
    expect(screen.getByText('P2014')).toBeTruthy();
    expect(screen.getByText('Anna Tränare')).toBeTruthy();
    expect(getMyMatch).toHaveBeenCalledWith(3, undefined);
    expect(getMatch).not.toHaveBeenCalled();
  });

  test('shows the result once it is set', async () => {
    jest.mocked(getMyMatch).mockResolvedValue({ ...myMatch, result: { goalsFor: 3, goalsAgainst: 1 } });

    await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

    expect(await screen.findByText('3–1')).toBeTruthy();
  });

  test('never shows Närvaro, the player list or staff actions', async () => {
    await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

    expect(await screen.findByText('Match mot Östers IF')).toBeTruthy();
    expect(screen.queryByText('Närvaro')).toBeNull();
    expect(screen.queryByText(/^Spelare/)).toBeNull();
    expect(screen.queryByText('Ändra')).toBeNull();
    expect(screen.queryByText('Ange resultat')).toBeNull();
    expect(screen.queryByText('Ställ in match')).toBeNull();
    expect(listMatchAttendance).not.toHaveBeenCalled();
  });

  test('"Begär ledigt" opens the form for this match', async () => {
    await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

    await fireEvent.press(await screen.findByText('Begär ledigt'));

    expect(navigation.navigate).toHaveBeenCalledWith('RequestLeave', {
      kind: 'match',
      id: 3,
      playerUserId: undefined,
      title: 'Match mot Östers IF',
      startsAt: '2026-11-28T10:00:00',
      endsAt: null,
    });
  });

  test('a sent request for the match shows its status instead of the button', async () => {
    jest.mocked(listMyLeaveRequests).mockResolvedValue([
      {
        id: 101,
        playerUserId: 7,
        activityKind: 'MATCH',
        activityId: 3,
        reasonType: 'SCHOOL',
        status: 'PENDING',
        createdAt: '2026-11-21T09:00:00',
      },
    ]);

    await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

    expect(await screen.findByText('Väntar på svar')).toBeTruthy();
    expect(screen.queryByText('Begär ledigt')).toBeNull();
  });

  test('a cancelled match shows why, without "Begär ledigt" or "Återaktivera"', async () => {
    jest.mocked(getMyMatch).mockResolvedValue({ ...myMatch, status: 'CANCELLED', cancelReason: 'Regn' });

    await render(<ActivityDetailScreen {...propsFor('match', 3)} />);

    expect(await screen.findByText('Inställd · Regn')).toBeTruthy();
    expect(screen.queryByText('Begär ledigt')).toBeNull();
    expect(screen.queryByText('Återaktivera')).toBeNull();
  });
});

describe("a parent opens their child's activity", () => {
  const childTraining: MyTraining = {
    id: 5,
    teamId: 10,
    teamName: 'P2014',
    startsAt: '2026-11-24T17:30:00',
    endsAt: '2026-11-24T19:00:00',
    type: 'FOOTBALL',
    venue: 'Värendsvallen',
    playerUserId: 12,
    playerName: 'Noah Lind',
    status: null,
    trainingStatus: 'SCHEDULED',
    cancelReason: null,
    attendanceLockedAt: null,
  };

  const childMatch: MyMatch = {
    id: 3,
    teamId: 10,
    teamName: 'P2014',
    opponent: 'Östers IF',
    kickoffAt: '2026-11-28T10:00:00',
    endsAt: null,
    venue: 'Värendsvallen',
    homeAway: 'HOME',
    result: null,
    status: 'SCHEDULED',
    cancelReason: null,
    attendanceLockedAt: null,
  };

  const parentPropsFor = (kind: 'training' | 'match', id: number) =>
    ({
      navigation,
      route: { key: 'd', name: 'ActivityDetail', params: { kind, id, childId: 12, forName: 'Noah' } },
    }) as unknown as Props;

  beforeEach(() => {
    mockRole = 'PARENT';
    jest.clearAllMocks();
    jest.mocked(getMyTraining).mockResolvedValue(childTraining);
    jest.mocked(getMyMatch).mockResolvedValue(childMatch);
    jest.mocked(listMyCoaches).mockResolvedValue([
      { id: 20, name: 'Anna Tränare', email: 'anna@example.test', mobilePhoneNumber: '070-1' },
    ]);
    jest.mocked(listMyLeaveRequests).mockResolvedValue([]);
    jest.useFakeTimers({ now: new Date(2026, 10, 22, 12, 0), advanceTimers: true });
  });

  afterEach(() => {
    jest.useRealTimers();
    mockRole = 'COACH';
  });

  test("loads the training, Tränare and requests for the chosen child", async () => {
    await render(<ActivityDetailScreen {...parentPropsFor('training', 5)} />);

    expect(await screen.findByText('Fotbollsträning')).toBeTruthy();
    expect(screen.getByText('Anna Tränare')).toBeTruthy();
    expect(getMyTraining).toHaveBeenCalledWith(5, 12);
    expect(listMyCoaches).toHaveBeenCalledWith(12);
    expect(listMyLeaveRequests).toHaveBeenCalledWith(12);
    expect(getTraining).not.toHaveBeenCalled();
    expect(screen.queryByText('Närvaro')).toBeNull();
  });

  test('"Begär ledigt" for a match is sent for the chosen child', async () => {
    await render(<ActivityDetailScreen {...parentPropsFor('match', 3)} />);

    await fireEvent.press(await screen.findByText('Begär ledigt'));

    expect(getMyMatch).toHaveBeenCalledWith(3, 12);
    expect(navigation.navigate).toHaveBeenCalledWith('RequestLeave', {
      kind: 'match',
      id: 3,
      playerUserId: 12,
      title: 'Match mot Östers IF',
      startsAt: '2026-11-28T10:00:00',
      endsAt: null,
      forName: 'Noah',
    });
  });

  test("the child's sent request shows its status instead of the button", async () => {
    jest.mocked(listMyLeaveRequests).mockResolvedValue([
      {
        id: 101,
        playerUserId: 12,
        activityKind: 'TRAINING',
        activityId: 5,
        reasonType: 'SICK',
        status: 'APPROVED',
        createdAt: '2026-11-21T09:00:00',
      },
    ]);

    await render(<ActivityDetailScreen {...parentPropsFor('training', 5)} />);

    expect(await screen.findByText('Godkänd')).toBeTruthy();
    expect(screen.queryByText('Begär ledigt')).toBeNull();
  });
});
