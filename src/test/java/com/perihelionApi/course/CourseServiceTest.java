/*
	AI usage: Course and Enrollment Tests: Grok 4.7, ~111K tokens
	AI usage: get/list/update/delete tests added with Claude Code
	(Claude Opus 5.5)
	AI usage: Static analysis regression tests: Fable 5.2,
	token count unavailable
 */
package com.perihelionApi.course;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.perihelionApi.common.ConflictException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.coursesession.CourseSessionRepository;
import com.perihelionApi.coursework.CourseworkRepository;
import com.perihelionApi.enrollment.EnrollmentRepository;

@ExtendWith(MockitoExtension.class)
class CourseServiceTest {

	@Mock
	private CourseRepository courseRepository;

	@Mock
	private EnrollmentRepository enrollmentRepository;

	@Mock
	private CourseworkRepository courseworkRepository;

	@Mock
	private CourseSessionRepository sessionRepository;

	@InjectMocks
	private CourseService courseService;

	@Test
	void createStoresNullWhenCodeIsBlank() {
		when(courseRepository.save(any(Course.class))).thenAnswer(invocation -> {
			Course course = invocation.getArgument(0);
			course.setId(1L);
			return course;
		});

		CourseResponse response = courseService.create(new CourseRequest("   ", "Advanced Software Engineering",
				LocalDate.of(2026, 1, 20), LocalDate.of(2026, 5, 10)));

		assertNull(response.code());
		ArgumentCaptor<Course> captor = ArgumentCaptor.forClass(Course.class);
		verify(courseRepository).save(captor.capture());
		assertNull(captor.getValue().getCode());
		assertEquals("Advanced Software Engineering", captor.getValue().getTitle());
		assertEquals(LocalDate.of(2026, 1, 20), captor.getValue().getTermStart());
		assertEquals(LocalDate.of(2026, 5, 10), captor.getValue().getTermEnd());
	}

	@Test
	void deleteRejectsCourseWithEnrollments() {
		when(courseRepository.existsById(1L)).thenReturn(true);
		when(enrollmentRepository.existsByCourseId(1L)).thenReturn(true);

		ConflictException exception = assertThrows(ConflictException.class, () -> courseService.delete(1L));

		assertEquals("Course cannot be deleted while enrollments exist", exception.getMessage());
		verify(courseRepository, never()).deleteById(any());
	}

	@Test
	void deleteRejectsMissingCourse() {
		when(courseRepository.existsById(9L)).thenReturn(false);

		assertThrows(NotFoundException.class, () -> courseService.delete(9L));
		verify(enrollmentRepository, never()).existsByCourseId(any());
		verify(courseRepository, never()).deleteById(any());
	}

	@Test
	void deleteRejectsCourseWithCoursework() {
		when(courseRepository.existsById(1L)).thenReturn(true);
		when(courseworkRepository.existsByCourseId(1L)).thenReturn(true);

		ConflictException exception = assertThrows(ConflictException.class, () -> courseService.delete(1L));

		assertEquals("Course cannot be deleted while coursework exists", exception.getMessage());
		verify(courseRepository, never()).deleteById(any());
	}

	@Test
	void deleteRejectsCourseWithSessions() {
		when(courseRepository.existsById(1L)).thenReturn(true);
		when(sessionRepository.existsByCourseId(1L)).thenReturn(true);

		ConflictException exception = assertThrows(ConflictException.class, () -> courseService.delete(1L));

		assertEquals("Course cannot be deleted while sessions exist", exception.getMessage());
		verify(courseRepository, never()).deleteById(any());
	}

	@Test
	void deleteRemovesCourseWithoutDependents() {
		when(courseRepository.existsById(1L)).thenReturn(true);

		courseService.delete(1L);

		verify(courseRepository).deleteById(1L);
	}

	@Test
	void getReturnsExistingCourse() {
		when(courseRepository.findById(1L)).thenReturn(Optional.of(course(1L, "COMS W4156", "ASE")));

		CourseResponse response = courseService.get(1L);

		assertEquals(1L, response.id());
		assertEquals("COMS W4156", response.code());
	}

	@Test
	void getRejectsMissingCourse() {
		when(courseRepository.findById(9L)).thenReturn(Optional.empty());

		NotFoundException exception = assertThrows(NotFoundException.class, () -> courseService.get(9L));

		assertEquals("Course not found", exception.getMessage());
	}

	@Test
	void listWithoutFiltersReturnsAllCourses() {
		when(courseRepository.findAllByOrderByTitleAsc()).thenReturn(List.of(course(1L, null, "A"), course(2L, null, "B")));

		List<CourseResponse> courses = courseService.list(null, "  ");

		assertEquals(List.of(1L, 2L), courses.stream().map(CourseResponse::id).toList());
	}

	@Test
	void listByTrimmedTitleOnly() {
		when(courseRepository.findAllByOrderByTitleAsc())
				.thenReturn(List.of(course(1L, null, "Hardware"), course(2L, null, "Software")));

		List<CourseResponse> courses = courseService.list("  SOFT ", null);

		assertEquals(List.of(2L), courses.stream().map(CourseResponse::id).toList());
	}

	// Static analysis finding AI-7: the query's upper() only changed ASCII
	// letters, so an accented capital never matched its lower-case form.
	@Test
	void listByTitleIgnoresCaseOfAccentedLetters() {
		when(courseRepository.findAllByOrderByTitleAsc())
				.thenReturn(List.of(course(1L, null, "\u00c9tudes avanc\u00e9es")));

		assertEquals(1, courseService.list("\u00e9tudes", null).size());
	}

	@Test
	void listByCodeOnly() {
		when(courseRepository.findByCodeOrderByTitleAsc("COMS W4156"))
				.thenReturn(List.of(course(1L, "COMS W4156", "ASE")));

		assertEquals(1, courseService.list("", "COMS W4156").size());
	}

	@Test
	void listByTitleAndCode() {
		when(courseRepository.findByCodeOrderByTitleAsc("COMS W4156"))
				.thenReturn(List.of(course(1L, "COMS W4156", "ASE"), course(2L, "COMS W4156", "Compilers")));

		List<CourseResponse> courses = courseService.list("ase", "COMS W4156");

		assertEquals(List.of(1L), courses.stream().map(CourseResponse::id).toList());
	}

	@Test
	void updateReplacesAllFields() {
		Course existing = course(1L, "COMS W4156", "Old title");
		when(courseRepository.findById(1L)).thenReturn(Optional.of(existing));
		when(courseRepository.save(existing)).thenReturn(existing);

		CourseResponse response = courseService.update(1L, new CourseRequest(" ENGI E1006 ", "New title",
				LocalDate.of(2027, 1, 20), LocalDate.of(2027, 5, 10)));

		assertEquals("ENGI E1006", response.code());
		assertEquals("New title", response.title());
		assertEquals(LocalDate.of(2027, 1, 20), response.termStart());
		assertEquals(LocalDate.of(2027, 5, 10), response.termEnd());
	}

	@Test
	void updateRejectsMissingCourse() {
		when(courseRepository.findById(9L)).thenReturn(Optional.empty());

		assertThrows(NotFoundException.class, () -> courseService.update(9L, new CourseRequest(null, "Title",
				LocalDate.of(2027, 1, 20), LocalDate.of(2027, 5, 10))));
		verify(courseRepository, never()).save(any());
	}

	private static Course course(final Long id, final String code, final String title) {
		Course course = new Course();
		course.setId(id);
		course.setCode(code);
		course.setTitle(title);
		course.setTermStart(LocalDate.of(2026, 1, 20));
		course.setTermEnd(LocalDate.of(2026, 5, 10));
		return course;
	}

}
