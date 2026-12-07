/* copilot wrote this file, 81k tokens */
/* AI usage: Static analysis regression tests: Fable 5.2, token count
   unavailable */
/* AI usage: Test partition documentation: Fable 5.2, token count unavailable */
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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.perihelionApi.common.BadRequestException;
import com.perihelionApi.common.NotFoundException;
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

/**
 * Unit tests for {@link WorkloadService}; together they are its class test.
 * The repositories are Mockito mocks.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Enrollment id: E1 existing (valid); E2 unknown (invalid).</li>
 * <li>Range order: O1 from before to; O2 from equal to to, on the limit
 *     (both valid); O3 from after to (invalid).</li>
 * <li>Range length: L1 under 366 days; L2 366 days, on the limit (both
 *     valid); L3 367 days, just above the limit (invalid).</li>
 * <li>Range dates: Y1 inside 0001-01-01 to 9999-12-31; Y2 its first day;
 *     Y3 its last day (all valid); Y4 the day before the first; Y5 the day
 *     after the last; Y6 the largest {@code LocalDate} (all invalid).</li>
 * <li>Weeks in range: W1 one; W2 two; W3 part of one; W4 53 (all valid).</li>
 * <li>Coursework state: S1 open; S2 submitted (all valid).</li>
 * <li>Coursework kind: K1 assignment; K2 exam (all valid).</li>
 * <li>Deadline against the range: D1 inside; D2 on the first day; D3 on
 *     the last day; D4 the day before; D5 the day after (all valid).</li>
 * <li>Task date against the range: T1 inside; T2 on the first day; T3 on
 *     the last day; T4 the day before; T5 the day after (all valid).</li>
 * <li>Task hours against the coursework's effort: P1 none; P2 less; P3
 *     equal; P4 more (all valid).</li>
 * <li>Deadlines in one week: C1 none; C2 one; C3 two or more (all valid).</li>
 * <li>Week scores: H1 none above zero; H2 one above zero; H3 several, the
 *     first the highest (all valid).</li>
 * </ul>
 */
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
    @DisplayName("E1 O1 L1 Y1 W1 S1 K1 K2 D1 T1 P1 P2 C3 H2: the week's "
            + "score adds hours, the exam weight and the bonus")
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
    @DisplayName("S2 C1 H1: submitted coursework and its tasks are left out")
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
    @DisplayName("W2 T2 P3 C2 H3: tasks on two Mondays fall in separate weeks")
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
    @DisplayName("O3: from after to is refused before the enrollment is "
            + "loaded")
    void analyzeRejectsReversedDateRangeBeforeLoadingEnrollment() {
        assertThrows(BadRequestException.class, () -> workloadService.analyze(
                1L, LocalDate.parse("2026-09-14"),
                LocalDate.parse("2026-09-07")));

        verify(enrollmentRepository, never()).findById(1L);
    }

    // Static analysis finding AI-2: the range had no upper limit, so one
    // request could build an unbounded number of weeks.
    @Test
    @DisplayName("L3: a range of 367 days is refused before the enrollment "
            + "is loaded")
    void analyzeRejectsRangeOver366DaysBeforeLoadingEnrollment() {
        assertThrows(BadRequestException.class, () -> workloadService.analyze(
                1L, LocalDate.parse("2026-01-01"),
                LocalDate.parse("2027-01-02")));

        verify(enrollmentRepository, never()).findById(1L);
    }

    // Finding AI-2 of the static analysis after run.
    @Test
    @DisplayName("O2 Y2 Y3 Y4 Y5 Y6: only supported dates are accepted")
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
    @DisplayName("L2 W4: a range of exactly 366 days is analyzed as 53 "
            + "weeks")
    void analyzeAcceptsRangeOfExactly366Days() {
        stubData(enrollment(), List.of(), List.of(), List.of());

        WorkloadResponse response = workloadService.analyze(1L,
                LocalDate.parse("2026-01-01"), LocalDate.parse("2027-01-01"));

        assertEquals(53, response.weeks().size());
    }

    @Test
    @DisplayName("E2: an unknown enrollment is refused and its tasks are "
            + "not read")
    void analyzeRejectsUnknownEnrollment() {
        when(enrollmentRepository.findById(1L)).thenReturn(Optional.empty());

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> workloadService.analyze(1L,
                        LocalDate.parse("2026-09-07"),
                        LocalDate.parse("2026-09-13")));

        assertEquals("Enrollment not found", exception.getMessage());
        verify(taskRepository, never()).search(1L, null, null);
    }

    @Test
    @DisplayName("W3 D4 D5 T4 T5 H1: items just outside the range are left out")
    void analyzeLeavesOutItemsDatedJustOutsideTheRange() {
        Coursework early = coursework(11L, CourseworkKind.ASSIGNMENT,
                "Day before", "2026-09-07T23:59:59Z", "4");
        Coursework late = coursework(12L, CourseworkKind.ASSIGNMENT,
                "Day after", "2026-09-11T00:00:00Z", "4");
        Task before = task(21L, early, "Day before", "2026-09-07", "1");
        Task after = task(22L, late, "Day after", "2026-09-11", "1");
        stubData(enrollment(), List.of(early, late), List.of(before, after),
                List.of());

        WorkloadResponse response = workloadService.analyze(1L,
                LocalDate.parse("2026-09-08"), LocalDate.parse("2026-09-10"));

        assertEquals(1, response.weeks().size());
        assertEquals(LocalDate.parse("2026-09-07"),
                response.weeks().getFirst().weekStart());
        assertEquals(List.of(), response.weeks().getFirst().items());
        assertNull(response.hardestWeek());
    }

    @Test
    @DisplayName("W3 D2 D3 T3 P4 C3: items on the first and last day count")
    void analyzeCountsItemsDatedOnTheFirstAndLastDay() {
        Coursework first = coursework(11L, CourseworkKind.ASSIGNMENT,
                "First day", "2026-09-08T00:00:00Z", "2");
        Coursework last = coursework(12L, CourseworkKind.ASSIGNMENT,
                "Last day", "2026-09-10T23:59:59Z", "4");
        Task task = task(21L, first, "Last day", "2026-09-10", "3");
        stubData(enrollment(), List.of(first, last), List.of(task),
                List.of());

        WorkloadResponse response = workloadService.analyze(1L,
                LocalDate.parse("2026-09-08"), LocalDate.parse("2026-09-10"));

        // 9.00: 4 unplanned hours, the 2.00 bonus and the 3 task hours.
        WorkloadResponse.Week week = response.weeks().getFirst();
        assertEquals(List.of(11L, 12L, 21L), week.items().stream()
                .map(WorkloadResponse.Item::id).toList());
        assertEquals(new BigDecimal("0.00"),
                week.items().getFirst().estimatedEffortHours());
        assertEquals(new BigDecimal("9.00"), week.score());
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