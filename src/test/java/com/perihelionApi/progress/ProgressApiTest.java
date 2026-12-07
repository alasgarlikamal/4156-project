/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
/* AI usage: Static analysis regression tests: Fable 5.2, token count
   unavailable */
package com.perihelionApi.progress;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.convention.TestBean;

import com.perihelionApi.ApiTestSupport;

/** Integration tests for the academic progress report. */
class ProgressApiTest extends ApiTestSupport {

    @TestBean(methodName = "fixedClock")
    private Clock progressClock;

    static Clock fixedClock() {
        return Clock.fixed(Instant.parse("2026-11-16T12:00:00Z"),
                ZoneOffset.UTC);
    }

    @Test
    void combinesCompletionGradeTrendAndRemainingWorkload() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        long early = createCoursework(course, "ASSIGNMENT",
                "2026-11-01T00:00:00Z");
        long midpoint = createCoursework(course, "ASSIGNMENT",
                "2026-11-15T00:00:00Z");
        long late = createCoursework(course, "ASSIGNMENT",
                "2026-11-16T00:00:00Z");
        long missing = createCoursework(course, "ASSIGNMENT",
                "2026-11-16T12:00:00Z");
        createCoursework(course, "ASSIGNMENT", "2026-11-30T23:59:59Z");
        createCoursework(course, "ASSIGNMENT", "2026-12-01T00:00:00Z");
        createSubmission(createEnrollment(course), missing);

        recordGrade(submitAt(enrollment, early, "2026-11-01T00:00:00Z"), 0);
        recordGrade(createSubmission(enrollment, midpoint), 80);
        long lateSubmission = submitAt(enrollment, late,
                "2026-11-16T00:00:01Z");
        recordGrade(lateSubmission, 90);

        String path = "/api/enrollments/" + enrollment
                + "/progress?from=2026-11-01&to=2026-11-30";
        mvc().perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.enrollmentId").value(enrollment))
                .andExpect(jsonPath("$.itemsDue").value(5))
                .andExpect(jsonPath("$.itemsWithElapsedDeadlines").value(4))
                .andExpect(jsonPath("$.onTimeSubmissionCount").value(2))
                .andExpect(jsonPath("$.onTimeCompletionRate").value(0.5))
                .andExpect(jsonPath("$.averageGradePercentage").value(56.67))
                .andExpect(jsonPath("$.gradeChangePercentagePoints").value(50))
                .andExpect(jsonPath("$.weeklyWorkload.length()").value(6))
                .andExpect(jsonPath("$.weeklyWorkload[0].score").value(0))
                .andExpect(jsonPath("$.hardestWeek.weekStart")
                        .value("2026-11-16"))
                .andExpect(jsonPath("$.hardestWeek.score").value(3));

        recordGrade(lateSubmission, 75);
        mvc().perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.averageGradePercentage").value(51.67))
                .andExpect(jsonPath("$.gradeChangePercentagePoints").value(35));
    }

    @Test
    void returnsNullForUnavailableMetrics() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        long item = createCoursework(course, "ASSIGNMENT",
                "2026-11-16T13:00:00Z");
        recordGrade(createSubmission(enrollment, item), 50);
        String path = "/api/enrollments/" + enrollment + "/progress";
        mvc().perform(get(path + "?from=2026-11-16&to=2026-11-16"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemsDue").value(1))
                .andExpect(jsonPath("$.itemsWithElapsedDeadlines").value(0))
                .andExpect(jsonPath("$.onTimeCompletionRate").doesNotExist())
                .andExpect(jsonPath("$.averageGradePercentage").value(50))
                .andExpect(jsonPath("$.gradeChangePercentagePoints")
                        .doesNotExist())
                .andExpect(jsonPath("$.hardestWeek").doesNotExist());
        mvc().perform(get(path + "?from=2026-11-17&to=2026-11-18"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemsDue").value(0))
                .andExpect(jsonPath("$.averageGradePercentage")
                        .doesNotExist());
    }

    @Test
    void validatesRangeAndEnrollment() throws Exception {
        String path = "/api/enrollments/" + UNKNOWN_ID + "/progress";
        mvc().perform(get(path + "?from=2026-11-01&to=2026-11-30"))
                .andExpect(status().isNotFound());
        mvc().perform(get(path + "?from=2026-11-01"))
                .andExpect(status().isBadRequest());
        mvc().perform(get(path + "?from=2026-11-31&to=2026-11-30"))
                .andExpect(status().isBadRequest());
        mvc().perform(get(path + "?from=2026-11-30&to=2026-11-01"))
                .andExpect(status().isBadRequest());
    }

    // Static analysis finding AI-2: a range of any length was accepted, and
    // a far-future year ended in a 500. Partitions of the range length: 366
    // days, on the limit (valid); 367 days, just over it (invalid); a year
    // far outside the calendar (invalid).
    @Test
    void limitsTheRangeTo366Days() throws Exception {
        String path = "/api/enrollments/" + createEnrollment(createCourse())
                + "/progress";
        mvc().perform(get(path).param("from", "2026-01-01")
                .param("to", "2027-01-01"))
                .andExpect(status().isOk());
        for (String to : new String[] {"2027-01-02", "+999999999-12-31"}) {
            mvc().perform(get(path).param("from", "2026-01-01")
                    .param("to", to))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(
                            "range must not cover more than 366 days"));
        }
    }

    // Finding AI-2 of the static analysis after run: with from and to both
    // on the largest date there is, the range was short enough to pass and
    // the day arithmetic overflowed into a 500. Partitions of the dates:
    // 0001-01-01 and 9999-12-31, on the limits (valid); 0000-12-31,
    // +10000-01-01 and the largest date (invalid).
    @Test
    void limitsDatesToFourDigitYears() throws Exception {
        String path = "/api/enrollments/" + createEnrollment(createCourse())
                + "/progress";
        for (String day : new String[] {"0001-01-01", "9999-12-31"}) {
            mvc().perform(get(path).param("from", day).param("to", day))
                    .andExpect(status().isOk());
        }
        for (String day : new String[] {"0000-12-31", "+10000-01-01",
                "+999999999-12-31"}) {
            mvc().perform(get(path).param("from", day).param("to", day))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(
                            "dates must be from 0001-01-01 through "
                                    + "9999-12-31"));
        }
    }

    private long submitAt(final long enrollment, final long coursework,
            final String timestamp) throws Exception {
        return idOf(postJson("/api/submissions",
                submissionJson(enrollment, coursework, timestamp)));
    }

    private void recordGrade(final long submission, final int grade)
            throws Exception {
        putJson("/api/submissions/" + submission + "/grade",
                "{\"grade\":" + grade + "}").andExpect(status().isOk());
    }
}
