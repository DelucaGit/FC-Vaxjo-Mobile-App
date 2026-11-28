import type { Match } from '../../api/matches';
import type { MyMatch, MyTraining } from '../../api/mySchedule';
import type { Training } from '../../api/trainings';
import {
  activityKey,
  cancelledLabel,
  fromMatch,
  fromMyMatch,
  fromMyTraining,
  fromTraining,
  groupByWeek,
  placeLabel,
  weekKey,
} from './aktivitet';

const training: Training = {
  id: 1,
  teamId: 1,
  teamName: 'P2014',
  startsAt: '2026-11-12T17:30:00',
  endsAt: '2026-11-12T19:00:00',
  type: 'FOOTBALL',
  venue: null,
  status: 'SCHEDULED',
  cancelReason: null,
  createdByUserId: 1,
  attendanceLockedAt: null,
};

const match: Match = {
  id: 1,
  teamId: 1,
  teamName: 'P2014',
  opponent: 'Östers IF',
  kickoffAt: '2026-11-21T10:00:00',
  venue: 'Värendsvallen',
  homeAway: 'HOME',
  result: { goalsFor: 3, goalsAgainst: 1 },
  createdByUserId: 1,
  attendanceLockedAt: null,
};

const myTraining: MyTraining = {
  id: 7,
  teamId: 1,
  teamName: 'P2014',
  startsAt: '2026-11-12T17:30:00',
  endsAt: '2026-11-12T19:00:00',
  type: 'FITNESS',
  venue: 'Konstgräset',
  playerUserId: 5,
  playerName: 'Elsa',
  status: 'PRESENT',
  trainingStatus: 'CANCELLED',
  cancelReason: 'Snö',
};

const myMatch: MyMatch = {
  id: 7,
  teamId: 1,
  teamName: 'P2014',
  opponent: 'IFK Värnamo',
  kickoffAt: '2026-11-22T12:00:00',
  venue: 'Värnamo IP',
  homeAway: 'AWAY',
  result: { goalsFor: 0, goalsAgainst: 2 },
  attendanceLockedAt: null,
};

describe('mappers', () => {
  test('a training gets the Swedish type name, its team and no Hemma/Borta', () => {
    const a = fromTraining(training);
    expect(a).toMatchObject({
      kind: 'training',
      key: 't1',
      title: 'Fotbollsträning',
      endsAt: '2026-11-12T19:00:00',
      venue: null,
      homeAway: null,
      result: null,
      cancelled: false,
      teamName: 'P2014',
    });
    expect(fromTraining({ ...training, type: 'FITNESS' }).title).toBe('Fysträning');
    expect(fromTraining({ ...training, venue: '' }).venue).toBeNull();
  });

  test('a match gets "Match mot …", the result and Hemma in the Plats line', () => {
    const a = fromMatch(match);
    expect(a).toMatchObject({ kind: 'match', key: 'm1', title: 'Match mot Östers IF', result: '3–1' });
    expect(placeLabel(a)).toBe('Värendsvallen · Hemma');
    expect(placeLabel(a, a.teamName)).toBe('Värendsvallen · Hemma · P2014');
  });

  test("a match's end time is kept when it has one (#219)", () => {
    expect(fromMatch(match).endsAt).toBeNull();
    expect(fromMatch({ ...match, endsAt: '2026-11-21T11:30:00' }).endsAt).toBe('2026-11-21T11:30:00');
  });

  test('a cancelled match shows no score', () => {
    const a = fromMatch({ ...match, status: 'CANCELLED', cancelReason: 'Regn' });
    expect(a.cancelled).toBe(true);
    expect(a.result).toBeNull();
    expect(cancelledLabel(a.cancelReason)).toBe('Inställd · Regn');
  });

  test("the player's own schedule: own mark, cancelled training, no team name", () => {
    const t = fromMyTraining(myTraining);
    expect(t).toMatchObject({
      key: 't7',
      title: 'Fysträning',
      venue: 'Konstgräset',
      cancelled: true,
      cancelReason: 'Snö',
      teamName: null,
      playerStatus: 'PRESENT',
      attendanceLockedAt: null,
    });
    const m = fromMyMatch(myMatch);
    expect(m).toMatchObject({ key: 'm7', title: 'Match mot IFK Värnamo', result: '0–2', teamName: null });
    expect(placeLabel(m)).toBe('Värnamo IP · Borta');
  });

  test('a training and a match with the same id get different keys', () => {
    expect(activityKey('training', 7)).toBe('t7');
    expect(activityKey('match', 7)).toBe('m7');
  });

  test('Inställd without a reason', () => {
    expect(cancelledLabel(null)).toBe('Inställd');
  });

  test('the Plats line is empty when there is nothing to show', () => {
    expect(placeLabel(fromTraining(training))).toBe('');
  });
});

describe('weekKey', () => {
  test('uses the ISO week-year, so a week over New Year has one key (#241)', () => {
    expect(weekKey('2025-12-29T17:30:00')).toBe('2026-1');
    expect(weekKey('2026-01-04T17:30:00')).toBe('2026-1');
    expect(weekKey('2026-01-05T17:30:00')).toBe('2026-2');
    expect(weekKey('2027-01-03T10:00:00')).toBe('2026-53');
  });
});

describe('groupByWeek', () => {
  test('sorts trainings and matches together and splits them per ISO week', () => {
    const later = fromTraining({ ...training, id: 2, startsAt: '2026-11-10T17:30:00' });
    const groups = groupByWeek([fromMatch(match), fromTraining(training), later]);
    expect(groups.map((g) => g.items.map((i) => i.key))).toEqual([['t2', 't1'], ['m1']]);
  });

  test('newest first for "Tidigare aktiviteter"', () => {
    const later = fromTraining({ ...training, id: 2, startsAt: '2026-11-10T17:30:00' });
    const groups = groupByWeek([later, fromMatch(match), fromTraining(training)], true);
    expect(groups.map((g) => g.items.map((i) => i.key))).toEqual([['m1'], ['t1', 't2']]);
  });

  test('keeps one week group across New Year (#241)', () => {
    const days = ['2025-12-29', '2025-12-31', '2026-01-01', '2026-01-04'];
    const items = days.map((d, i) =>
      fromTraining({ ...training, id: 10 + i, startsAt: `${d}T17:30:00` }),
    );
    const groups = groupByWeek(items);
    expect(groups).toHaveLength(1);
    expect(groups[0].items).toHaveLength(4);
    // 2026-01-05 starts the next week.
    const next = fromTraining({ ...training, id: 20, startsAt: '2026-01-05T17:30:00' });
    expect(groupByWeek([...items, next])).toHaveLength(2);
  });

  test('keeps one week group in a 53-week year (#241)', () => {
    const days = ['2026-12-28', '2026-12-31', '2027-01-01', '2027-01-03'];
    const items = days.map((d, i) =>
      fromMyMatch({ ...myMatch, id: 30 + i, kickoffAt: `${d}T10:00:00` }),
    );
    expect(groupByWeek(items)).toHaveLength(1);
    expect(groupByWeek(items, true)).toHaveLength(1);
  });
});
