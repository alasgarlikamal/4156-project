/*
    AI usage: Database integration tests: Fable 5.2, token count unavailable
 */
package com.perihelionApi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.perihelionApi.client.ClientRequest;
import com.perihelionApi.client.ClientRequestRepository;
import com.perihelionApi.common.ErrorResponse;
import com.perihelionApi.common.GlobalExceptionHandler;
import com.perihelionApi.course.Course;
import com.perihelionApi.course.CourseRepository;
import com.perihelionApi.coursework.Coursework;
import com.perihelionApi.coursework.CourseworkKind;
import com.perihelionApi.coursework.CourseworkRepository;
import com.perihelionApi.enrollment.Enrollment;
import com.perihelionApi.enrollment.EnrollmentRepository;
import com.perihelionApi.submission.Submission;
import com.perihelionApi.submission.SubmissionRepository;
import com.perihelionApi.task.Task;
import com.perihelionApi.task.TaskRepository;
import com.perihelionApi.workplan.WorkPlan;
import com.perihelionApi.workplan.WorkPlanRepository;

import jakarta.persistence.EntityManager;

/**
 * Integration tests for the repositories and the database schema.
 *
 * <p>External integration: the SQLite database, through the JDBC driver,
 * Hibernate and Spring Data JPA. The tests call the repositories directly
 * to check the hand-written queries, the boundaries of the generated ones
 * and the rules in {@code schema.sql}.
 *
 * <p>Internal integration: the exception the database raises for a broken
 * rule is given to {@link GlobalExceptionHandler}, which answers 409.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("Repositories and schema rules on SQLite")
class DatabaseIntegrationTest {

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private EnrollmentRepository enrollmentRepository;

    @Autowired
    private CourseworkRepository courseworkRepository;

    @Autowired
    private SubmissionRepository submissionRepository;

    @Autowired
    private WorkPlanRepository workPlanRepository;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private ClientRequestRepository clientRequestRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("the coursework search applies each filter and orders "
            + "by deadline, then id")
    void courseworkSearchFiltersAndOrders() {
        Course course = course("Database Integration");
        Course other = course("Database Integration Other");
        Coursework late = coursework(course, CourseworkKind.EXAM,
                "2026-11-20T12:00:00Z");
        Coursework early = coursework(course, CourseworkKind.ASSIGNMENT,
                "2026-11-05T12:00:00Z");
        Coursework sameDeadline = coursework(course,
                CourseworkKind.ASSIGNMENT, "2026-11-05T12:00:00Z");
        Coursework elsewhere = coursework(other, CourseworkKind.EXAM,
                "2026-11-01T12:00:00Z");
        writeThrough();

        assertEquals(List.of(early.getId(), sameDeadline.getId(),
                late.getId()), ids(courseworkRepository.search(
                        course.getId(), null)));
        assertEquals(List.of(late.getId()), ids(courseworkRepository.search(
                course.getId(), CourseworkKind.EXAM)));
        assertEquals(List.of(elsewhere.getId(), late.getId()),
                ids(courseworkRepository.search(null, CourseworkKind.EXAM)
                        .stream().filter(item -> isOneOf(item, late, early,
                                sameDeadline, elsewhere)).toList()));
        assertEquals(List.of(elsewhere.getId(), early.getId(),
                sameDeadline.getId(), late.getId()),
                ids(courseworkRepository.search(null, null).stream()
                        .filter(item -> isOneOf(item, late, early,
                                sameDeadline, elsewhere)).toList()));
    }

    @Test
    @DisplayName("the grade summary query returns only graded "
            + "submissions made in the course")
    void gradeSummaryQueryKeepsGradedSubmissionsOfTheCourse() {
        Course course = course("Database Integration");
        Course other = course("Database Integration Other");
        Coursework essay = coursework(course, CourseworkKind.ASSIGNMENT,
                "2026-11-05T12:00:00Z");
        Coursework exam = coursework(course, CourseworkKind.EXAM,
                "2026-11-20T12:00:00Z");
        Coursework otherWork = coursework(other, CourseworkKind.EXAM,
                "2026-11-20T12:00:00Z");
        Enrollment enrollment = enrollment(course, UUID.randomUUID());
        Submission graded = submission(enrollment, essay, 88.5);
        submission(enrollment, exam, null);
        submission(enrollment(other, UUID.randomUUID()), otherWork, 70.0);
        writeThrough();

        List<Submission> found = submissionRepository
                .findForGradeSummaryByCourseId(course.getId());

        assertEquals(List.of(graded.getId()), found.stream()
                .map(Submission::getId).toList());
        assertEquals(88.5, found.get(0).getGrade());
        assertEquals(essay.getId(), found.get(0).getCoursework().getId());
        assertEquals(enrollment.getId(),
                found.get(0).getEnrollment().getId());
    }

    @Test
    @DisplayName("a task on the given day is neither before nor after "
            + "it")
    void taskDateChecksExcludeTheGivenDay() {
        Course course = course("Database Integration");
        Enrollment enrollment = enrollment(course, UUID.randomUUID());
        Coursework essay = coursework(course, CourseworkKind.ASSIGNMENT,
                "2026-11-20T12:00:00Z");
        WorkPlan plan = new WorkPlan();
        plan.setEnrollment(enrollment);
        plan.setRangeStart(LocalDate.parse("2026-11-01"));
        plan.setRangeEnd(LocalDate.parse("2026-11-14"));
        plan.setAvailableHoursPerDay(new BigDecimal("2"));
        plan.setCreatedAt(Instant.parse("2026-10-30T12:00:00Z"));
        workPlanRepository.save(plan);
        LocalDate day = LocalDate.parse("2026-11-05");
        Task task = new Task();
        task.setWorkPlan(plan);
        task.setCoursework(essay);
        task.setEnrollment(enrollment);
        task.setTitle("Outline");
        task.setTargetDate(day);
        task.setEstimatedWorkHours(new BigDecimal("1.5"));
        taskRepository.save(task);
        writeThrough();
        Long planId = plan.getId();

        assertTrue(taskRepository.existsByWorkPlanIdAndTargetDateBefore(
                planId, day.plusDays(1)));
        assertFalse(taskRepository.existsByWorkPlanIdAndTargetDateBefore(
                planId, day));
        assertFalse(taskRepository.existsByWorkPlanIdAndTargetDateAfter(
                planId, day));
        assertTrue(taskRepository.existsByWorkPlanIdAndTargetDateAfter(
                planId, day.minusDays(1)));
        assertEquals(List.of(task.getId()), taskRepository.search(
                enrollment.getId(), planId, essay.getId()).stream()
                .map(Task::getId).toList());
        assertEquals(List.of(), taskRepository.search(enrollment.getId(),
                planId + 1, null));
    }

    @Test
    @DisplayName("the request log counts statuses 200 to 299 as "
            + "successful and keeps clients apart")
    void clientRequestQueriesCountAndOrderPerClient() {
        String client = UUID.randomUUID().toString();
        String other = UUID.randomUUID().toString();
        Instant first = Instant.parse("2026-11-01T10:00:00Z");
        request(client, 199, first);
        request(client, 200, first.plusSeconds(60));
        request(client, 299, first.plusSeconds(120));
        ClientRequest newest = request(client, 300, first.plusSeconds(180));
        request(other, 200, first.minusSeconds(3600));
        request(other, 200, first.plusSeconds(3600));
        writeThrough();

        assertEquals(4, clientRequestRepository.countByClientId(client));
        assertEquals(2, clientRequestRepository
                .countByClientIdAndStatusBetween(client, 200, 299));
        assertEquals(first, clientRequestRepository.findFirstSeen(client));
        assertEquals(first.plusSeconds(180),
                clientRequestRepository.findLastSeen(client));
        List<ClientRequest> page = clientRequestRepository
                .findByClientIdOrderByOccurredAtDescIdDesc(client,
                        PageRequest.of(0, 2));
        assertEquals(2, page.size());
        assertEquals(newest.getId(), page.get(0).getId());
        assertEquals(299, page.get(1).getStatus());

        String unseen = UUID.randomUUID().toString();
        assertEquals(0, clientRequestRepository.countByClientId(unseen));
        assertNull(clientRequestRepository.findFirstSeen(unseen));
        assertNull(clientRequestRepository.findLastSeen(unseen));
    }

    @Test
    @DisplayName("a duplicate enrollment or submission is refused and "
            + "answered with 409")
    void uniqueRulesAreEnforcedByTheDatabase() {
        Course course = course("Database Integration");
        UUID learner = UUID.randomUUID();
        Enrollment enrollment = enrollment(course, learner);
        Coursework essay = coursework(course, CourseworkKind.ASSIGNMENT,
                "2026-11-05T12:00:00Z");
        submission(enrollment, essay, null);
        entityManager.flush();

        assertConflict(assertThrows(JpaSystemException.class,
                () -> enrollment(course, learner)));
        entityManager.clear();
        assertConflict(assertThrows(JpaSystemException.class,
                () -> submission(entityManager.getReference(
                        Enrollment.class, enrollment.getId()),
                        entityManager.getReference(Coursework.class,
                                essay.getId()), null)));
    }

    @Test
    @DisplayName("deleting a course that an enrollment refers to is "
            + "refused and answered with 409")
    void foreignKeysAreEnforcedByTheDatabase() {
        Course course = course("Database Integration");
        enrollment(course, UUID.randomUUID());
        writeThrough();

        assertConflict(assertThrows(JpaSystemException.class,
                () -> {
                    courseRepository.deleteById(course.getId());
                    courseRepository.flush();
                }));
    }

    @Test
    @DisplayName("a grade above 100 is refused and answered with 409")
    void checkRulesAreEnforcedByTheDatabase() {
        Course course = course("Database Integration");
        Enrollment enrollment = enrollment(course, UUID.randomUUID());
        Coursework essay = coursework(course, CourseworkKind.ASSIGNMENT,
                "2026-11-05T12:00:00Z");
        submission(enrollment, essay, 100.0);
        entityManager.flush();
        Coursework exam = coursework(course, CourseworkKind.EXAM,
                "2026-11-20T12:00:00Z");

        assertConflict(assertThrows(JpaSystemException.class,
                () -> submission(enrollment, exam, 100.5)));
    }

    // The response the API gives for an exception raised by the database.
    private static void assertConflict(final JpaSystemException exception) {
        ResponseEntity<ErrorResponse> response =
                new GlobalExceptionHandler().handleJpaSystem(exception);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals(new ErrorResponse("Request conflicts with existing data",
                Map.of()), response.getBody());
    }

    /** Writes pending changes to SQLite and forgets the loaded objects. */
    private void writeThrough() {
        entityManager.flush();
        entityManager.clear();
    }

    private static List<Long> ids(final List<Coursework> items) {
        return items.stream().map(Coursework::getId).toList();
    }

    private static boolean isOneOf(final Coursework item,
            final Coursework... created) {
        return List.of(created).stream()
                .anyMatch(one -> one.getId().equals(item.getId()));
    }

    private Course course(final String title) {
        Course course = new Course();
        course.setTitle(title);
        course.setTermStart(LocalDate.parse("2026-09-01"));
        course.setTermEnd(LocalDate.parse("2026-12-20"));
        return courseRepository.save(course);
    }

    private Enrollment enrollment(final Course course, final UUID learner) {
        Enrollment enrollment = new Enrollment();
        enrollment.setCourse(course);
        enrollment.setLearnerRef(learner.toString());
        return enrollmentRepository.save(enrollment);
    }

    private Coursework coursework(final Course course,
            final CourseworkKind kind, final String deadline) {
        Coursework coursework = new Coursework();
        coursework.setCourse(course);
        coursework.setKind(kind);
        coursework.setTitle("Due " + deadline);
        coursework.setDeadline(Instant.parse(deadline));
        coursework.setEstimatedEffortHours(new BigDecimal("3"));
        return courseworkRepository.save(coursework);
    }

    private Submission submission(final Enrollment enrollment,
            final Coursework coursework, final Double grade) {
        Submission submission = new Submission();
        submission.setEnrollment(enrollment);
        submission.setCoursework(coursework);
        submission.setSubmittedAt(Instant.parse("2026-11-02T12:00:00Z"));
        submission.setGrade(grade);
        return submissionRepository.save(submission);
    }

    private ClientRequest request(final String client, final int status,
            final Instant occurredAt) {
        ClientRequest request = new ClientRequest();
        request.setClientId(client);
        request.setMethod("GET");
        request.setPath("/api/courses");
        request.setStatus(status);
        request.setOccurredAt(occurredAt);
        return clientRequestRepository.save(request);
    }
}
