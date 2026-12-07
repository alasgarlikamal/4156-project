/*
    AI usage: Enrollment workload analysis
        copilot wrote this file, 81k tokens
    AI usage: Static analysis fixes: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workload;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.perihelionApi.common.BadRequestException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.coursework.Coursework;
import com.perihelionApi.coursework.CourseworkKind;
import com.perihelionApi.coursework.CourseworkRepository;
import com.perihelionApi.enrollment.Enrollment;
import com.perihelionApi.enrollment.EnrollmentRepository;
import com.perihelionApi.submission.Submission;
import com.perihelionApi.submission.SubmissionRepository;
import com.perihelionApi.task.Task;
import com.perihelionApi.task.TaskRepository;
import com.perihelionApi.workload.WorkloadResponse.HardestWeek;
import com.perihelionApi.workload.WorkloadResponse.Item;
import com.perihelionApi.workload.WorkloadResponse.Week;

/**
 * Calculates explainable weekly workload scores for an enrollment.
 */
@Service
@Transactional(readOnly = true)
public class WorkloadService {

        /** Zero workload value. */
        private static final BigDecimal ZERO = BigDecimal.ZERO;
        /** Weight applied to exam effort. */
        private static final BigDecimal EXAM_WEIGHT = new BigDecimal("1.25");
        /** Weight applied to assignment effort. */
        private static final BigDecimal ASSIGNMENT_WEIGHT = BigDecimal.ONE;
        /** Bonus for each additional deadline in one week. */
        private static final BigDecimal CLUSTER_BONUS = new BigDecimal("2.00");

    /** The most days one analysis may cover, counting both ends. */
    public static final int MAX_RANGE_DAYS = 366;

    /** The first date an analysis range may use. */
    public static final LocalDate MIN_DATE = LocalDate.parse("0001-01-01");

    /** The last date an analysis range may use. */
    public static final LocalDate MAX_DATE = LocalDate.parse("9999-12-31");

        /** Enrollment persistence. */
    private final EnrollmentRepository enrollmentRepository;
        /** Coursework persistence. */
    private final CourseworkRepository courseworkRepository;
        /** Task persistence. */
    private final TaskRepository taskRepository;
        /** Submission persistence. */
    private final SubmissionRepository submissionRepository;

    /**
     * Creates the workload service.
     *
     * @param enrollmentRepository enrollment persistence
     * @param courseworkRepository coursework persistence
     * @param taskRepository       task persistence
     * @param submissionRepository submission persistence
     */
    public WorkloadService(final EnrollmentRepository enrollmentRepository,
            final CourseworkRepository courseworkRepository,
            final TaskRepository taskRepository,
            final SubmissionRepository submissionRepository) {
        this.enrollmentRepository = enrollmentRepository;
        this.courseworkRepository = courseworkRepository;
        this.taskRepository = taskRepository;
        this.submissionRepository = submissionRepository;
    }

    /**
     * Scores planned tasks and coursework deadlines over an inclusive range.
     *
     * @param enrollmentId the enrollment id
     * @param from         the first date to include
     * @param to           the last date to include
     * @return the workload analysis
     * @throws BadRequestException if the range is reversed or too long
     * @throws NotFoundException   if the enrollment does not exist
     */
    public WorkloadResponse analyze(final Long enrollmentId,
            final LocalDate from, final LocalDate to) {
        requireValidRange(from, to);

        Enrollment enrollment = enrollmentRepository.findById(enrollmentId)
                .orElseThrow(
                        () -> new NotFoundException("Enrollment not found"));
        List<Coursework> courseworks = courseworkRepository.search(
                enrollment.getCourse().getId(), null);
        List<Task> tasks = taskRepository.search(enrollmentId, null, null);
        List<Submission> submissions = submissionRepository
                .findByEnrollmentIdOrderByIdAsc(enrollmentId);
        Set<Long> submittedCourseworkIds = submissions.stream()
                .map(submission -> submission.getCoursework().getId())
                .collect(Collectors.toSet());

        Map<LocalDate, WeekAccumulator> weeks = createWeeks(from, to);
        Map<Long, BigDecimal> totalTaskHours = totalTaskHours(tasks,
                submittedCourseworkIds);
        addCourseworkDeadlines(courseworks, submittedCourseworkIds,
                totalTaskHours, from, to, weeks);
        addTasks(tasks, submittedCourseworkIds, from, to, weeks);

        List<Week> weeklyResults = weeks.values().stream()
                .map(WeekAccumulator::toResponse)
                .toList();
        HardestWeek hardestWeek = findHardestWeek(weeklyResults);
        return new WorkloadResponse(enrollmentId, from, to, weeklyResults,
                hardestWeek);
    }

    /**
     * Checks an inclusive analysis range. The length limit bounds the work
     * done per request and the size of the response. The date limits keep
     * the week and day arithmetic inside what LocalDate can represent.
     *
     * @param from the first date to include
     * @param to   the last date to include
     * @throws BadRequestException if the range is reversed, uses a date
     *                             outside {@link #MIN_DATE} through
     *                             {@link #MAX_DATE}, or covers more than
     *                             {@link #MAX_RANGE_DAYS} days
     */
    public static void requireValidRange(final LocalDate from,
            final LocalDate to) {
        if (from.isAfter(to)) {
            throw new BadRequestException(
                    "from must be on or before to");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_RANGE_DAYS) {
            throw new BadRequestException("range must not cover more than "
                    + MAX_RANGE_DAYS + " days");
        }
        if (from.isBefore(MIN_DATE) || to.isAfter(MAX_DATE)) {
            throw new BadRequestException("dates must be from " + MIN_DATE
                    + " through " + MAX_DATE);
        }
    }

    private static Map<LocalDate, WeekAccumulator> createWeeks(
            final LocalDate from, final LocalDate to) {
        LocalDate firstMonday = from.with(
                TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate lastMonday = to.with(
                TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Map<LocalDate, WeekAccumulator> weeks = new LinkedHashMap<>();
        for (LocalDate monday = firstMonday;
                !monday.isAfter(lastMonday); monday = monday.plusWeeks(1)) {
            weeks.put(monday, new WeekAccumulator(monday));
        }
        return weeks;
    }

    private static Map<Long, BigDecimal> totalTaskHours(
            final List<Task> tasks, final Set<Long> submittedCourseworkIds) {
        Map<Long, BigDecimal> totals = new HashMap<>();
        for (Task task : tasks) {
            Long courseworkId = task.getCoursework().getId();
            if (!submittedCourseworkIds.contains(courseworkId)) {
                totals.merge(courseworkId, task.getEstimatedWorkHours(),
                        BigDecimal::add);
            }
        }
        return totals;
    }

    private static void addCourseworkDeadlines(
            final List<Coursework> courseworks,
            final Set<Long> submittedCourseworkIds,
            final Map<Long, BigDecimal> totalTaskHours,
            final LocalDate from, final LocalDate to,
            final Map<LocalDate, WeekAccumulator> weeks) {
        List<Coursework> dueCoursework = courseworks.stream()
                .filter(coursework -> !submittedCourseworkIds
                        .contains(coursework.getId()))
                .filter(coursework -> isInRange(deadlineDate(coursework),
                        from, to))
                .sorted(Comparator.comparing(Coursework::getDeadline)
                        .thenComparing(Coursework::getId))
                .toList();

        for (Coursework coursework : dueCoursework) {
            LocalDate date = deadlineDate(coursework);
            WeekAccumulator week = weeks.get(weekStart(date));
            BigDecimal plannedHours = totalTaskHours.getOrDefault(
                    coursework.getId(), ZERO);
            BigDecimal remainingHours = coursework.getEstimatedEffortHours()
                    .subtract(plannedHours).max(ZERO);
            BigDecimal weightedHours = weight(remainingHours,
                    coursework.getKind());
            BigDecimal bonus = week.deadlineCount == 0
                    ? ZERO : CLUSTER_BONUS;
            week.deadlineCount++;
            week.addItem(new Item("COURSEWORK_DEADLINE", coursework.getId(),
                    coursework.getId(), coursework.getTitle(),
                    coursework.getKind(), date, round(remainingHours),
                    round(weightedHours.add(bonus))), weightedHours, bonus);
        }
    }

    private static void addTasks(final List<Task> tasks,
            final Set<Long> submittedCourseworkIds, final LocalDate from,
            final LocalDate to,
            final Map<LocalDate, WeekAccumulator> weeks) {
        for (Task task : tasks) {
            Coursework coursework = task.getCoursework();
            if (submittedCourseworkIds.contains(coursework.getId())
                    || !isInRange(task.getTargetDate(), from, to)) {
                continue;
            }
            BigDecimal effort = task.getEstimatedWorkHours();
            BigDecimal contribution = weight(effort, coursework.getKind());
            WeekAccumulator week = weeks.get(weekStart(task.getTargetDate()));
            week.addItem(new Item("TASK", task.getId(), coursework.getId(),
                    task.getTitle(), coursework.getKind(), task.getTargetDate(),
                    round(effort), round(contribution)), contribution, ZERO);
        }
    }

    private static HardestWeek findHardestWeek(final List<Week> weeks) {
        Week hardest = null;
        for (Week week : weeks) {
            if (week.score().signum() > 0
                    && (hardest == null
                    || week.score().compareTo(hardest.score()) > 0)) {
                hardest = week;
            }
        }
        return hardest == null ? null : new HardestWeek(hardest.weekStart(),
                hardest.weekEnd(), hardest.score());
    }

    private static LocalDate deadlineDate(final Coursework coursework) {
        return coursework.getDeadline().atZone(ZoneOffset.UTC).toLocalDate();
    }

    private static boolean isInRange(final LocalDate date,
            final LocalDate from, final LocalDate to) {
        return !date.isBefore(from) && !date.isAfter(to);
    }

    private static LocalDate weekStart(final LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static BigDecimal weight(final BigDecimal hours,
            final CourseworkKind kind) {
        BigDecimal multiplier = kind == CourseworkKind.EXAM
                ? EXAM_WEIGHT : ASSIGNMENT_WEIGHT;
        return hours.multiply(multiplier);
    }

    private static BigDecimal round(final BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static final class WeekAccumulator {

        /** Monday identifying this accumulator's week. */
        private final LocalDate weekStart;
        /** Items contributing to this week's score. */
        private final List<Item> items = new ArrayList<>();
        /** Weighted effort accumulated for the week. */
        private BigDecimal weightedEffortHours = ZERO;
        /** Deadline clustering points accumulated for the week. */
        private BigDecimal clusteringBonus = ZERO;
        /** Number of distinct coursework deadlines in the week. */
        private int deadlineCount;

        WeekAccumulator(final LocalDate weekStart) {
            this.weekStart = weekStart;
        }

        void addItem(final Item item, final BigDecimal weightedEffort,
                final BigDecimal bonus) {
            items.add(item);
            weightedEffortHours = weightedEffortHours.add(weightedEffort);
            clusteringBonus = clusteringBonus.add(bonus);
        }

        Week toResponse() {
            List<Item> sortedItems = items.stream()
                    .sorted(Comparator.comparing(Item::date)
                            .thenComparing(Item::type)
                            .thenComparing(Item::id))
                    .toList();
            BigDecimal roundedEffort = round(weightedEffortHours);
            BigDecimal roundedBonus = round(clusteringBonus);
            return new Week(weekStart, weekStart.plusDays(6),
                    round(roundedEffort.add(roundedBonus)), roundedEffort,
                    deadlineCount, roundedBonus, sortedItems);
        }
    }
}
