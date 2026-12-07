/*
	AI usage: Course and Enrollment Tests: Grok 4.7, ~111K tokens
	AI usage: Static analysis regression tests: Fable 5.2,
	token count unavailable
	AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.enrollment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.perihelionApi.common.ConflictException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.course.Course;
import com.perihelionApi.course.CourseRepository;
import com.perihelionApi.submission.SubmissionRepository;
import com.perihelionApi.task.TaskRepository;
import com.perihelionApi.workplan.WorkPlanRepository;

/**
 * Unit tests for {@link EnrollmentService}; together they are its class
 * test. The repositories are Mockito mocks.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Course id, on create: C1 stored (valid); C2 unknown (invalid).</li>
 * <li>Course and learner pair, on create: C3 not enrolled yet (valid); C4
 *     already enrolled (invalid).</li>
 * <li>Id, on get: G1 stored (valid); G2 unknown (invalid).</li>
 * <li>Filters, on list: L1 none; L2 courseId only; L3 learnerRef only; L4
 *     both (all valid).</li>
 * <li>Id, on update: U1 stored (valid).</li>
 * <li>Course id, on update: U2 stored (valid).</li>
 * <li>Course and learner pair, on update: U3 held by no other enrollment
 *     (valid); U4 held by another enrollment (invalid).</li>
 * <li>Course change, on update: U5 course kept (valid); U6 changed, with no
 *     submissions or tasks (valid); U7 changed, with submissions (invalid);
 *     U8 changed, with tasks (invalid).</li>
 * <li>Id, on delete: D1 stored (valid).</li>
 * <li>Records that depend on a deleted enrollment: D2 none (valid); D3 a
 *     submission; D4 a work plan; D5 a task (all invalid).</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class EnrollmentServiceTest {

	private static final UUID LEARNER = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");

	private static final String COURSE_LOCKED = "Enrollment course cannot change while submissions or tasks exist";

	@Mock
	private EnrollmentRepository enrollmentRepository;

	@Mock
	private CourseRepository courseRepository;

	@Mock
	private SubmissionRepository submissionRepository;

	@Mock
	private WorkPlanRepository workPlanRepository;

	@Mock
	private TaskRepository taskRepository;

	@InjectMocks
	private EnrollmentService enrollmentService;

	@Test
	@DisplayName("C2: create rejects an unknown course and saves nothing")
	void createRejectsMissingCourse() {
		when(courseRepository.findById(9L)).thenReturn(Optional.empty());

		assertThrows(NotFoundException.class, () -> enrollmentService.create(new EnrollmentRequest(9L, LEARNER)));
		verify(enrollmentRepository, never()).save(any());
	}

	@Test
	@DisplayName("C1 C4: create refuses a learner already enrolled in the course")
	void createRejectsDuplicateCourseAndLearner() {
		Course course = course(1L);
		when(courseRepository.findById(1L)).thenReturn(Optional.of(course));
		when(enrollmentRepository.existsByCourseIdAndLearnerRef(1L, LEARNER.toString())).thenReturn(true);

		ConflictException exception = assertThrows(ConflictException.class,
				() -> enrollmentService.create(new EnrollmentRequest(1L, LEARNER)));

		assertEquals("An enrollment already exists for this course and learner", exception.getMessage());
		verify(enrollmentRepository, never()).save(any());
	}

	@Test
	@DisplayName("C1 C3: create saves the enrollment and returns it")
	void createSavesEnrollmentForExistingCourse() {
		Course course = course(4L);
		when(courseRepository.findById(4L)).thenReturn(Optional.of(course));
		when(enrollmentRepository.existsByCourseIdAndLearnerRef(4L, LEARNER.toString())).thenReturn(false);
		when(enrollmentRepository.save(any(Enrollment.class))).thenAnswer(invocation -> {
			Enrollment enrollment = invocation.getArgument(0);
			enrollment.setId(8L);
			return enrollment;
		});

		EnrollmentResponse response = enrollmentService.create(new EnrollmentRequest(4L, LEARNER));

		assertEquals(8L, response.id());
		assertEquals(4L, response.courseId());
		assertEquals(LEARNER, response.learnerRef());
		ArgumentCaptor<Enrollment> captor = ArgumentCaptor.forClass(Enrollment.class);
		verify(enrollmentRepository).save(captor.capture());
		assertEquals(course, captor.getValue().getCourse());
		assertEquals(LEARNER.toString(), captor.getValue().getLearnerRef());
	}

	@Test
	@DisplayName("G1: get returns the stored enrollment")
	void getReturnsExistingEnrollment() {
		Enrollment enrollment = new Enrollment();
		enrollment.setId(8L);
		enrollment.setCourse(course(4L));
		enrollment.setLearnerRef(LEARNER.toString());
		when(enrollmentRepository.findById(8L)).thenReturn(Optional.of(enrollment));

		EnrollmentResponse response = enrollmentService.get(8L);

		assertEquals(8L, response.id());
		assertEquals(4L, response.courseId());
		assertEquals(LEARNER, response.learnerRef());
	}

	@Test
	@DisplayName("G2: get rejects an id with no enrollment")
	void getRejectsMissingEnrollment() {
		when(enrollmentRepository.findById(9L)).thenReturn(Optional.empty());

		NotFoundException exception = assertThrows(NotFoundException.class, () -> enrollmentService.get(9L));

		assertEquals("Enrollment not found", exception.getMessage());
	}

	@Test
	@DisplayName("L1 L2 L3 L4: list runs the repository query for the filters given")
	void listRunsTheQueryForTheFiltersGiven() {
		enrollmentService.list(null, null);
		enrollmentService.list(4L, null);
		enrollmentService.list(null, LEARNER);
		enrollmentService.list(4L, LEARNER);

		verify(enrollmentRepository).findAllByOrderByIdAsc();
		verify(enrollmentRepository).findByCourseIdOrderByIdAsc(4L);
		verify(enrollmentRepository).findByLearnerRefOrderByIdAsc(LEARNER.toString());
		verify(enrollmentRepository).findByCourseIdAndLearnerRefOrderByIdAsc(4L, LEARNER.toString());
	}

	@Test
	@DisplayName("D1 D3: delete refuses an enrollment that has submissions")
	void deleteRejectsEnrollmentWithSubmissions() {
		when(enrollmentRepository.existsById(8L)).thenReturn(true);
		when(submissionRepository.existsByEnrollmentId(8L)).thenReturn(true);

		ConflictException exception = assertThrows(ConflictException.class, () -> enrollmentService.delete(8L));

		assertEquals("Enrollment cannot be deleted while submissions exist", exception.getMessage());
		verify(enrollmentRepository, never()).deleteById(any());
	}

	@Test
	@DisplayName("D1 D4: delete refuses an enrollment that has work plans")
	void deleteRejectsEnrollmentWithWorkPlans() {
		when(enrollmentRepository.existsById(8L)).thenReturn(true);
		when(submissionRepository.existsByEnrollmentId(8L)).thenReturn(false);
		when(workPlanRepository.existsByEnrollmentId(8L)).thenReturn(true);

		ConflictException exception = assertThrows(ConflictException.class, () -> enrollmentService.delete(8L));

		assertEquals("Enrollment cannot be deleted while work plans exist", exception.getMessage());
		verify(enrollmentRepository, never()).deleteById(any());
	}

	// A task always sits in a work plan of its own enrollment, so this
	// only guards records written before work plan updates were checked.
	@Test
	@DisplayName("D1 D5: delete refuses an enrollment that has tasks")
	void deleteRejectsEnrollmentWithTasks() {
		when(enrollmentRepository.existsById(8L)).thenReturn(true);
		when(submissionRepository.existsByEnrollmentId(8L)).thenReturn(false);
		when(workPlanRepository.existsByEnrollmentId(8L)).thenReturn(false);
		when(taskRepository.existsByEnrollmentId(8L)).thenReturn(true);

		ConflictException exception = assertThrows(ConflictException.class, () -> enrollmentService.delete(8L));

		assertEquals("Enrollment cannot be deleted while tasks exist", exception.getMessage());
		verify(enrollmentRepository, never()).deleteById(any());
	}

	@Test
	@DisplayName("D1 D2: delete removes an enrollment that nothing depends on")
	void deleteRemovesEnrollmentWithoutDependents() {
		when(enrollmentRepository.existsById(8L)).thenReturn(true);
		when(submissionRepository.existsByEnrollmentId(8L)).thenReturn(false);
		when(workPlanRepository.existsByEnrollmentId(8L)).thenReturn(false);

		enrollmentService.delete(8L);

		verify(enrollmentRepository).deleteById(8L);
	}

	// Static analysis finding AI-1: update moved an enrollment to another
	// course even when its submissions and tasks pointed at coursework of
	// the old one.
	@Test
	@DisplayName("U7: update refuses a course change while submissions exist")
	void updateRejectsCourseChangeWhileSubmissionsExist() {
		stubUpdate(8L, 1L, 2L);
		when(submissionRepository.existsByEnrollmentId(8L)).thenReturn(true);

		ConflictException exception = assertThrows(ConflictException.class,
				() -> enrollmentService.update(8L, new EnrollmentRequest(2L, LEARNER)));

		assertEquals(COURSE_LOCKED, exception.getMessage());
		verify(enrollmentRepository, never()).save(any());
	}

	@Test
	@DisplayName("U8: update refuses a course change while tasks exist")
	void updateRejectsCourseChangeWhileTasksExist() {
		stubUpdate(8L, 1L, 2L);
		when(submissionRepository.existsByEnrollmentId(8L)).thenReturn(false);
		when(taskRepository.existsByEnrollmentId(8L)).thenReturn(true);

		ConflictException exception = assertThrows(ConflictException.class,
				() -> enrollmentService.update(8L, new EnrollmentRequest(2L, LEARNER)));

		assertEquals(COURSE_LOCKED, exception.getMessage());
		verify(enrollmentRepository, never()).save(any());
	}

	@Test
	@DisplayName("U1 U2 U3 U6: update moves an enrollment with no dependents to another course")
	void updateMovesEnrollmentWithoutDependentsToAnotherCourse() {
		Enrollment enrollment = stubUpdate(8L, 1L, 2L);
		when(enrollmentRepository.save(enrollment)).thenReturn(enrollment);

		EnrollmentResponse response = enrollmentService.update(8L, new EnrollmentRequest(2L, LEARNER));

		assertEquals(2L, response.courseId());
	}

	@Test
	@DisplayName("U5: update changes the learner when the course is kept")
	void updateChangesLearnerWithoutCheckingDependentsWhenCourseIsKept() {
		Enrollment enrollment = stubUpdate(8L, 1L, 1L);
		when(enrollmentRepository.save(enrollment)).thenReturn(enrollment);
		UUID other = UUID.fromString("650e8400-e29b-41d4-a716-446655440000");

		EnrollmentResponse response = enrollmentService.update(8L, new EnrollmentRequest(1L, other));

		assertEquals(other, response.learnerRef());
		verify(submissionRepository, never()).existsByEnrollmentId(any());
		verify(taskRepository, never()).existsByEnrollmentId(any());
	}

	@Test
	@DisplayName("U4: update refuses a pair that another enrollment holds")
	void updateRejectsDuplicateCourseAndLearner() {
		stubUpdate(8L, 1L, 2L);
		when(enrollmentRepository.existsByCourseIdAndLearnerRefAndIdNot(2L, LEARNER.toString(), 8L))
				.thenReturn(true);

		assertThrows(ConflictException.class,
				() -> enrollmentService.update(8L, new EnrollmentRequest(2L, LEARNER)));

		verify(enrollmentRepository, never()).save(any());
	}

	// Stubs an enrollment in one course and the lookup of the requested one.
	private Enrollment stubUpdate(final Long id, final Long currentCourseId, final Long requestedCourseId) {
		Enrollment enrollment = new Enrollment();
		enrollment.setId(id);
		enrollment.setCourse(course(currentCourseId));
		enrollment.setLearnerRef(LEARNER.toString());
		when(enrollmentRepository.findById(id)).thenReturn(Optional.of(enrollment));
		when(courseRepository.findById(requestedCourseId)).thenReturn(Optional.of(course(requestedCourseId)));
		return enrollment;
	}

	private static Course course(Long id) {
		Course course = new Course();
		course.setId(id);
		return course;
	}

}
