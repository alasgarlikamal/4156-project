/* AI usage: OpenAI GPT-6.2, token count unavailable. */
/* AI usage: Test partition documentation: Fable 5.2, token count unavailable */
package com.perihelionApi.submission;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.perihelionApi.ApiTestSupport;

/**
 * API tests for {@code PUT /api/submissions/{id}/grade}, through the whole
 * application with nothing mocked.
 *
 * <p>Reuse: the tests repeat the grade cases of
 * {@link SubmissionControllerTest} and {@link SubmissionServiceTest} with
 * the real service, repositories and SQLite.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>id: I1 an existing submission (valid); I2 unknown (invalid).</li>
 * <li>Body: B1 a numeric grade (valid); B2 grade missing; B3 grade null;
 *     B4 grade not a number; B5 not JSON (all invalid).</li>
 * <li>grade: V1 between the limits; V2 0, on the lower limit; V3 100, on
 *     the upper limit (all valid); V4 -0.1, just below the lower limit; V5
 *     100.1, just above the upper limit (both invalid).</li>
 * <li>Grade stored before the request: S1 none; S2 one (all valid).</li>
 * <li>{@code PUT /api/submissions/{id}} on a graded submission: R1 the
 *     same enrollment and coursework; R2 other coursework; R3 another
 *     enrollment (all valid).</li>
 * </ul>
 */
class SubmissionGradeApiTest extends ApiTestSupport {

    /** Submission API path. */
    private static final String PATH = "/api/submissions/";

    private long newSubmission() throws Exception {
        long course = createCourse();
        return createSubmission(createEnrollment(course),
                createCoursework(course));
    }

    @Test
    @DisplayName("I1 B1 V1 V2 V3 S1 S2: a grade is recorded, read back and "
            + "replaced")
    void recordsAndReplacesGrade() throws Exception {
        long id = newSubmission();
        String path = PATH + id;
        mvc().perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.grade").doesNotExist());
        putJson(path + "/grade", "{\"grade\":95.5}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.grade").value(95.5));
        mvc().perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.grade").value(95.5));
        for (int grade : new int[] {0, 100, 100}) {
            putJson(path + "/grade", "{\"grade\":" + grade + "}")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.grade").value((double) grade));
        }
        mvc().perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.grade").value(100.0));
    }

    @Test
    @DisplayName("I1 B2 B3 B4 B5 V4 V5: an invalid grade or body returns 400 "
            + "and changes nothing")
    void rejectsInvalidGradesWithoutChangingStoredGrade() throws Exception {
        String path = PATH + newSubmission();
        putJson(path + "/grade", "{\"grade\":75}")
                .andExpect(status().isOk());
        String[] invalid = {"{}", "{\"grade\":null}", "{\"grade\":-0.1}",
                "{\"grade\":100.1}", "{\"grade\":\"invalid\"}", "{"};
        for (String body : invalid) {
            putJson(path + "/grade", body)
                    .andExpect(status().isBadRequest());
            mvc().perform(get(path)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.grade").value(75.0));
        }
    }

    @Test
    @DisplayName("I2: a grade for an unknown submission returns 404")
    void missingSubmissionReturnsNotFound() throws Exception {
        putJson(PATH + UNKNOWN_ID + "/grade", "{\"grade\":90}")
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("R1 R2: an update keeps the grade unless the coursework "
            + "changes")
    void preservesGradeForSameCourseworkAndClearsOnReassignment()
            throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        long coursework = createCoursework(course);
        long id = createSubmission(enrollment, coursework);
        String path = PATH + id;
        putJson(path + "/grade", "{\"grade\":88}")
                .andExpect(status().isOk());
        putJson(path, submissionJson(enrollment, coursework, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grade").value(88.0));
        putJson(path, submissionJson(enrollment, createCoursework(course),
                null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.grade").doesNotExist());
        mvc().perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.grade").doesNotExist());
    }

    @Test
    @DisplayName("R3: moving a graded submission to another enrollment "
            + "clears the grade")
    void clearsGradeWhenEnrollmentChanges() throws Exception {
        long course = createCourse();
        long coursework = createCoursework(course);
        long id = createSubmission(createEnrollment(course), coursework);
        String path = PATH + id;
        putJson(path + "/grade", "{\"grade\":88}")
                .andExpect(status().isOk());
        putJson(path, submissionJson(createEnrollment(course), coursework,
                null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.grade").doesNotExist());
        mvc().perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.grade").doesNotExist());
    }
}
