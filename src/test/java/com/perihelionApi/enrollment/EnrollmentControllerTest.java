/*
	AI usage: Course and Enrollment Tests: Grok 4.7, ~111K tokens
	copilot wrote this file, 81k tokens
	AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.enrollment;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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
import com.perihelionApi.common.BadRequestException;
import com.perihelionApi.common.GlobalExceptionHandler;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.workload.WorkloadResponse;
import com.perihelionApi.workload.WorkloadService;

/**
 * Unit tests for {@link EnrollmentController} and the validation on
 * {@link EnrollmentRequest}. {@link EnrollmentService} and
 * {@link WorkloadService} are Mockito mocks.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>POST body: B1 JSON (valid).</li>
 * <li>Body courseId: C1 a course the service knows (valid); C2 a course it
 *     does not know (invalid); C3 missing (invalid).</li>
 * <li>Body learnerRef: R1 a UUID (valid); R2 not a UUID (invalid); R3
 *     missing (invalid).</li>
 * <li>Course and learner pair, on create: P1 new (valid); P2 already
 *     enrolled (invalid).</li>
 * <li>courseId filter, on list: F1 a number (valid); F2 not a number
 *     (invalid).</li>
 * <li>learnerRef filter, on list: L1 a UUID (valid); L2 not a UUID
 *     (invalid).</li>
 * <li>Path id: I1 unknown to the service (invalid).</li>
 * <li>Workload range: W1 from before to (valid); W2 from after to
 *     (invalid).</li>
 * </ul>
 */
@WebMvcTest(EnrollmentController.class)
@Import(GlobalExceptionHandler.class)
class EnrollmentControllerTest {

	private static final UUID LEARNER = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private EnrollmentService enrollmentService;

	@MockitoBean
	private WorkloadService workloadService;

	@Test
	@DisplayName("B1 C1 R1 P1: create returns 201 with the enrollment the service made")
	void createReturnsCreatedEnrollment() throws Exception {
		when(enrollmentService.create(any(EnrollmentRequest.class)))
				.thenReturn(new EnrollmentResponse(8L, 4L, LEARNER));

		mockMvc.perform(post("/api/enrollments").contentType(MediaType.APPLICATION_JSON).content("""
				{"courseId":4,"learnerRef":"550e8400-e29b-41d4-a716-446655440000"}
				""")).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(8))
				.andExpect(jsonPath("$.courseId").value(4))
				.andExpect(jsonPath("$.learnerRef").value(LEARNER.toString()));
	}

	@Test
	@DisplayName("R2: create returns 400 for a learnerRef that is not a UUID")
	void createRejectsMalformedLearnerRef() throws Exception {
		mockMvc.perform(post("/api/enrollments").contentType(MediaType.APPLICATION_JSON).content("""
				{"courseId":4,"learnerRef":"not-a-uuid"}
				""")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Malformed request body"))
				.andExpect(jsonPath("$.fieldErrors").isEmpty());

		verify(enrollmentService, never()).create(any());
	}

	@Test
	@DisplayName("C2: create returns 404 when the service does not know the course")
	void createReturnsNotFoundWhenCourseIsMissing() throws Exception {
		when(enrollmentService.create(any(EnrollmentRequest.class)))
				.thenThrow(new NotFoundException("Course not found"));

		mockMvc.perform(post("/api/enrollments").contentType(MediaType.APPLICATION_JSON).content("""
				{"courseId":9,"learnerRef":"550e8400-e29b-41d4-a716-446655440000"}
				""")).andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Course not found"));
	}

	@Test
	@DisplayName("P2: create returns 409 when the service reports a duplicate enrollment")
	void createReturnsConflictForDuplicateEnrollment() throws Exception {
		when(enrollmentService.create(any(EnrollmentRequest.class)))
				.thenThrow(new ConflictException("An enrollment already exists for this course and learner"));

		mockMvc.perform(post("/api/enrollments").contentType(MediaType.APPLICATION_JSON).content("""
				{"courseId":4,"learnerRef":"550e8400-e29b-41d4-a716-446655440000"}
				""")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("An enrollment already exists for this course and learner"));
	}

	@ParameterizedTest(name = "missing {0}")
	@CsvSource(delimiter = '|', value = {
			"courseId|{\"learnerRef\":\"550e8400-e29b-41d4-a716-446655440000\"}",
			"learnerRef|{\"courseId\":4}" })
	@DisplayName("C3 R3: create returns 400 naming a missing field")
	void createRejectsMissingField(final String field, final String json) throws Exception {
		mockMvc.perform(post("/api/enrollments").contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Validation failed"))
				.andExpect(jsonPath("$.fieldErrors." + field).value("must not be null"));

		verify(enrollmentService, never()).create(any());
	}

	@Test
	@DisplayName("F1 L1: list passes the courseId and learnerRef filters to the service")
	void listPassesCourseIdAndLearnerRefFilters() throws Exception {
		mockMvc.perform(get("/api/enrollments").param("courseId", "4").param("learnerRef", LEARNER.toString()))
				.andExpect(status().isOk());

		verify(enrollmentService).list(4L, LEARNER);
	}

	@ParameterizedTest(name = "{0}={1}")
	@CsvSource({ "courseId, abc", "learnerRef, not-a-uuid" })
	@DisplayName("F2 L2: list returns 400 naming a filter that cannot be read")
	void listRejectsUnreadableFilter(final String name, final String value) throws Exception {
		mockMvc.perform(get("/api/enrollments").param(name, value)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Invalid value for " + name));

		verify(enrollmentService, never()).list(any(), any());
	}

	@Test
	@DisplayName("I1: get returns 404 for an enrollment the service does not know")
	void getReturnsNotFound() throws Exception {
		when(enrollmentService.get(3L)).thenThrow(new NotFoundException("Enrollment not found"));

		mockMvc.perform(get("/api/enrollments/3")).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Enrollment not found"));
	}

	@Test
	@DisplayName("W1: workload returns the analysis the workload service made")
	void workloadReturnsWeeklyAnalysis() throws Exception {
		when(workloadService.analyze(8L, java.time.LocalDate.parse("2026-09-07"),
				java.time.LocalDate.parse("2026-09-13")))
				.thenReturn(new WorkloadResponse(8L,
						java.time.LocalDate.parse("2026-09-07"),
						java.time.LocalDate.parse("2026-09-13"), java.util.List.of(),
						new WorkloadResponse.HardestWeek(
								java.time.LocalDate.parse("2026-09-07"),
								java.time.LocalDate.parse("2026-09-13"),
								new java.math.BigDecimal("17.50"))));

		mockMvc.perform(get("/api/enrollments/8/workload")
				.param("from", "2026-09-07")
				.param("to", "2026-09-13"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.enrollmentId").value(8))
				.andExpect(jsonPath("$.weeks").isArray())
				.andExpect(jsonPath("$.hardestWeek.score").value(17.50));
	}

	@Test
	@DisplayName("W2: workload returns 400 when the workload service refuses a reversed range")
	void workloadRejectsReversedDateRange() throws Exception {
		when(workloadService.analyze(8L, java.time.LocalDate.parse("2026-09-14"),
				java.time.LocalDate.parse("2026-09-07")))
				.thenThrow(new BadRequestException("from must be on or before to"));

		mockMvc.perform(get("/api/enrollments/8/workload")
				.param("from", "2026-09-14")
				.param("to", "2026-09-07"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message")
						.value("from must be on or before to"));
	}

}
