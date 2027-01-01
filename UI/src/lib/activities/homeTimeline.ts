import type { ActivityKind } from '../../navigation/types';
import { startInstant } from '../dates';

const WEEK_MS = 7 * 24 * 60 * 60 * 1000;
/** A match without an end time counts as two hours long, like the API's automatic lock (ADR 0010). */
const DEFAULT_LENGTH_MS = 2 * 60 * 60 * 1000;

/** What the start page rule needs to know about an activity. An `Aktivitet` has all of it. */
type TimelineItem = {
  startsAt: string;
  endsAt?: string | null;
  kind?: ActivityKind;
  cancelled?: boolean;
  result?: string | null;
  attendanceLockedAt?: string | null;
};

/** An activity that has started and is still shown. `ended` is false while it is ongoing. */
export type StartedActivity<T> = { activity: T; ended: boolean };

export type HomeTimeline<T> = {
  /** Ongoing activities, and for a coach also ended ones with something left to do. */
  started: StartedActivity<T>[];
  /** Nästa aktivitet: the upcoming activity closest in time, or null. */
  next: T | null;
  /** Kommande vecka: the activities in the days after `next`, soonest first. */
  comingWeek: T[];
  /** True when "Visa fler" would show at least one more activity. */
  hasMore: boolean;
};

type Options = {
  /** How many times "Visa fler" has been pressed. */
  extraWeeks?: number;
  /** Coach, chairman and admin: an ended activity stays until attendance (and a match's result) is saved. */
  forStaff?: boolean;
};

/** True while the coach still has to save attendance, or a match's result. */
function hasWorkLeft(item: TimelineItem): boolean {
  return item.attendanceLockedAt == null || (item.kind === 'match' && item.result == null);
}

function hasEnded(item: TimelineItem, startMs: number, nowMs: number): boolean {
  const end = item.endsAt ? startInstant(item.endsAt) : null;
  return (end ?? startMs + DEFAULT_LENGTH_MS) <= nowMs;
}

/**
 * The start page rule (GLOSSARY: Startsida, Pågående aktivitet, Nästa aktivitet, Kommande vecka).
 *
 * - An activity is upcoming until it has started; one starting exactly `now` has started.
 * - A started activity stays in `started` until it has ended, and for staff until nothing is left
 *   to save. A cancelled one is not shown after its start. The API only sends today's activities,
 *   so at midnight it moves to "Tidigare aktiviteter" in any case.
 * - `next` is the upcoming activity closest in time. A cancelled one counts too,
 *   so the player sees that it is cancelled.
 * - `comingWeek` holds the activities less than 7 days after `next`, plus 7 more days
 *   for every `extraWeeks` ("Visa fler").
 *
 * Pure: the list it is given is never changed.
 */
export function homeTimeline<T extends TimelineItem>(
  items: readonly T[],
  now: Date,
  { extraWeeks = 0, forStaff = false }: Options = {},
): HomeTimeline<T> {
  const nowMs = now.getTime();
  const sorted = items
    .map((item) => ({ item, at: startInstant(item.startsAt) ?? NaN }))
    .sort((a, b) => a.at - b.at);

  const started = sorted
    .filter(({ item, at }) => at <= nowMs && !item.cancelled)
    .map(({ item, at }) => ({ activity: item, ended: hasEnded(item, at, nowMs) }))
    .filter(({ activity, ended }) => !ended || (forStaff && hasWorkLeft(activity)));

  const upcoming = sorted.filter(({ at }) => at > nowMs);

  const first = upcoming[0];
  if (!first) {
    return { started, next: null, comingWeek: [], hasMore: false };
  }

  const windowEnd = first.at + (extraWeeks + 1) * WEEK_MS;
  const rest = upcoming.slice(1);
  return {
    started,
    next: first.item,
    comingWeek: rest.filter(({ at }) => at < windowEnd).map(({ item }) => item),
    hasMore: rest.some(({ at }) => at >= windowEnd),
  };
}
