/*
    AI usage: Work plan generation tests: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.perihelionApi.common.ConflictException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.course.CourseRequest;
import com.perihelionApi.course.CourseService;
import com.perihelionApi.coursework.CourseworkKind;
import com.perihelionApi.coursework.CourseworkRequest;
import com.perihelionApi.coursework.CourseworkService;
import com.perihelionApi.enrollment.EnrollmentRequest;
import com.perihelionApi.enrollment.EnrollmentService;
import com.perihelionApi.submission.SubmissionRequest;
import com.perihelionApi.submission.SubmissionService;
import com.perihelionApi.task.TaskRequest;
import com.perihelionApi.task.TaskResponse;
import com.perihelionApi.task.TaskService;

import jakarta.persistence.EntityManager;

/**
 * Integration tests for work plan generation with nothing mocked.
 *
 * <p>Internal integration: {@link WorkPlanGenerationService} working with
 * the real {@link WorkPlanScheduler} and the real enrollment, coursework,
 * submission, task and work plan repositories. The fixture is created, and
 * the results are read back, through the services a client would reach:
 * {@link CourseService}, {@link EnrollmentService},
 * {@link CourseworkService}, {@link SubmissionService},
 * {@link WorkPlanService} and {@link TaskService}.
 *
 * <p>External integration: the SQLite database, through Spring Data JPA
 * and Hibernate. The persistence context is flushed and cleared before
 * every generation and before every read, so the coursework, submissions
 * and tasks the generation works on, and the values the tests check, come
 * from the database rather than from objects still held in memory.
 *
 * <p>Reuse of the unit tests. Each test re-runs a scenario of
 * {@link WorkPlanGenerationServiceTest}, with the same inputs and expected
 * results, after replacing that class's five Mockito repository doubles
 * with the real repositories and database. A test keeps the name of the
 * unit test it re-runs, except where noted:
 * <ul>
 * <li>{@code savesPlanAndLinkedTasks}, extended here to check that the
 *     existing delete rules protect the stored plan and tasks.</li>
 * <li>{@code deadlineBoundaries}, with the same five deadlines. Here it
 *     also shows that a deadline written to SQLite and read back still
 *     falls on the same UTC date.</li>
 * <li>{@code submittedAndZeroEffortAreSkipped}, with a real
 *     submission.</li>
 * <li>{@code existingTasksCountAsPlannedEffort}, the partly planned
 *     case, with a task created through the task service.</li>
 * <li>{@code otherEnrollmentTasksCountAsLoad}, where the other
 *     enrollment's task is itself a stored generated task.</li>
 * <li>{@code otherLearnersTasksAreNotRead}, with two learners in one
 *     course.</li>
 * <li>{@code effortIsPlannedToHundredths}, extended with a repeat run,
 *     which only a real database can show to be stable.</li>
 * <li>{@code reportsUnscheduledHours}.</li>
 * <li>{@code unknownEnrollment}.</li>
 * </ul>
 *
 * <p>Those tests run inside a test transaction that is rolled back.
 * {@link #committedPlanIsReadByLaterTransactions} runs without one, so the
 * transaction of the generation service itself commits, and it deletes its
 * rows afterwards.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("Work plan generation with real services and SQLite")
class WorkPlanGenerationIntegrationTest {

    private static final LocalDate MON = LocalDate.of(2026, 11, 2);
    private static final LocalDate SUN = MON.plusDays(6);

    @Autowired
    private CourseService courseService;
    @Autowired
    private EnrollmentService enrollmentService;
    @Autowired
    private CourseworkService courseworkService;
    @Autowired
    private SubmissionService submissionService;
    @Autowired
    private WorkPlanService workPlanService;
    @Autowired
    private TaskService taskService;
    @Autowired
    private WorkPlanGenerationService generationService;
    @Autowired
    private EntityManager entityManager;

    private Long course(final String title) {
        return courseService.create(new CourseRequest(null, title,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 20))).id();
    }

    private Long enroll(final Long courseId, final UUID learner) {
        return enrollmentService.create(
                new EnrollmentRequest(courseId, learner)).id();
    }

    private Long coursework(final Long courseId, final String title,
            final String deadline, final String hours) {
        return courseworkService.create(new CourseworkRequest(courseId,
                CourseworkKind.ASSIGNMENT, title, Instant.parse(deadline),
                new BigDecimal(hours))).id();
    }

    private static WorkPlanGenerationRequest week(final String hoursPerDay) {
        return new WorkPlanGenerationRequest(MON, SUN,
                new BigDecimal(hoursPerDay));
    }

    /** Writes pending changes to SQLite and forgets the loaded objects. */
    private void writeThrough() {
        entityManager.flush();
        entityManager.clear();
    }

    /**
     * Generates a plan for the week from what is stored in SQLite, and
     * stores the result there before returning.
     */
    private GeneratedWorkPlanResponse generate(final Long enrollmentId,
            final String hoursPerDay) {
        writeThrough();
        GeneratedWorkPlanResponse response = generationService.generate(
                enrollmentId, week(hoursPerDay));
        writeThrough();
        return response;
    }

    /** Writes each task as "date hours title". */
    private static List<String> summary(final List<TaskResponse> tasks) {
        return tasks.stream().map(task -> task.targetDate() + " "
                + task.estimatedWorkHours().stripTrailingZeros()
                        .toPlainString() + " " + task.title()).toList();
    }

    /** Writes the tasks as "date=hours", separated by spaces. */
    private static String planned(final List<TaskResponse> tasks) {
        return tasks.stream().map(task -> task.targetDate() + "="
                + task.estimatedWorkHours().stripTrailingZeros()
                        .toPlainString())
                .collect(Collectors.joining(" "));
    }

    /** Writes the unscheduled hours, separated by spaces. */
    private static String left(final GeneratedWorkPlanResponse response) {
        return response.unscheduled().stream()
                .map(item -> item.unscheduledHours().stripTrailingZeros()
                        .toPlainString())
                .collect(Collectors.joining(" "));
    }

    @Test
    @DisplayName("savesPlanAndLinkedTasks: the generated plan and tasks are "
            + "stored in SQLite and obey the existing work plan, task and "
            + "coursework rules")
    void savesPlanAndLinkedTasks() {
        Long courseId = course("Software Engineering");
        Long enrollmentId = enroll(courseId, UUID.randomUUID());
        Long essayId = coursework(courseId, "Essay",
                "2026-11-05T23:59:00Z", "5");

        GeneratedWorkPlanResponse response = generate(enrollmentId, "3");

        Long planId = response.workPlan().id();
        WorkPlanResponse storedPlan = workPlanService.get(planId);
        assertEquals(enrollmentId, storedPlan.enrollmentId());
        assertEquals(MON, storedPlan.rangeStart());
        assertEquals(SUN, storedPlan.rangeEnd());
        assertEquals(0, new BigDecimal("3")
                .compareTo(storedPlan.availableHoursPerDay()));
        assertEquals(List.of(storedPlan), workPlanService.list(enrollmentId));

        List<TaskResponse> storedTasks = taskService.list(null, planId, null);
        assertEquals(List.of("2026-11-02 2 Essay (part 1 of 3)",
                "2026-11-03 2 Essay (part 2 of 3)",
                "2026-11-04 1 Essay (part 3 of 3)"), summary(storedTasks));
        assertEquals(summary(response.tasks()), summary(storedTasks));
        assertEquals(response.tasks().stream().map(TaskResponse::id).toList(),
                storedTasks.stream().map(TaskResponse::id).toList());
        for (TaskResponse task : storedTasks) {
            assertEquals(essayId, task.courseworkId());
            assertEquals(enrollmentId, task.enrollmentId());
        }

        assertThrows(ConflictException.class,
                () -> workPlanService.delete(planId));
        assertThrows(ConflictException.class,
                () -> courseworkService.delete(essayId));
        assertThrows(ConflictException.class,
                () -> enrollmentService.delete(enrollmentId));
    }

    @ParameterizedTest(name = "deadline {0}: tasks [{1}], unscheduled [{2}]")
    @CsvSource({
        "2026-11-01T23:59:59Z, '', ''",
        "2026-11-02T00:00:00Z, '', 4",
        "2026-11-03T00:00:00Z, 2026-11-02=3, 1",
        "2026-11-08T23:59:59Z, 2026-11-02=2 2026-11-03=2, ''",
        "2026-11-09T00:00:00Z, '', ''"})
    @DisplayName("deadlineBoundaries: a deadline read back from SQLite is "
            + "planned by its UTC date, to the second on either side of "
            + "midnight")
    void deadlineBoundaries(final String deadline, final String tasks,
            final String unscheduledHours) {
        Long courseId = course("Deadlines");
        Long enrollmentId = enroll(courseId, UUID.randomUUID());
        coursework(courseId, "Essay", deadline, "4");

        GeneratedWorkPlanResponse response = generate(enrollmentId, "3");

        assertEquals(tasks, planned(taskService.list(null,
                response.workPlan().id(), null)));
        assertEquals(unscheduledHours, left(response));
    }

    @Test
    @DisplayName("submittedAndZeroEffortAreSkipped: a stored submission "
            + "and a stored effort of zero keep coursework out of the plan")
    void submittedAndZeroEffortAreSkipped() {
        Long courseId = course("Selection");
        Long enrollmentId = enroll(courseId, UUID.randomUUID());
        Long submitted = coursework(courseId, "Done",
                "2026-11-05T12:00:00Z", "4");
        coursework(courseId, "Attendance", "2026-11-05T12:00:00Z", "0");
        Long open = coursework(courseId, "Essay",
                "2026-11-05T12:00:00Z", "2");
        submissionService.create(new SubmissionRequest(enrollmentId,
                submitted, Instant.parse("2026-11-01T10:00:00Z")));

        GeneratedWorkPlanResponse response = generate(enrollmentId, "3");

        assertEquals(List.of(open), response.tasks().stream()
                .map(TaskResponse::courseworkId).toList());
        assertEquals(List.of(), response.unscheduled());
    }

    @Test
    @DisplayName("existingTasksCountAsPlannedEffort: a task stored through "
            + "the task service covers its hours, so only the rest is "
            + "planned")
    void existingTasksCountAsPlannedEffort() {
        Long courseId = course("Top up");
        Long enrollmentId = enroll(courseId, UUID.randomUUID());
        Long essay = coursework(courseId, "Essay",
                "2026-11-05T12:00:00Z", "5");
        Long earlierPlan = workPlanService.create(new WorkPlanRequest(
                enrollmentId, MON.minusDays(14), MON.minusDays(7),
                new BigDecimal("3"))).id();
        // Dated before the range, so it adds no load to any planned day.
        taskService.create(new TaskRequest(earlierPlan, essay, enrollmentId,
                "Outline", MON.minusDays(10), new BigDecimal("3")));

        GeneratedWorkPlanResponse response = generate(enrollmentId, "3");

        assertEquals(List.of("2026-11-02 2 Essay"),
                summary(response.tasks()));
        assertEquals(2, taskService.list(null, null, essay).size());
    }

    @Test
    @DisplayName("otherEnrollmentTasksCountAsLoad: stored tasks are read "
            + "back on the next run, so the same learner's other course is "
            + "planned around them and a repeat run adds nothing")
    void otherEnrollmentTasksCountAsLoad() {
        UUID learner = UUID.randomUUID();
        Long firstCourse = course("Algorithms");
        Long secondCourse = course("Databases");
        Long firstEnrollment = enroll(firstCourse, learner);
        Long secondEnrollment = enroll(secondCourse, learner);
        coursework(firstCourse, "Reading", "2026-11-04T12:00:00Z", "2");
        coursework(secondCourse, "Problem set", "2026-11-04T12:00:00Z", "2");

        GeneratedWorkPlanResponse first = generate(firstEnrollment, "2");
        GeneratedWorkPlanResponse second = generate(secondEnrollment, "2");
        GeneratedWorkPlanResponse repeat = generate(firstEnrollment, "2");

        assertEquals(List.of("2026-11-02 2 Reading"),
                summary(first.tasks()));
        assertEquals(List.of("2026-11-03 2 Problem set"),
                summary(second.tasks()));
        assertEquals(List.of(), repeat.tasks());
        assertEquals(List.of(), repeat.unscheduled());
        assertEquals(2, workPlanService.list(firstEnrollment).size());
        assertEquals(1, taskService.list(firstEnrollment, null, null).size());
    }

    @Test
    @DisplayName("otherLearnersTasksAreNotRead: a second learner in the "
            + "same course gets the same days, and the first learner's "
            + "stored tasks do not count as the second's planned effort")
    void otherLearnersTasksAreNotRead() {
        Long courseId = course("Shared course");
        Long first = enroll(courseId, UUID.randomUUID());
        Long second = enroll(courseId, UUID.randomUUID());
        coursework(courseId, "Reading", "2026-11-04T12:00:00Z", "4");

        GeneratedWorkPlanResponse firstPlan = generate(first, "2");
        GeneratedWorkPlanResponse secondPlan = generate(second, "2");

        assertEquals("2026-11-02=2 2026-11-03=2",
                planned(firstPlan.tasks()));
        assertEquals("2026-11-02=2 2026-11-03=2",
                planned(taskService.list(second, null, null)));
        assertEquals("", left(secondPlan));
    }

    @Test
    @DisplayName("effortIsPlannedToHundredths: effort finer than SQLite "
            + "keeps exactly is stored as whole hundredths, and a repeat "
            + "run reads them back and adds nothing")
    void effortIsPlannedToHundredths() {
        Long courseId = course("Precision");
        Long enrollmentId = enroll(courseId, UUID.randomUUID());
        Long lab = coursework(courseId, "Lab", "2026-11-08T12:00:00Z",
                "5.2345678901234567");

        GeneratedWorkPlanResponse response = generate(enrollmentId, "3");
        GeneratedWorkPlanResponse repeat = generate(enrollmentId, "3");

        assertEquals("2026-11-02=2 2026-11-03=2 2026-11-04=1.23",
                planned(response.tasks()));
        assertEquals(planned(response.tasks()),
                planned(taskService.list(null, null, lab)));
        assertEquals(List.of(), repeat.tasks());
        assertEquals(List.of(), repeat.unscheduled());
    }

    @Test
    @DisplayName("reportsUnscheduledHours: hours that do not fit are "
            + "reported, and only the hours that fit are stored")
    void reportsUnscheduledHours() {
        Long courseId = course("Overflow");
        Long enrollmentId = enroll(courseId, UUID.randomUUID());
        Long thesis = coursework(courseId, "Thesis",
                "2026-11-05T12:00:00Z", "10");

        GeneratedWorkPlanResponse response = generate(enrollmentId, "3");

        assertEquals("2026-11-02=3 2026-11-03=3 2026-11-04=3",
                planned(taskService.list(null, null, thesis)));
        assertEquals(1, response.unscheduled().size());
        assertEquals(thesis, response.unscheduled().get(0).courseworkId());
        assertEquals("Thesis", response.unscheduled().get(0).title());
        assertEquals("1", left(response));
    }

    @Test
    @DisplayName("unknownEnrollment: an id with no row is refused and no "
            + "work plan is stored")
    void unknownEnrollment() {
        Long enrollmentId = enroll(course("Removed"), UUID.randomUUID());
        enrollmentService.delete(enrollmentId);
        int plansBefore = workPlanService.list(null).size();

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> generate(enrollmentId, "3"));

        assertEquals("Enrollment not found", exception.getMessage());
        assertEquals(plansBefore, workPlanService.list(null).size());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("The generation service commits its own transaction: the "
            + "plan and tasks are read by later transactions, and the next "
            + "run sees them")
    void committedPlanIsReadByLaterTransactions() {
        Long courseId = course("Committed");
        Long enrollmentId = enroll(courseId, UUID.randomUUID());
        Long essay = coursework(courseId, "Essay",
                "2026-11-05T23:59:00Z", "5");
        try {
            GeneratedWorkPlanResponse response =
                    generationService.generate(enrollmentId, week("3"));

            List<TaskResponse> stored = taskService.list(null,
                    response.workPlan().id(), null);
            assertEquals("2026-11-02=2 2026-11-03=2 2026-11-04=1",
                    planned(stored));
            assertEquals(enrollmentId, workPlanService
                    .get(response.workPlan().id()).enrollmentId());
            assertEquals(List.of(), generationService
                    .generate(enrollmentId, week("3")).tasks());
        } finally {
            taskService.list(enrollmentId, null, null)
                    .forEach(task -> taskService.delete(task.id()));
            workPlanService.list(enrollmentId)
                    .forEach(plan -> workPlanService.delete(plan.id()));
            courseworkService.delete(essay);
            enrollmentService.delete(enrollmentId);
            courseService.delete(courseId);
        }
    }
}
