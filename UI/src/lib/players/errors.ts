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
