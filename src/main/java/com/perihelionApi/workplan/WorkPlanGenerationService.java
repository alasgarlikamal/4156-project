/*
    AI usage: Work plan generation: Fable 5.2, token count unavailable
    AI usage: Static analysis fixes: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.coursework.Coursework;
import com.perihelionApi.coursework.CourseworkRepository;
import com.perihelionApi.enrollment.Enrollment;
import com.perihelionApi.enrollment.EnrollmentRepository;
import com.perihelionApi.submission.SubmissionRepository;
import com.perihelionApi.task.Task;
import com.perihelionApi.task.TaskRepository;
import com.perihelionApi.task.TaskResponse;
import com.perihelionApi.workplan.WorkPlanScheduler.Allocation;
import com.perihelionApi.workplan.WorkPlanScheduler.Schedule;
import com.perihelionApi.workplan.WorkPlanScheduler.WorkItem;

/**
 * Generates a work plan for an enrollment: selects the coursework due in
 * the requested range, schedules its remaining effort, and stores the plan
 * with one task per coursework per day.
 */
@Service
@Transactional
public class WorkPlanGenerationService {

    /** The longest title a task can store. */
    private static final int MAX_TITLE_LENGTH = 255;

    /** Number of tasks for coursework that is planned on a single day. */
    private static final long SINGLE_PART = 1;

    /**
     * Decimal places hours are planned to. Values this coarse read back
     * from SQLite unchanged, so a repeated run sees exactly what the
     * previous run stored.
     */
    private static final int HOURS_SCALE = 2;

    /** Persistence for enrollments. */
    private final EnrollmentRepository enrollmentRepository;

    /** Persistence for coursework. */
    private final CourseworkRepository courseworkRepository;

    /** Persistence for submissions, used to skip finished coursework. */
    private final SubmissionRepository submissionRepository;

    /** Persistence for tasks. */
    private final TaskRepository taskRepository;

    /** Persistence for work plans. */
    private final WorkPlanRepository workPlanRepository;

    /** Spreads the effort over the days of the plan. */
    private final WorkPlanScheduler scheduler;

    /**
     * Creates the service.
     *
     * @param enrollmentRepository the enrollment repository
     * @param courseworkRepository the coursework repository
     * @param submissionRepository the submission repository
     * @param taskRepository       the task repository
     * @param workPlanRepository   the work plan repository
     * @param scheduler            the scheduler
     */
    public WorkPlanGenerationService(
            final EnrollmentRepository enrollmentRepository,
            final CourseworkRepository courseworkRepository,
            final SubmissionRepository submissionRepository,
            final TaskRepository taskRepository,
            final WorkPlanRepository workPlanRepository,
            final WorkPlanScheduler scheduler) {
        this.enrollmentRepository = enrollmentRepository;
        this.courseworkRepository = courseworkRepository;
        this.submissionRepository = submissionRepository;
        this.taskRepository = taskRepository;
        this.workPlanRepository = workPlanRepository;
        this.scheduler = scheduler;
    }

    /**
     * Generates and stores a work plan for an enrollment.
     *
     * <p>Coursework is planned when it belongs to the enrollment's course,
     * its deadline falls inside the range (as a UTC date), the enrollment
     * has not submitted it, and its estimated effort is not already covered
     * by existing tasks. Existing tasks of the same learner, in any course,
     * count as load on their days. Remaining effort and existing load are
     * rounded to hundredths of an hour before scheduling. A plan is stored
     * even when no task results.
     *
     * @param enrollmentId the enrollment to plan for
     * @param request      the range and daily hours
     * @return the stored plan, its tasks, and any effort that did not fit
     * @throws NotFoundException if the enrollment does not exist
     */
    public GeneratedWorkPlanResponse generate(final Long enrollmentId,
            final WorkPlanGenerationRequest request) {
        Enrollment enrollment = enrollmentRepository.findById(enrollmentId)
                .orElseThrow(
                        () -> new NotFoundException("Enrollment not found"));
        List<Task> existingTasks = learnerTasks(enrollment);
        Map<Long, BigDecimal> plannedHours = existingTasks.stream()
                .collect(Collectors.toMap(
                        task -> task.getCoursework().getId(),
                        Task::getEstimatedWorkHours, BigDecimal::add));
        Set<Long> submitted = submissionRepository
                .findByEnrollmentIdOrderByIdAsc(enrollmentId).stream()
                .map(submission -> submission.getCoursework().getId())
                .collect(Collectors.toSet());

        Map<Long, Coursework> courseworkById = new LinkedHashMap<>();
        List<WorkItem> items = new ArrayList<>();
        for (Coursework coursework : courseworkRepository
                .search(enrollment.getCourse().getId(), null)) {
            LocalDate due = LocalDate.ofInstant(coursework.getDeadline(),
                    ZoneOffset.UTC);
            BigDecimal remaining = toHundredths(
                    coursework.getEstimatedEffortHours().subtract(
                            plannedHours.getOrDefault(coursework.getId(),
                                    BigDecimal.ZERO)));
            boolean dueInRange = !due.isBefore(request.rangeStart())
                    && !due.isAfter(request.rangeEnd());
            if (dueInRange && remaining.signum() > 0
                    && !submitted.contains(coursework.getId())) {
                courseworkById.put(coursework.getId(), coursework);
                items.add(new WorkItem(coursework.getId(), due, remaining));
            }
        }

        Schedule schedule = scheduler.schedule(request.rangeStart(),
                request.rangeEnd(), request.availableHoursPerDay(),
                loadByDay(existingTasks), items);
        WorkPlan workPlan = saveWorkPlan(enrollment, request);
        List<TaskResponse> tasks = saveTasks(workPlan,
                schedule.allocations(), courseworkById);
        List<UnscheduledCoursework> unscheduled = schedule.unscheduledHours()
                .entrySet().stream()
                .map(entry -> new UnscheduledCoursework(entry.getKey(),
                        courseworkById.get(entry.getKey()).getTitle(),
                        toHundredths(entry.getValue())))
                .toList();
        return new GeneratedWorkPlanResponse(WorkPlanResponse.from(workPlan),
                tasks, unscheduled);
    }

    // Tasks of all the learner's enrollments: they share one person's time.
    private List<Task> learnerTasks(final Enrollment enrollment) {
        return enrollmentRepository
                .findByLearnerRefOrderByIdAsc(enrollment.getLearnerRef())
                .stream()
                .flatMap(owned -> taskRepository
                        .search(owned.getId(), null, null).stream())
                .toList();
    }

    private static Map<LocalDate, BigDecimal> loadByDay(
            final List<Task> tasks) {
        Map<LocalDate, BigDecimal> load = tasks.stream()
                .collect(Collectors.toMap(Task::getTargetDate,
                        Task::getEstimatedWorkHours, BigDecimal::add,
                        HashMap::new));
        load.replaceAll((day, hours) -> toHundredths(hours));
        return load;
    }

    // Trailing zeros are dropped so that 1.00 is stored and returned as 1.
    private static BigDecimal toHundredths(final BigDecimal hours) {
        BigDecimal rounded = hours
                .setScale(HOURS_SCALE, RoundingMode.HALF_UP)
                .stripTrailingZeros();
        return rounded.scale() < 0 ? rounded.setScale(0) : rounded;
    }

    private WorkPlan saveWorkPlan(final Enrollment enrollment,
            final WorkPlanGenerationRequest request) {
        WorkPlan workPlan = new WorkPlan();
        workPlan.setEnrollment(enrollment);
        workPlan.setRangeStart(request.rangeStart());
        workPlan.setRangeEnd(request.rangeEnd());
        workPlan.setAvailableHoursPerDay(request.availableHoursPerDay());
        workPlan.setCreatedAt(Instant.now());
        return workPlanRepository.save(workPlan);
    }

    // Saved in date order, so task ids follow the order the task list uses.
    private List<TaskResponse> saveTasks(final WorkPlan workPlan,
            final List<Allocation> allocations,
            final Map<Long, Coursework> courseworkById) {
        Map<Long, Long> partsByCoursework = allocations.stream()
                .collect(Collectors.groupingBy(Allocation::courseworkId,
                        Collectors.counting()));
        Map<Long, Integer> partsSoFar = new HashMap<>();
        List<TaskResponse> responses = new ArrayList<>();
        for (Allocation allocation : allocations) {
            Coursework coursework = courseworkById
                    .get(allocation.courseworkId());
            int part = partsSoFar.merge(allocation.courseworkId(), 1,
                    Integer::sum);
            Task task = new Task();
            task.setWorkPlan(workPlan);
            task.setCoursework(coursework);
            task.setEnrollment(workPlan.getEnrollment());
            task.setTitle(taskTitle(coursework.getTitle(), part,
                    partsByCoursework.get(allocation.courseworkId())));
            task.setTargetDate(allocation.date());
            task.setEstimatedWorkHours(toHundredths(allocation.hours()));
            responses.add(TaskResponse.from(taskRepository.save(task)));
        }
        return responses;
    }

    // Coursework split over several days gets a "(part i of n)" suffix. A
    // long title is cut to fit the column, without splitting a surrogate
    // pair or leaving a space before the suffix.
    private static String taskTitle(final String courseworkTitle,
            final int part, final long parts) {
        if (parts == SINGLE_PART) {
            return courseworkTitle;
        }
        String suffix = " (part " + part + " of " + parts + ")";
        int room = MAX_TITLE_LENGTH - suffix.length();
        String head = courseworkTitle;
        if (head.length() > room) {
            int cut = Character.isHighSurrogate(head.charAt(room - 1))
                    ? room - 1 : room;
            head = head.substring(0, cut).stripTrailing();
        }
        return head + suffix;
    }

}
