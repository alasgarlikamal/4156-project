/*
    AI usage: Work plan generation tests: Fable 5.2, ~TBD tokens
 */
package com.perihelionApi.workplan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.perihelionApi.common.ConflictException;
import com.perihelionApi.course.CourseRequest;
import com.perihelionApi.course.CourseService;
import com.perihelionApi.coursework.CourseworkKind;
import com.perihelionApi.coursework.CourseworkRequest;
import com.perihelionApi.coursework.CourseworkService;
import com.perihelionApi.enrollment.EnrollmentRequest;
import com.perihelionApi.enrollment.EnrollmentService;
import com.perihelionApi.task.TaskResponse;
import com.perihelionApi.task.TaskService;

import jakarta.persistence.EntityManager;

/**
 * Integration tests for work plan generation with nothing mocked.
 *
 * <p>Internal integration: {@link WorkPlanGenerationService} working with
 * the real {@link WorkPlanScheduler} and the real enrollment, coursework,
 * submission, task and work plan repositories, and its results read back
 * through {@link WorkPlanService}, {@link TaskService} and
 * {@link CourseworkService}.
 *
 * <p>External integration: the SQLite database, through Spring Data JPA
 * and Hibernate. Each test flushes and clears the persistence context
 * before reading, so the values checked come from the database rather
 * than from objects still held in memory.
 *
 * <p>These reuse scenarios from {@link WorkPlanGenerationServiceTest} with
 * its repository doubles replaced by the real repositories.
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

    private Long coursework(final Long courseId, final String title,
            final String deadline, final String hours) {
        return courseworkService.create(new CourseworkRequest(courseId,
                CourseworkKind.ASSIGNMENT, title, Instant.parse(deadline),
                new BigDecimal(hours))).id();
    }

    private GeneratedWorkPlanResponse generate(final Long enrollmentId,
            final String hoursPerDay) {
        GeneratedWorkPlanResponse response = generationService.generate(
                enrollmentId, new WorkPlanGenerationRequest(MON, SUN,
                        new BigDecimal(hoursPerDay)));
        entityManager.flush();
        entityManager.clear();
        return response;
    }

    private static List<String> summary(final List<TaskResponse> tasks) {
        return tasks.stream().map(task -> task.targetDate() + " "
                + task.estimatedWorkHours().stripTrailingZeros()
                        .toPlainString() + " " + task.title()).toList();
    }

    @Test
    @DisplayName("The generated plan and tasks are stored in SQLite and "
            + "obey the existing work plan, task and coursework rules")
    void generatedPlanIsStoredAndFollowsExistingRules() {
        Long courseId = course("Software Engineering");
        Long enrollmentId = enrollmentService.create(
                new EnrollmentRequest(courseId, UUID.randomUUID())).id();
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

    @Test
    @DisplayName("Stored tasks are read back on the next run: the same "
            + "learner's other course is planned around them, and a repeat "
            + "run adds nothing")
    void laterRunsReadStoredTasks() {
        UUID learner = UUID.randomUUID();
        Long firstCourse = course("Algorithms");
        Long secondCourse = course("Databases");
        Long firstEnrollment = enrollmentService.create(
                new EnrollmentRequest(firstCourse, learner)).id();
        Long secondEnrollment = enrollmentService.create(
                new EnrollmentRequest(secondCourse, learner)).id();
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
}
