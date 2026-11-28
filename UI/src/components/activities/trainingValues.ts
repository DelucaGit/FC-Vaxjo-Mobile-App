/**
 * The fields on "Ny träning" and "Redigera träning", and the rule for when "Spara" is allowed.
 * Pure functions so the rule is easy to test without a screen.
 * The training type is not a field: the screen knows it (button choice or saved training).
 */
import { isValidDay, localDateTime, parseClock } from '../../lib/dates';

export type TrainingFormValues = {
  /** "2026-11-12" */
  date: string;
  /** "17:30" */
  start: string;
  /** "19:00" */
  end: string;
  /** Optional. */
  venue: string;
};

export const NEW_TRAINING_DEFAULTS: TrainingFormValues = {
  date: '',
  start: '17:30',
  end: '19:00',
  venue: '',
};

/** True for a real date written "2026-11-12". */
export const isValidDate = isValidDay;

/** Minutes after midnight, or null when the text is not a time like "17:30". */
function minutes(value: string): number | null {
  const clock = parseClock(value);
  return clock ? clock.hour * 60 + clock.minute : null;
}

const toLocalDateTime = localDateTime;

export type TrainingPayload = {
  startsAt: string;
  endsAt: string;
  venue: string | null;
};

/**
 * What the API gets, or null while the form is not ready:
 * date, start and end must be filled in, and end must be after start.
 */
export function toTrainingPayload(values: TrainingFormValues): TrainingPayload | null {
  const start = minutes(values.start);
  const end = minutes(values.end);
  if (!isValidDate(values.date) || start == null || end == null || end <= start) {
    return null;
  }
  return {
    startsAt: toLocalDateTime(values.date, start),
    endsAt: toLocalDateTime(values.date, end),
    venue: values.venue.trim() || null,
  };
}

/** Fills the form from a saved training ("2026-11-12T17:30:00"). */
export function formValuesFrom(training: {
  startsAt: string;
  endsAt: string;
  venue: string | null;
}): TrainingFormValues {
  return {
    date: training.startsAt.slice(0, 10),
    start: training.startsAt.slice(11, 16),
    end: training.endsAt.slice(11, 16),
    venue: training.venue ?? '',
  };
}
