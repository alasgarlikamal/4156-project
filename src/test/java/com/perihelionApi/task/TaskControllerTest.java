/*
    AI usage: Task tests: Grok 4.7, ~238K tokens
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.task;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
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
 * Unit tests for {@link TaskController} and the validation on
 * {@link TaskRequest}, with {@link TaskService} replaced by a Mockito mock.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>POST body, workPlanId, courseworkId and enrollmentId, each: I1 above
 *     1; I2 1, on the lower limit (both valid); I3 0, just below it; I4
 *     left out (both invalid).</li>
 * <li>POST body, title: T1 non-blank (valid); T2 blank (invalid); T3 255
 *     characters, on the limit (valid); T4 256 characters, just above it
 *     (invalid).</li>
 * <li>POST body, targetDate: D1 a date (valid).</li>
 * <li>POST body, estimatedWorkHours: H1 inside 0 to 10000; H2 0, on the
 *     lower limit (both valid); H3 negative (invalid).</li>
 * <li>POST, answer of the service: S1 the created task (valid); S2 a
 *     {@link NotFoundException}; S3 a {@link ConflictException} (both
 *     invalid).</li>
 * <li>GET list, each of the three filters: F1 sent; F2 left out (all
 *     valid).</li>
 * <li>GET by id: G1 a task the service does not find (invalid).</li>
 * <li>PUT: U1 a valid body for a task the service updates (valid).</li>
 * <li>DELETE: X1 a task the service deletes (valid).</li>
 * </ul>
 */
@WebMvcTest(TaskController.class)
@Import(GlobalExceptionHandler.class)
@DisplayName("TaskController")
class TaskControllerTest {

    private static final String URL = "/api/tasks";
    private static final String BODY = """
            {"workPlanId":10,"courseworkId":20,"enrollmentId":30,
             "title":"Read chapter 3","targetDate":"2026-10-15",
             "estimatedWorkHours":2.5}
            """;
    private static final TaskRequest REQUEST = new TaskRequest(10L, 20L, 30L,
            "Read chapter 3", LocalDate.of(2026, 10, 15), new BigDecimal("2.5"));
    private static final TaskResponse RESPONSE = new TaskResponse(1L, 10L, 20L, 30L,
            "Read chapter 3", LocalDate.of(2026, 10, 15), new BigDecimal("2.5"));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TaskService taskService;

    @Test
    @DisplayName("I1 T1 D1 H1 S1: valid body returns 201 with the task the service created")
    void createReturnsCreatedTask() throws Exception {
        when(taskService.create(REQUEST)).thenReturn(RESPONSE);

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.workPlanId").value(10))
                .andExpect(jsonPath("$.courseworkId").value(20))
                .andExpect(jsonPath("$.enrollmentId").value(30))
                .andExpect(jsonPath("$.title").value("Read chapter 3"));
    }

    @Test
    @DisplayName("T2 H3: blank title and negative hours return 400 naming both")
    void createRejectsBlankTitleAndNegativeHours() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("""
                {"workPlanId":10,"courseworkId":20,"enrollmentId":30,
                 "title":"   ","targetDate":"2026-10-15","estimatedWorkHours":-1}
                """)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.title").exists())
                .andExpect(jsonPath("$.fieldErrors.estimatedWorkHours").exists());

        verifyNoInteractions(taskService);
    }

    @Test
    @DisplayName("I4: a body without the three ids returns 400 naming each")
    void createRejectsMissingReferences() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("""
                {"title":"Read","targetDate":"2026-10-15","estimatedWorkHours":1}
                """)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.workPlanId").exists())
                .andExpect(jsonPath("$.fieldErrors.courseworkId").exists())
                .andExpect(jsonPath("$.fieldErrors.enrollmentId").exists());

        verifyNoInteractions(taskService);
    }

    @Test
    @DisplayName("I3: ids of 0 return 400 naming each")
    void createRejectsZeroIds() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("""
                {"workPlanId":0,"courseworkId":0,"enrollmentId":0,
                 "title":"Read","targetDate":"2026-10-15","estimatedWorkHours":1}
                """)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.workPlanId").exists())
                .andExpect(jsonPath("$.fieldErrors.courseworkId").exists())
                .andExpect(jsonPath("$.fieldErrors.enrollmentId").exists());

        verifyNoInteractions(taskService);
    }

    @Test
    @DisplayName("T4: a title of 256 characters returns 400 naming title")
    void createRejectsTitleOf256Characters() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("""
                {"workPlanId":10,"courseworkId":20,"enrollmentId":30,
                 "title":"%s","targetDate":"2026-10-15","estimatedWorkHours":1}
                """.formatted("A".repeat(256)))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.title").exists());

        verifyNoInteractions(taskService);
    }

    @Test
    @DisplayName("I2 T3 H2 S1: ids of 1, a 255-character title and 0 hours return 201")
    void createAcceptsSmallestIdsLongestTitleAndZeroHours() throws Exception {
        when(taskService.create(any())).thenReturn(RESPONSE);

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("""
                {"workPlanId":1,"courseworkId":1,"enrollmentId":1,
                 "title":"%s","targetDate":"2026-10-15","estimatedWorkHours":0}
                """.formatted("A".repeat(255)))).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("S2: a work plan the service does not find returns 404")
    void createReturnsNotFoundForMissingWorkPlan() throws Exception {
        when(taskService.create(any())).thenThrow(new NotFoundException("Work plan not found"));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Work plan not found"));
    }

    @Test
    @DisplayName("S3: a task the service refuses as inconsistent returns 409")
    void createReturnsConflictWhenRuleFails() throws Exception {
        when(taskService.create(any())).thenThrow(
                new ConflictException("targetDate must fall within the work plan's range"));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("targetDate must fall within the work plan's range"));
    }

    @Test
    @DisplayName("F1: all three filters are passed to the service")
    void listPassesEveryFilter() throws Exception {
        when(taskService.list(30L, 10L, 20L)).thenReturn(List.of(RESPONSE));

        mockMvc.perform(get(URL).param("enrollmentId", "30").param("workPlanId", "10")
                .param("courseworkId", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));

        verify(taskService).list(30L, 10L, 20L);
    }

    @Test
    @DisplayName("F1 F2: filters left out are passed to the service as null")
    void listPassesNullForOmittedFilters() throws Exception {
        when(taskService.list(null, 10L, null)).thenReturn(List.of());

        mockMvc.perform(get(URL).param("workPlanId", "10")).andExpect(status().isOk());

        verify(taskService).list(null, 10L, null);
    }

    @Test
    @DisplayName("G1: a task the service does not find returns 404")
    void getReturnsNotFound() throws Exception {
        when(taskService.get(99L)).thenThrow(new NotFoundException("Task not found"));

        mockMvc.perform(get(URL + "/99")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Task not found"));
    }

    @Test
    @DisplayName("U1: valid body returns 200 with the updated task")
    void updateReturnsUpdatedTask() throws Exception {
        when(taskService.update(1L, REQUEST)).thenReturn(RESPONSE);

        mockMvc.perform(put(URL + "/1").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    @DisplayName("X1: returns 204 and passes the id to the service")
    void deleteReturnsNoContent() throws Exception {
        mockMvc.perform(delete(URL + "/1")).andExpect(status().isNoContent());

        verify(taskService).delete(1L);
    }
}
