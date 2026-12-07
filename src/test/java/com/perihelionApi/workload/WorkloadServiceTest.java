/* copilot wrote this file, 81k tokens */
/* AI usage: Static analysis regression tests: Fable 5.2, token count
   unavailable */
package com.perihelionApi.workload;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.perihelionApi.common.BadRequestException;
import com.perihelionApi.course.Course;
import com.perihelionApi.coursework.Coursework;
import com.perihelionApi.coursework.CourseworkKind;
import com.perihelionApi.coursework.CourseworkRepository;
import com.perihelionApi.enrollment.Enrollment;
import com.perihelionApi.enrollment.EnrollmentRepository;
import com.perihelionApi.submission.Submission;
import com.perihelionApi.submission.SubmissionRepository;
import com.perihelionApi.task.Task;
import com.perihelionApi.task.TaskRepository;

@ExtendWith(MockitoExtension.class)
class WorkloadServiceTest {

    @Mock
    private EnrollmentRepository enrollmentRepository;

    @Mock
    private CourseworkRepository courseworkRepository;

    @Mock
    private TaskRepository taskRepository;

    @Mock
    private SubmissionRepository submissionRepository;

    @InjectMocks
    private WorkloadService workloadService;

    @Test
    void analyzeWeightsHoursAddsRemainderAndClustersDeadlines() {
        Enrollment enrollment = enrollment();
        Coursework assignment = coursework(11L, CourseworkKind.ASSIGNMENT,
                "Draft", "2026-09-10T12:00:00Z", "8");
        Coursework exam = coursework(12L, CourseworkKind.EXAM, "Exam",
                "2026-09-11T12:00:00Z", "6");
        Task firstTask = task(21L, assignment, "Outline", "2026-09-08", "2");
        Task secondTask = task(22L, assignment, "Write draft",
                "2026-09-10", "3");
        stubData(enrollment, List.of(assignment, exam),
                List.of(firstTask, secondTask), List.of());

        WorkloadResponse response = workloadService.analyze(1L,
                LocalDate.parse("2026-09-07"), LocalDate.parse("2026-09-13"));

        WorkloadResponse.Week week = response.weeks().getFirst();
        assertEquals(new BigDecimal("17.50"), week.score());
        assertEquals(new BigDecimal("15.50"), week.weightedEffortHours());
        assertEquals(2, week.deadlineCount());
        assertEquals(new BigDecimal("2.00"), week.clusteringBonus());
        assertEquals(4, week.items().size());
        assertEquals(new BigDecimal("17.50"), response.hardestWeek().score());
    }

    @Test
    void analyzeExcludesSubmittedCourseworkAndItsTasks() {
        Enrollment enrollment = enrollment();
        Coursework assignment = coursework(11L, CourseworkKind.ASSIGNMENT,
                "Submitted", "2026-09-10T12:00:00Z", "8");
        Task task = task(21L, assignment, "Finished task", "2026-09-08", "2");
        Submission submission = new Submission();
        submission.setCoursework(assignment);
        submission.setEnrollment(enrollment);
        stubData(enrollment, List.of(assignment), List.of(task),
                List.of(submission));

        WorkloadResponse response = workloadService.analyze(1L,
                LocalDate.parse("2026-09-07"), LocalDate.parse("2026-09-13"));

        assertEquals(BigDecimal.ZERO.setScale(2),
                response.weeks().getFirst().score());
        assertEquals(List.of(), response.weeks().getFirst().items());
        assertNull(response.hardestWeek());
    }

    @Test
    void analyzeGroupsMondayBoundaryIntoSeparateWeeks() {
        Enrollment enrollment = enrollment();
        Coursework assignment = coursework(11L, CourseworkKind.ASSIGNMENT,
                "Draft", "2026-09-13T23:59:00Z", "4");
        Task firstTask = task(21L, assignment, "First half", "2026-09-07",
                "3");
        Task secondTask = task(22L, assignment, "Second half", "2026-09-14",
                "1");
        stubData(enrollment, List.of(assignment),
                List.of(firstTask, secondTask), List.of());

        WorkloadResponse response = workloadService.analyze(1L,
                LocalDate.parse("2026-09-07"), LocalDate.parse("2026-09-20"));

        assertEquals(2, response.weeks().size());
        assertEquals(LocalDate.parse("2026-09-07"),
                response.weeks().get(0).weekStart());
        assertEquals(new BigDecimal("3.00"),
                response.weeks().get(0).score());
        assertEquals(LocalDate.parse("2026-09-14"),
                response.weeks().get(1).weekStart());
        assertEquals(new BigDecimal("1.00"),
                response.weeks().get(1).score());
        assertEquals(LocalDate.parse("2026-09-07"),
                response.hardestWeek().weekStart());
    }

    @Test
    void analyzeRejectsReversedDateRangeBeforeLoadingEnrollment() {
        assertThrows(BadRequestException.class, () -> workloadService.analyze(
                1L, LocalDate.parse("2026-09-14"),
                LocalDate.parse("2026-09-07")));

        verify(enrollmentRepository, never()).findById(1L);
    }

    // Static analysis finding AI-2: the range had no upper limit, so one
    // request could build an unbounded number of weeks. Partitions of the
    // range length: 367 days, just over the limit (invalid); 366 days, on
    // the limit (valid).
    @Test
    void analyzeRejectsRangeOver366DaysBeforeLoadingEnrollment() {
        assertThrows(BadRequestException.class, () -> workloadService.analyze(
                1L, LocalDate.parse("2026-01-01"),
                LocalDate.parse("2027-01-02")));

        verify(enrollmentRepository, never()).findById(1L);
    }

    // Finding AI-2 of the static analysis after run. Partitions of the
    // dates: the first and last allowed day (valid); the day before the
    // first, the day after the last and the largest date (invalid).
    @Test
    void requireValidRangeLimitsDatesToTheSupportedYears() {
        LocalDate min = WorkloadService.MIN_DATE;
        LocalDate max = WorkloadService.MAX_DATE;

        assertDoesNotThrow(() -> WorkloadService.requireValidRange(min, min));
        assertDoesNotThrow(() -> WorkloadService.requireValidRange(max, max));
        assertThrows(BadRequestException.class, () -> WorkloadService
                .requireValidRange(min.minusDays(1), min));
        assertThrows(BadRequestException.class, () -> WorkloadService
                .requireValidRange(max, max.plusDays(1)));
        assertThrows(BadRequestException.class, () -> WorkloadService
                .requireValidRange(LocalDate.MAX, LocalDate.MAX));
    }

    @Test
    void analyzeAcceptsRangeOfExactly366Days() {
        stubData(enrollment(), List.of(), List.of(), List.of());

        WorkloadResponse response = workloadService.analyze(1L,
                LocalDate.parse("2026-01-01"), LocalDate.parse("2027-01-01"));

        assertEquals(53, response.weeks().size());
    }

    private void stubData(final Enrollment enrollment,
            final List<Coursework> courseworks, final List<Task> tasks,
            final List<Submission> submissions) {
        when(enrollmentRepository.findById(1L))
                .thenReturn(Optional.of(enrollment));
        when(courseworkRepository.search(4L, null)).thenReturn(courseworks);
        when(taskRepository.search(1L, null, null)).thenReturn(tasks);
        when(submissionRepository.findByEnrollmentIdOrderByIdAsc(1L))
                .thenReturn(submissions);
    }

    private static Enrollment enrollment() {
        Course course = new Course();
        course.setId(4L);
        Enrollment enrollment = new Enrollment();
        enrollment.setId(1L);
        enrollment.setCourse(course);
        return enrollment;
    }

    private static Coursework coursework(final Long id,
            final CourseworkKind kind, final String title, final String deadline,
            final String effortHours) {
        Coursework coursework = new Coursework();
        coursework.setId(id);
        coursework.setKind(kind);
        coursework.setTitle(title);
        coursework.setDeadline(Instant.parse(deadline));
        coursework.setEstimatedEffortHours(new BigDecimal(effortHours));
        return coursework;
    }

    private static Task task(final Long id, final Coursework coursework,
            final String title, final String targetDate,
            final String effortHours) {
        Task task = new Task();
        task.setId(id);
        task.setCoursework(coursework);
        task.setTitle(title);
        task.setTargetDate(LocalDate.parse(targetDate));
        task.setEstimatedWorkHours(new BigDecimal(effortHours));
        return task;
    }
}