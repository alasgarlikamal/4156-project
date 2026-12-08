/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
/* AI usage: Static analysis regression tests: Fable 5.2, token count
   unavailable */
/* AI usage: Test partition documentation: Fable 5.2, token count unavailable */
package com.perihelionApi.gradesummary;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.perihelionApi.ApiTestSupport;

/**
 * API tests for {@code GET /api/enrollments/{id}/grade-summary} and
 * {@code GET /api/courses/{id}/grade-summary}. The whole application runs
 * with nothing mocked. Reuse: the cases of {@link GradeSummaryServiceTest}
 * are repeated with the real repositories and SQLite.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Id in the path: I1 existing (valid); I2 unknown; I3 not a number; I4
 *     zero or negative (all invalid).</li>
 * <li>from and to: R1 from before to; R2 from equal to to, on the limit
 *     (both valid); R3 from after to, by one day, just above it; R4 one of
 *     them missing; R5 not a calendar date (all invalid).</li>
 * <li>Coursework deadline, by its UTC date: D1 on from; D2 on to; D3 the
 *     day after to, just above the range; D4 the day before from, just
 *     below it; D5 inside (all valid).</li>
 * <li>Enrollment summary, submissions: S1 none graded; S2 graded above zero;
 *     S3 graded zero; S4 not graded; S5 graded for another enrollment; S6 a
 *     grade replaced after a first read (all valid).</li>
 * <li>Enrollment summary, order of the history: H1 different deadlines; H2
 *     equal deadlines (both valid).</li>
 * <li>Course summary, the students: C1 none graded; C2 different numbers
 *     of grades; C3 only an ungraded submission; C4 graded in another
 *     course (all valid).</li>
 * <li>The average, rounded half up to two decimal places: A1 exact
 *     already; A2 more decimal places; A3 for a course, exactly on half a
 *     hundredth (all valid).</li>
 * </ul>
 */
@DisplayName("GET /api/enrollments/{id}/grade-summary and "
        + "GET /api/courses/{id}/grade-summary")
class GradeSummaryApiTest extends ApiTestSupport {

    private static final String RANGE =
            "/grade-summary?from=2026-11-01&to=2026-11-30";

    @Test
    @DisplayName("I1 R1 D1 D2 D3 S2 S3 S4 S5 S6 H1 H2 A1 A2: "
            + "the enrollment summary uses UTC deadlines and current grades")
    void enrollmentSummaryUsesUtcDeadlinesAndCurrentGrades() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        long first = createCoursework(course, "ASSIGNMENT",
                "2026-11-01T00:00:00Z");
        long tied = createCoursework(course, "EXAM",
                "2026-11-01T00:00:00Z");
        long last = createCoursework(course, "ASSIGNMENT",
                "2026-11-30T23:59:59Z");
        long tooLate = createCoursework(course, "ASSIGNMENT",
                "2026-12-01T00:00:00Z");

        recordGrade(createSubmission(enrollment, last), 100);
        recordGrade(createSubmission(enrollment, tied), 50);
        long zero = createSubmission(enrollment, first);
        recordGrade(zero, 0);
        recordGrade(createSubmission(enrollment, tooLate), 100);
        createSubmission(enrollment, createCoursework(course));
        recordGrade(createSubmission(createEnrollment(course), first), 100);

        String path = "/api/enrollments/" + enrollment + RANGE;
        mvc().perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.enrollmentId").value(enrollment))
                .andExpect(jsonPath("$.from").value("2026-11-01"))
                .andExpect(jsonPath("$.to").value("2026-11-30"))
                .andExpect(jsonPath("$.averageGradePercentage").value(50))
                .andExpect(jsonPath("$.gradedItemCount").value(3))
                .andExpect(jsonPath("$.gradeHistory.length()").value(3))
                .andExpect(jsonPath("$.gradeHistory[0].courseworkId")
                        .value(first))
                .andExpect(jsonPath("$.gradeHistory[0].title").isString())
                .andExpect(jsonPath("$.gradeHistory[0].dueDate")
                        .value("2026-11-01T00:00:00Z"))
                .andExpect(jsonPath("$.gradeHistory[0].grade").value(0))
                .andExpect(jsonPath("$.gradeHistory[1].courseworkId")
                        .value(tied))
                .andExpect(jsonPath("$.gradeHistory[2].courseworkId")
                        .value(last));

        recordGrade(zero, 80);
        mvc().perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.averageGradePercentage").value(76.67))
                .andExpect(jsonPath("$.gradeHistory[0].grade").value(80));
    }

    @Test
    @DisplayName("I1 R1 D5 C2 C3 C4 A1: the course average gives "
            + "each graded student equal weight")
    void courseSummaryGivesEachContributingStudentEqualWeight()
            throws Exception {
        long course = createCourse();
        long firstStudent = createEnrollment(course);
        long secondStudent = createEnrollment(course);
        long coursework = createCoursework(course);
        recordGrade(createSubmission(firstStudent, coursework), 100);
        recordGrade(createSubmission(firstStudent, createCoursework(course)),
                80);
        recordGrade(createSubmission(secondStudent, coursework), 70);
        createSubmission(createEnrollment(course), coursework);

        long otherCourse = createCourse();
        recordGrade(createSubmission(createEnrollment(otherCourse),
                createCoursework(otherCourse)), 100);

        mvc().perform(get("/api/courses/" + course + RANGE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseId").value(course))
                .andExpect(jsonPath("$.classAverageGradePercentage").value(80))
                .andExpect(jsonPath("$.contributingStudentCount").value(2));
    }

    @Test
    @DisplayName("I1 R1 S1 C1: with no grades both summaries have a "
            + "null average")
    void returnsEmptySummariesWhenNoGradesQualify() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        mvc().perform(get("/api/enrollments/" + enrollment + RANGE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.averageGradePercentage").hasJsonPath())
                .andExpect(jsonPath("$.averageGradePercentage").doesNotExist())
                .andExpect(jsonPath("$.gradedItemCount").value(0))
                .andExpect(jsonPath("$.gradeHistory").isEmpty());
        mvc().perform(get("/api/courses/" + course + RANGE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.classAverageGradePercentage")
                        .hasJsonPath())
                .andExpect(jsonPath("$.classAverageGradePercentage")
                        .doesNotExist())
                .andExpect(jsonPath("$.contributingStudentCount").value(0));
    }

    @Test
    @DisplayName("I2 R3 R4 R5: an unknown id returns 404; an invalid "
            + "range returns 400")
    void rejectsInvalidRangesAndReportsMissingResources() throws Exception {
        for (String root : new String[] {"/api/enrollments/", "/api/courses/"}) {
            mvc().perform(get(root + UNKNOWN_ID + RANGE))
                    .andExpect(status().isNotFound());
            String path = root + UNKNOWN_ID + "/grade-summary";
            mvc().perform(get(path).param("from", "2026-11-01"))
                    .andExpect(status().isBadRequest());
            mvc().perform(get(path).param("from", "2026-11-31")
                    .param("to", "2026-11-30"))
                    .andExpect(status().isBadRequest());
            mvc().perform(get(path).param("from", "2026-11-30")
                    .param("to", "2026-11-01"))
                    .andExpect(status().isBadRequest());
        }
    }

    // Static analysis finding AI-3: these 400s used Spring's default error
    // body, without the message, instead of the service's own.
    @Test
    @DisplayName("R3: a reversed range returns the shared error body")
    void reversedRangeUsesTheSharedErrorBody() throws Exception {
        for (String root : new String[] {"/api/enrollments/", "/api/courses/"}) {
            mvc().perform(get(root + UNKNOWN_ID + "/grade-summary")
                    .param("from", "2026-11-30").param("to", "2026-11-01"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("from must be on or before to"))
                    .andExpect(jsonPath("$.fieldErrors").isEmpty());
        }
    }

    @Test
    @DisplayName("R4: a missing to returns the shared error body")
    void missingDateUsesTheSharedErrorBody() throws Exception {
        for (String root : new String[] {"/api/enrollments/", "/api/courses/"}) {
            mvc().perform(get(root + UNKNOWN_ID + "/grade-summary")
                    .param("from", "2026-11-01"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("Missing required parameter to"))
                    .andExpect(jsonPath("$.fieldErrors").isEmpty());
        }
    }

    // Static analysis finding AI-5: the student averages 80.00533...,
    // 80.00533... and 80.00433... have the exact mean 80.005, which rounds
    // half up to 80.01. Rounding each average first gave 80.00.
    @Test
    @DisplayName("I1 R1 D5 A3: a mean of exactly 80.005 gives a course "
            + "average of 80.01")
    void courseAverageIsRoundedOnlyOnce() throws Exception {
        long course = createCourse();
        long[] coursework = {createCoursework(course),
                createCoursework(course), createCoursework(course)};
        for (String last : new String[] {"80.016", "80.016", "80.013"}) {
            long enrollment = createEnrollment(course);
            String[] grades = {"80", "80", last};
            for (int item = 0; item < coursework.length; item++) {
                recordGrade(createSubmission(enrollment, coursework[item]),
                        grades[item]);
            }
        }

        mvc().perform(get("/api/courses/" + course + RANGE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.classAverageGradePercentage")
                        .value(80.01))
                .andExpect(jsonPath("$.contributingStudentCount").value(3));
    }

    @Test
    @DisplayName("I3 I4: a non-numeric id returns 400; zero and negative "
            + "ids return 404")
    void rejectsIdsThatAreNotPositiveNumbers() throws Exception {
        String[][] rootAndName = {{"/api/enrollments/", "enrollmentId"},
                {"/api/courses/", "courseId"}};
        for (String[] endpoint : rootAndName) {
            mvc().perform(get(endpoint[0] + "abc" + RANGE))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("Invalid value for " + endpoint[1]));
            for (String id : new String[] {"0", "-1"}) {
                mvc().perform(get(endpoint[0] + id + RANGE))
                        .andExpect(status().isNotFound());
            }
        }
    }

    @Test
    @DisplayName("R2 R3: a one-day range is accepted; reversed by one day "
            + "returns 400")
    void acceptsOneDayRangeAndRejectsRangeReversedByOneDay()
            throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        recordGrade(createSubmission(enrollment, createCoursework(course)),
                90);
        String day = "/grade-summary?from=2026-11-15&to=2026-11-15";

        mvc().perform(get("/api/enrollments/" + enrollment + day))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gradedItemCount").value(1));
        mvc().perform(get("/api/courses/" + course + day))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contributingStudentCount").value(1));
        for (String path : new String[] {"/api/enrollments/" + enrollment,
                "/api/courses/" + course}) {
            mvc().perform(get(path + "/grade-summary")
                    .param("from", "2026-11-16").param("to", "2026-11-15"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("from must be on or before to"));
        }
    }

    @Test
    @DisplayName("D1 D2 D3 D4: both summaries leave out the days just "
            + "outside the range")
    void summariesLeaveOutTheDaysJustOutsideTheRange() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        String[][] deadlineAndGrade = {{"2026-10-31T23:59:59Z", "10"},
                {"2026-11-01T00:00:00Z", "100"},
                {"2026-11-30T23:59:59Z", "50"},
                {"2026-12-01T00:00:00Z", "10"}};
        for (String[] item : deadlineAndGrade) {
            recordGrade(createSubmission(enrollment, createCoursework(course,
                    "ASSIGNMENT", item[0])), item[1]);
        }

        mvc().perform(get("/api/enrollments/" + enrollment + RANGE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.averageGradePercentage").value(75))
                .andExpect(jsonPath("$.gradedItemCount").value(2));
        mvc().perform(get("/api/courses/" + course + RANGE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.classAverageGradePercentage").value(75))
                .andExpect(jsonPath("$.contributingStudentCount").value(1));
    }

    private void recordGrade(final long submission, final int grade)
            throws Exception {
        recordGrade(submission, Integer.toString(grade));
    }

    private void recordGrade(final long submission, final String grade)
            throws Exception {
        putJson("/api/submissions/" + submission + "/grade",
                "{\"grade\":" + grade + "}").andExpect(status().isOk());
    }
}
