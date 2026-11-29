import {
  activityDateLabel,
  clockLabel,
  dayKey,
  dayKeyOf,
  dayLabel,
  isoWeek,
  isValidDay,
  localDateTime,
  lockedLabel,
  pad2,
  parseClock,
  parseDay,
  stampLabel,
  startInstant,
  timeLabel,
  toDate,
  weekKey,
  weekLabel,
} from './dates';

describe('date labels', () => {
  test('day label uses Swedish short day and month', () => {
    expect(dayLabel('2026-11-10T15:00:00')).toBe('Tis 10 nov');
    expect(dayLabel('2026-05-03')).toBe('Sön 3 maj');
  });

  test('training date row has start and end', () => {
    expect(activityDateLabel('2026-11-12T17:30:00', '2026-11-12T19:00:00')).toBe(
      'Tor 12 nov · 17:30–19:00',
    );
  });

  test('match date row has only kick-off', () => {
    expect(activityDateLabel('2026-11-14T10:00:00')).toBe('Lör 14 nov · 10:00');
  });

  test('stamp and locked label', () => {
    expect(stampLabel('2026-11-12T19:05:00')).toBe('12 nov 19:05');
    expect(lockedLabel(new Date(2026, 10, 12, 19, 5))).toBe('Låst 12 nov 19:05');
  });

  test('date-only string is local midnight, not the day before', () => {
    const d = toDate('2026-01-01');
    expect(d.getFullYear()).toBe(2026);
    expect(d.getDate()).toBe(1);
  });

  test('ISO week numbers', () => {
    expect(weekLabel('2026-11-10')).toBe('Vecka 46');
    // Monday starts the week, Sunday ends it.
    expect(isoWeek('2026-11-09')).toBe(46);
    expect(isoWeek('2026-11-15')).toBe(46);
    expect(isoWeek('2026-11-16')).toBe(47);
    // Year boundaries: 1 Jan 2027 is a Friday, so it belongs to week 53 of 2026.
    expect(isoWeek('2027-01-01')).toBe(53);
    expect(isoWeek('2027-01-04')).toBe(1);
    // 29 Dec 2025 is a Monday in week 1 of 2026.
    expect(isoWeek('2025-12-29')).toBe(1);
  });
});

describe('club time rules (#250)', () => {
  test('pad2 and clockLabel', () => {
    expect(pad2(5)).toBe('05');
    expect(clockLabel(7, 5)).toBe('07:05');
  });

  test('parseDay reads local midnight and rejects other text', () => {
    const d = parseDay(' 2026-11-12 ');
    expect([d?.getFullYear(), d?.getMonth(), d?.getDate(), d?.getHours()]).toEqual([2026, 10, 12, 0]);
    expect(parseDay('12/11/2026')).toBeNull();
    expect(parseDay('2026-11-12T17:30:00')).toBeNull();
  });

  test('isValidDay rejects days that do not exist', () => {
    expect(isValidDay('2026-02-28')).toBe(true);
    expect(isValidDay('2026-02-31')).toBe(false);
    expect(isValidDay('2028-02-29')).toBe(true);
    expect(isValidDay('2026-2-1')).toBe(false);
  });

  test('parseClock', () => {
    expect(parseClock('17:30')).toEqual({ hour: 17, minute: 30 });
    expect(parseClock('7:05')).toEqual({ hour: 7, minute: 5 });
    expect(parseClock('24:00')).toBeNull();
    expect(parseClock('10:60')).toBeNull();
    expect(parseClock('7:5')).toBeNull();
    expect(parseClock('7:5', true)).toEqual({ hour: 7, minute: 5 });
  });

  test('localDateTime combines a day with minutes after midnight', () => {
    expect(localDateTime('2026-11-12', 17 * 60 + 30)).toBe('2026-11-12T17:30:00');
    expect(localDateTime('2026-03-29', 5)).toBe('2026-03-29T00:05:00');
  });

  test('startInstant ignores seconds and rejects other text', () => {
    expect(startInstant('2026-11-12T17:30:00')).toBe(new Date(2026, 10, 12, 17, 30).getTime());
    expect(startInstant('2026-11-12T17:30:45')).toBe(startInstant('2026-11-12T17:30:00'));
    expect(startInstant('2026-11-12')).toBeNull();
    expect(startInstant('nonsense')).toBeNull();
  });

  // #253: the API sends Sweden's offset, so the moment does not depend on the phone's zone.
  test.each([
    ['2026-03-29T01:30:00+01:00', Date.UTC(2026, 2, 29, 0, 30)],
    ['2026-03-29T18:00:00+02:00', Date.UTC(2026, 2, 29, 16, 0)],
    ['2026-10-25T01:30:00+02:00', Date.UTC(2026, 9, 24, 23, 30)],
    ['2026-10-25T18:00:00+01:00', Date.UTC(2026, 9, 25, 17, 0)],
    ['2026-11-12T17:30:45.123+01:00', Date.UTC(2026, 10, 12, 16, 30)],
    ['2026-11-12T16:30:00Z', Date.UTC(2026, 10, 12, 16, 30)],
    ['2026-11-12T11:30:00-05:00', Date.UTC(2026, 10, 12, 16, 30)],
  ])('startInstant reads the offset in %s', (text, expected) => {
    expect(startInstant(text)).toBe(expected);
  });

  test('labels show the wall clock as written when there is an offset', () => {
    expect(activityDateLabel('2026-11-10T17:30:00+01:00', '2026-11-10T19:00:00+01:00')).toBe(
      'Tis 10 nov · 17:30–19:00',
    );
    expect(lockedLabel('2026-03-29T18:05:00+02:00')).toBe('Låst 29 mar 18:05');
  });

  test('day keys', () => {
    expect(dayKey(2026, 10, 2)).toBe('2026-11-02');
    expect(dayKeyOf(new Date(2026, 2, 29, 23, 59))).toBe('2026-03-29');
  });

  // Daylight saving in Sweden: 2026-03-29 has 23 hours, 2026-10-25 has 25.
  test.each([
    ['2026-03-29', 13, 'mar'],
    ['2026-10-25', 43, 'okt'],
  ])('labels and week do not move on the DST change day %s', (day, week, month) => {
    const [y, m, d] = day.split('-').map(Number);
    expect(dayKeyOf(parseDay(day)!)).toBe(day);
    expect(timeLabel(`${day}T17:30:00`)).toBe('17:30');
    expect(dayLabel(day)).toBe(`Sön ${d} ${month}`);
    expect(isoWeek(day)).toBe(week);
    expect(weekKey(day)).toBe(`${y}-${week}`);
    // The Monday after is the next week.
    expect(weekKey(new Date(y, m - 1, d + 1))).not.toBe(weekKey(day));
  });

  test('weekKey keeps New Year weeks together', () => {
    expect(weekKey('2025-12-29')).toBe(weekKey('2026-01-02'));
    expect(weekKey('2025-12-29')).toBe('2026-1');
    expect(weekKey('2027-01-01')).toBe('2026-53');
  });
});
