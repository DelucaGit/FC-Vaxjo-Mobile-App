package se.fcvaxjo.api.DTO;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

import se.fcvaxjo.api.model.Match;

/** Score from the club team's point of view. Absent on the match until it is played. */
@Getter
@Setter
@AllArgsConstructor
public class MatchResultResponse {
    private Integer goalsFor;
    private Integer goalsAgainst;

    public static MatchResultResponse of(Match match) {
        if (match.getGoalsFor() == null && match.getGoalsAgainst() == null) {
            return null;
        }
        return new MatchResultResponse(match.getGoalsFor(), match.getGoalsAgainst());
    }
}
