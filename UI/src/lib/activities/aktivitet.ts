import type { HomeAway, Match, MatchResult } from '../../api/matches';
import type { MyMatch, MyTraining } from '../../api/mySchedule';
import type { AttendanceStatus, Training } from '../../api/trainings';
import { trainingTypeName } from '../../api/trainingTypes';
import type { ActivityKind } from '../../navigation/types';
import { isoWeek, isoWeekYear, toDate, type DateInput } from '../dates';

/**
 * An Aktivitet (GLOSSARY: a training or a match) in the one shape every screen uses:
 * the start pages, the schedule and "Aktiviteter". The mappers below turn each API
 * response into it, so a title or a label is written in one place only.
 */
export type Aktivitet = {
  kind: ActivityKind;
  /** The API id. A training and a match may share one; `key` never does. */
  id: number;
  /** "t12" for a training, "m12" for a match. */
  key: string;
  /** "Fotbollsträning" / "Fysträning" (the training type) or "Match mot Östers IF". */
  title: string;
  startsAt: string;
  /** A training's end time, or a match's when it has one (issue #219). */
  endsAt: string | null;
  venue: string | null;
  /** Match only, null on a training. */
  homeAway: HomeAway | null;
  /** "3–1" for a played match that is not cancelled, otherwise null. */
  result: string | null;
  cancelled: boolean;
  cancelReason: string | null;
  /**
   * The activity's own team, from the team lists (coach, admin), where one page mixes teams.
   * null from the player's own schedule, which is always one team.
   */
  teamName: string | null;
  attendanceLockedAt: string | null;
  /** The player's own mark, on a training from the player's own schedule. Otherwise null. */
  playerStatus: AttendanceStatus | null;
};

/** The key of an activity: "t12" for a training, "m12" for a match. */
export function activityKey(kind: ActivityKind, id: number): string {
  return `${kind === 'training' ? 't' : 'm'}${id}`;
}

export function matchTitle(match: Pick<Match, 'opponent'>): string {
  return `Match mot ${match.opponent}`;
}

/** "Hemma" or "Borta". */
export function homeAwayLabel(homeAway: HomeAway): string {
  return homeAway === 'HOME' ? 'Hemma' : 'Borta';
}

/** "3–1", our goals first. null on a match not played yet. */
export function resultLabel(result: MatchResult | null): string | null {
  return result ? `${result.goalsFor}–${result.goalsAgainst}` : null;
}

/** "Inställd · anledning", or just "Inställd" without a reason. */
export function cancelledLabel(reason: string | null): string {
  return reason ? `Inställd · ${reason}` : 'Inställd';
}

/**
 * The Plats line: "Värendsvallen · Hemma", plus a team name when one is given
 * ("Värendsvallen · Hemma · P12 Alfa"). Skips what is missing; "" when nothing is left.
 */
export function placeLabel(activity: Aktivitet, teamName?: string | null): string {
  return [activity.venue, activity.homeAway ? homeAwayLabel(activity.homeAway) : null, teamName]
    .filter((part): part is string => Boolean(part))
    .join(' · ');
}

/** A training from a team list (GET /trainings). */
export function fromTraining(t: Training): Aktivitet {
  return {
    kind: 'training',
    id: t.id,
    key: activityKey('training', t.id),
    title: trainingTypeName(t.type),
    startsAt: t.startsAt,
    endsAt: t.endsAt,
    venue: t.venue || null,
    homeAway: null,
    result: null,
    cancelled: t.status === 'CANCELLED',
    cancelReason: t.cancelReason,
    teamName: t.teamName,
    attendanceLockedAt: t.attendanceLockedAt,
    playerStatus: null,
  };
}

/** A match from a team list (GET /matches). */
export function fromMatch(m: Match): Aktivitet {
  return { ...matchFields(m), teamName: m.teamName };
}

/** A training from the player's own schedule (GET /my/trainings). */
export function fromMyTraining(t: MyTraining): Aktivitet {
  return {
    kind: 'training',
    id: t.id,
    key: activityKey('training', t.id),
    title: trainingTypeName(t.type),
    startsAt: t.startsAt,
    endsAt: t.endsAt,
    venue: t.venue || null,
    homeAway: null,
    result: null,
    cancelled: t.trainingStatus === 'CANCELLED',
    cancelReason: t.cancelReason ?? null,
    teamName: null,
    attendanceLockedAt: t.attendanceLockedAt ?? null,
    playerStatus: t.status,
  };
}

/** A match from the player's own schedule (GET /my/matches). */
export function fromMyMatch(m: MyMatch): Aktivitet {
  return { ...matchFields(m), teamName: null };
}

function matchFields(m: MyMatch): Omit<Aktivitet, 'teamName'> {
  const cancelled = m.status === 'CANCELLED';
  return {
    kind: 'match',
    id: m.id,
    key: activityKey('match', m.id),
    title: matchTitle(m),
    startsAt: m.kickoffAt,
    endsAt: m.endsAt ?? null,
    venue: m.venue || null,
    homeAway: m.homeAway,
    // A cancelled match shows "Inställd" instead of a score.
    result: cancelled ? null : resultLabel(m.result),
    cancelled,
    cancelReason: m.cancelReason ?? null,
    attendanceLockedAt: m.attendanceLockedAt,
    playerStatus: null,
  };
}

/**
 * "2026-46": the ISO week-year and week. The week-year (not the calendar year) keeps a week
 * that spans New Year together, and still keeps week 1 of two years apart (#241).
 */
export function weekKey(value: DateInput): string {
  return `${isoWeekYear(value)}-${isoWeek(value)}`;
}

export type WeekGroup = { key: string; items: Aktivitet[] };

/**
 * Sorts by start time and puts the activities of one ISO week together.
 * Oldest first (soonest first for upcoming), or newest first for "Tidigare aktiviteter".
 */
export function groupByWeek(items: readonly Aktivitet[], newestFirst = false): WeekGroup[] {
  const direction = newestFirst ? -1 : 1;
  const sorted = [...items].sort(
    (a, b) => direction * (toDate(a.startsAt).getTime() - toDate(b.startsAt).getTime()),
  );
  const groups: WeekGroup[] = [];
  for (const item of sorted) {
    const key = weekKey(item.startsAt);
    const last = groups[groups.length - 1];
    if (last && last.key === key) {
      last.items.push(item);
    } else {
      groups.push({ key, items: [item] });
    }
  }
  return groups;
}
