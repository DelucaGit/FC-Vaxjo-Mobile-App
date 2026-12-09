import { TOO_MANY_LOGIN_ATTEMPTS_MESSAGE } from '../../api/auth';

/** Texts from the design spec, section 7. */
export const LOCKED_OUT_MESSAGE = 'För många försök. Vänta en stund och försök igen.';
export const PASSWORDS_DIFFER_MESSAGE = 'Lösenorden matchar inte';
export const NO_CONNECTION_MESSAGE = 'Kunde inte nå servern. Försök igen.';

/** Turns an error from login or change-password into the Swedish text to show. */
export function accountErrorMessage(err: unknown): string {
  // fetch throws a TypeError when the phone cannot reach the API at all.
  if (err instanceof TypeError) {
    return NO_CONNECTION_MESSAGE;
  }
  if (!(err instanceof Error)) {
    return NO_CONNECTION_MESSAGE;
  }
  // api/auth.ts has its own 429 text; the spec asks for this one.
  if (err.message === TOO_MANY_LOGIN_ATTEMPTS_MESSAGE) {
    return LOCKED_OUT_MESSAGE;
  }
  return err.message;
}
