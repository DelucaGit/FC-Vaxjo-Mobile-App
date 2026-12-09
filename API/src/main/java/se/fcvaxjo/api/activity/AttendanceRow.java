package se.fcvaxjo.api.activity;

import se.fcvaxjo.api.model.AttendanceStatus;

/**
 * One player on an activity's attendance list. status is null when the player is on
 * the live list but not marked yet. Same shape for a training and a match.
 */
public record AttendanceRow(Long playerUserId, AttendanceStatus status) {
}
