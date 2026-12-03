/*
    AI usage: Work plan generation tests: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.perihelionApi.common.GlobalExceptionHandler;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.task.TaskResponse;

/**
 * Unit tests for {@link WorkPlanGenerationController} and the validation on
 * {@link WorkPlanGenerationRequest}. The service is a Mockito double that
 * returns one fixed response, set up in {@link #setUp}, so these tests see
 * only request binding, validation, status codes and the JSON shape.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Path enrollmentId: I1 a number (valid); I2 not a number (invalid);
 *     I3 a number the service does not know (invalid); I4 one above the
 *     largest id that can be held (invalid). Ids of zero and below are
 *     numbers, so they reach the service; they are covered in
 *     {@link WorkPlanGenerationApiTest}.</li>
 * <li>Body: B1 complete JSON (valid); B2 a required field missing
 *     (invalid, once per field); B3 not JSON (invalid); B4 a date that is
 *     not on the calendar (invalid, once per date field).</li>
 * <li>Range order: O1 start before end (valid); O2 start equal to end,
 *     the boundary (invalid); O3 start after end (invalid); O4 start one
 *     day before end, the shortest range (valid).</li>
 * <li>Range length: N1 366 days, the upper boundary (valid); N2 367 days,
 *     just above it (invalid).</li>
 * <li>availableHoursPerDay value: A1 0 and A2 24, the boundaries (valid);
 *     A3 inside (valid); A4 just below 0 and A5 just above 24
 *     (invalid).</li>
 * <li>availableHoursPerDay decimal places: P1 none (valid); P2 two, the
 *     most allowed (valid); P3 three, just above (invalid); P4 an extreme
 *     exponent, which has to be refused before any arithmetic is done
 *     with it (invalid).</li>
 * </ul>
 */
@WebMvcTest(WorkPlanGenerationController.class)
@Import(GlobalExceptionHandler.class)
@DisplayName("POST /api/enrollments/{enrollmentId}/work-plan (controller)")
class WorkPlanGenerationControllerTest {

    private static final String URL = "/api/enrollments/2/work-plan";
    private static final LocalDate START = LocalDate.of(2026, 11, 2);
    private static final LocalDate END = LocalDate.of(2026, 11, 8);
    private static final GeneratedWorkPlanResponse RESPONSE =
            new GeneratedWorkPlanResponse(
                    new WorkPlanResponse(7L, 2L, START, END,
                            new BigDecimal("3"),
                            Instant.parse("2026-11-01T12:00:00Z")),
                    List.of(new TaskResponse(21L, 7L, 3L, 2L,
                            "Essay (part 1 of 2)", START,
                            new BigDecimal("2"))),
                    List.of(new UnscheduledCoursework(4L, "Final exam",
                            new BigDecimal("2.5"))));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WorkPlanGenerationService generationService;

    @BeforeEach
    void setUp() {
        when(generationService.generate(eq(2L),
                any(WorkPlanGenerationRequest.class))).thenReturn(RESPONSE);
    }

    private static String body(final String start, final String end,
            final String hours) {
        return """
                {"rangeStart":"%s","rangeEnd":"%s","availableHoursPerDay":%s}
                """.formatted(start, end, hours);
    }

    private ResultActions send(final String url, final String json)
            throws Exception {
        return mockMvc.perform(post(url)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    @DisplayName("I1, B1, O1, A3, P1: 201 with the plan, tasks and unscheduled "
            + "coursework, and the parsed request reaches the service")
    void returnsCreatedPlan() throws Exception {
        send(URL, body("2026-11-02", "2026-11-08", "3"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.workPlan.id").value(7))
                .andExpect(jsonPath("$.workPlan.enrollmentId").value(2))
                .andExpect(jsonPath("$.workPlan.rangeStart")
                        .value("2026-11-02"))
                .andExpect(jsonPath("$.workPlan.rangeEnd")
                        .value("2026-11-08"))
                .andExpect(jsonPath("$.workPlan.availableHoursPerDay")
                        .value(3))
                .andExpect(jsonPath("$.workPlan.createdAt")
                        .value("2026-11-01T12:00:00Z"))
                .andExpect(jsonPath("$.tasks.length()").value(1))
                .andExpect(jsonPath("$.tasks[0].id").value(21))
                .andExpect(jsonPath("$.tasks[0].workPlanId").value(7))
                .andExpect(jsonPath("$.tasks[0].courseworkId").value(3))
                .andExpect(jsonPath("$.tasks[0].enrollmentId").value(2))
                .andExpect(jsonPath("$.tasks[0].title")
                        .value("Essay (part 1 of 2)"))
                .andExpect(jsonPath("$.tasks[0].targetDate")
                        .value("2026-11-02"))
                .andExpect(jsonPath("$.tasks[0].estimatedWorkHours").value(2))
                .andExpect(jsonPath("$.unscheduled.length()").value(1))
                .andExpect(jsonPath("$.unscheduled[0].courseworkId").value(4))
                .andExpect(jsonPath("$.unscheduled[0].title")
                        .value("Final exam"))
                .andExpect(jsonPath("$.unscheduled[0].unscheduledHours")
                        .value(2.5));

        verify(generationService).generate(2L,
                new WorkPlanGenerationRequest(START, END,
                        new BigDecimal("3")));
    }

    @ParameterizedTest(name = "missing {0}")
    @CsvSource(delimiter = '|', value = {
        "rangeStart|{\"rangeEnd\":\"2026-11-08\",\"availableHoursPerDay\":3}",
        "rangeEnd|{\"rangeStart\":\"2026-11-02\",\"availableHoursPerDay\":3}",
        "availableHoursPerDay|"
                + "{\"rangeStart\":\"2026-11-02\",\"rangeEnd\":\"2026-11-08\"}"})
    @DisplayName("B2 a missing field: 400 naming the field")
    void rejectsMissingField(final String field, final String json)
            throws Exception {
        send(URL, json).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors." + field).exists());

        verifyNoInteractions(generationService);
    }

    @Test
    @DisplayName("B3 a body that is not JSON: 400")
    void rejectsMalformedBody() throws Exception {
        send(URL, "{not json").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Malformed request body"));

        verifyNoInteractions(generationService);
    }

    @ParameterizedTest(name = "rangeEnd {0}")
    @ValueSource(strings = {"2026-11-02", "2026-11-01"})
    @DisplayName("O2 start equal to end and O3 start after end: 400")
    void rejectsRangeThatDoesNotMoveForward(final String end)
            throws Exception {
        send(URL, body("2026-11-02", end, "3"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.rangeValid")
                        .value("rangeStart must be earlier than rangeEnd"));

        verifyNoInteractions(generationService);
    }

    @Test
    @DisplayName("O4 a range of two days, the shortest, is accepted")
    void acceptsShortestRange() throws Exception {
        send(URL, body("2026-11-02", "2026-11-03", "3"))
                .andExpect(status().isCreated());

        verify(generationService).generate(2L,
                new WorkPlanGenerationRequest(START, START.plusDays(1),
                        new BigDecimal("3")));
    }

    @ParameterizedTest(name = "{0} is 2026-02-30")
    @CsvSource({"rangeStart, 2026-02-30, 2026-11-08",
        "rangeEnd, 2026-01-01, 2026-02-30"})
    @DisplayName("B4 a date that is not on the calendar: 400")
    void rejectsDateThatDoesNotExist(final String field, final String start,
            final String end) throws Exception {
        send(URL, body(start, end, "3")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Malformed request body"));

        verifyNoInteractions(generationService);
    }

    @Test
    @DisplayName("N1 a range of exactly 366 days is accepted")
    void acceptsLongestRange() throws Exception {
        send(URL, body("2026-01-01", "2027-01-01", "3"))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("N2 a range of 367 days: 400")
    void rejectsRangeOverLimit() throws Exception {
        send(URL, body("2026-01-01", "2027-01-02", "3"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.rangeWithinLimit")
                        .value("range must not cover more than 366 days"));

        verifyNoInteractions(generationService);
    }

    @ParameterizedTest(name = "{0} hours per day")
    @ValueSource(strings = {"0", "24"})
    @DisplayName("A1 zero and A2 24 hours per day are accepted")
    void acceptsBoundaryHours(final String hours) throws Exception {
        send(URL, body("2026-11-02", "2026-11-08", hours))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest(name = "{0} hours per day")
    @ValueSource(strings = {"-0.01", "24.01"})
    @DisplayName("A4 just below 0 and A5 just above 24 hours per day: 400")
    void rejectsHoursOutsideZeroToTwentyFour(final String hours)
            throws Exception {
        send(URL, body("2026-11-02", "2026-11-08", hours))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.availableHoursPerDay")
                        .exists());

        verifyNoInteractions(generationService);
    }

    @ParameterizedTest(name = "{0} hours per day")
    @ValueSource(strings = {"0.01", "2.25", "23.99"})
    @DisplayName("P2 two decimal places are accepted and reach the service "
            + "unchanged")
    void acceptsTwoDecimalPlaces(final String hours) throws Exception {
        send(URL, body("2026-11-02", "2026-11-08", hours))
                .andExpect(status().isCreated());

        verify(generationService).generate(2L,
                new WorkPlanGenerationRequest(START, END,
                        new BigDecimal(hours)));
    }

    @ParameterizedTest(name = "{0} hours per day")
    @ValueSource(strings = {"2.255", "0.001", "1e-3", "1e-999999999"})
    @DisplayName("P3 three decimal places and P4 an extreme exponent: 400, "
            + "and the value never reaches the service")
    void rejectsMoreThanTwoDecimalPlaces(final String hours)
            throws Exception {
        send(URL, body("2026-11-02", "2026-11-08", hours))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.availableHoursPerDay")
                        .exists());

        verifyNoInteractions(generationService);
    }

    @ParameterizedTest(name = "enrollment id {0}")
    @ValueSource(strings = {"abc", "1.5", "9223372036854775808"})
    @DisplayName("I2 an enrollment id that is not a whole number and I4 one "
            + "above the largest id: 400")
    void rejectsNonNumericEnrollmentId(final String id) throws Exception {
        send("/api/enrollments/" + id + "/work-plan",
                body("2026-11-02", "2026-11-08", "3"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Invalid value for enrollmentId"));

        verifyNoInteractions(generationService);
    }

    @Test
    @DisplayName("I3 an enrollment the service does not know: 404")
    void reportsUnknownEnrollment() throws Exception {
        when(generationService.generate(eq(9L),
                any(WorkPlanGenerationRequest.class)))
                .thenThrow(new NotFoundException("Enrollment not found"));

        send("/api/enrollments/9/work-plan",
                body("2026-11-02", "2026-11-08", "3"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Enrollment not found"));
    }
}
