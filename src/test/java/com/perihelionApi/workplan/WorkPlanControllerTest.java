/*
    AI usage: Work plan tests: Grok 4.7, ~238K tokens
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
 * Unit tests for {@link WorkPlanController} and the validation on
 * {@link WorkPlanRequest}. The service is a Mockito mock.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Body, on POST: B1 complete JSON (valid); B2 every field missing; B3
 *     not JSON, or a date not on the calendar (both invalid).</li>
 * <li>enrollmentId, on POST: E1 positive (valid); E2 zero, on the limit;
 *     E3 negative (both invalid).</li>
 * <li>Range, on POST: R1 rangeStart before rangeEnd (valid); R2 rangeStart
 *     after rangeEnd (invalid).</li>
 * <li>availableHoursPerDay, on POST: H1 inside 0 to 24 (valid); H2 below
 *     0; H3 above 24 (both invalid).</li>
 * <li>Service answer, on POST: S1 the created work plan (valid); S2
 *     enrollment not found (invalid).</li>
 * <li>enrollmentId, on GET: F1 absent; F2 a number (all valid).</li>
 * <li>Path id, on GET, PUT and DELETE: I1 a number (valid).</li>
 * <li>Service answer, on GET by id: G1 work plan not found (invalid).</li>
 * <li>Body, on PUT: U1 complete JSON (valid); U2 every field missing
 *     (invalid).</li>
 * <li>Service answer, on DELETE: D1 deleted (valid); D2 the work plan has
 *     tasks (invalid).</li>
 * </ul>
 */
@WebMvcTest(WorkPlanController.class)
@Import(GlobalExceptionHandler.class)
class WorkPlanControllerTest {

    private static final String URL = "/api/workplans";
    private static final String BODY = """
            {"enrollmentId":2,"rangeStart":"2026-10-01",
             "rangeEnd":"2026-12-15","availableHoursPerDay":3.5}
            """;
    private static final WorkPlanRequest REQUEST = new WorkPlanRequest(2L,
            LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 15),
            new BigDecimal("3.5"));
    private static final WorkPlanResponse RESPONSE = new WorkPlanResponse(1L, 2L,
            LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 15),
            new BigDecimal("3.5"), Instant.parse("2026-09-01T12:00:00Z"));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WorkPlanService workPlanService;

    @Test
    @DisplayName("B1 E1 R1 H1 S1: POST with a valid body returns 201")
    void createReturnsCreatedWorkPlan() throws Exception {
        when(workPlanService.create(REQUEST)).thenReturn(RESPONSE);

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.enrollmentId").value(2))
                .andExpect(jsonPath("$.availableHoursPerDay").value(3.5))
                .andExpect(jsonPath("$.createdAt").value("2026-09-01T12:00:00Z"));
    }

    @Test
    @DisplayName("R2: POST with rangeStart after rangeEnd returns 400")
    void createRejectsRangeStartNotBeforeRangeEnd() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("""
                {"enrollmentId":2,"rangeStart":"2026-12-15",
                 "rangeEnd":"2026-10-01","availableHoursPerDay":3.5}
                """)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.rangeValid")
                        .value("rangeStart must be earlier than rangeEnd"));

        verifyNoInteractions(workPlanService);
    }

    @ParameterizedTest
    @ValueSource(strings = { "-0.5", "24.5" })
    @DisplayName("H2 H3: POST with hours below 0 or above 24 returns 400")
    void createRejectsHoursOutsideZeroToTwentyFour(String hours) throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("""
                {"enrollmentId":2,"rangeStart":"2026-10-01",
                 "rangeEnd":"2026-12-15","availableHoursPerDay":%s}
                """.formatted(hours))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.availableHoursPerDay").exists());

        verifyNoInteractions(workPlanService);
    }

    @Test
    @DisplayName("B2: POST with every field missing returns 400")
    void createRejectsMissingFields() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.enrollmentId").exists())
                .andExpect(jsonPath("$.fieldErrors.rangeStart").exists())
                .andExpect(jsonPath("$.fieldErrors.rangeEnd").exists())
                .andExpect(jsonPath("$.fieldErrors.availableHoursPerDay").exists());

        verifyNoInteractions(workPlanService);
    }

    @Test
    @DisplayName("S2: POST for an unknown enrollment returns 404")
    void createReturnsNotFoundForMissingEnrollment() throws Exception {
        when(workPlanService.create(any())).thenThrow(new NotFoundException("Enrollment not found"));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Enrollment not found"));
    }

    @ParameterizedTest
    @ValueSource(longs = { 0, -1 })
    @DisplayName("E2 E3: POST with enrollmentId zero or negative returns 400")
    void createRejectsEnrollmentIdThatIsNotPositive(long enrollmentId)
            throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content("""
                {"enrollmentId":%d,"rangeStart":"2026-10-01",
                 "rangeEnd":"2026-12-15","availableHoursPerDay":3.5}
                """.formatted(enrollmentId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.enrollmentId").exists());

        verifyNoInteractions(workPlanService);
    }

    @ParameterizedTest
    @ValueSource(strings = { "{not json", """
            {"enrollmentId":2,"rangeStart":"2026-02-30",
             "rangeEnd":"2026-12-15","availableHoursPerDay":3.5}
            """ })
    @DisplayName("B3: POST with a body that cannot be read returns 400")
    void createRejectsUnreadableBody(String body) throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Malformed request body"));

        verifyNoInteractions(workPlanService);
    }

    @Test
    @DisplayName("F2: GET with an enrollmentId passes it to the service")
    void listPassesEnrollmentFilter() throws Exception {
        when(workPlanService.list(2L)).thenReturn(List.of(RESPONSE));

        mockMvc.perform(get(URL).param("enrollmentId", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));

        verify(workPlanService).list(2L);
    }

    @Test
    @DisplayName("F1: GET without an enrollmentId passes null to the service")
    void listWithoutFilterPassesNull() throws Exception {
        when(workPlanService.list(null)).thenReturn(List.of());

        mockMvc.perform(get(URL)).andExpect(status().isOk()).andExpect(content().json("[]"));

        verify(workPlanService).list(null);
    }

    @Test
    @DisplayName("I1 G1: GET for an unknown work plan returns 404")
    void getReturnsNotFound() throws Exception {
        when(workPlanService.get(99L)).thenThrow(new NotFoundException("Work plan not found"));

        mockMvc.perform(get(URL + "/99")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Work plan not found"));
    }

    @Test
    @DisplayName("I1 U1: PUT with a valid body returns 200")
    void updateReturnsUpdatedWorkPlan() throws Exception {
        when(workPlanService.update(1L, REQUEST)).thenReturn(RESPONSE);

        mockMvc.perform(put(URL + "/1").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    @DisplayName("I1 U2: PUT with every field missing returns 400")
    void updateRejectsMissingFields() throws Exception {
        mockMvc.perform(put(URL + "/1")
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.enrollmentId").exists())
                .andExpect(jsonPath("$.fieldErrors.rangeStart").exists())
                .andExpect(jsonPath("$.fieldErrors.rangeEnd").exists())
                .andExpect(jsonPath("$.fieldErrors.availableHoursPerDay")
                        .exists());

        verifyNoInteractions(workPlanService);
    }

    @Test
    @DisplayName("I1 D1: DELETE passes the id to the service and returns "
            + "204")
    void deleteReturnsNoContent() throws Exception {
        mockMvc.perform(delete(URL + "/1")).andExpect(status().isNoContent());

        verify(workPlanService).delete(1L);
    }

    @Test
    @DisplayName("I1 D2: DELETE of a work plan that has tasks returns 409")
    void deleteReturnsConflictWhenTasksExist() throws Exception {
        doThrow(new ConflictException("Work plan cannot be deleted while tasks exist"))
                .when(workPlanService).delete(1L);

        mockMvc.perform(delete(URL + "/1")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Work plan cannot be deleted while tasks exist"));
    }
}
