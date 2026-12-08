/*
    AI usage: Grade summary unit tests: Fable 5.2, token count unavailable
 */
package com.perihelionApi.gradesummary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.perihelionApi.common.BadRequestException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.course.Course;
import com.perihelionApi.course.CourseRepository;
import com.perihelionApi.coursework.Coursework;
import com.perihelionApi.enrollment.Enrollment;
import com.perihelionApi.enrollment.EnrollmentRepository;
import com.perihelionApi.submission.Submission;
import com.perihelionApi.submission.SubmissionRepository;

/**
 * Unit tests for {@link GradeSummaryService}; together they are its class
 * test. The repositories are Mockito mocks.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Range: R1 from before to; R2 from equal to to (both valid); R3 from
 *     after to (invalid).</li>
 * <li>Enrollment id: E1 existing (valid); E2 unknown (invalid).</li>
 * <li>Course id: C1 existing (valid); C2 unknown (invalid).</li>
 * <li>Stored grade: G1 recorded; G2 not recorded (ignored).</li>
 * <li>Deadline against the range: D1 start of the first day; D2 end of the
 *     last day (both counted); D3 just before; D4 just after (both
 *     ignored); D5 inside.</li>
 * <li>Course of the graded coursework: K1 the summarized course; K2 another
 *     (ignored).</li>
 * <li>Grades counted for an enrollment: N1 none; N2 one; N3 several.</li>
 * <li>Students counted for a course: S1 none; S2 one; S3 several.</li>
 * <li>Halves compared by changeInAverage: H1 first empty; H2 second empty;
 *     H3 second higher; H4 second lower; H5 a change that needs
 *     rounding.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("GradeSummaryService")
class GradeSummaryServiceTest {

    private static final LocalDate FROM = LocalDate.parse("2026-11-01");

    private static final LocalDate TO = LocalDate.parse("2026-11-30");

    private static final String INSIDE = "2026-11-10T12:00:00Z";

    @Mock
    private EnrollmentRepository enrollmentRepository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private SubmissionRepository submissionRepository;

    @InjectMocks
    private GradeSummaryService service;

    private Course course;

    private Enrollment enrollment;

    @BeforeEach
    void setUp() {
        course = new Course();
        course.setId(2L);
        enrollment = enrollment(1L);
    }

    @Test
    @DisplayName("E1 R1 G1 D5 K1 N3: averages the grades to two places and "
            + "orders the history by due date, then coursework id")
    void summarizeEnrollmentAveragesAndOrdersTheHistory() {
        givenEnrollmentSubmissions(
                submission(enrollment, 11L, course, INSIDE, 80.0),
                submission(enrollment, 13L, course, "2026-11-05T12:00:00Z",
                        85.5),
                submission(enrollment, 12L, course, "2026-11-05T12:00:00Z",
                        90.0));

        GradeSummaryResponse summary =
                service.summarizeEnrollment(1L, FROM, TO);

        // (80 + 85.5 + 90) / 3 = 85.1666..., rounded half up.
        assertEquals(new BigDecimal("85.17"),
                summary.averageGradePercentage());
        assertEquals(3, summary.gradedItemCount());
        assertEquals(List.of(12L, 13L, 11L), summary.gradeHistory().stream()
                .map(GradeHistoryEntry::courseworkId).toList());
        assertEquals(new GradeHistoryEntry(11L, "Work 11",
                Instant.parse(INSIDE), 80.0), summary.gradeHistory().get(2));
        assertEquals(FROM, summary.from());
        assertEquals(TO, summary.to());
    }

    @Test
    @DisplayName("D1 D2 D3 D4: counts deadlines on the first and last day of "
            + "the range and ignores the days next to it")
    void summarizeEnrollmentIncludesBothEndsOfTheRange() {
        givenEnrollmentSubmissions(
                submission(enrollment, 11L, course, "2026-11-01T00:00:00Z",
                        60.0),
                submission(enrollment, 12L, course, "2026-11-30T23:59:59Z",
                        70.0),
                submission(enrollment, 13L, course, "2026-10-31T23:59:59Z",
                        0.0),
                submission(enrollment, 14L, course, "2026-12-01T00:00:00Z",
                        0.0));

        GradeSummaryResponse summary =
                service.summarizeEnrollment(1L, FROM, TO);

        assertEquals(new BigDecimal("65.00"),
                summary.averageGradePercentage());
        assertEquals(List.of(11L, 12L), summary.gradeHistory().stream()
                .map(GradeHistoryEntry::courseworkId).toList());
    }

    @Test
    @DisplayName("G2 K2 N2: ignores a submission without a grade and one for "
            + "another course's coursework")
    void summarizeEnrollmentIgnoresUngradedAndOtherCourseWork() {
        Course other = new Course();
        other.setId(3L);
        givenEnrollmentSubmissions(
                submission(enrollment, 11L, course, INSIDE, 75.0),
                submission(enrollment, 12L, course, INSIDE, null),
                submission(enrollment, 13L, other, INSIDE, 10.0));

        GradeSummaryResponse summary =
                service.summarizeEnrollment(1L, FROM, TO);

        assertEquals(new BigDecimal("75.00"),
                summary.averageGradePercentage());
        assertEquals(1, summary.gradedItemCount());
    }

    @Test
    @DisplayName("N1: no grade in the range gives a null average, a zero "
            + "count and an empty history")
    void summarizeEnrollmentWithoutGrades() {
        givenEnrollmentSubmissions();

        GradeSummaryResponse summary =
                service.summarizeEnrollment(1L, FROM, TO);

        assertNull(summary.averageGradePercentage());
        assertEquals(0, summary.gradedItemCount());
        assertEquals(List.of(), summary.gradeHistory());
    }

    @Test
    @DisplayName("R2 N2: a range of one day is summarized")
    void summarizeEnrollmentAcceptsAOneDayRange() {
        givenEnrollmentSubmissions(
                submission(enrollment, 11L, course, INSIDE, 88.0));
        LocalDate day = LocalDate.parse("2026-11-10");

        GradeSummaryResponse summary =
                service.summarizeEnrollment(1L, day, day);

        assertEquals(new BigDecimal("88.00"),
                summary.averageGradePercentage());
    }

    @Test
    @DisplayName("R3: a reversed range is rejected before anything is read")
    void summariesRejectAReversedRange() {
        BadRequestException enrollmentError = assertThrows(
                BadRequestException.class,
                () -> service.summarizeEnrollment(1L, TO, FROM));
        BadRequestException courseError = assertThrows(
                BadRequestException.class,
                () -> service.summarizeCourse(2L, TO, FROM));

        assertEquals("from must be on or before to",
                enrollmentError.getMessage());
        assertEquals("from must be on or before to",
                courseError.getMessage());
        verifyNoInteractions(enrollmentRepository, courseRepository,
                submissionRepository);
    }

    @Test
    @DisplayName("E2: an unknown enrollment is reported with its id")
    void summarizeEnrollmentRejectsAnUnknownEnrollment() {
        when(enrollmentRepository.findById(9L)).thenReturn(Optional.empty());

        NotFoundException error = assertThrows(NotFoundException.class,
                () -> service.summarizeEnrollment(9L, FROM, TO));

        assertEquals("Enrollment not found: 9", error.getMessage());
        verifyNoInteractions(submissionRepository);
    }

    @Test
    @DisplayName("C1 S3: each student counts once, whatever the number of "
            + "grades")
    void summarizeCourseGivesEachStudentEqualWeight() {
        Enrollment second = enrollment(5L);
        givenCourseSubmissions(
                submission(enrollment, 11L, course, INSIDE, 100.0),
                submission(enrollment, 12L, course, INSIDE, 100.0),
                submission(enrollment, 13L, course, INSIDE, 100.0),
                submission(second, 11L, course, INSIDE, 50.0));

        CourseGradeSummaryResponse summary =
                service.summarizeCourse(2L, FROM, TO);

        // Student averages 100 and 50; the mean of all four grades is 87.5.
        assertEquals(new BigDecimal("75.00"),
                summary.classAverageGradePercentage());
        assertEquals(2, summary.contributingStudentCount());
        assertEquals(2L, summary.courseId());
    }

    // Static analysis finding AI-5: the student averages used to be rounded
    // before they were averaged, which gave 80.00 here.
    @Test
    @DisplayName("S3: the class average is rounded once, at the end")
    void summarizeCourseRoundsOnlyOnce() {
        Enrollment second = enrollment(5L);
        Enrollment third = enrollment(6L);
        givenCourseSubmissions(
                submission(enrollment, 11L, course, INSIDE, 80.0),
                submission(enrollment, 12L, course, INSIDE, 80.0),
                submission(enrollment, 13L, course, INSIDE, 80.016),
                submission(second, 11L, course, INSIDE, 80.0),
                submission(second, 12L, course, INSIDE, 80.0),
                submission(second, 13L, course, INSIDE, 80.016),
                submission(third, 11L, course, INSIDE, 80.0),
                submission(third, 12L, course, INSIDE, 80.0),
                submission(third, 13L, course, INSIDE, 80.013));

        CourseGradeSummaryResponse summary =
                service.summarizeCourse(2L, FROM, TO);

        // (80.00533... + 80.00533... + 80.00433...) / 3 = 80.005.
        assertEquals(new BigDecimal("80.01"),
                summary.classAverageGradePercentage());
        assertEquals(3, summary.contributingStudentCount());
    }

    @Test
    @DisplayName("S2 D3 D4 G2 K2: a student whose only grades fall outside "
            + "the range, or do not count, is left out")
    void summarizeCourseCountsOnlyStudentsWithQualifyingGrades() {
        Course other = new Course();
        other.setId(3L);
        givenCourseSubmissions(
                submission(enrollment, 11L, course, INSIDE, 90.0),
                submission(enrollment(5L), 12L, course,
                        "2026-10-31T23:59:59Z", 10.0),
                submission(enrollment(6L), 13L, course,
                        "2026-12-01T00:00:00Z", 10.0),
                submission(enrollment(7L), 14L, course, INSIDE, null),
                submission(enrollment(8L), 15L, other, INSIDE, 10.0));

        CourseGradeSummaryResponse summary =
                service.summarizeCourse(2L, FROM, TO);

        assertEquals(new BigDecimal("90.00"),
                summary.classAverageGradePercentage());
        assertEquals(1, summary.contributingStudentCount());
    }

    @Test
    @DisplayName("S1: a course without grades has a null average and no "
            + "contributing student")
    void summarizeCourseWithoutGrades() {
        givenCourseSubmissions();

        CourseGradeSummaryResponse summary =
                service.summarizeCourse(2L, FROM, TO);

        assertNull(summary.classAverageGradePercentage());
        assertEquals(0, summary.contributingStudentCount());
    }

    @Test
    @DisplayName("C2: an unknown course is reported with its id")
    void summarizeCourseRejectsAnUnknownCourse() {
        when(courseRepository.existsById(9L)).thenReturn(false);

        NotFoundException error = assertThrows(NotFoundException.class,
                () -> service.summarizeCourse(9L, FROM, TO));

        assertEquals("Course not found: 9", error.getMessage());
        verifyNoInteractions(submissionRepository);
    }

    @Test
    @DisplayName("H1 H2: no change is reported when either half is empty")
    void changeInAverageNeedsGradesInBothHalves() {
        List<GradeHistoryEntry> grades = List.of(entry(80.0));

        assertNull(GradeSummaryService.changeInAverage(List.of(), grades));
        assertNull(GradeSummaryService.changeInAverage(grades, List.of()));
        assertNull(GradeSummaryService.changeInAverage(List.of(), List.of()));
    }

    @Test
    @DisplayName("H3 H4 H5: the change is the second average minus the "
            + "first, rounded after subtracting")
    void changeInAverageSubtractsThenRounds() {
        assertEquals(new BigDecimal("7.50"),
                GradeSummaryService.changeInAverage(
                        List.of(entry(80.0), entry(85.0)),
                        List.of(entry(90.0))));
        assertEquals(new BigDecimal("-7.50"),
                GradeSummaryService.changeInAverage(List.of(entry(90.0)),
                        List.of(entry(80.0), entry(85.0))));
        // The first average is 70.335, so the exact change is 9.665, which
        // rounds half up to 9.67. Rounding the average first (70.34) would
        // give 9.66.
        assertEquals(new BigDecimal("9.67"),
                GradeSummaryService.changeInAverage(
                        List.of(entry(70.33), entry(70.34)),
                        List.of(entry(80.0))));
        assertEquals(new BigDecimal("-9.67"),
                GradeSummaryService.changeInAverage(List.of(entry(80.0)),
                        List.of(entry(70.33), entry(70.34))));
    }

    private void givenEnrollmentSubmissions(final Submission... submissions) {
        when(enrollmentRepository.findById(1L))
                .thenReturn(Optional.of(enrollment));
        when(submissionRepository.findByEnrollmentIdOrderByIdAsc(1L))
                .thenReturn(List.of(submissions));
    }

    private void givenCourseSubmissions(final Submission... submissions) {
        when(courseRepository.existsById(2L)).thenReturn(true);
        when(submissionRepository.findForGradeSummaryByCourseId(2L))
                .thenReturn(List.of(submissions));
    }

    private Enrollment enrollment(final Long id) {
        Enrollment created = new Enrollment();
        created.setId(id);
        created.setCourse(course);
        return created;
    }

    private static Submission submission(final Enrollment owner,
            final Long courseworkId, final Course courseworkCourse,
            final String deadline, final Double grade) {
        Coursework coursework = new Coursework();
        coursework.setId(courseworkId);
        coursework.setCourse(courseworkCourse);
        coursework.setTitle("Work " + courseworkId);
        coursework.setDeadline(Instant.parse(deadline));
        Submission submission = new Submission();
        submission.setEnrollment(owner);
        submission.setCoursework(coursework);
        submission.setGrade(grade);
        return submission;
    }

    private static GradeHistoryEntry entry(final Double grade) {
        return new GradeHistoryEntry(1L, "Work", Instant.parse(INSIDE),
                grade);
    }
}
