import * as matches from '../../api/matches';
import * as trainings from '../../api/trainings';
import { activityAdapter } from './activityAdapter';
import { fromMatch, fromTraining } from './aktivitet';

jest.mock('../../api/trainings', () => ({
  getTraining: jest.fn(),
  listTrainingAttendance: jest.fn(),
  markTrainingAttendance: jest.fn(),
  lockTrainingAttendance: jest.fn(),
  setTrainingCancelled: jest.fn(),
}));
jest.mock('../../api/matches', () => ({
  getMatch: jest.fn(),
  listMatchAttendance: jest.fn(),
  markMatchAttendance: jest.fn(),
  lockMatchAttendance: jest.fn(),
  setMatchCancelled: jest.fn(),
}));

const t = jest.mocked(trainings);
const m = jest.mocked(matches);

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

const match = {
  id: 7,
  teamId: 10,
  teamName: 'P2014',
  opponent: 'Östers IF',
  kickoffAt: '2020-11-21T10:00:00',
  venue: 'Värendsvallen',
  homeAway: 'HOME' as const,
  status: 'SCHEDULED' as const,
  cancelReason: null,
  result: { goalsFor: 3, goalsAgainst: 1 },
  attendanceLockedAt: null,
} as unknown as matches.Match;

const row = { playerUserId: 1, playerName: 'A', playerNumber: 7, status: 'PRESENT' as const };
const navigation = { navigate: jest.fn() };

beforeEach(() => jest.clearAllMocks());

describe('training adapter', () => {
  const adapter = activityAdapter('training');

  test('calls the training endpoints', async () => {
    t.getTraining.mockResolvedValue(training);
    t.listTrainingAttendance.mockResolvedValue([row]);
    t.markTrainingAttendance.mockResolvedValue(row);
    t.lockTrainingAttendance.mockResolvedValue({ ...training, attendanceLockedAt: 'L' });
    t.setTrainingCancelled.mockResolvedValue(training);

    expect(await adapter.load(5)).toEqual(fromTraining(training));
    expect(await adapter.listAttendance(5)).toEqual([row]);
    await adapter.markAttendance(5, 1, 'ABSENT');
    expect(t.markTrainingAttendance).toHaveBeenCalledWith(5, 1, 'ABSENT');
    expect(await adapter.lockAttendance(5)).toBe('L');
    await adapter.setCancelled(5, false);
    expect(t.setTrainingCancelled).toHaveBeenCalledWith(5, false);
    expect(m.getMatch).not.toHaveBeenCalled();
  });

  test('texts, rows and actions', () => {
    expect(adapter.screenTitle).toBe('Träning');
    expect(adapter.reactivatedMessage).toBe('Träningen är återaktiverad');
    expect(adapter.canManage('COACH')).toBe(true);
    expect(adapter.canManage('PLAYER')).toBe(false);

    const a = fromTraining(training);
    expect(adapter.detailRows(a)).toEqual([
      { label: 'Lag', value: 'P2014' },
      { label: 'Plats', value: '–' },
    ]);
    const actions = adapter.detailActions(a, true);
    expect(actions.map((x) => x.title)).toEqual(['Redigera träning', 'Ställ in träning']);
    actions[1].open(navigation);
    expect(navigation.navigate).toHaveBeenCalledWith('CancelTraining', { trainingId: 5 });

    const cancelled = fromTraining({ ...training, status: 'CANCELLED' });
    expect(adapter.detailActions(cancelled, true).map((x) => x.title)).toEqual(['Redigera träning']);
  });
});

describe('match adapter', () => {
  const adapter = activityAdapter('match');

  test('calls the match endpoints', async () => {
    m.getMatch.mockResolvedValue(match);
    m.listMatchAttendance.mockResolvedValue([row]);
    m.markMatchAttendance.mockResolvedValue(row);
    m.lockMatchAttendance.mockResolvedValue({ ...match, attendanceLockedAt: 'L' });
    m.setMatchCancelled.mockResolvedValue(match);

    expect(await adapter.load(7)).toEqual(fromMatch(match));
    expect(await adapter.listAttendance(7)).toEqual([row]);
    await adapter.markAttendance(7, 1, 'PRESENT');
    expect(m.markMatchAttendance).toHaveBeenCalledWith(7, 1, 'PRESENT');
    expect(await adapter.lockAttendance(7)).toBe('L');
    await adapter.setCancelled(7, false);
    expect(m.setMatchCancelled).toHaveBeenCalledWith(7, false);
    expect(t.getTraining).not.toHaveBeenCalled();
  });

  test('texts, rows and actions', () => {
    expect(adapter.screenTitle).toBe('Match');
    expect(adapter.reactivatedMessage).toBe('Matchen är återaktiverad');
    expect(adapter.canManage('COACH')).toBe(true);
    expect(adapter.canManage('PLAYER')).toBe(false);

    const a = fromMatch(match);
    expect(adapter.detailRows(a)).toEqual([
      { label: 'Lag', value: 'P2014' },
      { label: 'Plats', value: 'Värendsvallen' },
      { label: 'Hemma/Borta', value: 'Hemma' },
      { label: 'Resultat', value: '3–1' },
    ]);
    const actions = adapter.detailActions(a, true);
    expect(actions.map((x) => x.title)).toEqual(['Ändra', 'Ange resultat', 'Ställ in match']);
    actions[1].open(navigation);
    expect(navigation.navigate).toHaveBeenCalledWith('SetResult', { matchId: 7 });

    // A player only sets the result; a cancelled match has no result row and no result action.
    expect(adapter.detailActions(a, false).map((x) => x.title)).toEqual(['Ange resultat']);
    const cancelled = fromMatch({ ...match, status: 'CANCELLED' });
    expect(adapter.detailRows(cancelled).map((r) => r.label)).not.toContain('Resultat');
    expect(adapter.detailActions(cancelled, true).map((x) => x.title)).toEqual(['Ändra']);
  });
});
