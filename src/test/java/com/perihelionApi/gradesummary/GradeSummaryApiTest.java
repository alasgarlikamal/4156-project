/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
/* AI usage: Static analysis regression tests: Fable 5.2, token count
   unavailable */
package com.perihelionApi.gradesummary;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import com.perihelionApi.ApiTestSupport;

/** Integration tests for enrollment and course grade summaries. */
class GradeSummaryApiTest extends ApiTestSupport {

    private static final String RANGE =
            "/grade-summary?from=2026-11-01&to=2026-11-30";

    @Test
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
