/*
	AI usage: Submission tests: Grok 4.7, ~238K tokens
	AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.submission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.perihelionApi.common.ConflictException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.course.Course;
import com.perihelionApi.coursework.Coursework;
import com.perihelionApi.coursework.CourseworkRepository;
import com.perihelionApi.enrollment.Enrollment;
import com.perihelionApi.enrollment.EnrollmentRepository;

/**
 * Unit tests for {@link SubmissionService}; together they are its class
 * test. The repositories are Mockito mocks.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Enrollment id, on create: E1 stored (valid); E2 unknown (invalid).</li>
 * <li>Coursework id, on create: C1 of the enrollment's course (valid); C2
 *     unknown; C3 of another course (both invalid).</li>
 * <li>Stored submission of the same enrollment and coursework, on create:
 *     D1 none (valid); D2 one (invalid).</li>
 * <li>submittedAt, on create: T1 a time; T2 null (all valid).</li>
 * <li>Id, on get: G1 stored (valid); G2 unknown (invalid).</li>
 * <li>Filters, on list: F1 none; F2 enrollmentId; F3 courseworkId; F4 both
 *     (all valid).</li>
 * <li>Id, on update: U1 stored (valid); U2 unknown (invalid).</li>
 * <li>Enrollment id, on update: N1 stored (valid).</li>
 * <li>Coursework id, on update: W1 of the enrollment's course (valid).</li>
 * <li>Enrollment and coursework, on update: P1 as stored; P2 other
 *     coursework; P3 another enrollment (all valid); P4 a pair that another
 *     submission has (invalid).</li>
 * <li>submittedAt, on update: S1 a time; S2 null (all valid).</li>
 * <li>Id, on updateGrade: Q1 stored (valid); Q2 unknown (invalid).</li>
 * <li>Id, on delete: X1 stored (valid); X2 unknown (invalid).</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class SubmissionServiceTest {

	private static final Instant SUBMITTED_AT = Instant.parse("2026-10-20T15:30:00Z");
	private static final Course COURSE = course(1L);

	@Mock
	private SubmissionRepository submissionRepository;

	@Mock
	private EnrollmentRepository enrollmentRepository;

	@Mock
	private CourseworkRepository courseworkRepository;

	@InjectMocks
	private SubmissionService submissionService;

	@Nested
	class Create {

		@Test
		@DisplayName("E2: create with an unknown enrollment is refused and nothing is saved")
		void rejectsMissingEnrollment() {
			when(enrollmentRepository.findById(9L)).thenReturn(Optional.empty());

			assertThrows(NotFoundException.class,
					() -> submissionService.create(new SubmissionRequest(9L, 3L, SUBMITTED_AT)));
			verify(submissionRepository, never()).save(any());
		}

		@Test
		@DisplayName("E1 C2: create with unknown coursework is refused and nothing is saved")
		void rejectsMissingCoursework() {
			when(enrollmentRepository.findById(1L)).thenReturn(Optional.of(enrollment(1L)));
			when(courseworkRepository.findById(3L)).thenReturn(Optional.empty());

			NotFoundException exception = assertThrows(NotFoundException.class,
					() -> submissionService.create(new SubmissionRequest(1L, 3L, SUBMITTED_AT)));

			assertEquals("Coursework not found", exception.getMessage());
			verify(submissionRepository, never()).save(any());
		}

		@Test
		@DisplayName("E1 C3: create with coursework of another course is refused")
		void rejectsCourseworkFromAnotherCourse() {
			when(enrollmentRepository.findById(1L)).thenReturn(Optional.of(enrollment(1L)));
			when(courseworkRepository.findById(3L)).thenReturn(Optional.of(coursework(3L, course(2L))));

			ConflictException exception = assertThrows(ConflictException.class,
					() -> submissionService.create(new SubmissionRequest(1L, 3L, SUBMITTED_AT)));

			assertEquals("Coursework must belong to the enrollment's course", exception.getMessage());
			verify(submissionRepository, never()).save(any());
		}

		@Test
		@DisplayName("E1 C1 D2: create is refused when the enrollment has already submitted the coursework")
		void rejectsDuplicateEnrollmentAndCoursework() {
			when(enrollmentRepository.findById(1L)).thenReturn(Optional.of(enrollment(1L)));
			when(courseworkRepository.findById(3L)).thenReturn(Optional.of(coursework(3L, COURSE)));
			when(submissionRepository.existsByEnrollmentIdAndCourseworkId(1L, 3L)).thenReturn(true);

			ConflictException exception = assertThrows(ConflictException.class,
					() -> submissionService.create(new SubmissionRequest(1L, 3L, SUBMITTED_AT)));

			assertEquals("A submission already exists for this enrollment and coursework", exception.getMessage());
			verify(submissionRepository, never()).save(any());
		}

		@Test
		@DisplayName("E1 C1 D1 T1: create saves the enrollment, the coursework and the given time")
		void savesSubmissionWithGivenTime() {
			Enrollment enrollment = enrollment(4L);
			Coursework coursework = coursework(3L, COURSE);
			when(enrollmentRepository.findById(4L)).thenReturn(Optional.of(enrollment));
			when(courseworkRepository.findById(3L)).thenReturn(Optional.of(coursework));
			when(submissionRepository.existsByEnrollmentIdAndCourseworkId(4L, 3L)).thenReturn(false);
			when(submissionRepository.save(any(Submission.class))).thenAnswer(invocation -> {
				Submission submission = invocation.getArgument(0);
				submission.setId(8L);
				return submission;
			});

			SubmissionResponse response = submissionService.create(new SubmissionRequest(4L, 3L, SUBMITTED_AT));

			assertEquals(new SubmissionResponse(8L, 4L, 3L, SUBMITTED_AT), response);
			ArgumentCaptor<Submission> captor = ArgumentCaptor.forClass(Submission.class);
			verify(submissionRepository).save(captor.capture());
			assertEquals(enrollment, captor.getValue().getEnrollment());
			assertEquals(coursework, captor.getValue().getCoursework());
		}

		@Test
		@DisplayName("E1 C1 D1 T2: create without a time stores the current time")
		void defaultsSubmittedAtToNow() {
			when(enrollmentRepository.findById(4L)).thenReturn(Optional.of(enrollment(4L)));
			when(courseworkRepository.findById(3L)).thenReturn(Optional.of(coursework(3L, COURSE)));
			when(submissionRepository.save(any(Submission.class))).thenAnswer(invocation -> invocation.getArgument(0));
			Instant before = Instant.now();

			SubmissionResponse response = submissionService.create(new SubmissionRequest(4L, 3L, null));

			assertNotNull(response.submittedAt());
			assertEquals(false, response.submittedAt().isBefore(before));
		}

	}

	@Nested
	class Read {

		@Test
		@DisplayName("G2: get with an unknown id is refused")
		void getRejectsMissingSubmission() {
			when(submissionRepository.findById(5L)).thenReturn(Optional.empty());

			assertThrows(NotFoundException.class, () -> submissionService.get(5L));
		}

		@Test
		@DisplayName("G1: get returns the stored submission")
		void getReturnsSubmission() {
			when(submissionRepository.findById(5L)).thenReturn(Optional.of(submission(5L, 4L, 3L)));

			assertEquals(new SubmissionResponse(5L, 4L, 3L, SUBMITTED_AT), submissionService.get(5L));
		}

		@Test
		@DisplayName("F1: list without filters returns every submission")
		void listWithoutFiltersReturnsAll() {
			when(submissionRepository.findAllByOrderByIdAsc()).thenReturn(List.of(submission(1L, 4L, 3L)));

			assertEquals(1, submissionService.list(null, null).size());
		}

		@Test
		@DisplayName("F2: list by enrollmentId returns that enrollment's submissions")
		void listFiltersByEnrollment() {
			when(submissionRepository.findByEnrollmentIdOrderByIdAsc(4L)).thenReturn(List.of(submission(1L, 4L, 3L)));

			assertEquals(4L, submissionService.list(4L, null).get(0).enrollmentId());
		}

		@Test
		@DisplayName("F3: list by courseworkId returns that coursework's submissions")
		void listFiltersByCoursework() {
			when(submissionRepository.findByCourseworkIdOrderByIdAsc(3L)).thenReturn(List.of(submission(1L, 4L, 3L)));

			assertEquals(3L, submissionService.list(null, 3L).get(0).courseworkId());
		}

		@Test
		@DisplayName("F4: list by both ids gives an empty list when nothing matches")
		void listFiltersByEnrollmentAndCoursework() {
			when(submissionRepository.findByEnrollmentIdAndCourseworkIdOrderByIdAsc(4L, 3L)).thenReturn(List.of());

			assertEquals(List.of(), submissionService.list(4L, 3L));
		}

	}

	@Nested
	class Update {

		@Test
		@DisplayName("U2: update of an unknown submission is refused")
		void rejectsMissingSubmission() {
			when(submissionRepository.findById(5L)).thenReturn(Optional.empty());

			assertThrows(NotFoundException.class,
					() -> submissionService.update(5L, new SubmissionRequest(4L, 3L, null)));
		}

		@Test
		@DisplayName("U1 N1 W1 P4: update to a pair that another submission has is refused")
		void rejectsDuplicateOfAnotherSubmission() {
			when(submissionRepository.findById(5L)).thenReturn(Optional.of(submission(5L, 4L, 3L)));
			when(enrollmentRepository.findById(4L)).thenReturn(Optional.of(enrollment(4L)));
			when(courseworkRepository.findById(7L)).thenReturn(Optional.of(coursework(7L, COURSE)));
			when(submissionRepository.existsByEnrollmentIdAndCourseworkIdAndIdNot(4L, 7L, 5L)).thenReturn(true);

			assertThrows(ConflictException.class,
					() -> submissionService.update(5L, new SubmissionRequest(4L, 7L, null)));
			verify(submissionRepository, never()).save(any());
		}

		@Test
		@DisplayName("U1 N1 W1 P2 S2: update to another coursework without a time keeps the stored time")
		void keepsSubmittedAtWhenOmitted() {
			when(submissionRepository.findById(5L)).thenReturn(Optional.of(submission(5L, 4L, 3L)));
			when(enrollmentRepository.findById(4L)).thenReturn(Optional.of(enrollment(4L)));
			when(courseworkRepository.findById(7L)).thenReturn(Optional.of(coursework(7L, COURSE)));
			when(submissionRepository.save(any(Submission.class))).thenAnswer(invocation -> invocation.getArgument(0));

			SubmissionResponse response = submissionService.update(5L, new SubmissionRequest(4L, 7L, null));

			assertEquals(new SubmissionResponse(5L, 4L, 7L, SUBMITTED_AT), response);
		}

		@Test
		@DisplayName("U1 N1 W1 P1 S1: update with a time replaces the stored time")
		void replacesSubmittedAtWhenGiven() {
			Instant later = SUBMITTED_AT.plusSeconds(3600);
			when(submissionRepository.findById(5L)).thenReturn(Optional.of(submission(5L, 4L, 3L)));
			when(enrollmentRepository.findById(4L)).thenReturn(Optional.of(enrollment(4L)));
			when(courseworkRepository.findById(3L)).thenReturn(Optional.of(coursework(3L, COURSE)));
			when(submissionRepository.save(any(Submission.class))).thenAnswer(invocation -> invocation.getArgument(0));

			SubmissionResponse response = submissionService.update(5L, new SubmissionRequest(4L, 3L, later));

			assertEquals(later, response.submittedAt());
		}

		@Test
		@DisplayName("U1 N1 W1 P1 P3: update keeps the grade unless the enrollment changes")
		void keepsGradeForSamePairAndClearsItWhenEnrollmentChanges() {
			Submission graded = submission(5L, 4L, 3L);
			graded.setGrade(88.0);
			when(submissionRepository.findById(5L)).thenReturn(Optional.of(graded));
			when(enrollmentRepository.findById(4L)).thenReturn(Optional.of(enrollment(4L)));
			when(enrollmentRepository.findById(6L)).thenReturn(Optional.of(enrollment(6L)));
			when(courseworkRepository.findById(3L)).thenReturn(Optional.of(coursework(3L, COURSE)));
			when(submissionRepository.save(any(Submission.class))).thenAnswer(invocation -> invocation.getArgument(0));

			assertEquals(new SubmissionResponse(5L, 4L, 3L, SUBMITTED_AT, 88.0),
					submissionService.update(5L, new SubmissionRequest(4L, 3L, null)));
			assertEquals(new SubmissionResponse(5L, 6L, 3L, SUBMITTED_AT),
					submissionService.update(5L, new SubmissionRequest(6L, 3L, null)));
		}

	}

	@Nested
	class UpdateGrade {

		@Test
		@DisplayName("Q1: updateGrade stores the grade and returns the graded submission")
		void storesGrade() {
			when(submissionRepository.findById(5L)).thenReturn(Optional.of(submission(5L, 4L, 3L)));
			when(submissionRepository.save(any(Submission.class))).thenAnswer(invocation -> invocation.getArgument(0));

			SubmissionResponse response = submissionService.updateGrade(5L, new GradeRequest(new BigDecimal("95.5")));

			assertEquals(new SubmissionResponse(5L, 4L, 3L, SUBMITTED_AT, 95.5), response);
		}

		@Test
		@DisplayName("Q2: updateGrade of an unknown submission is refused and nothing is saved")
		void rejectsMissingSubmission() {
			when(submissionRepository.findById(5L)).thenReturn(Optional.empty());

			assertThrows(NotFoundException.class,
					() -> submissionService.updateGrade(5L, new GradeRequest(new BigDecimal("95.5"))));
			verify(submissionRepository, never()).save(any());
		}

	}

	@Nested
	class Delete {

		@Test
		@DisplayName("X2: delete of an unknown submission is refused and nothing is deleted")
		void rejectsMissingSubmission() {
			when(submissionRepository.existsById(5L)).thenReturn(false);

			assertThrows(NotFoundException.class, () -> submissionService.delete(5L));
			verify(submissionRepository, never()).deleteById(any());
		}

		@Test
		@DisplayName("X1: delete removes an existing submission")
		void deletesExistingSubmission() {
			when(submissionRepository.existsById(5L)).thenReturn(true);

			submissionService.delete(5L);

			verify(submissionRepository).deleteById(5L);
		}

	}

	private static Course course(Long id) {
		Course course = new Course();
		course.setId(id);
		return course;
	}

	private static Enrollment enrollment(Long id) {
		Enrollment enrollment = new Enrollment();
		enrollment.setId(id);
		enrollment.setCourse(COURSE);
		return enrollment;
	}

	private static Coursework coursework(Long id, Course course) {
		Coursework coursework = new Coursework();
		coursework.setId(id);
		coursework.setCourse(course);
		return coursework;
	}

	private static Submission submission(Long id, Long enrollmentId, Long courseworkId) {
		Submission submission = new Submission();
		submission.setId(id);
		submission.setEnrollment(enrollment(enrollmentId));
		submission.setCoursework(coursework(courseworkId, COURSE));
		submission.setSubmittedAt(SUBMITTED_AT);
		return submission;
	}

}
