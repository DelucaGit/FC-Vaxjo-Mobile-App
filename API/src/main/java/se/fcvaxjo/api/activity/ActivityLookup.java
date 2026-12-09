package se.fcvaxjo.api.activity;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

import se.fcvaxjo.api.model.Match;
import se.fcvaxjo.api.model.Training;
import se.fcvaxjo.api.repository.LeaveRequestRepository;
import se.fcvaxjo.api.repository.MatchAttendanceRepository;
import se.fcvaxjo.api.repository.MatchRepository;
import se.fcvaxjo.api.repository.TrainingAttendanceRepository;
import se.fcvaxjo.api.repository.TrainingRepository;

/**
 * Finds an Aktivitet by kind and id and hands it back behind the Activity seam (issue #247).
 * It knows the two tables, so its callers do not have to.
 *
 * Like the adapters, it does no access checks and no auto-freeze. The caller decides both.
 */
@Component
public class ActivityLookup {

    private final TrainingRepository trainingRepository;
    private final TrainingAttendanceRepository trainingAttendanceRepository;
    private final MatchRepository matchRepository;
    private final MatchAttendanceRepository matchAttendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;

    public ActivityLookup(
            TrainingRepository trainingRepository,
            TrainingAttendanceRepository trainingAttendanceRepository,
            MatchRepository matchRepository,
            MatchAttendanceRepository matchAttendanceRepository,
            LeaveRequestRepository leaveRequestRepository) {
        this.trainingRepository = trainingRepository;
        this.trainingAttendanceRepository = trainingAttendanceRepository;
        this.matchRepository = matchRepository;
        this.matchAttendanceRepository = matchAttendanceRepository;
        this.leaveRequestRepository = leaveRequestRepository;
    }

    public Optional<Activity> find(ActivityKind kind, Long id) {
        return switch (kind) {
            case TRAINING -> trainingRepository.findById(id).map(this::adapt);
            case MATCH -> matchRepository.findById(id).map(this::adapt);
        };
    }

    /** Many activities of one kind in one query, keyed by id. Ids that are not found are left out. */
    public Map<Long, Activity> findAll(ActivityKind kind, Collection<Long> ids) {
        Map<Long, Activity> found = new HashMap<>();
        if (ids.isEmpty()) {
            return found;
        }
        switch (kind) {
            case TRAINING -> trainingRepository.findAllById(ids)
                    .forEach(training -> found.put(training.getId(), adapt(training)));
            case MATCH -> matchRepository.findAllById(ids)
                    .forEach(match -> found.put(match.getId(), adapt(match)));
        }
        return found;
    }

    private Activity adapt(Training training) {
        return new TrainingActivity(
                training, trainingRepository, trainingAttendanceRepository, leaveRequestRepository);
    }

    private Activity adapt(Match match) {
        return new MatchActivity(match, matchRepository, matchAttendanceRepository, leaveRequestRepository);
    }
}
