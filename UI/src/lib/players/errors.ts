const SHIRT_TAKEN = 'Tröjnumret används redan.';

/** True for the API's text about a taken shirt number, so the form can mark that field. */
export function isShirtTaken(message: string | null): boolean {
  return message === SHIRT_TAKEN;
}

/**
 * Optional shirt number from a text field.
 * Empty means "no number" (null). Anything that is not a whole number is invalid (undefined).
 */
export function parseShirtNumber(text: string): number | null | undefined {
  const trimmed = text.trim();
  if (trimmed === '') {
    return null;
  }
  return /^\d+$/.test(trimmed) ? Number(trimmed) : undefined;
}
