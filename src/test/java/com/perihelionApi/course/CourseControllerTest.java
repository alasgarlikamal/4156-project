/*
	AI usage:Course and Enrollment Tests: Grok 4.7, ~111K tokens
	AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.course;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.perihelionApi.common.ConflictException;
import com.perihelionApi.common.GlobalExceptionHandler;
import com.perihelionApi.common.NotFoundException;

/**
 * Unit tests for {@link CourseController} and the validation on
 * {@link CourseRequest}. {@link CourseService} is a Mockito mock.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>POST body: B1 JSON with readable dates (valid).</li>
 * <li>Code: K1 absent (valid); K2 in the form COMS W4156 (valid); K3 any
 *     other text (invalid).</li>
 * <li>Title: T1 nonblank and below the limit (valid); T2 missing (invalid);
 *     T3 blank (invalid); T4 255 characters, on the limit (valid); T5 256
 *     characters, just above the limit (invalid).</li>
 * <li>Term dates: D1 both present (valid); D2 termStart missing (invalid);
 *     D3 termEnd missing (invalid).</li>
 * <li>Term order: O1 termStart before termEnd (valid); O2 one day before,
 *     just below the limit (valid); O3 equal to termEnd, on the limit
 *     (invalid); O4 after termEnd (invalid).</li>
 * <li>Term length: L1 below the limit (valid).</li>
 * <li>Title and code filters, on list: F1 sent (valid).</li>
 * <li>Path id: I1 known to the service (valid); I2 unknown (invalid).</li>
 * <li>Answer of the service, on delete: X1 other records depend on the
 *     course (invalid).</li>
 * </ul>
 */
@WebMvcTest(CourseController.class)
@Import(GlobalExceptionHandler.class)
class CourseControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private CourseService courseService;

	@Test
	@DisplayName("B1 K2 T1 D1 O1 L1: create returns 201 with the course the service made")
	void createReturnsCreatedCourse() throws Exception {
		when(courseService.create(any(CourseRequest.class))).thenReturn(new CourseResponse(1L, "COMS W4156",
				"Advanced Software Engineering", LocalDate.of(2026, 1, 20), LocalDate.of(2026, 5, 10)));

		mockMvc.perform(post("/api/courses").contentType(MediaType.APPLICATION_JSON).content("""
				{"code":"COMS W4156","title":"Advanced Software Engineering","termStart":"2026-01-20","termEnd":"2026-05-10"}
				""")).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(1))
				.andExpect(jsonPath("$.code").value("COMS W4156"));
	}

	@Test
	@DisplayName("K1: create accepts a body with no code")
	void createAllowsMissingCode() throws Exception {
		when(courseService.create(any(CourseRequest.class))).thenReturn(new CourseResponse(2L, null,
				"Advanced Software Engineering", LocalDate.of(2026, 1, 20), LocalDate.of(2026, 5, 10)));

		mockMvc.perform(post("/api/courses").contentType(MediaType.APPLICATION_JSON).content("""
				{"title":"Advanced Software Engineering","termStart":"2026-01-20","termEnd":"2026-05-10"}
				""")).andExpect(status().isCreated()).andExpect(jsonPath("$.code").doesNotExist());
	}

	@Test
	@DisplayName("K3: create returns 400 for a code not like COMS W4156")
	void createRejectsCodeThatDoesNotMatchVergilForm() throws Exception {
		mockMvc.perform(post("/api/courses").contentType(MediaType.APPLICATION_JSON).content("""
				{"code":"coms4156","title":"Advanced Software Engineering","termStart":"2026-01-20","termEnd":"2026-05-10"}
				""")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.code")
						.value("code must look like COMS W4156"));

		verify(courseService, never()).create(any());
	}

	@Test
	@DisplayName("O4: create returns 400 when termStart is after termEnd")
	void createRejectsTermStartThatIsNotEarlierThanTermEnd() throws Exception {
		mockMvc.perform(post("/api/courses").contentType(MediaType.APPLICATION_JSON).content("""
				{"code":"COMS W4156","title":"Advanced Software Engineering","termStart":"2026-05-10","termEnd":"2026-01-20"}
				""")).andExpect(status().isBadRequest())
				.andExpect(content().string(containsString("termStart must be earlier than termEnd")));

		verify(courseService, never()).create(any());
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', value = {
			"T2 title missing|title|{\"termStart\":\"2026-01-20\",\"termEnd\":\"2026-05-10\"}",
			"T3 title blank|title|{\"title\":\"   \",\"termStart\":\"2026-01-20\",\"termEnd\":\"2026-05-10\"}",
			"D2 termStart missing|termStart|{\"title\":\"Advanced Software Engineering\",\"termEnd\":\"2026-05-10\"}",
			"D3 termEnd missing|termEnd|{\"title\":\"Advanced Software Engineering\",\"termStart\":\"2026-01-20\"}",
			"O3 termStart equal to termEnd|termRangeValid|{\"title\":\"Advanced Software Engineering\","
					+ "\"termStart\":\"2026-05-10\",\"termEnd\":\"2026-05-10\"}" })
	@DisplayName("T2 T3 D2 D3 O3: create returns 400 naming the invalid field")
	void createRejectsInvalidBody(final String name, final String field, final String json) throws Exception {
		mockMvc.perform(post("/api/courses").contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Validation failed"))
				.andExpect(jsonPath("$.fieldErrors." + field).exists());

		verify(courseService, never()).create(any());
	}

	@ParameterizedTest(name = "a title of {0} characters returns {1}")
	@CsvSource({ "255, 201", "256, 400" })
	@DisplayName("T4 T5: create limits the title to 255 characters")
	void createLimitsTitleTo255Characters(final int length, final int expectedStatus) throws Exception {
		mockMvc.perform(post("/api/courses").contentType(MediaType.APPLICATION_JSON).content("""
				{"title":"%s","termStart":"2026-01-20","termEnd":"2026-05-10"}
				""".formatted("x".repeat(length)))).andExpect(status().is(expectedStatus));
	}

	@Test
	@DisplayName("O2: create accepts a term that starts one day before it ends")
	void createAcceptsTermStartOneDayBeforeTermEnd() throws Exception {
		mockMvc.perform(post("/api/courses").contentType(MediaType.APPLICATION_JSON).content("""
				{"title":"Advanced Software Engineering","termStart":"2026-05-09","termEnd":"2026-05-10"}
				""")).andExpect(status().isCreated());

		verify(courseService).create(new CourseRequest(null, "Advanced Software Engineering",
				LocalDate.of(2026, 5, 9), LocalDate.of(2026, 5, 10)));
	}

	@Test
	@DisplayName("I2: get returns 404 for a course the service does not know")
	void getReturnsNotFound() throws Exception {
		when(courseService.get(99L)).thenThrow(new NotFoundException("Course not found"));

		mockMvc.perform(get("/api/courses/99")).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Course not found"))
				.andExpect(jsonPath("$.fieldErrors").isEmpty());
	}

	@Test
	@DisplayName("I1 X1: delete returns 409 when the service refuses because enrollments exist")
	void deleteReturnsConflictWhenEnrollmentsExist() throws Exception {
		doThrow(new ConflictException("Course cannot be deleted while enrollments exist")).when(courseService)
				.delete(1L);

		mockMvc.perform(delete("/api/courses/1")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Course cannot be deleted while enrollments exist"));
	}

	@Test
	@DisplayName("F1: list passes the title and code filters to the service")
	void listPassesTitleAndCodeFilters() throws Exception {
		when(courseService.list("software", "COMS W4156")).thenReturn(List.of());

		mockMvc.perform(get("/api/courses").param("title", "software").param("code", "COMS W4156"))
				.andExpect(status().isOk());

		verify(courseService).list("software", "COMS W4156");
	}

}
