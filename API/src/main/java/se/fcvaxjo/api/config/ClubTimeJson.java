package se.fcvaxjo.api.config;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

import org.springframework.boot.jackson.JacksonComponent;

import se.fcvaxjo.api.activity.ClubTime;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.ext.javatime.deser.LocalDateTimeDeserializer;

/**
 * How club times look in JSON (issue #253). Every {@code LocalDateTime} in the API is a club
 * wall-clock time (ADR 0010), so this applies to all of them in one place.
 *
 * Out: the wall-clock time plus Sweden's offset, "2026-03-30T17:30:00+02:00".
 * In: wall-clock time without offset, "2026-03-30T17:30:00", is read exactly as before.
 * A time with an offset (for example one the app got from a response) is also accepted
 * and turned into Swedish wall-clock time.
 */
@JacksonComponent
public class ClubTimeJson {

    /** Ends with an offset like "+02:00", "-05:00" or "Z". */
    private static final Pattern HAS_OFFSET = Pattern.compile(".*T.*([+-]\\d{2}:\\d{2}|Z)$");

    public static class Serializer extends ValueSerializer<LocalDateTime> {
        @Override
        public void serialize(LocalDateTime value, JsonGenerator gen, SerializationContext ctxt)
                throws JacksonException {
            gen.writeString(ClubTime.withOffset(value).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        }
    }

    public static class Deserializer extends ValueDeserializer<LocalDateTime> {
        @Override
        public LocalDateTime deserialize(JsonParser p, DeserializationContext ctxt) throws JacksonException {
            if (p.hasToken(JsonToken.VALUE_STRING)) {
                String text = p.getString().trim();
                if (HAS_OFFSET.matcher(text).matches()) {
                    try {
                        return ClubTime.toClubTime(OffsetDateTime.parse(text));
                    } catch (DateTimeParseException e) {
                        return (LocalDateTime) ctxt.handleWeirdStringValue(
                                LocalDateTime.class, text, "not a date-time with offset");
                    }
                }
            }
            return LocalDateTimeDeserializer.INSTANCE.deserialize(p, ctxt);
        }
    }
}
