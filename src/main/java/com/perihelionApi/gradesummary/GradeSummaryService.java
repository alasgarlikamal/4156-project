/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
/* AI usage: Static analysis fixes: Fable 5.2, token count unavailable */
package com.perihelionApi.gradesummary;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.perihelionApi.common.BadRequestException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.course.CourseRepository;
import com.perihelionApi.coursework.Coursework;
import com.perihelionApi.enrollment.EnrollmentRepository;
import com.perihelionApi.submission.Submission;
import com.perihelionApi.submission.SubmissionRepository;

/** Calculates summaries from the latest recorded submission grades. */
@Service
@Transactional(readOnly = true)
public class GradeSummaryService {

    /** Decimal places returned for averages. */
    private static final int AVERAGE_SCALE = 2;

    /** Enrollment lookup. */
    private final EnrollmentRepository enrollmentRepository;

    /** Course lookup. */
    private final CourseRepository courseRepository;

    /** Grade source. */
    private final SubmissionRepository submissionRepository;

    /**
     * Creates the grade summary service.
     *
     * @param enrollmentRepository the enrollment repository
     * @param courseRepository the course repository
     * @param submissionRepository the submission repository
     */
    public GradeSummaryService(final EnrollmentRepository enrollmentRepository,
            final CourseRepository courseRepository,
            final SubmissionRepository submissionRepository) {
        this.enrollmentRepository = enrollmentRepository;
        this.courseRepository = courseRepository;
        this.submissionRepository = submissionRepository;
    }

    /**
     * Calculates an enrollment's average and coursework grade history.
     *
     * @param enrollmentId the enrollment identifier
     * @param from the first included UTC date
     * @param to the last included UTC date
     * @return the enrollment summary
     */
    public GradeSummaryResponse summarizeEnrollment(final Long enrollmentId,
            final LocalDate from, final LocalDate to) {
        validateRange(from, to);
        Long courseId = enrollmentRepository.findById(enrollmentId)
                .orElseThrow(() -> new NotFoundException(
                        "Enrollment not found: " + enrollmentId))
                .getCourse().getId();
        List<GradeHistoryEntry> history = qualifyingGrades(submissionRepository
                .findByEnrollmentIdOrderByIdAsc(enrollmentId),
                courseId, from, to)
                .stream()
                .map(GradeSummaryService::historyEntry)
                .sorted(Comparator.comparing(GradeHistoryEntry::dueDate)
                        .thenComparing(GradeHistoryEntry::courseworkId))
                .toList();
        return new GradeSummaryResponse(enrollmentId, from, to,
                responseAverage(gradeValues(history)), history.size(), history);
    }

    /**
     * Compares two groups of recorded grades, rounding after subtraction.
     *
     * @param first the earlier grades
     * @param second the later grades
     * @return change in percentage points, or null if either group is empty
     */
    public static BigDecimal changeInAverage(
            final List<GradeHistoryEntry> first,
            final List<GradeHistoryEntry> second) {
        if (first.isEmpty() || second.isEmpty()) {
            return null;
        }
        BigDecimal firstCount = BigDecimal.valueOf(first.size());
        BigDecimal secondCount = BigDecimal.valueOf(second.size());
        BigDecimal difference = sum(gradeValues(second)).multiply(firstCount)
                .subtract(sum(gradeValues(first)).multiply(secondCount));
        return difference.divide(firstCount.multiply(secondCount),
                AVERAGE_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * Calculates a class average with equal weight per contributing student.
     *
     * @param courseId the course identifier
     * @param from the first included UTC date
     * @param to the last included UTC date
     * @return the course summary
     */
    public CourseGradeSummaryResponse summarizeCourse(final Long courseId,
            final LocalDate from, final LocalDate to) {
        validateRange(from, to);
        if (!courseRepository.existsById(courseId)) {
            throw new NotFoundException("Course not found: " + courseId);
        }
        Map<Long, List<BigDecimal>> gradesByEnrollment = qualifyingGrades(
                submissionRepository.findForGradeSummaryByCourseId(courseId),
                courseId, from, to).stream()
                .collect(Collectors.groupingBy(
                        submission -> submission.getEnrollment().getId(),
                        Collectors.mapping(
                                s -> BigDecimal.valueOf(s.getGrade()),
                                Collectors.toList())));
        return new CourseGradeSummaryResponse(courseId, from, to,
                averageOfAverages(gradesByEnrollment.values()),
                gradesByEnrollment.size());
    }

    // Each student's average is sum/count. The sums are rewritten over the
    // least common multiple of the counts and added exactly, so the only
    // rounding is the final division.
    private static BigDecimal averageOfAverages(
            final Collection<List<BigDecimal>> gradesByStudent) {
        if (gradesByStudent.isEmpty()) {
            return null;
        }
        BigInteger commonCount = BigInteger.ONE;
        for (List<BigDecimal> grades : gradesByStudent) {
            BigInteger count = BigInteger.valueOf(grades.size());
            commonCount = commonCount.multiply(count)
                    .divide(commonCount.gcd(count));
        }
        BigDecimal scaledTotal = BigDecimal.ZERO;
        for (List<BigDecimal> grades : gradesByStudent) {
            BigInteger share = commonCount
                    .divide(BigInteger.valueOf(grades.size()));
            scaledTotal = scaledTotal.add(
                    sum(grades).multiply(new BigDecimal(share)));
        }
        BigDecimal divisor = new BigDecimal(commonCount
                .multiply(BigInteger.valueOf(gradesByStudent.size())));
        return scaledTotal.divide(divisor, AVERAGE_SCALE,
                RoundingMode.HALF_UP);
    }

    private static void validateRange(final LocalDate from,
            final LocalDate to) {
        if (from.isAfter(to)) {
            throw new BadRequestException("from must be on or before to");
        }
    }

    private static List<Submission> qualifyingGrades(
            final List<Submission> submissions, final Long courseId,
            final LocalDate from, final LocalDate to) {
        return submissions.stream()
                .filter(submission -> submission.getGrade() != null)
                .filter(submission -> courseId.equals(
                        submission.getCoursework().getCourse().getId()))
                .filter(submission -> {
                    LocalDate due = LocalDate.ofInstant(
                            submission.getCoursework().getDeadline(),
                            ZoneOffset.UTC);
                    return !due.isBefore(from) && !due.isAfter(to);
                })
                .toList();
    }

    private static GradeHistoryEntry historyEntry(
            final Submission submission) {
        Coursework coursework = submission.getCoursework();
        return new GradeHistoryEntry(coursework.getId(), coursework.getTitle(),
                coursework.getDeadline(), submission.getGrade());
    }

    private static BigDecimal responseAverage(final List<BigDecimal> grades) {
        if (grades.isEmpty()) {
            return null;
        }
        return sum(grades).divide(BigDecimal.valueOf(grades.size()),
                AVERAGE_SCALE, RoundingMode.HALF_UP);
    }

    private static List<BigDecimal> gradeValues(
            final List<GradeHistoryEntry> history) {
        return history.stream()
                .map(entry -> BigDecimal.valueOf(entry.grade()))
                .toList();
    }

    private static BigDecimal sum(final List<BigDecimal> grades) {
        return grades.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
