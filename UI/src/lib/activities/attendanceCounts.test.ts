import type { AttendanceRow } from '../../api/trainings';
import type { Aktivitet } from './aktivitet';
import { attendanceCountsFor, countKey } from './attendanceCounts';

const now = new Date('2026-11-10T12:00:00');

function activity(overrides: Partial<Aktivitet>): Aktivitet {
  return {
    kind: 'training',
    id: 1,
    title: 'Fotbollsträning',
    startsAt: '2026-11-09T17:30:00',
    endsAt: '2026-11-09T19:00:00',
    cancelled: false,
    cancelReason: null,
    attendanceLockedAt: null,
    ...overrides,
  } as Aktivitet;
}

const rows = (statuses: (string | null)[]) =>
  statuses.map((status, index) => ({ userId: index, status })) as unknown as AttendanceRow[];

test('the key tells a training and a match with the same id apart', () => {
  expect(countKey(activity({ kind: 'training', id: 3 }))).toBe('training-3');
  expect(countKey(activity({ kind: 'match', id: 3 }))).toBe('match-3');
});

test('counts only activities that have started and are not locked or cancelled', async () => {
  const listAttendance = jest.fn().mockResolvedValue(rows(['PRESENT', null]));
  const counts = await attendanceCountsFor(
    [
      activity({ id: 1 }),
      activity({ id: 2, startsAt: '2026-11-20T17:30:00' }),
      activity({ id: 3, cancelled: true }),
      activity({ id: 4, attendanceLockedAt: '2026-11-09T20:00:00' }),
    ],
    now,
    listAttendance,
  );

  expect(counts).toEqual({ 'training-1': { marked: 1, total: 2 } });
  expect(listAttendance).toHaveBeenCalledTimes(1);
});

test('an activity whose attendance call fails is left out', async () => {
  const listAttendance = jest
    .fn()
    .mockRejectedValueOnce(new Error('Nätverksfel'))
    .mockResolvedValueOnce(rows([null]));
  const counts = await attendanceCountsFor(
    [activity({ kind: 'training', id: 1 }), activity({ kind: 'match', id: 1 })],
    now,
    listAttendance,
  );

  expect(counts).toEqual({ 'match-1': { marked: 0, total: 1 } });
});
