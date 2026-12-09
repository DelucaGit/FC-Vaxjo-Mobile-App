package se.fcvaxjo.api.activity;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import se.fcvaxjo.api.model.AttendanceStatus;
import se.fcvaxjo.api.model.LeaveRequestStatus;
import se.fcvaxjo.api.model.Training;
import se.fcvaxjo.api.model.TrainingAttendance;
import se.fcvaxjo.api.model.TrainingStatus;
import se.fcvaxjo.api.repository.LeaveRequestRepository;
import se.fcvaxjo.api.repository.TrainingAttendanceRepository;
import se.fcvaxjo.api.repository.TrainingRepository;

/**
 * The Träning adapter for the Aktivitet seam (issue #245).
 * A training always has an end time, so it freezes 6 hours after it ends.
 */
public class TrainingActivity implements Activity {

    private Training training;
    private final TrainingRepository trainingRepository;
    private final TrainingAttendanceRepository attendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;

    public TrainingActivity(
            Training training,
            TrainingRepository trainingRepository,
            TrainingAttendanceRepository attendanceRepository,
            LeaveRequestRepository leaveRequestRepository) {
        this.training = training;
        this.trainingRepository = trainingRepository;
        this.attendanceRepository = attendanceRepository;
        this.leaveRequestRepository = leaveRequestRepository;
    }

    /** The training, as saved after a freeze. */
    public Training training() {
        return training;
    }

    @Override
    public Long id() {
        return training.getId();
    }

    @Override
    public Long teamId() {
        return training.getTeamId();
    }

    @Override
    public LocalDateTime startsAt() {
        return training.getStartsAt();
    }

    @Override
    public boolean isCancelled() {
        return training.statusOrScheduled() == TrainingStatus.CANCELLED;
    }

    @Override
    public LocalDateTime attendanceLockedAt() {
        return training.getAttendanceLockedAt();
    }

    @Override
    public LocalDateTime autoFreezeAt() {
        return training.getEndsAt().plusHours(AUTO_FREEZE_HOURS_AFTER_END);
    }

    @Override
    public String noun() {
        return "träningen";
    }

    @Override
    public List<AttendanceRow> savedRows() {
        List<AttendanceRow> rows = new ArrayList<>();
        for (TrainingAttendance saved : attendanceRepository.findByTrainingId(training.getId())) {
            rows.add(new AttendanceRow(saved.getPlayerUserId(), saved.getStatus()));
        }
        return rows;
    }

    @Override
    public AttendanceRow saveRow(Long playerUserId, AttendanceStatus status) {
        TrainingAttendance row = attendanceRepository
                .findByTrainingIdAndPlayerUserId(training.getId(), playerUserId)
                .orElseGet(() -> {
                    TrainingAttendance created = new TrainingAttendance();
                    created.setTrainingId(training.getId());
                    created.setPlayerUserId(playerUserId);
                    return created;
                });
        row.setStatus(status);
        TrainingAttendance saved = attendanceRepository.save(row);
        return new AttendanceRow(saved.getPlayerUserId(), saved.getStatus());
    }

    @Override
    public void deleteRow(Long playerUserId) {
        attendanceRepository.findByTrainingIdAndPlayerUserId(training.getId(), playerUserId)
                .ifPresent(attendanceRepository::delete);
    }

    @Override
    public boolean hasApprovedLeave(Long playerUserId) {
        return leaveRequestRepository.existsByPlayerUserIdAndTrainingIdAndStatus(
                playerUserId, training.getId(), LeaveRequestStatus.APPROVED);
    }

    @Override
    public boolean hasLeaveRequest(Long playerUserId) {
        return leaveRequestRepository.existsByPlayerUserIdAndTrainingId(playerUserId, training.getId());
    }

    @Override
    public void lockAttendance(LocalDateTime at) {
        training.setAttendanceLockedAt(at);
        training = trainingRepository.save(training);
    }
}
