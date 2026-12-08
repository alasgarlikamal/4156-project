/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
/* AI usage: Static analysis regression tests: Fable 5.2, token count
   unavailable */
/* AI usage: Test partition documentation: Fable 5.2, token count unavailable */
package com.perihelionApi.progress;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.convention.TestBean;

import com.perihelionApi.ApiTestSupport;

/**
 * API tests for {@code GET /api/enrollments/{id}/progress}. The whole
 * application runs with one test double, a fixed {@link Clock}. Reuse: the
 * cases of {@link ProgressServiceTest} are repeated with the real services,
 * repositories and SQLite.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Enrollment id: I1 existing (valid); I2 unknown; I3 not a number; I4
 *     zero or negative (all invalid).</li>
 * <li>from and to as sent: Q1 both calendar dates (valid); Q2 one of them
 *     missing; Q3 not a calendar date (both invalid).</li>
 * <li>Range order: O1 from before to; O2 from equal to to, on the limit (both
 *     valid); O3 from after to, by one day, just above it (invalid).</li>
 * <li>Range length: L1 up to 365 days, just below the limit; L2 366 days,
 *     on the limit (both valid); L3 367 days, just above it; L4 a year far
 *     outside the calendar (both invalid).</li>
 * <li>Dates: Y1 0001-01-01 and 9999-12-31, on the limits (valid); Y2
 *     0000-12-31 and +10000-01-01, just outside them; Y3 the largest date
 *     there is (both invalid).</li>
 * <li>Coursework deadline against the range, in UTC: D1 on from; D2 on to;
 *     D3 the day after to, just above the range; D4 the day before from,
 *     just below it; D5 inside (all valid).</li>
 * <li>Coursework deadline against the report time: T1 before it; T2
 *     exactly at it; T3 after it (all valid).</li>
 * <li>Submission of an elapsed item against its deadline: U1 before it; U2
 *     exactly at it; U3 one second after it; U4 none by this enrollment
 *     (all valid).</li>
 * <li>Elapsed deadlines: E1 none; E2 one or more (both valid).</li>
 * <li>Recorded grades due in the range: G1 none; G2 in one half of the
 *     range only; G3 in both halves, just below and just above the middle;
 *     G4 a grade replaced after a first read (all valid).</li>
 * <li>Remaining workload in the range: W1 none; W2 some (both valid).</li>
 * </ul>
 */
@DisplayName("GET /api/enrollments/{id}/progress")
class ProgressApiTest extends ApiTestSupport {

    @TestBean(methodName = "fixedClock")
    private Clock progressClock;

    static Clock fixedClock() {
        return Clock.fixed(Instant.parse("2026-11-16T12:00:00Z"),
                ZoneOffset.UTC);
    }

    @Test
    @DisplayName("I1 Q1 O1 L1 D1 D2 D3 D5 T1 T2 T3 U1 U2 U3 U4 E2 G3 G4 W2: "
            + "reports completion, grade trend and remaining workload")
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
    @DisplayName("O2 D4 T3 E1 G1 G2 W1: metrics that cannot be "
            + "computed are null")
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
    @DisplayName("I2 Q2 Q3 O3: an unknown enrollment returns 404; an "
            + "invalid range returns 400")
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
    // a far-future year ended in a 500.
    @Test
    @DisplayName("L2 L3 L4: 366 days are accepted; 367 and a far-future "
            + "year return 400")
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
    // the day arithmetic overflowed into a 500.
    @Test
    @DisplayName("O2 Y1 Y2 Y3: only dates from 0001-01-01 through "
            + "9999-12-31 are accepted")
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

    @Test
    @DisplayName("I3 I4: a non-numeric id returns 400; zero and negative "
            + "ids return 404")
    void rejectsIdsThatAreNotPositiveNumbers() throws Exception {
        String range = "/progress?from=2026-11-01&to=2026-11-30";
        mvc().perform(get("/api/enrollments/abc" + range))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Invalid value for enrollmentId"));
        for (String id : new String[] {"0", "-1"}) {
            mvc().perform(get("/api/enrollments/" + id + range))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    @DisplayName("O3: a range reversed by one day returns 400")
    void rejectsRangeReversedByOneDay() throws Exception {
        String path = "/api/enrollments/" + createEnrollment(createCourse())
                + "/progress";
        mvc().perform(get(path).param("from", "2026-11-17")
                .param("to", "2026-11-16"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("from must be on or before to"));
    }

    @Test
    @DisplayName("L1: a range of 365 days, just under the limit, is "
            + "accepted")
    void acceptsRangeOf365Days() throws Exception {
        String path = "/api/enrollments/" + createEnrollment(createCourse())
                + "/progress";
        mvc().perform(get(path).param("from", "2026-01-01")
                .param("to", "2026-12-31"))
                .andExpect(status().isOk());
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
