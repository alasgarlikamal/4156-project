/*
	AI usage: Submission tests: Grok 4.7, ~238K tokens
	AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.submission;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
 * Unit tests for {@link SubmissionController} and the validation on
 * {@link SubmissionRequest} and {@link GradeRequest}.
 * {@link SubmissionService} is a Mockito mock.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Body of POST and PUT: B1 enrollmentId and courseworkId present
 *     (valid); B2 both missing (invalid).</li>
 * <li>submittedAt: T1 an ISO-8601 instant; T2 left out (both valid); T3 any
 *     other text (invalid).</li>
 * <li>GET enrollmentId parameter: L1 not sent; L2 a number (all valid).</li>
 * <li>GET courseworkId parameter: Q1 not sent (valid); Q2 not a number
 *     (invalid).</li>
 * <li>Path id: I1 a number (valid).</li>
 * <li>grade: R1 between the limits; R2 0, on the lower limit; R3 100, on
 *     the upper limit (all valid); R4 -0.1, just below the lower limit; R5
 *     100.1, just above the upper limit; R6 missing (all invalid).</li>
 * <li>Answer of the service: S1 a result; S2 {@link NotFoundException}
 *     (404); S3 {@link ConflictException} (409).</li>
 * </ul>
 */
@WebMvcTest(SubmissionController.class)
@Import(GlobalExceptionHandler.class)
class SubmissionControllerTest {

	private static final Instant SUBMITTED_AT = Instant.parse("2026-10-20T15:30:00Z");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private SubmissionService submissionService;

	@Test
	@DisplayName("B1 T1 S1: POST with a valid body returns 201 and the created submission")
	void createReturnsCreatedSubmission() throws Exception {
		when(submissionService.create(any(SubmissionRequest.class)))
				.thenReturn(new SubmissionResponse(8L, 4L, 3L, SUBMITTED_AT));

		mockMvc.perform(post("/api/submissions").contentType(MediaType.APPLICATION_JSON).content("""
				{"enrollmentId":4,"courseworkId":3,"submittedAt":"2026-10-20T15:30:00Z"}
				""")).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(8))
				.andExpect(jsonPath("$.enrollmentId").value(4)).andExpect(jsonPath("$.courseworkId").value(3))
				.andExpect(jsonPath("$.submittedAt").value("2026-10-20T15:30:00Z"));
	}

	@Test
	@DisplayName("B2: POST without enrollmentId and courseworkId returns 400 naming both")
	void createRejectsMissingFields() throws Exception {
		mockMvc.perform(post("/api/submissions").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Validation failed"))
				.andExpect(jsonPath("$.fieldErrors.enrollmentId").exists())
				.andExpect(jsonPath("$.fieldErrors.courseworkId").exists());

		verify(submissionService, never()).create(any());
	}

	@Test
	@DisplayName("T3: POST with a submittedAt that is not an instant returns 400")
	void createRejectsMalformedTimestamp() throws Exception {
		mockMvc.perform(post("/api/submissions").contentType(MediaType.APPLICATION_JSON).content("""
				{"enrollmentId":4,"courseworkId":3,"submittedAt":"yesterday"}
				""")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Malformed request body"));

		verify(submissionService, never()).create(any());
	}

	@Test
	@DisplayName("B1 T2 S2: POST for an enrollment the service does not find returns 404")
	void createReturnsNotFoundWhenEnrollmentIsMissing() throws Exception {
		when(submissionService.create(any(SubmissionRequest.class)))
				.thenThrow(new NotFoundException("Enrollment not found"));

		mockMvc.perform(post("/api/submissions").contentType(MediaType.APPLICATION_JSON).content("""
				{"enrollmentId":9,"courseworkId":3}
				""")).andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Enrollment not found"));
	}

	@Test
	@DisplayName("B1 T2 S2: POST for coursework the service does not find returns 404")
	void createReturnsNotFoundWhenCourseworkIsMissing() throws Exception {
		when(submissionService.create(any(SubmissionRequest.class)))
				.thenThrow(new NotFoundException("Coursework not found"));

		mockMvc.perform(post("/api/submissions").contentType(MediaType.APPLICATION_JSON).content("""
				{"enrollmentId":4,"courseworkId":99}
				""")).andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Coursework not found"));
	}

	@Test
	@DisplayName("B1 T2 S3: POST that the service refuses for coursework of another course returns 409")
	void createReturnsConflictForCourseworkFromAnotherCourse() throws Exception {
		when(submissionService.create(any(SubmissionRequest.class)))
				.thenThrow(new ConflictException("Coursework must belong to the enrollment's course"));

		mockMvc.perform(post("/api/submissions").contentType(MediaType.APPLICATION_JSON).content("""
				{"enrollmentId":4,"courseworkId":3}
				""")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Coursework must belong to the enrollment's course"));
	}

	@Test
	@DisplayName("B1 T2 S3: POST that the service refuses as a duplicate returns 409")
	void createReturnsConflictForDuplicateSubmission() throws Exception {
		when(submissionService.create(any(SubmissionRequest.class)))
				.thenThrow(new ConflictException("A submission already exists for this enrollment and coursework"));

		mockMvc.perform(post("/api/submissions").contentType(MediaType.APPLICATION_JSON).content("""
				{"enrollmentId":4,"courseworkId":3}
				""")).andExpect(status().isConflict());
	}

	@Test
	@DisplayName("L2 Q1: GET with enrollmentId only passes it to the service")
	void listPassesFiltersToService() throws Exception {
		when(submissionService.list(4L, null)).thenReturn(List.of(new SubmissionResponse(8L, 4L, 3L, SUBMITTED_AT)));

		mockMvc.perform(get("/api/submissions").param("enrollmentId", "4")).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(8));
	}

	@Test
	@DisplayName("L1 Q2: GET with a courseworkId that is not a number returns 400")
	void listRejectsNonNumericFilter() throws Exception {
		mockMvc.perform(get("/api/submissions").param("courseworkId", "abc")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Invalid value for courseworkId"));
	}

	@Test
	@DisplayName("I1 S2: GET of an id the service does not find returns 404")
	void getReturnsNotFound() throws Exception {
		when(submissionService.get(3L)).thenThrow(new NotFoundException("Submission not found"));

		mockMvc.perform(get("/api/submissions/3")).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Submission not found"));
	}

	@Test
	@DisplayName("I1 B1 T2 S1: PUT with a valid body returns 200 and the updated submission")
	void updateReturnsUpdatedSubmission() throws Exception {
		when(submissionService.update(any(Long.class), any(SubmissionRequest.class)))
				.thenReturn(new SubmissionResponse(8L, 4L, 7L, SUBMITTED_AT));

		mockMvc.perform(put("/api/submissions/8").contentType(MediaType.APPLICATION_JSON).content("""
				{"enrollmentId":4,"courseworkId":7}
				""")).andExpect(status().isOk()).andExpect(jsonPath("$.courseworkId").value(7));
	}

	@Test
	@DisplayName("I1 B2: PUT without enrollmentId and courseworkId returns 400 naming both")
	void updateRejectsMissingFields() throws Exception {
		mockMvc.perform(put("/api/submissions/8").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Validation failed"))
				.andExpect(jsonPath("$.fieldErrors.enrollmentId").exists())
				.andExpect(jsonPath("$.fieldErrors.courseworkId").exists());

		verify(submissionService, never()).update(any(), any());
	}

	@Test
	@DisplayName("I1 R1 R2 R3 S1: PUT of a grade of 0, 95.5 or 100 returns 200")
	void updateGradeReturnsGradedSubmission() throws Exception {
		when(submissionService.updateGrade(any(Long.class), any(GradeRequest.class)))
				.thenReturn(new SubmissionResponse(8L, 4L, 3L, SUBMITTED_AT, 95.5));

		for (String grade : List.of("0", "95.5", "100")) {
			mockMvc.perform(put("/api/submissions/8/grade").contentType(MediaType.APPLICATION_JSON)
					.content("{\"grade\":" + grade + "}")).andExpect(status().isOk())
					.andExpect(jsonPath("$.id").value(8)).andExpect(jsonPath("$.grade").value(95.5));
		}
	}

	@Test
	@DisplayName("I1 R4 R5 R6: PUT of an out-of-range or missing grade returns 400")
	void updateGradeRejectsMissingAndOutOfRangeGrades() throws Exception {
		for (String body : List.of("{\"grade\":-0.1}", "{\"grade\":100.1}", "{}")) {
			mockMvc.perform(put("/api/submissions/8/grade").contentType(MediaType.APPLICATION_JSON).content(body))
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Validation failed"))
					.andExpect(jsonPath("$.fieldErrors.grade").exists());
		}

		verify(submissionService, never()).updateGrade(any(), any());
	}

	@Test
	@DisplayName("I1 S1: DELETE returns 204 after calling the service")
	void deleteReturnsNoContent() throws Exception {
		mockMvc.perform(delete("/api/submissions/8")).andExpect(status().isNoContent());

		verify(submissionService).delete(8L);
	}

}
