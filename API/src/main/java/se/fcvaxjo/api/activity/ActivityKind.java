package se.fcvaxjo.api.activity;

import se.fcvaxjo.api.service.MatchService;

/**
 * Which kind of Aktivitet a stored id points to (issue #247). A Ledighetsbegäran stores
 * either a training id or a match id. This is the one place that maps them to a kind,
 * so the rest of the leave request code can work through the Activity seam.
 */
public enum ActivityKind {
    TRAINING("Träningen hittades inte.",
            "Only ADMIN, CHAIRMAN, or a coach of this team can manage trainings"),
    MATCH("Matchen hittades inte.", MatchService.MANAGE_DENIED);

    private final String notFoundMessage;
    private final String manageDeniedMessage;

    ActivityKind(String notFoundMessage, String manageDeniedMessage) {
        this.notFoundMessage = notFoundMessage;
        this.manageDeniedMessage = manageDeniedMessage;
    }

    /** The 404 text when no activity has the id. */
    public String notFoundMessage() {
        return notFoundMessage;
    }

    /** The 403 text the activity's own endpoints give a coach of another team. */
    public String manageDeniedMessage() {
        return manageDeniedMessage;
    }
}
