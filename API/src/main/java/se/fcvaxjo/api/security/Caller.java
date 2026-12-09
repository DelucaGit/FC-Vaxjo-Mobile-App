package se.fcvaxjo.api.security;

import se.fcvaxjo.api.model.ClubRole;

/**
 * The user who sent the request (issue #242).
 *
 * The role is null when the token has no club role we know.
 * Such a caller may not manage any Lag, so a bad token is never treated as a chairman.
 *
 * Get the real caller from {@link CallerAccess#current()}. Tests may build one directly.
 */
public record Caller(Long userId, ClubRole role) {
}
