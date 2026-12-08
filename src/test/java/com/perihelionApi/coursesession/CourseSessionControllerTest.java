// Wrote file with github copilot used 7.5 credits
// AI usage: Test partition documentation: Fable 5.2, token count unavailable
package com.perihelionApi.coursesession;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.perihelionApi.common.GlobalExceptionHandler;

/**
 * Unit tests for {@link CourseSessionController} and the validation on
 * {@link CourseSessionRequest}, with {@link CourseSessionService} replaced
 * by a Mockito mock.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>POST body, weekday: W1 1, on the lower limit; W2 7, on the upper
 *     limit (both valid); W3 0, just below; W4 8, just above; W5 left out
 *     (all invalid).</li>
 * <li>POST body, startTime and endTime: T1 both sent as HH:mm (valid); T2
 *     one left out (invalid).</li>
 * <li>POST body, endTime against startTime: O1 later; O2 one minute later,
 *     just above the limit (both valid); O3 equal, on the limit; O4 earlier
 *     (both invalid).</li>
 * <li>GET sessions: L1 a course the service lists sessions for (valid).</li>
 * <li>DELETE session: D1 a session the service deletes (valid).</li>
 * <li>GET calendar.ics: C1 a course the service exports (valid).</li>
 * </ul>
 */
@WebMvcTest(CourseSessionController.class)
@Import(GlobalExceptionHandler.class)
@DisplayName("CourseSessionController")
class CourseSessionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CourseSessionService sessionService;

    @Test
    @DisplayName("W1 T1 O1: valid body returns 201 with the session")
    void createReturnsCreatedSession() throws Exception {
        when(sessionService.create(any(), any(CourseSessionRequest.class)))
                .thenReturn(new CourseSessionResponse(3L, 1L, 1,
                        LocalTime.of(14, 0), LocalTime.of(15, 15)));

        mockMvc.perform(post("/api/courses/1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"weekday":1,"startTime":"14:00","endTime":"15:15"}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.weekday").value(1));
    }

    @Test
    @DisplayName("W4: weekday 8 returns 400 naming weekday")
    void createRejectsInvalidWeekday() throws Exception {
        mockMvc.perform(post("/api/courses/1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"weekday":8,"startTime":"14:00","endTime":"15:15"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.weekday").exists());

        verify(sessionService, never()).create(any(), any());
    }

    @Test
    @DisplayName("O4: endTime before startTime returns 400")
    void createRejectsEndTimeBeforeStartTime() throws Exception {
        mockMvc.perform(post("/api/courses/1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"weekday":1,"startTime":"15:15","endTime":"14:00"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(
                        org.hamcrest.Matchers.containsString(
                                "endTime must be later than startTime")));

        verify(sessionService, never()).create(any(), any());
    }

    @Test
    @DisplayName("T2: a body without startTime, and one without endTime, "
            + "return 400")
    void createRejectsMissingStartOrEndTime() throws Exception {
        mockMvc.perform(post("/api/courses/1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"weekday":1,"endTime":"15:15"}
                        """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/courses/1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"weekday":1,"startTime":"14:00"}
                        """))
                .andExpect(status().isBadRequest());

        verify(sessionService, never()).create(any(), any());
    }

    @Test
    @DisplayName("W3 W5: weekday 0 and a missing weekday return 400")
    void createRejectsWeekdayZeroOrMissing() throws Exception {
        mockMvc.perform(post("/api/courses/1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"weekday":0,"startTime":"14:00","endTime":"15:15"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.weekday").exists());

        mockMvc.perform(post("/api/courses/1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"startTime":"14:00","endTime":"15:15"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.weekday").exists());

        verify(sessionService, never()).create(any(), any());
    }

    @Test
    @DisplayName("W2 O2: weekday 7 and a one-minute session return 201")
    void createAcceptsWeekdaySevenAndOneMinuteSession() throws Exception {
        when(sessionService.create(any(), any(CourseSessionRequest.class)))
                .thenReturn(new CourseSessionResponse(3L, 1L, 7,
                        LocalTime.of(14, 0), LocalTime.of(14, 1)));

        mockMvc.perform(post("/api/courses/1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"weekday":7,"startTime":"14:00","endTime":"14:01"}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.weekday").value(7));

        verify(sessionService).create(1L, new CourseSessionRequest(7,
                LocalTime.of(14, 0), LocalTime.of(14, 1)));
    }

    @Test
    @DisplayName("O3: endTime equal to startTime returns 400")
    void createRejectsEndTimeEqualToStartTime() throws Exception {
        mockMvc.perform(post("/api/courses/1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"weekday":1,"startTime":"14:00","endTime":"14:00"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(
                        org.hamcrest.Matchers.containsString(
                                "endTime must be later than startTime")));

        verify(sessionService, never()).create(any(), any());
    }

    @Test
    @DisplayName("L1: returns the sessions the service lists")
    void listReturnsCourseSessions() throws Exception {
        when(sessionService.list(1L)).thenReturn(List.of(
                new CourseSessionResponse(3L, 1L, 1,
                        LocalTime.of(14, 0), LocalTime.of(15, 15))));

        mockMvc.perform(get("/api/courses/1/sessions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].weekday").value(1));
    }

    @Test
    @DisplayName("D1: returns 204 and passes both ids to the service")
    void deleteReturnsNoContent() throws Exception {
        mockMvc.perform(delete("/api/courses/1/sessions/3"))
                .andExpect(status().isNoContent());

        verify(sessionService).delete(1L, 3L);
    }

    @Test
    @DisplayName("C1: returns the calendar as a text/calendar attachment")
    void exportReturnsDownloadableCalendar() throws Exception {
        when(sessionService.exportCalendar(1L)).thenReturn(
                "BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n");

        mockMvc.perform(get("/api/courses/1/calendar.ics"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(
                        MediaType.parseMediaType(
                                "text/calendar;charset=UTF-8")))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"course-1.ics\""))
                .andExpect(content().string(
                        "BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n"));
    }
}
