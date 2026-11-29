/**
 * #253: the moment and the labels must be right whatever zone the phone is in.
 *
 * Jest gives each test file its own copy of process.env, so setting TZ here does not
 * change the zone. These tests hold in any zone; to run them in another one, set TZ
 * before Jest starts (PowerShell; Git Bash on Windows does not pass TZ on to Node):
 *   $env:TZ = 'America/New_York'; npx jest src/lib/dates.otherZone.test.ts
 */
import { isAttendanceOpen } from './activities/attendanceWindow';
import { activityDateLabel, startInstant } from './dates';

describe('a phone in any time zone', () => {
  test('startInstant gives the Swedish moment from the offset', () => {
    // 17:30 in Växjö is 16:30 UTC in winter and 15:30 UTC in summer.
    expect(startInstant('2026-11-12T17:30:00+01:00')).toBe(Date.UTC(2026, 10, 12, 16, 30));
    expect(startInstant('2026-03-30T17:30:00+02:00')).toBe(Date.UTC(2026, 2, 30, 15, 30));
  });

  test('text without an offset is still read in the phone zone', () => {
    expect(startInstant('2026-11-12T17:30:00')).toBe(new Date(2026, 10, 12, 17, 30).getTime());
  });

  test('labels keep the club wall clock', () => {
    expect(activityDateLabel('2026-11-12T17:30:00+01:00', '2026-11-12T19:00:00+01:00')).toBe(
      'Tor 12 nov · 17:30–19:00',
    );
  });

  test('attendance opens 30 minutes before the Swedish start', () => {
    const startsAt = '2026-11-12T17:30:00+01:00';
    expect(isAttendanceOpen(startsAt, Date.UTC(2026, 10, 12, 15, 59))).toBe(false);
    expect(isAttendanceOpen(startsAt, Date.UTC(2026, 10, 12, 16, 0))).toBe(true);
  });
});
