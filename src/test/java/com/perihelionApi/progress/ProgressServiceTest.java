/*
    AI usage: Progress unit tests: Fable 5.2, token count unavailable
 */
package com.perihelionApi.progress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.perihelionApi.common.BadRequestException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.course.Course;
import com.perihelionApi.coursework.Coursework;
import com.perihelionApi.coursework.CourseworkRepository;
import com.perihelionApi.enrollment.Enrollment;
import com.perihelionApi.enrollment.EnrollmentRepository;
import com.perihelionApi.gradesummary.GradeHistoryEntry;
import com.perihelionApi.gradesummary.GradeSummaryResponse;
import com.perihelionApi.gradesummary.GradeSummaryService;
import com.perihelionApi.progress.ProgressResponse.WeeklyWorkload;
import com.perihelionApi.submission.Submission;
import com.perihelionApi.submission.SubmissionRepository;
import com.perihelionApi.workload.WorkloadResponse;
import com.perihelionApi.workload.WorkloadResponse.HardestWeek;
import com.perihelionApi.workload.WorkloadResponse.Week;
import com.perihelionApi.workload.WorkloadService;

/**
 * Unit tests for {@link ProgressService}; together they are its class test.
 * The repositories and the grade summary and workload services are Mockito
 * mocks, and the clock is fixed at 2026-11-15T12:00:00Z.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Range: R1 valid; R2 from after to (invalid); R3 more than 366 days
 *     (invalid).</li>
 * <li>Enrollment id: E1 existing (valid); E2 unknown (invalid).</li>
 * <li>Deadline against the window: W1 start of the first day; W2 end of
 *     the last day (both due); W3 just before; W4 just after (neither
 *     due).</li>
 * <li>Deadline against the clock: T1 before now; T2 equal to now (both
 *     elapsed); T3 after now (not elapsed).</li>
 * <li>Submission of an elapsed item: S1 before the deadline; S2 at the
 *     deadline (both on time); S3 one second late; S4 none; S5 of an item
 *     that has not elapsed (not counted).</li>
 * <li>Elapsed items: N1 none (no rate); N2 some, with a rate that needs
 *     rounding.</li>
 * <li>Grades against the midpoint of the window: M1 in both halves; M2 on
 *     the midpoint (second half); M3 in one half only, or none; M4 a
 *     window of an odd number of days; M5 a one-day window.</li>
 * <li>Workload: L1 weeks and a hardest week; L2 no hardest week.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProgressService.analyze")
class ProgressServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-15T12:00:00Z");

    private static final LocalDate FROM = LocalDate.parse("2026-11-01");

    private static final LocalDate TO = LocalDate.parse("2026-11-30");

    @Mock
    private EnrollmentRepository enrollmentRepository;

    @Mock
    private CourseworkRepository courseworkRepository;

    @Mock
    private SubmissionRepository submissionRepository;

    @Mock
    private GradeSummaryService gradeSummaryService;

    @Mock
    private WorkloadService workloadService;

    private ProgressService service;

    @BeforeEach
    void setUp() {
        service = new ProgressService(enrollmentRepository,
                courseworkRepository, submissionRepository,
                gradeSummaryService, workloadService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("E1 R1 W1 W2 W3 W4 T1 T2 T3 S1 S2 S3 S4 S5 L2: counts the "
            + "items due, those elapsed and those handed in on time")
    void countsDueElapsedAndOnTimeItems() {
        Coursework first = coursework(1L, "2026-11-01T00:00:00Z");
        Coursework atDeadline = coursework(2L, "2026-11-10T12:00:00Z");
        Coursework late = coursework(3L, "2026-11-12T12:00:00Z");
        Coursework dueNow = coursework(4L, "2026-11-15T12:00:00Z");
        Coursework last = coursework(5L, "2026-11-30T23:59:59Z");
        Coursework before = coursework(6L, "2026-10-31T23:59:59Z");
        Coursework after = coursework(7L, "2026-12-01T00:00:00Z");
        given(FROM, TO,
                List.of(before, first, atDeadline, late, dueNow, last, after),
                List.of(submission(first, "2026-10-31T10:00:00Z"),
                        submission(atDeadline, "2026-11-10T12:00:00Z"),
                        submission(late, "2026-11-12T12:00:01Z"),
                        submission(last, "2026-11-14T09:00:00Z")),
                List.of(), List.of(), null);

        ProgressResponse progress = service.analyze(1L, FROM, TO);

        assertEquals(5, progress.itemsDue());
        assertEquals(4, progress.itemsWithElapsedDeadlines());
        assertEquals(2, progress.onTimeSubmissionCount());
        assertEquals(new BigDecimal("0.5000"),
                progress.onTimeCompletionRate());
        assertNull(progress.hardestWeek());
        assertEquals(1L, progress.enrollmentId());
        assertEquals(FROM, progress.from());
        assertEquals(TO, progress.to());
    }

    @Test
    @DisplayName("N2: the on-time rate is rounded half up to four places")
    void roundsTheCompletionRate() {
        Coursework one = coursework(1L, "2026-11-02T12:00:00Z");
        Coursework two = coursework(2L, "2026-11-03T12:00:00Z");
        Coursework three = coursework(3L, "2026-11-04T12:00:00Z");
        given(FROM, TO, List.of(one, two, three),
                List.of(submission(one, "2026-11-01T12:00:00Z"),
                        submission(two, "2026-11-01T12:00:00Z")),
                List.of(), List.of(), null);

        ProgressResponse progress = service.analyze(1L, FROM, TO);

        // 2 of 3 is 0.66666..., which rounds up.
        assertEquals(new BigDecimal("0.6667"),
                progress.onTimeCompletionRate());
    }

    @Test
    @DisplayName("N1 T3: there is no rate while no deadline has elapsed")
    void hasNoRateWhenNothingHasElapsed() {
        given(FROM, TO,
                List.of(coursework(1L, "2026-11-15T12:00:01Z"),
                        coursework(2L, "2026-11-20T12:00:00Z")),
                List.of(), List.of(), List.of(), null);

        ProgressResponse progress = service.analyze(1L, FROM, TO);

        assertEquals(2, progress.itemsDue());
        assertEquals(0, progress.itemsWithElapsedDeadlines());
        assertEquals(0, progress.onTimeSubmissionCount());
        assertNull(progress.onTimeCompletionRate());
    }

    @Test
    @DisplayName("M1 M2: the grade change is the second half's average "
            + "minus the first half's")
    void comparesTheGradeAveragesOfTheTwoHalves() {
        given(FROM, TO, List.of(), List.of(),
                List.of(grade(11L, "2026-11-05T12:00:00Z", 70.0),
                        grade(12L, "2026-11-15T23:59:59Z", 80.0),
                        grade(13L, "2026-11-16T00:00:00Z", 90.0),
                        grade(14L, "2026-11-25T12:00:00Z", 100.0)),
                List.of(), null);

        ProgressResponse progress = service.analyze(1L, FROM, TO);

        // First half 70 and 80, second half 90 and 100.
        assertEquals(new BigDecimal("20.00"),
                progress.gradeChangePercentagePoints());
        assertEquals(new BigDecimal("85.00"),
                progress.averageGradePercentage());
    }

    @Test
    @DisplayName("M3 M5: there is no grade change when a half has no grade")
    void hasNoGradeChangeWhenAHalfIsEmpty() {
        given(FROM, TO, List.of(), List.of(),
                List.of(grade(11L, "2026-11-05T12:00:00Z", 70.0),
                        grade(12L, "2026-11-15T23:59:59Z", 80.0)),
                List.of(), null);
        assertNull(service.analyze(1L, FROM, TO)
                .gradeChangePercentagePoints());

        given(FROM, TO, List.of(), List.of(), List.of(), List.of(), null);
        assertNull(service.analyze(1L, FROM, TO)
                .gradeChangePercentagePoints());

        // In a one-day window every grade falls in the first half.
        given(FROM, FROM, List.of(), List.of(),
                List.of(grade(11L, "2026-11-01T08:00:00Z", 70.0),
                        grade(12L, "2026-11-01T20:00:00Z", 90.0)),
                List.of(), null);
        assertNull(service.analyze(1L, FROM, FROM)
                .gradeChangePercentagePoints());
    }

    @Test
    @DisplayName("M4: a window of three days puts the middle day in the "
            + "first half")
    void givesTheExtraDayToTheFirstHalf() {
        LocalDate to = LocalDate.parse("2026-11-03");
        given(FROM, to, List.of(), List.of(),
                List.of(grade(11L, "2026-11-02T23:59:59Z", 60.0),
                        grade(12L, "2026-11-03T00:00:00Z", 90.0)),
                List.of(), null);

        ProgressResponse progress = service.analyze(1L, FROM, to);

        assertEquals(new BigDecimal("30.00"),
                progress.gradeChangePercentagePoints());
    }

    @Test
    @DisplayName("L1: weekly scores and the hardest week come from the "
            + "workload analysis")
    void copiesWeeklyScoresAndTheHardestWeek() {
        LocalDate monday = LocalDate.parse("2026-11-02");
        Week quiet = week(monday.minusWeeks(1), "0.00");
        Week busy = week(monday, "7.25");
        HardestWeek hardest = new HardestWeek(monday, monday.plusDays(6),
                new BigDecimal("7.25"));
        given(FROM, TO, List.of(), List.of(), List.of(),
                List.of(quiet, busy), hardest);

        ProgressResponse progress = service.analyze(1L, FROM, TO);

        assertEquals(List.of(
                new WeeklyWorkload(monday.minusWeeks(1), monday.minusDays(1),
                        new BigDecimal("0.00")),
                new WeeklyWorkload(monday, monday.plusDays(6),
                        new BigDecimal("7.25"))),
                progress.weeklyWorkload());
        assertEquals(hardest, progress.hardestWeek());
    }

    @Test
    @DisplayName("R2 R3: a reversed or too long range is rejected before "
            + "anything is read")
    void rejectsInvalidRangesBeforeLoading() {
        assertThrows(BadRequestException.class,
                () -> service.analyze(1L, TO, FROM));
        assertThrows(BadRequestException.class, () -> service.analyze(1L,
                LocalDate.parse("2026-01-01"), LocalDate.parse("2027-01-02")));

        verifyNoInteractions(enrollmentRepository, courseworkRepository,
                submissionRepository, gradeSummaryService, workloadService);
    }

    @Test
    @DisplayName("E2: an unknown enrollment is reported with its id")
    void rejectsAnUnknownEnrollment() {
        when(enrollmentRepository.findById(9L)).thenReturn(Optional.empty());

        NotFoundException error = assertThrows(NotFoundException.class,
                () -> service.analyze(9L, FROM, TO));

        assertEquals("Enrollment not found: 9", error.getMessage());
        verifyNoInteractions(courseworkRepository, gradeSummaryService,
                workloadService);
    }

    // Stubs everything one analyze call reads for enrollment 1.
    private void given(final LocalDate from, final LocalDate to,
            final List<Coursework> courseworks,
            final List<Submission> submissions,
            final List<GradeHistoryEntry> history, final List<Week> weeks,
            final HardestWeek hardestWeek) {
        Course course = new Course();
        course.setId(2L);
        Enrollment enrollment = new Enrollment();
        enrollment.setId(1L);
        enrollment.setCourse(course);
        when(enrollmentRepository.findById(1L))
                .thenReturn(Optional.of(enrollment));
        when(courseworkRepository.search(2L, null)).thenReturn(courseworks);
        when(submissionRepository.findByEnrollmentIdOrderByIdAsc(1L))
                .thenReturn(submissions);
        when(gradeSummaryService.summarizeEnrollment(1L, from, to))
                .thenReturn(new GradeSummaryResponse(1L, from, to,
                        new BigDecimal("85.00"), history.size(), history));
        when(workloadService.analyze(1L, from, to))
                .thenReturn(new WorkloadResponse(1L, from, to, weeks,
                        hardestWeek));
    }

    private static Coursework coursework(final Long id,
            final String deadline) {
        Coursework coursework = new Coursework();
        coursework.setId(id);
        coursework.setDeadline(Instant.parse(deadline));
        return coursework;
    }

    private static Submission submission(final Coursework coursework,
            final String submittedAt) {
        Submission submission = new Submission();
        submission.setCoursework(coursework);
        submission.setSubmittedAt(Instant.parse(submittedAt));
        return submission;
    }

    private static GradeHistoryEntry grade(final Long courseworkId,
            final String dueDate, final Double grade) {
        return new GradeHistoryEntry(courseworkId, "Work " + courseworkId,
                Instant.parse(dueDate), grade);
    }

    private static Week week(final LocalDate monday, final String score) {
        return new Week(monday, monday.plusDays(6), new BigDecimal(score),
                BigDecimal.ZERO, 0, BigDecimal.ZERO, List.of());
    }
}
