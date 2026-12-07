/*
	AI usage: Course and Enrollment Tests: Grok 4.7, ~111K tokens
	AI usage: Static analysis regression tests: Fable 5.2,
	token count unavailable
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
	void createRejectsMissingCourse() {
		when(courseRepository.findById(9L)).thenReturn(Optional.empty());

		assertThrows(NotFoundException.class, () -> enrollmentService.create(new EnrollmentRequest(9L, LEARNER)));
		verify(enrollmentRepository, never()).save(any());
	}

	@Test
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
	void deleteRejectsEnrollmentWithSubmissions() {
		when(enrollmentRepository.existsById(8L)).thenReturn(true);
		when(submissionRepository.existsByEnrollmentId(8L)).thenReturn(true);

		ConflictException exception = assertThrows(ConflictException.class, () -> enrollmentService.delete(8L));

		assertEquals("Enrollment cannot be deleted while submissions exist", exception.getMessage());
		verify(enrollmentRepository, never()).deleteById(any());
	}

	@Test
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
	void deleteRemovesEnrollmentWithoutDependents() {
		when(enrollmentRepository.existsById(8L)).thenReturn(true);
		when(submissionRepository.existsByEnrollmentId(8L)).thenReturn(false);
		when(workPlanRepository.existsByEnrollmentId(8L)).thenReturn(false);

		enrollmentService.delete(8L);

		verify(enrollmentRepository).deleteById(8L);
	}

	// Static analysis finding AI-1: update moved an enrollment to another
	// course even when its submissions and tasks pointed at coursework of
	// the old one. Partitions of update: course changed with submissions
	// (invalid), with tasks (invalid), with neither (valid); course kept
	// with dependents (valid); duplicate course and learner (invalid).
	@Test
	void updateRejectsCourseChangeWhileSubmissionsExist() {
		stubUpdate(8L, 1L, 2L);
		when(submissionRepository.existsByEnrollmentId(8L)).thenReturn(true);

		ConflictException exception = assertThrows(ConflictException.class,
				() -> enrollmentService.update(8L, new EnrollmentRequest(2L, LEARNER)));

		assertEquals(COURSE_LOCKED, exception.getMessage());
		verify(enrollmentRepository, never()).save(any());
	}

	@Test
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
	void updateMovesEnrollmentWithoutDependentsToAnotherCourse() {
		Enrollment enrollment = stubUpdate(8L, 1L, 2L);
		when(enrollmentRepository.save(enrollment)).thenReturn(enrollment);

		EnrollmentResponse response = enrollmentService.update(8L, new EnrollmentRequest(2L, LEARNER));

		assertEquals(2L, response.courseId());
	}

	@Test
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
