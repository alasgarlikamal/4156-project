/*
    AI usage: Static analysis regression tests: Fable 5.2, token count
    unavailable
 */
package com.perihelionApi.workload;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.perihelionApi.ApiTestSupport;

/**
 * API tests for {@code GET /api/enrollments/{id}/workload} through the whole
 * application: the controller, {@code WorkloadService}, the repositories and
 * SQLite, with nothing mocked.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Enrollment id: E1 existing (valid); E2 unknown (invalid, 404).</li>
 * <li>Range order: O1 from before to (valid); O2 from after to
 *     (invalid).</li>
 * <li>Range length: L1 366 days, on the limit (valid); L2 367 days, just
 *     over it (invalid); L3 a year far outside the calendar (invalid).</li>
 * <li>Required parameters: P1 both sent (valid); P2 to missing
 *     (invalid).</li>
 * <li>Stored data: D1 a deadline partly covered by a task.</li>
 * </ul>
 */
@DisplayName("Workload API")
class WorkloadApiTest extends ApiTestSupport {

    private static final String TOO_LONG =
            "range must not cover more than 366 days";

    @Test
    @DisplayName("E1 O1 P1 D1: scores a task and the uncovered exam hours")
    void scoresTasksAndUncoveredDeadlineHours() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        // The helper stores 3 estimated hours; the task covers 2 of them.
        long exam = createCoursework(course, "EXAM", "2026-11-12T12:00:00Z");
        long plan = createWorkPlan(enrollment, LocalDate.of(2026, 11, 2),
                LocalDate.of(2026, 11, 30));
        createTask(plan, exam, enrollment, LocalDate.of(2026, 11, 10));

        mvc().perform(get(path(enrollment)).param("from", "2026-11-09")
                .param("to", "2026-11-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enrollmentId").value(enrollment))
                .andExpect(jsonPath("$.weeks.length()").value(1))
                .andExpect(jsonPath("$.weeks[0].weekStart").value("2026-11-09"))
                .andExpect(jsonPath("$.weeks[0].weekEnd").value("2026-11-15"))
                .andExpect(jsonPath("$.weeks[0].deadlineCount").value(1))
                .andExpect(jsonPath("$.weeks[0].items.length()").value(2))
                .andExpect(jsonPath("$.weeks[0].items[0].type").value("TASK"))
                .andExpect(jsonPath("$.weeks[0].items[1].type")
                        .value("COURSEWORK_DEADLINE"))
                // 2 task hours and 1 uncovered hour, each weighted 1.25.
                .andExpect(jsonPath("$.weeks[0].score").value(3.75))
                .andExpect(jsonPath("$.hardestWeek.weekStart")
                        .value("2026-11-09"));
    }

    // Static analysis finding AI-2: the range had no upper limit.
    @Test
    @DisplayName("L1: a range of exactly 366 days is analyzed")
    void acceptsRangeOfExactly366Days() throws Exception {
        long enrollment = createEnrollment(createCourse());

        mvc().perform(get(path(enrollment)).param("from", "2026-01-01")
                .param("to", "2027-01-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weeks.length()").value(53))
                .andExpect(jsonPath("$.hardestWeek").doesNotExist());
    }

    @Test
    @DisplayName("L2 L3: a longer range returns 400 and is not analyzed")
    void rejectsRangeOver366Days() throws Exception {
        long enrollment = createEnrollment(createCourse());

        for (String to : new String[] {"2027-01-02", "+999999999-12-31"}) {
            mvc().perform(get(path(enrollment)).param("from", "2026-01-01")
                    .param("to", to))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(TOO_LONG))
                    .andExpect(jsonPath("$.fieldErrors").isEmpty());
        }
    }

    // Finding AI-2 of the static analysis after run: a date at the edge of
    // what LocalDate can hold passed the checks, overflowed the week
    // arithmetic and ended in a 500. Partitions of the dates: 0001-01-01
    // and 9999-12-31, on the limits (valid); 0000-12-31 and +10000-01-01,
    // just outside (invalid); the largest date there is (invalid).
    @Test
    @DisplayName("dates must be from year 1 through year 9999")
    void limitsDatesToFourDigitYears() throws Exception {
        long enrollment = createEnrollment(createCourse());

        for (String day : new String[] {"0001-01-01", "9999-12-31"}) {
            mvc().perform(get(path(enrollment)).param("from", day)
                    .param("to", day))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.weeks.length()").value(1));
        }
        for (String day : new String[] {"0000-12-31", "+10000-01-01",
                "+999999999-12-31"}) {
            mvc().perform(get(path(enrollment)).param("from", day)
                    .param("to", day))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(
                            "dates must be from 0001-01-01 through "
                                    + "9999-12-31"));
        }
    }

    @Test
    @DisplayName("O2 P2 E2: reversed, missing and unknown inputs")
    void reportsReversedMissingAndUnknownInputs() throws Exception {
        long enrollment = createEnrollment(createCourse());

        mvc().perform(get(path(enrollment)).param("from", "2026-11-15")
                .param("to", "2026-11-09"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("from must be on or before to"));
        mvc().perform(get(path(enrollment)).param("from", "2026-11-09"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Missing required parameter to"));
        mvc().perform(get(path(UNKNOWN_ID)).param("from", "2026-11-09")
                .param("to", "2026-11-15"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Enrollment not found"));
    }

    private static String path(final long enrollmentId) {
        return "/api/enrollments/" + enrollmentId + "/workload";
    }
}
