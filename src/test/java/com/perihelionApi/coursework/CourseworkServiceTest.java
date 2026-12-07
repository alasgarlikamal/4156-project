/*
    AI usage: Coursework tests: Grok 4.7, ~238K tokens
    AI usage: Static analysis regression tests: Fable 5.2,
    token count unavailable
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.coursework;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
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
import com.perihelionApi.course.Course;
import com.perihelionApi.course.CourseRepository;
import com.perihelionApi.submission.SubmissionRepository;
import com.perihelionApi.task.TaskRepository;

/**
 * Unit tests for {@link CourseworkService}; together they are its class
 * test. The repositories are Mockito mocks.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Course id, on create: C1 stored (valid); C2 unknown (invalid).</li>
 * <li>Id, on get: G1 stored (valid); G2 unknown (invalid).</li>
 * <li>Course filter, on list: F1 a course id; F2 null (all valid).</li>
 * <li>Kind filter, on list: K1 a kind; K2 null (all valid).</li>
 * <li>Matching coursework, on list: M1 some; M2 none (all valid).</li>
 * <li>Id, on update: U1 stored (valid); U2 unknown (invalid).</li>
 * <li>Course id, on update: V1 the current course; V2 another stored
 *     course (both valid); V3 unknown (invalid).</li>
 * <li>Records that refer to coursework whose course changes: P1 none
 *     (valid); P2 a submission; P3 a task (both invalid).</li>
 * <li>Id, on delete: D1 stored (valid); D2 unknown (invalid).</li>
 * <li>Records that refer to deleted coursework: R1 none (valid); R2 a
 *     submission; R3 a task (both invalid).</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class CourseworkServiceTest {

    private static final Instant DEADLINE = Instant.parse("2026-11-01T23:59:00Z");

    private static final String COURSE_LOCKED =
            "Coursework course cannot change while submissions or tasks exist";

    @Mock
    private CourseworkRepository courseworkRepository;
    @Mock
    private CourseRepository courseRepository;
    @Mock
    private SubmissionRepository submissionRepository;
    @Mock
    private TaskRepository taskRepository;
    @InjectMocks
    private CourseworkService courseworkService;

    private Course course;
    private Coursework coursework;
    private final CourseworkRequest request = new CourseworkRequest(2L,
            CourseworkKind.ASSIGNMENT, "Project proposal", DEADLINE, new BigDecimal("4.5"));

    @BeforeEach
    void setUp() {
        course = new Course();
        course.setId(2L);
        coursework = new Coursework();
        coursework.setId(1L);
        coursework.setCourse(course);
        coursework.setKind(request.kind());
        coursework.setTitle(request.title());
        coursework.setDeadline(request.deadline());
        coursework.setEstimatedEffortHours(request.estimatedEffortHours());
    }

    @Test
    @DisplayName("C1: create saves every field and returns the saved coursework")
    void createPersistsFieldsAndMapsResponse() {
        when(courseRepository.findById(2L)).thenReturn(Optional.of(course));
        when(courseworkRepository.save(any(Coursework.class))).thenAnswer(invocation -> {
            Coursework saved = invocation.getArgument(0);
            assertEquals(course, saved.getCourse());
            assertEquals(CourseworkKind.ASSIGNMENT, saved.getKind());
            assertEquals(request.title(), saved.getTitle());
            assertEquals(DEADLINE, saved.getDeadline());
            assertEquals(request.estimatedEffortHours(), saved.getEstimatedEffortHours());
            saved.setId(1L);
            return saved;
        });

        assertEquals(CourseworkResponse.from(coursework), courseworkService.create(request));
    }

    @Test
    @DisplayName("C2: create with an unknown course is refused and nothing is saved")
    void createRejectsMissingCourseWithoutSaving() {
        assertThrows(NotFoundException.class, () -> courseworkService.create(request));
        verify(courseworkRepository, never()).save(any());
    }

    @Test
    @DisplayName("G1: get returns the stored coursework")
    void getReturnsMappedCoursework() {
        when(courseworkRepository.findById(1L)).thenReturn(Optional.of(coursework));
        assertEquals(CourseworkResponse.from(coursework), courseworkService.get(1L));
    }

    @Test
    @DisplayName("G2: get with an unknown id is refused with 'Coursework not found'")
    void getRejectsMissingCoursework() {
        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> courseworkService.get(99L));
        assertEquals("Coursework not found", exception.getMessage());
    }

    @Test
    @DisplayName("F1 K1 M1: list passes both filters to the repository and returns its rows")
    void listDelegatesFiltersToRepository() {
        when(courseworkRepository.search(2L, CourseworkKind.EXAM)).thenReturn(List.of(coursework));
        assertEquals(List.of(CourseworkResponse.from(coursework)),
                courseworkService.list(2L, CourseworkKind.EXAM));
    }

    @Test
    @DisplayName("F2 K2 M2: list without filters returns an empty list when nothing is stored")
    void listWithoutFiltersReturnsEmptyListWhenNothingIsStored() {
        when(courseworkRepository.search(null, null)).thenReturn(List.of());
        assertEquals(List.of(), courseworkService.list(null, null));
    }

    @Test
    @DisplayName("U1 V2 P1: update replaces every field, including the course, and keeps the id")
    void updateReplacesAllFieldsAndPreservesId() {
        Course replacementCourse = new Course();
        replacementCourse.setId(3L);
        CourseworkRequest replacement = new CourseworkRequest(3L, CourseworkKind.EXAM,
                "Final", DEADLINE.plusSeconds(86400), BigDecimal.TEN);
        when(courseworkRepository.findById(1L)).thenReturn(Optional.of(coursework));
        when(courseRepository.findById(3L)).thenReturn(Optional.of(replacementCourse));
        when(courseworkRepository.save(coursework)).thenReturn(coursework);

        assertEquals(new CourseworkResponse(1L, 3L, CourseworkKind.EXAM, "Final",
                replacement.deadline(), BigDecimal.TEN),
                courseworkService.update(1L, replacement));
    }

    // Static analysis finding AI-1: update moved coursework to another
    // course even when submissions and tasks from the old course referred
    // to it.
    @Test
    @DisplayName("U1 V2 P2: update to another course is refused while a submission exists")
    void updateRejectsCourseChangeWhileSubmissionsExist() {
        stubMoveToCourse(3L);
        when(submissionRepository.existsByCourseworkId(1L)).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> courseworkService.update(1L, moveToCourse(3L)));

        assertEquals(COURSE_LOCKED, exception.getMessage());
        assertEquals(course, coursework.getCourse());
        verify(courseworkRepository, never()).save(any());
    }

    @Test
    @DisplayName("U1 V2 P3: update to another course is refused while a task exists")
    void updateRejectsCourseChangeWhileTasksExist() {
        stubMoveToCourse(3L);
        when(submissionRepository.existsByCourseworkId(1L)).thenReturn(false);
        when(taskRepository.existsByCourseworkId(1L)).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> courseworkService.update(1L, moveToCourse(3L)));

        assertEquals(COURSE_LOCKED, exception.getMessage());
        verify(courseworkRepository, never()).save(any());
    }

    @Test
    @DisplayName("U1 V1: update in the same course does not look up submissions or tasks")
    void updateEditsCourseworkWithDependentsWhenCourseIsKept() {
        when(courseworkRepository.findById(1L)).thenReturn(Optional.of(coursework));
        when(courseRepository.findById(2L)).thenReturn(Optional.of(course));
        when(courseworkRepository.save(coursework)).thenReturn(coursework);
        CourseworkRequest retitled = new CourseworkRequest(2L,
                CourseworkKind.ASSIGNMENT, "Renamed", DEADLINE, BigDecimal.ONE);

        assertEquals("Renamed", courseworkService.update(1L, retitled).title());
        verify(submissionRepository, never()).existsByCourseworkId(any());
        verify(taskRepository, never()).existsByCourseworkId(any());
    }

    private void stubMoveToCourse(final Long courseId) {
        Course other = new Course();
        other.setId(courseId);
        when(courseworkRepository.findById(1L)).thenReturn(Optional.of(coursework));
        when(courseRepository.findById(courseId)).thenReturn(Optional.of(other));
    }

    private static CourseworkRequest moveToCourse(final Long courseId) {
        return new CourseworkRequest(courseId, CourseworkKind.ASSIGNMENT,
                "Project proposal", DEADLINE, new BigDecimal("4.5"));
    }

    @Test
    @DisplayName("U2: update of unknown coursework is refused and nothing is saved")
    void updateRejectsMissingCourseworkWithoutSaving() {
        assertThrows(NotFoundException.class, () -> courseworkService.update(99L, request));
        verify(courseRepository, never()).findById(any());
        verify(courseworkRepository, never()).save(any());
    }

    @Test
    @DisplayName("U1 V3: update with an unknown course is refused and nothing is saved")
    void updateRejectsMissingCourseWithoutSaving() {
        when(courseworkRepository.findById(1L)).thenReturn(Optional.of(coursework));

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> courseworkService.update(1L, moveToCourse(99L)));

        assertEquals("Course not found", exception.getMessage());
        assertEquals(course, coursework.getCourse());
        verify(courseworkRepository, never()).save(any());
    }

    @Test
    @DisplayName("D1 R1: delete removes coursework that nothing refers to")
    void deleteRemovesCourseworkWithoutDependents() {
        when(courseworkRepository.existsById(1L)).thenReturn(true);
        when(submissionRepository.existsByCourseworkId(1L)).thenReturn(false);
        when(taskRepository.existsByCourseworkId(1L)).thenReturn(false);

        courseworkService.delete(1L);

        verify(courseworkRepository).deleteById(1L);
    }

    @Test
    @DisplayName("D1 R2: delete is refused while a submission exists")
    void deleteRejectsCourseworkWithSubmissions() {
        when(courseworkRepository.existsById(1L)).thenReturn(true);
        when(submissionRepository.existsByCourseworkId(1L)).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> courseworkService.delete(1L));

        assertEquals("Coursework cannot be deleted while submissions exist", exception.getMessage());
        verify(courseworkRepository, never()).deleteById(any());
    }

    @Test
    @DisplayName("D1 R3: delete is refused while a task exists")
    void deleteRejectsCourseworkWithTasks() {
        when(courseworkRepository.existsById(1L)).thenReturn(true);
        when(submissionRepository.existsByCourseworkId(1L)).thenReturn(false);
        when(taskRepository.existsByCourseworkId(1L)).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> courseworkService.delete(1L));

        assertEquals("Coursework cannot be deleted while tasks exist", exception.getMessage());
        verify(courseworkRepository, never()).deleteById(any());
    }

    @Test
    @DisplayName("D2: delete of unknown coursework is refused")
    void deleteRejectsMissingCoursework() {
        assertThrows(NotFoundException.class, () -> courseworkService.delete(99L));
        verify(courseworkRepository, never()).deleteById(any());
    }
}
