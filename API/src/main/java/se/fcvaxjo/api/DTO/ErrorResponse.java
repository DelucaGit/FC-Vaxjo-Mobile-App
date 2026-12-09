package se.fcvaxjo.api.DTO;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Short error body for Postman and the Expo app.
 * Example: { "message": "Användaren hittades inte." }
 */
@Getter
@AllArgsConstructor
public class ErrorResponse {
    private final String message;
}
