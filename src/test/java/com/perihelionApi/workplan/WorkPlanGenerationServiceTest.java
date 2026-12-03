/*
    AI usage: Work plan generation tests: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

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
import com.perihelionApi.task.TaskResponse;

/**
 * Unit tests for {@link WorkPlanGenerationService#generate}. The five
 * repositories are Mockito doubles set up once in {@link #setUp}; the
 * scheduler is the real one, because it is pure and has its own tests in
 * {@link WorkPlanSchedulerTest}.
 *
 * <p>The request is always Monday 2026-11-02 to Sunday 2026-11-08 with
 * 3 hours per day, for enrollment 1 in course 10.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Enrollment id: E1 existing (valid); E2 unknown (invalid).</li>
 * <li>Coursework deadline, as a UTC date against the range: D1 the day
 *     before the start; D2 on the start; D3 inside; D4 on the end; D5 the
 *     day after the end.</li>
 * <li>Coursework state: S1 open; S2 already submitted by the enrollment;
 *     S3 zero estimated effort.</li>
 * <li>Hours already planned for the coursework by existing tasks: P1 none;
 *     P2 less than the effort; P3 exactly the effort; P4 more than it;
 *     P5 short of the effort by less than half a hundredth of an hour,
 *     which counts as covered; P6 short by just more than that, which is
 *     planned as 0.01 hours.</li>
 * <li>Precision of the estimated effort: R1 hundredths of an hour or
 *     coarser; R2 finer, which is rounded to hundredths.</li>
 * <li>Existing load on a day: L1 none; L2 from this enrollment's tasks;
 *     L3 from another enrollment of the same learner; L4 tasks of another
 *     learner, which must not be read at all.</li>
 * <li>Tasks produced for one coursework: T1 none; T2 one; T3 several;
 *     T4 several with a 255-character title, the column limit.</li>
 * <li>Coursework title against the room left by the part suffix, 241
 *     characters when there are three parts: N1 shorter; N2 exactly 241
 *     (kept whole); N3 242 (one character cut); N4 a two-unit character
 *     such as an emoji across the cut (dropped whole); N5 a space just
 *     before the cut (removed).</li>
 * <li>Fit: F1 everything fits; F2 some hours do not.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("WorkPlanGenerationService.generate")
class WorkPlanGenerationServiceTest {

    private static final LocalDate MON = LocalDate.of(2026, 11, 2);
    private static final LocalDate SUN = MON.plusDays(6);
    private static final String LEARNER = "550e8400-e29b-41d4-a716-446655440000";
    private static final WorkPlanGenerationRequest REQUEST =
            new WorkPlanGenerationRequest(MON, SUN, new BigDecimal("3"));

    @Mock
    private EnrollmentRepository enrollmentRepository;
    @Mock
    private CourseworkRepository courseworkRepository;
    @Mock
    private SubmissionRepository submissionRepository;
    @Mock
    private TaskRepository taskRepository;
    @Mock
    private WorkPlanRepository workPlanRepository;

    private WorkPlanGenerationService service;
    private Course course;
    private Enrollment enrollment;

    /**
     * Shared fixture: enrollment 1 of the learner in course 10, with no
     * coursework, submissions or tasks. Saving assigns id 50 to the plan
     * and ids from 100 to tasks.
     */
    @BeforeEach
    void setUp() {
        service = new WorkPlanGenerationService(enrollmentRepository,
                courseworkRepository, submissionRepository, taskRepository,
                workPlanRepository, new WorkPlanScheduler());
        course = new Course();
        course.setId(10L);
        enrollment = enrollment(1L, course);

        when(enrollmentRepository.findById(1L))
                .thenReturn(Optional.of(enrollment));
        when(enrollmentRepository.findByLearnerRefOrderByIdAsc(LEARNER))
                .thenReturn(List.of(enrollment));
        when(workPlanRepository.save(any(WorkPlan.class)))
                .thenAnswer(invocation -> {
                    WorkPlan saved = invocation.getArgument(0);
                    saved.setId(50L);
                    return saved;
                });
        AtomicLong nextTaskId = new AtomicLong(100);
        when(taskRepository.save(any(Task.class)))
                .thenAnswer(invocation -> {
                    Task saved = invocation.getArgument(0);
                    saved.setId(nextTaskId.getAndIncrement());
                    return saved;
                });
    }

    private static Enrollment enrollment(final long id, final Course in) {
        Enrollment created = new Enrollment();
        created.setId(id);
        created.setCourse(in);
        created.setLearnerRef(LEARNER);
        return created;
    }

    private Coursework coursework(final long id, final String title,
            final String deadline, final String hours) {
        Coursework created = new Coursework();
        created.setId(id);
        created.setCourse(course);
        created.setKind(CourseworkKind.ASSIGNMENT);
        created.setTitle(title);
        created.setDeadline(Instant.parse(deadline));
        created.setEstimatedEffortHours(new BigDecimal(hours));
        return created;
    }

    private static Task task(final Enrollment owner, final Coursework target,
            final LocalDate date, final String hours) {
        Task created = new Task();
        created.setEnrollment(owner);
        created.setCoursework(target);
        created.setTargetDate(date);
        created.setEstimatedWorkHours(new BigDecimal(hours));
        return created;
    }

    private void givenCoursework(final Coursework... items) {
        when(courseworkRepository.search(10L, null))
                .thenReturn(List.of(items));
    }

    private void givenTasks(final long enrollmentId, final Task... tasks) {
        when(taskRepository.search(enrollmentId, null, null))
                .thenReturn(List.of(tasks));
    }

    private static List<LocalDate> dates(final List<TaskResponse> tasks) {
        return tasks.stream().map(TaskResponse::targetDate).toList();
    }

    private static List<String> hours(final List<TaskResponse> tasks) {
        return tasks.stream().map(task -> task.estimatedWorkHours()
                .stripTrailingZeros().toPlainString()).toList();
    }

    /** Writes the tasks as "date=hours", separated by spaces. */
    private static String planned(final List<TaskResponse> tasks) {
        return tasks.stream().map(task -> task.targetDate() + "="
                + task.estimatedWorkHours().stripTrailingZeros()
                        .toPlainString())
                .collect(Collectors.joining(" "));
    }

    @Test
    @DisplayName("E2 unknown enrollment: 404 error and nothing is saved")
    void unknownEnrollment() {
        when(enrollmentRepository.findById(9L)).thenReturn(Optional.empty());

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> service.generate(9L, REQUEST));

        assertEquals("Enrollment not found", exception.getMessage());
        verify(workPlanRepository, never()).save(any());
        verify(taskRepository, never()).save(any());
    }

    @ParameterizedTest(name = "deadline {0}: tasks [{1}], unscheduled [{2}]")
    @CsvSource({
        "2026-11-01T23:59:59Z, '', ''",
        "2026-11-02T00:00:00Z, '', 4",
        "2026-11-03T00:00:00Z, 2026-11-02=3, 1",
        "2026-11-08T23:59:59Z, 2026-11-02=2 2026-11-03=2, ''",
        "2026-11-09T00:00:00Z, '', ''"})
    @DisplayName("D1 to D5: only deadlines whose UTC date is inside the "
            + "range are planned, on the days before that date, so a "
            + "deadline on the first day has no day left to work on")
    void deadlineBoundaries(final String deadline, final String tasks,
            final String unscheduledHours) {
        givenCoursework(coursework(3L, "Essay", deadline, "4"));

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        assertEquals(tasks, planned(response.tasks()));
        assertEquals(unscheduledHours, response.unscheduled().stream()
                .map(left -> left.unscheduledHours().stripTrailingZeros()
                        .toPlainString())
                .collect(Collectors.joining(" ")));
    }

    @Test
    @DisplayName("S2 submitted and S3 zero-effort coursework is not planned")
    void submittedAndZeroEffortAreSkipped() {
        Coursework submitted = coursework(3L, "Done",
                "2026-11-05T12:00:00Z", "4");
        Coursework noEffort = coursework(4L, "Attendance",
                "2026-11-05T12:00:00Z", "0");
        Coursework open = coursework(5L, "Essay",
                "2026-11-05T12:00:00Z", "2");
        givenCoursework(submitted, noEffort, open);
        Submission submission = new Submission();
        submission.setEnrollment(enrollment);
        submission.setCoursework(submitted);
        when(submissionRepository.findByEnrollmentIdOrderByIdAsc(1L))
                .thenReturn(List.of(submission));

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        assertEquals(List.of(5L), response.tasks().stream()
                .map(TaskResponse::courseworkId).toList());
        assertEquals(List.of(), response.unscheduled());
    }

    @ParameterizedTest(name = "{0} of 5 hours already planned: {1}")
    @CsvSource({"3, 2", "5, ''", "6, ''", "4.996, ''", "4.994, 0.01"})
    @DisplayName("P2 partly planned: only the rest is planned; P3 exactly "
            + "and P4 over-planned: nothing is added; P5 within half a "
            + "hundredth: nothing is added; P6 just beyond it: 0.01 hours")
    void existingTasksCountAsPlannedEffort(final String planned,
            final String expectedHours) {
        Coursework essay = coursework(3L, "Essay",
                "2026-11-05T12:00:00Z", "5");
        givenCoursework(essay);
        // Dated before the range, so it adds no load to any planned day.
        givenTasks(1L, task(enrollment, essay, MON.minusDays(10), planned));

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        assertEquals(expectedHours.isEmpty() ? List.of()
                : List.of(expectedHours), hours(response.tasks()));
        assertEquals(List.of(), response.unscheduled());
    }

    @Test
    @DisplayName("L2 this enrollment's tasks fill their day")
    void ownTasksCountAsLoad() {
        Coursework later = coursework(4L, "Project",
                "2026-12-01T12:00:00Z", "3");
        givenCoursework(later, coursework(3L, "Essay",
                "2026-11-04T12:00:00Z", "2"));
        givenTasks(1L, task(enrollment, later, MON, "3"));

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        assertEquals(List.of(MON.plusDays(1)), dates(response.tasks()));
    }

    @Test
    @DisplayName("L3 tasks from the learner's other course fill their day")
    void otherEnrollmentTasksCountAsLoad() {
        Course otherCourse = new Course();
        otherCourse.setId(20L);
        Enrollment otherEnrollment = enrollment(2L, otherCourse);
        Coursework otherWork = new Coursework();
        otherWork.setId(99L);
        otherWork.setCourse(otherCourse);
        when(enrollmentRepository.findByLearnerRefOrderByIdAsc(LEARNER))
                .thenReturn(List.of(enrollment, otherEnrollment));
        givenTasks(2L, task(otherEnrollment, otherWork, MON, "3"));
        givenCoursework(coursework(3L, "Essay",
                "2026-11-04T12:00:00Z", "2"));

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        assertEquals(List.of(MON.plusDays(1)), dates(response.tasks()));
    }

    @Test
    @DisplayName("L4 tasks of another learner are never read, so they "
            + "cannot fill this learner's days")
    void otherLearnersTasksAreNotRead() {
        Enrollment stranger = enrollment(2L, course);
        stranger.setLearnerRef("11111111-2222-3333-4444-555555555555");
        Coursework essay = coursework(3L, "Essay",
                "2026-11-04T12:00:00Z", "2");
        givenCoursework(essay);
        givenTasks(2L, task(stranger, essay, MON, "3"));

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        assertEquals("2026-11-02=2", planned(response.tasks()));
        verify(taskRepository, never()).search(2L, null, null);
    }

    @Test
    @DisplayName("R2 effort finer than hundredths of an hour is planned to "
            + "hundredths")
    void effortIsPlannedToHundredths() {
        givenCoursework(coursework(3L, "Lab", "2026-11-08T12:00:00Z",
                "5.2345678901234567"));

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        assertEquals(List.of("2", "2", "1.23"), hours(response.tasks()));
        assertEquals(List.of(), response.unscheduled());
    }

    @Test
    @DisplayName("R2 existing load finer than hundredths is rounded before "
            + "it is counted against the day")
    void loadIsCountedInHundredths() {
        Coursework later = coursework(4L, "Project",
                "2026-12-01T12:00:00Z", "9");
        givenCoursework(later, coursework(3L, "Essay",
                "2026-11-03T12:00:00Z", "3"));
        givenTasks(1L, task(enrollment, later, MON, "0.123456789"));

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        // Monday has 0.12 hours taken, so 2.88 of its 3 hours are free.
        assertEquals("2026-11-02=2.88", planned(response.tasks()));
        assertEquals(0, new BigDecimal("0.12").compareTo(
                response.unscheduled().get(0).unscheduledHours()));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "N2 exactly 241 characters, 241, '', 241",
        "N3 242 characters, 242, '', 241",
        "N4 an emoji across the cut, 240, \uD83D\uDE00, 240",
        "N5 a space before the cut, 240, ' yyyyy', 240"})
    @DisplayName("N2 to N5: a title is cut to the room left by the part "
            + "suffix without splitting a character or ending in a space")
    void titleIsCutCleanly(final String name, final int xs,
            final String tail, final int keptLength) {
        givenCoursework(coursework(3L, "x".repeat(xs) + tail,
                "2026-11-06T12:00:00Z", "5"));

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        assertEquals(List.of(
                "x".repeat(keptLength) + " (part 1 of 3)",
                "x".repeat(keptLength) + " (part 2 of 3)",
                "x".repeat(keptLength) + " (part 3 of 3)"),
                response.tasks().stream().map(TaskResponse::title).toList());
    }

    @Test
    @DisplayName("T2 one task keeps the coursework title; T3 several are "
            + "numbered in date order")
    void taskTitles() {
        givenCoursework(
                coursework(3L, "Quiz", "2026-11-04T12:00:00Z", "2"),
                coursework(4L, "Essay", "2026-11-06T12:00:00Z", "5"));

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        assertEquals(List.of("Quiz", "Essay (part 1 of 3)",
                "Essay (part 2 of 3)", "Essay (part 3 of 3)"),
                response.tasks().stream().map(TaskResponse::title).toList());
    }

    @Test
    @DisplayName("T4 a 255-character title is shortened so the numbered "
            + "title still fits 255 characters")
    void longTitleIsShortenedToFit() {
        givenCoursework(coursework(3L, "x".repeat(255),
                "2026-11-06T12:00:00Z", "5"));

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        assertEquals(3, response.tasks().size());
        for (TaskResponse task : response.tasks()) {
            assertEquals(255, task.title().length());
            assertTrue(task.title().startsWith("xxx"));
        }
        assertTrue(response.tasks().get(2).title()
                .endsWith(" (part 3 of 3)"));
    }

    @Test
    @DisplayName("E1, S1, P1, L1, F1: the plan and its tasks are saved with "
            + "the request's values and linked to each other")
    void savesPlanAndLinkedTasks() {
        Coursework essay = coursework(3L, "Essay",
                "2026-11-05T12:00:00Z", "5");
        givenCoursework(essay);

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        ArgumentCaptor<WorkPlan> plan = ArgumentCaptor.forClass(WorkPlan.class);
        verify(workPlanRepository).save(plan.capture());
        assertSame(enrollment, plan.getValue().getEnrollment());
        assertEquals(MON, plan.getValue().getRangeStart());
        assertEquals(SUN, plan.getValue().getRangeEnd());
        assertEquals(new BigDecimal("3"),
                plan.getValue().getAvailableHoursPerDay());
        assertNotNull(plan.getValue().getCreatedAt());
        assertEquals(WorkPlanResponse.from(plan.getValue()),
                response.workPlan());

        ArgumentCaptor<Task> saved = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository, times(3)).save(saved.capture());
        for (Task task : saved.getAllValues()) {
            assertSame(plan.getValue(), task.getWorkPlan());
            assertSame(essay, task.getCoursework());
            assertSame(enrollment, task.getEnrollment());
        }
        assertEquals(List.of(100L, 101L, 102L), response.tasks().stream()
                .map(TaskResponse::id).toList());
        assertEquals(List.of(MON, MON.plusDays(1), MON.plusDays(2)),
                dates(response.tasks()));
        assertEquals(List.of("2", "2", "1"), hours(response.tasks()));
        assertEquals(List.of(), response.unscheduled());
    }

    @Test
    @DisplayName("F2 hours that do not fit are reported with the "
            + "coursework title")
    void reportsUnscheduledHours() {
        givenCoursework(coursework(3L, "Thesis",
                "2026-11-05T12:00:00Z", "10"));

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        assertEquals(List.of("3", "3", "3"), hours(response.tasks()));
        assertEquals(1, response.unscheduled().size());
        UnscheduledCoursework left = response.unscheduled().get(0);
        assertEquals(3L, left.courseworkId());
        assertEquals("Thesis", left.title());
        assertEquals(0, BigDecimal.ONE.compareTo(left.unscheduledHours()));
    }

    @Test
    @DisplayName("T1 no coursework to plan: an empty plan is still saved")
    void savesEmptyPlan() {
        givenCoursework();

        GeneratedWorkPlanResponse response = service.generate(1L, REQUEST);

        verify(workPlanRepository).save(any(WorkPlan.class));
        verify(taskRepository, never()).save(any());
        assertEquals(50L, response.workPlan().id());
        assertEquals(List.of(), response.tasks());
        assertEquals(List.of(), response.unscheduled());
    }
}
