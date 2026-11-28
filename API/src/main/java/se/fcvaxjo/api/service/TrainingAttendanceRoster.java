package se.fcvaxjo.api.service;

import org.springframework.stereotype.Service;

import se.fcvaxjo.api.model.Training;
import se.fcvaxjo.api.repository.LeaveRequestRepository;
import se.fcvaxjo.api.repository.TrainingAttendanceRepository;
import se.fcvaxjo.api.repository.TrainingRepository;

/**
 * Temporary bridge (issue #245). The Närvaro rules now live in AttendanceRoster, behind
 * the Aktivitet seam. Only MyScheduleService still calls this, for the lazy auto-freeze.
 * Delete this class when MyScheduleService uses AttendanceRoster with a TrainingActivity.
 */
@Service
public class TrainingAttendanceRoster {

    private final AttendanceRoster attendance;
    private final TrainingRepository trainingRepository;
    private final TrainingAttendanceRepository attendanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;

    public TrainingAttendanceRoster(
            AttendanceRoster attendance,
            TrainingRepository trainingRepository,
            TrainingAttendanceRepository attendanceRepository,
            LeaveRequestRepository leaveRequestRepository) {
        this.attendance = attendance;
        this.trainingRepository = trainingRepository;
        this.attendanceRepository = attendanceRepository;
        this.leaveRequestRepository = leaveRequestRepository;
    }

    /** See AttendanceRoster.freezeIfDue. Returns the training as saved. */
    public Training freezeIfDue(Training training) {
        TrainingActivity activity = new TrainingActivity(
                training, trainingRepository, attendanceRepository, leaveRequestRepository);
        attendance.freezeIfDue(activity);
        return activity.training();
    }
}
