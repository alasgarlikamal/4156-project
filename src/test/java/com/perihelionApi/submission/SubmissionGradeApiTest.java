/* AI usage: OpenAI GPT-6.2, token count unavailable. */
package com.perihelionApi.submission;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import com.perihelionApi.ApiTestSupport;

/** Integration tests for recording and replacing submission grades. */
class SubmissionGradeApiTest extends ApiTestSupport {

    /** Submission API path. */
    private static final String PATH = "/api/submissions/";

    private long newSubmission() throws Exception {
        long course = createCourse();
        return createSubmission(createEnrollment(course),
                createCoursework(course));
    }

    @Test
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
    void missingSubmissionReturnsNotFound() throws Exception {
        putJson(PATH + UNKNOWN_ID + "/grade", "{\"grade\":90}")
                .andExpect(status().isNotFound());
    }

    @Test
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
}
