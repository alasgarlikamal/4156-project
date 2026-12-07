/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
package com.perihelionApi.progress;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.perihelionApi.common.BadRequestException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.coursework.Coursework;
import com.perihelionApi.coursework.CourseworkRepository;
import com.perihelionApi.enrollment.EnrollmentRepository;
import com.perihelionApi.gradesummary.GradeHistoryEntry;
import com.perihelionApi.gradesummary.GradeSummaryResponse;
import com.perihelionApi.gradesummary.GradeSummaryService;
import com.perihelionApi.progress.ProgressResponse.WeeklyWorkload;
import com.perihelionApi.submission.Submission;
import com.perihelionApi.submission.SubmissionRepository;
import com.perihelionApi.workload.WorkloadResponse;
import com.perihelionApi.workload.WorkloadService;

/** Combines completion, recorded grades, and remaining workload. */
@Service
@Transactional(readOnly = true)
public class ProgressService {

    /** Decimal places used for the on-time completion fraction. */
    private static final int RATE_SCALE = 4;

    /** Enrollment lookup. */
    private final EnrollmentRepository enrollmentRepository;
    /** Coursework deadline lookup. */
    private final CourseworkRepository courseworkRepository;
    /** Submission timestamp lookup. */
    private final SubmissionRepository submissionRepository;
    /** Source of grade averages and grade history. */
    private final GradeSummaryService gradeSummaryService;
    /** Source of weekly workload and hardest week. */
    private final WorkloadService workloadService;
    /** Clock used for the completion cutoff. */
    private final Clock clock;

    /**
     * Creates the progress service.
     *
     * @param enrollmentRepository enrollment lookup
     * @param courseworkRepository coursework deadline lookup
     * @param submissionRepository submission timestamp lookup
     * @param gradeSummaryService source of grade summaries
     * @param workloadService source of workload analyses
     * @param clock clock used for the completion cutoff
     */
    public ProgressService(final EnrollmentRepository enrollmentRepository,
            final CourseworkRepository courseworkRepository,
            final SubmissionRepository submissionRepository,
            final GradeSummaryService gradeSummaryService,
            final WorkloadService workloadService, final Clock clock) {
        this.enrollmentRepository = enrollmentRepository;
        this.courseworkRepository = courseworkRepository;
        this.submissionRepository = submissionRepository;
        this.gradeSummaryService = gradeSummaryService;
        this.workloadService = workloadService;
        this.clock = clock;
    }

    /**
     * Analyzes progress for one enrollment and inclusive date window.
     *
     * @param enrollmentId the enrollment identifier
     * @param from the first included date
     * @param to the last included date
     * @return the progress report
     */
    public ProgressResponse analyze(final Long enrollmentId,
            final LocalDate from, final LocalDate to) {
        if (from.isAfter(to)) {
            throw new BadRequestException("from must be on or before to");
        }
        Instant now = clock.instant();
        Long courseId = enrollmentRepository.findById(enrollmentId)
                .orElseThrow(() -> new NotFoundException(
                        "Enrollment not found: " + enrollmentId))
                .getCourse().getId();
        Instant start = from.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant end = to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        List<Coursework> due = courseworkRepository.search(courseId, null)
                .stream()
                .filter(item -> !item.getDeadline().isBefore(start)
                        && item.getDeadline().isBefore(end))
                .toList();
        List<Coursework> elapsed = due.stream()
                .filter(item -> !item.getDeadline().isAfter(now))
                .toList();
        Map<Long, Instant> submissions = submissionRepository
                .findByEnrollmentIdOrderByIdAsc(enrollmentId).stream()
                .collect(Collectors.toMap(s -> s.getCoursework().getId(),
                        Submission::getSubmittedAt));
        long onTime = elapsed.stream()
                .filter(item -> wasOnTime(item, submissions))
                .count();

        GradeSummaryResponse grades = gradeSummaryService.summarizeEnrollment(
                enrollmentId, from, to);
        WorkloadResponse workload = workloadService.analyze(enrollmentId,
                from, to);
        List<WeeklyWorkload> weeks = workload.weeks().stream()
                .map(week -> new WeeklyWorkload(week.weekStart(),
                        week.weekEnd(), week.score()))
                .toList();
        return new ProgressResponse(enrollmentId, from, to, due.size(),
                elapsed.size(), onTime, completionRate(onTime, elapsed.size()),
                grades.averageGradePercentage(), gradeChange(grades),
                weeks, workload.hardestWeek());
    }

    private static boolean wasOnTime(final Coursework item,
            final Map<Long, Instant> submissions) {
        Instant submittedAt = submissions.get(item.getId());
        return submittedAt != null && !submittedAt.isAfter(item.getDeadline());
    }

    private static BigDecimal completionRate(final long onTime,
            final long elapsed) {
        if (elapsed == 0) {
            return null;
        }
        return BigDecimal.valueOf(onTime).divide(BigDecimal.valueOf(elapsed),
                RATE_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal gradeChange(final GradeSummaryResponse grades) {
        long daysBetween = ChronoUnit.DAYS.between(grades.from(), grades.to());
        Instant midpoint = grades.from().plusDays(daysBetween / 2 + 1)
                .atStartOfDay().toInstant(ZoneOffset.UTC);
        Map<Boolean, List<GradeHistoryEntry>> halves = grades.gradeHistory()
                .stream()
                .collect(Collectors.partitioningBy(
                        entry -> entry.dueDate().isBefore(midpoint)));
        return GradeSummaryService.changeInAverage(halves.get(true),
                halves.get(false));
    }
}
