/*
    AI usage: Task tests: Grok 4.7, ~238K tokens
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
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

import com.perihelionApi.coursework.Coursework;
import com.perihelionApi.coursework.CourseworkRepository;
import com.perihelionApi.common.ConflictException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.course.Course;
import com.perihelionApi.enrollment.Enrollment;
import com.perihelionApi.enrollment.EnrollmentRepository;
import com.perihelionApi.workplan.WorkPlan;
import com.perihelionApi.workplan.WorkPlanRepository;

/**
 * Unit tests for {@link TaskService}; together they are its class test.
 * The four repositories are Mockito mocks.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Work plan id, on create: C1 existing (valid); C2 unknown (invalid).</li>
 * <li>Coursework id, on create: C3 existing (valid); C4 unknown (invalid).</li>
 * <li>Enrollment id, on create: C5 existing (valid); C6 unknown (invalid).</li>
 * <li>Enrollment against the work plan, on create: C7 the plan's own
 *     (valid); C8 another (invalid).</li>
 * <li>Coursework against the enrollment, on create: C9 in the enrollment's
 *     course (valid); C10 in another course (invalid).</li>
 * <li>Target date against the plan's range, on create: C11 inside; C12 on
 *     the first day; C13 on the last day (all valid); C14 the day before
 *     the first; C15 the day after the last (both invalid).</li>
 * <li>Task id, on get: G1 existing (valid); G2 unknown (invalid).</li>
 * <li>Each of the three filters, on list: L1 an id; L2 null (all valid).</li>
 * <li>Task id, on update: U1 existing (valid); U2 unknown (invalid).</li>
 * <li>Request, on update: U3 passes the checks of create (valid); U4 fails
 *     one of them (invalid).</li>
 * <li>Task id, on delete: D1 existing (valid); D2 unknown (invalid).</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TaskService")
class TaskServiceTest {

    @Mock
    private TaskRepository taskRepository;
    @Mock
    private WorkPlanRepository workPlanRepository;
    @Mock
    private CourseworkRepository courseworkRepository;
    @Mock
    private EnrollmentRepository enrollmentRepository;
    @InjectMocks
    private TaskService taskService;

    private Course course;
    private Enrollment enrollment;
    private WorkPlan workPlan;
    private Coursework coursework;
    private Task task;
    private final TaskRequest request = new TaskRequest(10L, 20L, 30L,
            "Read chapter 3", LocalDate.of(2026, 10, 15), new BigDecimal("2.5"));

    @BeforeEach
    void setUp() {
        course = new Course();
        course.setId(1L);
        enrollment = new Enrollment();
        enrollment.setId(30L);
        enrollment.setCourse(course);
        workPlan = new WorkPlan();
        workPlan.setId(10L);
        workPlan.setEnrollment(enrollment);
        workPlan.setRangeStart(LocalDate.of(2026, 10, 1));
        workPlan.setRangeEnd(LocalDate.of(2026, 12, 15));
        coursework = new Coursework();
        coursework.setId(20L);
        coursework.setCourse(course);
        task = new Task();
        task.setId(1L);
        task.setWorkPlan(workPlan);
        task.setCoursework(coursework);
        task.setEnrollment(enrollment);
        task.setTitle(request.title());
        task.setTargetDate(request.targetDate());
        task.setEstimatedWorkHours(request.estimatedWorkHours());
    }

    private void stubReferences() {
        when(workPlanRepository.findById(10L)).thenReturn(Optional.of(workPlan));
        when(courseworkRepository.findById(20L)).thenReturn(Optional.of(coursework));
        when(enrollmentRepository.findById(30L)).thenReturn(Optional.of(enrollment));
    }

    @Test
    @DisplayName("C1 C3 C5 C7 C9 C11: create stores every field and returns the task")
    void createPersistsFieldsAndMapsResponse() {
        stubReferences();
        when(taskRepository.save(any(Task.class))).thenAnswer(invocation -> {
            Task saved = invocation.getArgument(0);
            assertEquals(workPlan, saved.getWorkPlan());
            assertEquals(coursework, saved.getCoursework());
            assertEquals(enrollment, saved.getEnrollment());
            assertEquals(request.title(), saved.getTitle());
            assertEquals(request.targetDate(), saved.getTargetDate());
            assertEquals(request.estimatedWorkHours(), saved.getEstimatedWorkHours());
            saved.setId(1L);
            return saved;
        });

        assertEquals(TaskResponse.from(task), taskService.create(request));
    }

    @Test
    @DisplayName("C2: create with an unknown work plan is rejected")
    void createRejectsMissingWorkPlan() {
        when(workPlanRepository.findById(10L)).thenReturn(Optional.empty());

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> taskService.create(request));

        assertEquals("Work plan not found", exception.getMessage());
        verify(taskRepository, never()).save(any());
    }

    @Test
    @DisplayName("C1 C4: create with unknown coursework is rejected")
    void createRejectsMissingCoursework() {
        when(workPlanRepository.findById(10L)).thenReturn(Optional.of(workPlan));
        when(courseworkRepository.findById(20L)).thenReturn(Optional.empty());

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> taskService.create(request));

        assertEquals("Coursework not found", exception.getMessage());
        verify(taskRepository, never()).save(any());
    }

    @Test
    @DisplayName("C1 C3 C6: create with an unknown enrollment is rejected")
    void createRejectsMissingEnrollment() {
        when(workPlanRepository.findById(10L)).thenReturn(Optional.of(workPlan));
        when(courseworkRepository.findById(20L)).thenReturn(Optional.of(coursework));
        when(enrollmentRepository.findById(30L)).thenReturn(Optional.empty());

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> taskService.create(request));

        assertEquals("Enrollment not found", exception.getMessage());
        verify(taskRepository, never()).save(any());
    }

    @Test
    @DisplayName("C8: create with an enrollment other than the work plan's is rejected")
    void createRejectsEnrollmentThatDoesNotOwnWorkPlan() {
        Enrollment otherEnrollment = new Enrollment();
        otherEnrollment.setId(99L);
        otherEnrollment.setCourse(course);
        workPlan.setEnrollment(otherEnrollment);
        stubReferences();

        ConflictException exception = assertThrows(ConflictException.class,
                () -> taskService.create(request));

        assertEquals("Task enrollment must match the work plan's enrollment",
                exception.getMessage());
        verify(taskRepository, never()).save(any());
    }

    @Test
    @DisplayName("C7 C10: create with coursework from another course is rejected")
    void createRejectsCourseworkFromAnotherCourse() {
        Course otherCourse = new Course();
        otherCourse.setId(2L);
        coursework.setCourse(otherCourse);
        stubReferences();

        ConflictException exception = assertThrows(ConflictException.class,
                () -> taskService.create(request));

        assertEquals("Coursework must belong to the enrollment's course", exception.getMessage());
        verify(taskRepository, never()).save(any());
    }

    @Test
    @DisplayName("C14: create with a target date the day before the range is rejected")
    void createRejectsTargetDateBeforeRange() {
        stubReferences();
        TaskRequest early = new TaskRequest(10L, 20L, 30L, "Early",
                LocalDate.of(2026, 9, 30), BigDecimal.ONE);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> taskService.create(early));

        assertEquals("targetDate must fall within the work plan's range", exception.getMessage());
        verify(taskRepository, never()).save(any());
    }

    @Test
    @DisplayName("C15: create with a target date the day after the range is rejected")
    void createRejectsTargetDateAfterRange() {
        stubReferences();
        TaskRequest late = new TaskRequest(10L, 20L, 30L, "Late",
                LocalDate.of(2026, 12, 16), BigDecimal.ONE);

        assertThrows(ConflictException.class, () -> taskService.create(late));
        verify(taskRepository, never()).save(any());
    }

    @Test
    @DisplayName("C12 C13: create accepts the first and the last day of the range")
    void createAcceptsTargetDateOnRangeBoundaries() {
        stubReferences();
        when(taskRepository.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));

        taskService.create(new TaskRequest(10L, 20L, 30L, "Start",
                workPlan.getRangeStart(), BigDecimal.ONE));
        taskService.create(new TaskRequest(10L, 20L, 30L, "End",
                workPlan.getRangeEnd(), BigDecimal.ONE));

        verify(taskRepository, org.mockito.Mockito.times(2)).save(any());
    }

    @Test
    @DisplayName("G1: get returns the stored task")
    void getReturnsMappedTask() {
        when(taskRepository.findById(1L)).thenReturn(Optional.of(task));

        assertEquals(TaskResponse.from(task), taskService.get(1L));
    }

    @Test
    @DisplayName("G2: get of an unknown task is rejected")
    void getRejectsMissingTask() {
        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> taskService.get(99L));
        assertEquals("Task not found", exception.getMessage());
    }

    @Test
    @DisplayName("L1 L2: list passes two ids and a null filter to the repository")
    void listDelegatesFiltersToRepository() {
        when(taskRepository.search(30L, null, 20L)).thenReturn(List.of(task));

        assertEquals(List.of(TaskResponse.from(task)), taskService.list(30L, null, 20L));
    }

    @Test
    @DisplayName("U1 U3: update replaces the fields and keeps the id")
    void updateReplacesFieldsAndPreservesId() {
        when(taskRepository.findById(1L)).thenReturn(Optional.of(task));
        stubReferences();
        when(taskRepository.save(task)).thenReturn(task);
        TaskRequest replacement = new TaskRequest(10L, 20L, 30L, "Rewritten",
                LocalDate.of(2026, 11, 1), BigDecimal.TEN);

        TaskResponse response = taskService.update(1L, replacement);

        assertEquals(new TaskResponse(1L, 10L, 20L, 30L, "Rewritten",
                LocalDate.of(2026, 11, 1), BigDecimal.TEN), response);
    }

    @Test
    @DisplayName("U2: update of an unknown task is rejected")
    void updateRejectsMissingTaskWithoutResolvingReferences() {
        assertThrows(NotFoundException.class, () -> taskService.update(99L, request));
        verify(workPlanRepository, never()).findById(any());
        verify(taskRepository, never()).save(any());
    }

    @Test
    @DisplayName("U1 U4: update with a target date after the range is rejected")
    void updateLeavesTaskUnchangedWhenRuleFails() {
        when(taskRepository.findById(1L)).thenReturn(Optional.of(task));
        stubReferences();
        TaskResponse original = TaskResponse.from(task);
        TaskRequest outOfRange = new TaskRequest(10L, 20L, 30L, "Late",
                LocalDate.of(2027, 1, 1), BigDecimal.ONE);

        assertThrows(ConflictException.class, () -> taskService.update(1L, outOfRange));

        assertEquals(original, TaskResponse.from(task));
        verify(taskRepository, never()).save(any());
    }

    @Test
    @DisplayName("D1: delete removes the task")
    void deleteRemovesExistingTask() {
        when(taskRepository.existsById(1L)).thenReturn(true);

        taskService.delete(1L);

        verify(taskRepository).deleteById(1L);
    }

    @Test
    @DisplayName("D2: delete of an unknown task is rejected")
    void deleteRejectsMissingTask() {
        when(taskRepository.existsById(99L)).thenReturn(false);

        assertThrows(NotFoundException.class, () -> taskService.delete(99L));
        verify(taskRepository, never()).deleteById(any());
    }
}
