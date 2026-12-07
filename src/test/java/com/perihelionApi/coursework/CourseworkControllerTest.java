/*
    AI usage: Coursework tests: Grok 4.7, ~238K tokens
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.coursework;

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
 * Unit tests for {@link CourseworkController} and the validation on
 * {@link CourseworkRequest}. {@link CourseworkService} is a Mockito mock.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Body: B1 every field present (valid); B2 a required field null
 *     (invalid).</li>
 * <li>courseId: C1 above 1; C2 1, on the lower limit (both valid); C3 0,
 *     just below the limit; C4 negative (both invalid).</li>
 * <li>kind: K1 ASSIGNMENT; K2 EXAM (both valid); K3 any other text
 *     (invalid).</li>
 * <li>title: T1 under 255 characters; T2 255, on the limit (both valid);
 *     T3 256, just above the limit; T4 blank (both invalid).</li>
 * <li>deadline: D1 an ISO-8601 instant (valid).</li>
 * <li>estimatedEffortHours: E1 between the limits; E2 0, on the lower limit
 *     (both valid); E3 below 0 (invalid).</li>
 * <li>GET courseId parameter: L1 not sent; L2 a number (all valid).</li>
 * <li>GET kind parameter: Q1 not sent; Q2 EXAM or ASSIGNMENT (both valid);
 *     Q3 any other text (invalid).</li>
 * <li>Path id: I1 a number (valid).</li>
 * <li>Answer of the service: S1 a result; S2 {@link NotFoundException}
 *     (404); S3 {@link ConflictException} (409).</li>
 * </ul>
 */
@WebMvcTest(CourseworkController.class)
@Import(GlobalExceptionHandler.class)
class CourseworkControllerTest {

    private static final String URL = "/api/coursework";
    private static final String BODY = """
            {"courseId":2,"kind":"ASSIGNMENT","title":"Project proposal",
             "deadline":"2026-11-01T23:59:00Z","estimatedEffortHours":4.5}
            """;
    private static final Instant DEADLINE = Instant.parse("2026-11-01T23:59:00Z");
    private static final CourseworkRequest REQUEST = new CourseworkRequest(2L,
            CourseworkKind.ASSIGNMENT, "Project proposal", DEADLINE, new BigDecimal("4.5"));
    private static final CourseworkResponse RESPONSE = new CourseworkResponse(1L, 2L,
            CourseworkKind.ASSIGNMENT, "Project proposal", DEADLINE, new BigDecimal("4.5"));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CourseworkService courseworkService;

    @Test
    @DisplayName("B1 C1 K1 T1 D1 E1 S1: POST with a valid body returns 201 and the coursework")
    void createReturnsCreatedCoursework() throws Exception {
        when(courseworkService.create(REQUEST)).thenReturn(RESPONSE);

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.courseId").value(2))
                .andExpect(jsonPath("$.kind").value("ASSIGNMENT"))
                .andExpect(jsonPath("$.title").value("Project proposal"))
                .andExpect(jsonPath("$.deadline").value("2026-11-01T23:59:00Z"))
                .andExpect(jsonPath("$.estimatedEffortHours").value(4.5));
    }

    @Test
    @DisplayName("K2: POST accepts the kind EXAM")
    void createAcceptsExamKind() throws Exception {
        when(courseworkService.create(any())).thenReturn(RESPONSE);

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content(BODY.replace("ASSIGNMENT", "EXAM"))).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("K3: POST with an unknown kind returns 400 'Malformed request body'")
    void createRejectsUnknownKind() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content(BODY.replace("ASSIGNMENT", "QUIZ"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));

        verifyNoInteractions(courseworkService);
    }

    @ParameterizedTest
    @ValueSource(strings = { "courseId", "kind", "title", "deadline", "estimatedEffortHours" })
    @DisplayName("B2: POST with a required field null returns 400 naming the field")
    void createRejectsMissingRequiredFields(String field) throws Exception {
        String body = BODY.replaceAll("\"" + field + "\":(?:\"[^\"]*\"|[0-9.]+)",
                "\"" + field + "\":null");

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors." + field).exists());

        verifyNoInteractions(courseworkService);
    }

    @Test
    @DisplayName("E3: POST with negative effort returns 400 naming estimatedEffortHours")
    void createRejectsNegativeEffort() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content(BODY.replace("4.5", "-1"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.estimatedEffortHours").exists());

        verifyNoInteractions(courseworkService);
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "-1" })
    @DisplayName("C3 C4: POST with courseId 0 or -1 returns 400 naming courseId")
    void createRejectsCourseIdBelowOne(String courseId) throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content(BODY.replace("\"courseId\":2", "\"courseId\":" + courseId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.courseId").exists());

        verifyNoInteractions(courseworkService);
    }

    @Test
    @DisplayName("T3 T4: POST with a 256-character or blank title returns 400 naming title")
    void createRejectsBlankOrOverlongTitle() throws Exception {
        for (String title : List.of("x".repeat(256), " ")) {
            mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                    .content(BODY.replace("Project proposal", title)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.title").exists());
        }

        verifyNoInteractions(courseworkService);
    }

    @Test
    @DisplayName("C2 T2 E2: POST accepts courseId 1, a 255-character title and 0 hours")
    void createAcceptsValuesOnTheBoundaries() throws Exception {
        when(courseworkService.create(any())).thenReturn(RESPONSE);

        for (String body : List.of(BODY.replace("\"courseId\":2", "\"courseId\":1"),
                BODY.replace("Project proposal", "x".repeat(255)), BODY.replace("4.5", "0"))) {
            mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isCreated());
        }
    }

    @Test
    @DisplayName("S2: POST for a course the service does not find returns 404")
    void createReturnsNotFoundForMissingCourse() throws Exception {
        when(courseworkService.create(REQUEST)).thenThrow(new NotFoundException("Course not found"));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Course not found"));
    }

    @Test
    @DisplayName("L2 Q2: GET passes the courseId and kind parameters to the service")
    void listPassesCourseAndKindFilters() throws Exception {
        when(courseworkService.list(2L, CourseworkKind.EXAM)).thenReturn(List.of(RESPONSE));

        mockMvc.perform(get(URL).param("courseId", "2").param("kind", "EXAM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));

        verify(courseworkService).list(2L, CourseworkKind.EXAM);
    }

    @Test
    @DisplayName("L1 Q1: GET without parameters passes nulls to the service")
    void listWithoutFiltersPassesNulls() throws Exception {
        when(courseworkService.list(null, null)).thenReturn(List.of());

        mockMvc.perform(get(URL)).andExpect(status().isOk()).andExpect(content().json("[]"));

        verify(courseworkService).list(null, null);
    }

    @Test
    @DisplayName("Q3: GET with an unknown kind returns 400 'Invalid value for kind'")
    void listRejectsUnknownKindFilter() throws Exception {
        mockMvc.perform(get(URL).param("kind", "QUIZ")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for kind"));

        verifyNoInteractions(courseworkService);
    }

    @Test
    @DisplayName("I1 S2: GET of an id the service does not find returns 404")
    void getReturnsNotFound() throws Exception {
        when(courseworkService.get(99L)).thenThrow(new NotFoundException("Coursework not found"));

        mockMvc.perform(get(URL + "/99")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Coursework not found"));
    }

    @Test
    @DisplayName("I1 B1 S1: PUT with a valid body returns 200 and the replaced coursework")
    void updateReturnsReplacedCoursework() throws Exception {
        when(courseworkService.update(1L, REQUEST)).thenReturn(RESPONSE);

        mockMvc.perform(put(URL + "/1").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Project proposal"));
    }

    @Test
    @DisplayName("I1 S1: DELETE returns 204 after calling the service")
    void deleteReturnsNoContent() throws Exception {
        mockMvc.perform(delete(URL + "/1")).andExpect(status().isNoContent());

        verify(courseworkService).delete(1L);
    }

    @Test
    @DisplayName("I1 S3: DELETE that the service refuses returns 409")
    void deleteReturnsConflictWhenReferenced() throws Exception {
        doThrow(new ConflictException("Coursework cannot be deleted while submissions exist"))
                .when(courseworkService).delete(1L);

        mockMvc.perform(delete(URL + "/1")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Coursework cannot be deleted while submissions exist"));
    }
}
