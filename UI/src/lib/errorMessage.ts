export const FALLBACK_ERROR = 'Något gick fel';

export function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : FALLBACK_ERROR;
}
