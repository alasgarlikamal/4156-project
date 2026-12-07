/*
    AI usage: Progress integration tests: Fable 5.2, token count unavailable
 */
package com.perihelionApi.progress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.perihelionApi.common.BadRequestException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.course.CourseRequest;
import com.perihelionApi.course.CourseService;
import com.perihelionApi.coursework.CourseworkKind;
import com.perihelionApi.coursework.CourseworkRequest;
import com.perihelionApi.coursework.CourseworkService;
import com.perihelionApi.enrollment.EnrollmentRequest;
import com.perihelionApi.enrollment.EnrollmentService;
import com.perihelionApi.gradesummary.GradeSummaryService;
import com.perihelionApi.submission.GradeRequest;
import com.perihelionApi.submission.SubmissionRequest;
import com.perihelionApi.submission.SubmissionService;
import com.perihelionApi.workload.WorkloadResponse;
import com.perihelionApi.workload.WorkloadService;

import jakarta.persistence.EntityManager;

/**
 * Integration tests for the progress report.
 *
 * <p>Internal integration: {@link ProgressService} with the real
 * {@link GradeSummaryService} and {@link WorkloadService} it calls, and the
 * real repositories. Only the clock is replaced, by a fixed one.
 *
 * <p>External integration: the SQLite database, through Spring Data JPA and
 * Hibernate.
 *
 * <p>Reuse: the tests repeat cases of {@link ProgressServiceTest} with the
 * real services and repositories in place of its mocks. The first two use
 * the inputs and expected results of the unit tests of the same name.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("Progress with the real grade summary and workload services")
class ProgressIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-11-15T12:00:00Z");

    private static final LocalDate FROM = LocalDate.parse("2026-11-01");

    private static final LocalDate TO = LocalDate.parse("2026-11-30");

    @TestConfiguration
    static class FixedClock {

        @Bean
        @Primary
        Clock fixedProgressClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired
    private CourseService courseService;

    @Autowired
    private EnrollmentService enrollmentService;

    @Autowired
    private CourseworkService courseworkService;

    @Autowired
    private SubmissionService submissionService;

    @Autowired
    private ProgressService progressService;

    @Autowired
    private WorkloadService workloadService;

    @Autowired
    private EntityManager entityManager;

    private Long courseId;

    private Long enrollmentId;

    @BeforeEach
    void setUp() {
        courseId = course("Progress Integration");
        enrollmentId = enroll(courseId);
    }

    @Test
    @DisplayName("counts the items due, those elapsed and those handed "
            + "in on time")
    void countsDueElapsedAndOnTimeItems() {
        Long first = coursework(courseId, "2026-11-01T00:00:00Z");
        Long atDeadline = coursework(courseId, "2026-11-10T12:00:00Z");
        Long late = coursework(courseId, "2026-11-12T12:00:00Z");
        coursework(courseId, "2026-11-15T12:00:00Z");
        Long last = coursework(courseId, "2026-11-30T23:59:59Z");
        coursework(courseId, "2026-10-31T23:59:59Z");
        coursework(courseId, "2026-12-01T00:00:00Z");
        submit(enrollmentId, first, "2026-10-31T10:00:00Z");
        submit(enrollmentId, atDeadline, "2026-11-10T12:00:00Z");
        submit(enrollmentId, late, "2026-11-12T12:00:01Z");
        submit(enrollmentId, last, "2026-11-14T09:00:00Z");

        ProgressResponse progress = analyze(enrollmentId);

        assertEquals(5, progress.itemsDue());
        assertEquals(4, progress.itemsWithElapsedDeadlines());
        assertEquals(2, progress.onTimeSubmissionCount());
        assertEquals(new BigDecimal("0.5000"),
                progress.onTimeCompletionRate());

        // The one item not handed in is due in the week of 9 November.
        WorkloadResponse workload = workloadService.analyze(enrollmentId,
                FROM, TO);
        assertNotNull(workload.hardestWeek());
        assertEquals(workload.hardestWeek(), progress.hardestWeek());
        assertEquals(workload.weeks().stream()
                .map(WorkloadResponse.Week::score).toList(),
                progress.weeklyWorkload().stream()
                        .map(ProgressResponse.WeeklyWorkload::score)
                        .toList());
        assertEquals(LocalDate.parse("2026-11-09"),
                progress.hardestWeek().weekStart());
    }

    @Test
    @DisplayName("the grade change is the second half's average minus "
            + "the first half's")
    void comparesTheGradeAveragesOfTheTwoHalves() {
        grade(enrollmentId, coursework(courseId, "2026-11-05T12:00:00Z"),
                "70");
        grade(enrollmentId, coursework(courseId, "2026-11-15T23:59:59Z"),
                "80");
        grade(enrollmentId, coursework(courseId, "2026-11-16T00:00:00Z"),
                "90");
        grade(enrollmentId, coursework(courseId, "2026-11-25T12:00:00Z"),
                "100");
        // Handed in but not graded: counts for neither half.
        submit(enrollmentId, coursework(courseId, "2026-11-26T12:00:00Z"),
                "2026-11-20T12:00:00Z");

        ProgressResponse progress = analyze(enrollmentId);

        assertEquals(new BigDecimal("20.00"),
                progress.gradeChangePercentagePoints());
        assertEquals(new BigDecimal("85.00"),
                progress.averageGradePercentage());
    }

    @Test
    @DisplayName("another enrollment's submissions and another course's "
            + "coursework stay out of the report")
    void keepsOtherEnrollmentsAndCoursesOut() {
        Long shared = coursework(courseId, "2026-11-10T12:00:00Z");
        Long classmate = enroll(courseId);
        grade(classmate, shared, "95");
        Long otherCourse = course("Progress Integration Other");
        Long otherEnrollment = enroll(otherCourse);
        grade(otherEnrollment,
                coursework(otherCourse, "2026-11-11T12:00:00Z"), "40");

        ProgressResponse progress = analyze(enrollmentId);

        assertEquals(1, progress.itemsDue());
        assertEquals(1, progress.itemsWithElapsedDeadlines());
        assertEquals(0, progress.onTimeSubmissionCount());
        assertEquals(new BigDecimal("0.0000"),
                progress.onTimeCompletionRate());
        assertNull(progress.averageGradePercentage());
        assertNull(progress.gradeChangePercentagePoints());

        ProgressResponse theirs = analyze(classmate);
        assertEquals(1, theirs.onTimeSubmissionCount());
        assertEquals(new BigDecimal("95.00"),
                theirs.averageGradePercentage());
    }

    @Test
    @DisplayName("a window with nothing due has no rate, no grades and "
            + "no hardest week")
    void reportsAnEmptyWindow() {
        coursework(courseId, "2026-10-31T23:59:59Z");
        coursework(courseId, "2026-12-01T00:00:00Z");

        ProgressResponse progress = analyze(enrollmentId);

        assertEquals(0, progress.itemsDue());
        assertEquals(0, progress.itemsWithElapsedDeadlines());
        assertNull(progress.onTimeCompletionRate());
        assertNull(progress.averageGradePercentage());
        assertNull(progress.gradeChangePercentagePoints());
        assertNull(progress.hardestWeek());
        assertFalse(progress.weeklyWorkload().isEmpty());
        assertTrue(progress.weeklyWorkload().stream()
                .allMatch(week -> week.score().signum() == 0));
    }

    @Test
    @DisplayName("a reversed or too long range and an unknown enrollment "
            + "are rejected")
    void rejectsInvalidRangesAndAnUnknownEnrollment() {
        writeThrough();

        assertThrows(BadRequestException.class,
                () -> progressService.analyze(enrollmentId, TO, FROM));
        assertThrows(BadRequestException.class,
                () -> progressService.analyze(enrollmentId,
                        LocalDate.parse("2026-01-01"),
                        LocalDate.parse("2027-01-02")));
        NotFoundException error = assertThrows(NotFoundException.class,
                () -> progressService.analyze(Long.MAX_VALUE, FROM, TO));
        assertEquals("Enrollment not found: " + Long.MAX_VALUE,
                error.getMessage());
    }

    /** Writes pending changes to SQLite and forgets the loaded objects. */
    private void writeThrough() {
        entityManager.flush();
        entityManager.clear();
    }

    private ProgressResponse analyze(final Long enrollment) {
        writeThrough();
        return progressService.analyze(enrollment, FROM, TO);
    }

    private Long course(final String title) {
        return courseService.create(new CourseRequest(null, title,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 20))).id();
    }

    private Long enroll(final Long course) {
        return enrollmentService.create(
                new EnrollmentRequest(course, UUID.randomUUID())).id();
    }

    private Long coursework(final Long course, final String deadline) {
        return courseworkService.create(new CourseworkRequest(course,
                CourseworkKind.ASSIGNMENT, "Due " + deadline,
                Instant.parse(deadline), new BigDecimal("3"))).id();
    }

    private Long submit(final Long enrollment, final Long coursework,
            final String submittedAt) {
        return submissionService.create(new SubmissionRequest(enrollment,
                coursework, Instant.parse(submittedAt))).id();
    }

    private void grade(final Long enrollment, final Long coursework,
            final String grade) {
        submissionService.updateGrade(
                submit(enrollment, coursework, "2026-11-01T09:00:00Z"),
                new GradeRequest(new BigDecimal(grade)));
    }
}
