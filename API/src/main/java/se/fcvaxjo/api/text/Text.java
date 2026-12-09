package se.fcvaxjo.api.text;

public final class Text {

    private Text() {
    }

    public static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
