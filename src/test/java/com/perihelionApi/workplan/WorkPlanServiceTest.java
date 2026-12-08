/*
    AI usage: Work plan tests: Grok 4.7, ~238K tokens
    AI usage: Static analysis regression tests: Fable 5.2,
    token count unavailable
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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

import com.perihelionApi.common.ConflictException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.enrollment.Enrollment;
import com.perihelionApi.enrollment.EnrollmentRepository;
import com.perihelionApi.task.TaskRepository;

/**
 * Unit tests for {@link WorkPlanService}; together they are its class test.
 * The repositories are Mockito mocks.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Enrollment id, on create: C1 stored (valid); C2 unknown (invalid).</li>
 * <li>Work plan id, on get: G1 stored (valid); G2 unknown (invalid).</li>
 * <li>enrollmentId, on list: L1 null; L2 an enrollment id (all valid).</li>
 * <li>Matching work plans, on list: M1 some; M2 none (all valid).</li>
 * <li>Work plan id, on update: U1 stored (valid); U2 unknown (invalid).</li>
 * <li>Enrollment id, on update: E1 the plan's current enrollment (valid);
 *     E2 another enrollment, plan without tasks (valid); E3 another
 *     enrollment, plan with tasks (invalid); E4 unknown (invalid).</li>
 * <li>New range against the task dates, on update: R1 no task outside it
 *     (valid); R2 a task before the new start; R3 a task after the new end
 *     (both invalid).</li>
 * <li>Work plan id, on delete: D1 stored (valid); D2 unknown (invalid).</li>
 * <li>Tasks of the plan, on delete: T1 none (valid); T2 some (invalid).</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class WorkPlanServiceTest {

    private static final Instant CREATED = Instant.parse("2026-09-01T12:00:00Z");

    private static final String RANGE_EXCLUDES_TASK =
            "Work plan range must include its tasks' target dates";

    @Mock
    private WorkPlanRepository workPlanRepository;
    @Mock
    private EnrollmentRepository enrollmentRepository;
    @Mock
    private TaskRepository taskRepository;
    @InjectMocks
    private WorkPlanService workPlanService;

    private Enrollment enrollment;
    private WorkPlan workPlan;
    private final WorkPlanRequest request = new WorkPlanRequest(2L,
            LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 15),
            new BigDecimal("3.5"));

    @BeforeEach
    void setUp() {
        enrollment = new Enrollment();
        enrollment.setId(2L);
        workPlan = new WorkPlan();
        workPlan.setId(1L);
        workPlan.setEnrollment(enrollment);
        workPlan.setRangeStart(request.rangeStart());
        workPlan.setRangeEnd(request.rangeEnd());
        workPlan.setAvailableHoursPerDay(request.availableHoursPerDay());
        workPlan.setCreatedAt(CREATED);
    }

    @Test
    @DisplayName("C1: create saves the request's fields and sets createdAt")
    void createPersistsFieldsAndStampsCreatedAt() {
        when(enrollmentRepository.findById(2L)).thenReturn(Optional.of(enrollment));
        when(workPlanRepository.save(any(WorkPlan.class))).thenAnswer(invocation -> {
            WorkPlan saved = invocation.getArgument(0);
            assertEquals(enrollment, saved.getEnrollment());
            assertEquals(request.rangeStart(), saved.getRangeStart());
            assertEquals(request.rangeEnd(), saved.getRangeEnd());
            assertEquals(request.availableHoursPerDay(), saved.getAvailableHoursPerDay());
            assertNotNull(saved.getCreatedAt());
            saved.setId(1L);
            return saved;
        });

        WorkPlanResponse response = workPlanService.create(request);

        assertEquals(1L, response.id());
        assertEquals(2L, response.enrollmentId());
        assertNotNull(response.createdAt());
    }

    @Test
    @DisplayName("C2: create for an unknown enrollment is refused")
    void createRejectsMissingEnrollmentWithoutSaving() {
        when(enrollmentRepository.findById(2L)).thenReturn(Optional.empty());

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> workPlanService.create(request));

        assertEquals("Enrollment not found", exception.getMessage());
        verify(workPlanRepository, never()).save(any());
    }

    @Test
    @DisplayName("G1: get returns the stored work plan")
    void getReturnsMappedWorkPlan() {
        when(workPlanRepository.findById(1L)).thenReturn(Optional.of(workPlan));

        assertEquals(WorkPlanResponse.from(workPlan), workPlanService.get(1L));
    }

    @Test
    @DisplayName("G2: get for an unknown work plan is refused")
    void getRejectsMissingWorkPlan() {
        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> workPlanService.get(99L));
        assertEquals("Work plan not found", exception.getMessage());
    }

    @Test
    @DisplayName("L1 M1: list without a filter returns every work plan")
    void listWithoutFilterUsesAllWorkPlans() {
        when(workPlanRepository.findAllByOrderByRangeStartAscIdAsc())
                .thenReturn(List.of(workPlan));

        assertEquals(List.of(WorkPlanResponse.from(workPlan)), workPlanService.list(null));
    }

    @Test
    @DisplayName("L2 M1: list with an enrollment id returns its work plans")
    void listFiltersByEnrollment() {
        when(workPlanRepository.findByEnrollmentIdOrderByRangeStartAscIdAsc(2L))
                .thenReturn(List.of(workPlan));

        assertEquals(List.of(WorkPlanResponse.from(workPlan)), workPlanService.list(2L));
        verify(workPlanRepository, never()).findAllByOrderByRangeStartAscIdAsc();
    }

    @Test
    @DisplayName("L2 M2: list for an enrollment without work plans is empty")
    void listReturnsEmptyListWhenNoWorkPlanMatches() {
        when(workPlanRepository.findByEnrollmentIdOrderByRangeStartAscIdAsc(7L))
                .thenReturn(List.of());

        assertEquals(List.of(), workPlanService.list(7L));
    }

    @Test
    @DisplayName("U1 E2 R1: a plan without tasks moves to another enrollment")
    void updateReplacesFieldsAndPreservesCreatedAt() {
        Enrollment other = new Enrollment();
        other.setId(5L);
        WorkPlanRequest replacement = new WorkPlanRequest(5L,
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), BigDecimal.ONE);
        when(workPlanRepository.findById(1L)).thenReturn(Optional.of(workPlan));
        when(enrollmentRepository.findById(5L)).thenReturn(Optional.of(other));
        when(workPlanRepository.save(workPlan)).thenReturn(workPlan);

        WorkPlanResponse response = workPlanService.update(1L, replacement);

        assertEquals(new WorkPlanResponse(1L, 5L, replacement.rangeStart(),
                replacement.rangeEnd(), BigDecimal.ONE, CREATED), response);
    }

    // Static analysis finding AI-1: update moved a plan to another
    // enrollment, or shrank its range, even when that left its tasks
    // breaking the task rules.
    @Test
    @DisplayName("U1 E3: a plan with tasks cannot change its enrollment")
    void updateRejectsEnrollmentChangeWhileTasksExist() {
        Enrollment other = new Enrollment();
        other.setId(5L);
        when(workPlanRepository.findById(1L)).thenReturn(Optional.of(workPlan));
        when(enrollmentRepository.findById(5L)).thenReturn(Optional.of(other));
        when(taskRepository.existsByWorkPlanId(1L)).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> workPlanService.update(1L, new WorkPlanRequest(5L,
                        request.rangeStart(), request.rangeEnd(), BigDecimal.ONE)));

        assertEquals("Work plan enrollment cannot change while tasks exist",
                exception.getMessage());
        assertEquals(enrollment, workPlan.getEnrollment());
        verify(workPlanRepository, never()).save(any());
    }

    @Test
    @DisplayName("U1 E1 R2: a range that starts after a task is refused")
    void updateRejectsRangeStartingAfterATask() {
        stubSameEnrollmentUpdate();
        when(taskRepository.existsByWorkPlanIdAndTargetDateBefore(1L,
                LocalDate.of(2026, 11, 1))).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> workPlanService.update(1L, new WorkPlanRequest(2L,
                        LocalDate.of(2026, 11, 1), request.rangeEnd(), BigDecimal.ONE)));

        assertEquals(RANGE_EXCLUDES_TASK, exception.getMessage());
        verify(workPlanRepository, never()).save(any());
    }

    @Test
    @DisplayName("U1 E1 R3: a range that ends before a task is refused")
    void updateRejectsRangeEndingBeforeATask() {
        stubSameEnrollmentUpdate();
        when(taskRepository.existsByWorkPlanIdAndTargetDateBefore(1L,
                request.rangeStart())).thenReturn(false);
        when(taskRepository.existsByWorkPlanIdAndTargetDateAfter(1L,
                LocalDate.of(2026, 10, 15))).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> workPlanService.update(1L, new WorkPlanRequest(2L,
                        request.rangeStart(), LocalDate.of(2026, 10, 15), BigDecimal.ONE)));

        assertEquals(RANGE_EXCLUDES_TASK, exception.getMessage());
        assertEquals(request.rangeEnd(), workPlan.getRangeEnd());
        verify(workPlanRepository, never()).save(any());
    }

    @Test
    @DisplayName("U1 E1 R1: a range with no task outside it is saved")
    void updateChangesRangeThatStillHoldsEveryTask() {
        stubSameEnrollmentUpdate();
        when(workPlanRepository.save(workPlan)).thenReturn(workPlan);

        WorkPlanResponse response = workPlanService.update(1L,
                new WorkPlanRequest(2L, LocalDate.of(2026, 10, 15),
                        LocalDate.of(2026, 12, 1), BigDecimal.ONE));

        assertEquals(LocalDate.of(2026, 10, 15), response.rangeStart());
        assertEquals(LocalDate.of(2026, 12, 1), response.rangeEnd());
        verify(taskRepository, never()).existsByWorkPlanId(any());
    }

    private void stubSameEnrollmentUpdate() {
        when(workPlanRepository.findById(1L)).thenReturn(Optional.of(workPlan));
        when(enrollmentRepository.findById(2L)).thenReturn(Optional.of(enrollment));
    }

    @Test
    @DisplayName("U2: update of an unknown work plan is refused")
    void updateRejectsMissingWorkPlanWithoutTouchingEnrollment() {
        assertThrows(NotFoundException.class, () -> workPlanService.update(99L, request));
        verify(enrollmentRepository, never()).findById(any());
        verify(workPlanRepository, never()).save(any());
    }

    @Test
    @DisplayName("U1 E4: update that names an unknown enrollment is refused")
    void updateRejectsMissingEnrollmentWithoutSaving() {
        when(workPlanRepository.findById(1L)).thenReturn(Optional.of(workPlan));
        when(enrollmentRepository.findById(5L)).thenReturn(Optional.empty());

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> workPlanService.update(1L, new WorkPlanRequest(5L,
                        request.rangeStart(), request.rangeEnd(),
                        BigDecimal.ONE)));

        assertEquals("Enrollment not found", exception.getMessage());
        assertEquals(enrollment, workPlan.getEnrollment());
        verify(workPlanRepository, never()).save(any());
    }

    @Test
    @DisplayName("D1 T1: delete removes a work plan that has no tasks")
    void deleteRemovesWorkPlanWithoutTasks() {
        when(workPlanRepository.existsById(1L)).thenReturn(true);
        when(taskRepository.existsByWorkPlanId(1L)).thenReturn(false);

        workPlanService.delete(1L);

        verify(workPlanRepository).deleteById(1L);
    }

    @Test
    @DisplayName("D1 T2: delete of a work plan that has tasks is refused")
    void deleteRejectsWorkPlanWithTasks() {
        when(workPlanRepository.existsById(1L)).thenReturn(true);
        when(taskRepository.existsByWorkPlanId(1L)).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> workPlanService.delete(1L));

        assertEquals("Work plan cannot be deleted while tasks exist", exception.getMessage());
        verify(workPlanRepository, never()).deleteById(any());
    }

    @Test
    @DisplayName("D2: delete of an unknown work plan is refused")
    void deleteRejectsMissingWorkPlan() {
        when(workPlanRepository.existsById(99L)).thenReturn(false);

        assertThrows(NotFoundException.class, () -> workPlanService.delete(99L));
        verify(taskRepository, never()).existsByWorkPlanId(any());
        verify(workPlanRepository, never()).deleteById(any());
    }
}
