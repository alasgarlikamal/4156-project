/*
    AI usage: Course API Tests: Opus 5.5, ~134K tokens
    AI usage: Static analysis regression tests: Fable 5.2,
    token count unavailable
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.course;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

import com.perihelionApi.ApiTestSupport;

/**
 * Full-application API tests for {@code /api/courses}, written from the API
 * description, with nothing mocked.
 *
 * <p>Each test creates its own courses, and any enrollments, coursework or
 * sessions it needs, over HTTP, so no test depends on another test, on the
 * order the tests run in, or on the rows already in the database.
 *
 * <p>Most tests repeat a case of {@link CourseServiceTest} or
 * {@link CourseControllerTest} with the real service, repositories and SQLite.
 */
@DisplayName("Courses API")
class CourseApiTest extends ApiTestSupport {

    /** Base path of the course endpoints. */
    private static final String PATH = "/api/courses";

    /** First day of the term most tests use. */
    private static final LocalDate TERM_START = LocalDate.of(2026, 9, 1);

    /** Last day of the term most tests use. */
    private static final LocalDate TERM_END = LocalDate.of(2026, 12, 20);

    /** The valid code the description gives as its example. */
    private static final String CODE = "COMS W4156";

    /** A second valid code, different from {@link #CODE}. */
    private static final String OTHER_CODE = "ENGI E1006";

    /** Error message when the course does not exist. */
    private static final String COURSE_NOT_FOUND = "Course not found";

    /** Error message when a delete is blocked by coursework. */
    private static final String HAS_COURSEWORK =
            "Course cannot be deleted while coursework exists";

    /** Error message when a delete is blocked by a course session. */
    private static final String HAS_SESSIONS =
            "Course cannot be deleted while sessions exist";

    /** Error message when a delete is blocked by an enrollment. */
    private static final String HAS_ENROLLMENTS =
            "Course cannot be deleted while enrollments exist";

    /** Error message for a bean-validation failure. */
    private static final String VALIDATION_FAILED = "Validation failed";

    /** Field error for a term longer than 366 days. */
    private static final String TERM_TOO_LONG =
            "term must not cover more than 366 days";

    /** Error message for an id in the path that is not a number. */
    private static final String INVALID_ID = "Invalid value for id";

    /** The message when termStart is not before termEnd. */
    private static final String BAD_TERM =
            "termStart must be earlier than termEnd";

    /**
     * Returns the path of one course.
     *
     * @param id the course id
     * @return the path, such as {@code /api/courses/7}
     */
    private static String pathOf(final long id) {
        return PATH + "/" + id;
    }

    /**
     * Returns an id as an int. JsonPath reads a number that fits in an int
     * as an Integer, so Hamcrest matchers such as {@code hasItem} must be
     * given an int to find it.
     *
     * @param id the id
     * @return the same id as an int
     */
    private static int jsonInt(final long id) {
        return Math.toIntExact(id);
    }

    /**
     * Sends a GET request for one course.
     *
     * @param id the course id
     * @return the result, for assertions
     * @throws Exception if the request cannot be sent
     */
    private ResultActions getCourse(final long id) throws Exception {
        return mvc().perform(get(pathOf(id)));
    }

    /**
     * Checks with a GET request that a course is stored with the given
     * fields.
     *
     * @param id the course id
     * @param title the expected title
     * @param code the expected code, or null when none is stored
     * @param termStart the expected first day of the term
     * @param termEnd the expected last day of the term
     * @throws Exception if the request cannot be sent or a check fails
     */
    private void assertStored(final long id, final String title,
            final String code, final LocalDate termStart,
            final LocalDate termEnd) throws Exception {
        getCourse(id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.title").value(title))
                .andExpect(jsonPath("$.termStart").value(termStart.toString()))
                .andExpect(jsonPath("$.termEnd").value(termEnd.toString()));
    }

    /**
     * Tests for POST /api/courses, which creates a course.
     *
     * <p>Partitions:
     * <ul>
     * <li>code: C1 absent; C2 empty; C3 in the form COMS W4156 (all
     *     valid).</li>
     * <li>title: T1 nonblank, up to 255 characters (valid).</li>
     * <li>termStart and termEnd: D1 both present (valid).</li>
     * <li>Term order: O1 termStart before termEnd (valid); O2 termStart the
     *     day after termEnd, just above the limit (invalid).</li>
     * <li>Term length, counting both dates: L1 below the limit (valid); L2
     *     366 days, on the limit (valid); L3 367 days, just above the limit
     *     (invalid).</li>
     * </ul>
     */
    @Nested
    @DisplayName("POST /api/courses")
    class Create {

        @Test
        @DisplayName("C3 T1 D1 O1 L1: code \"COMS W4156\" is accepted and "
                + "returned")
        void exampleCodeIsAccepted() throws Exception {
            String title = unique("Course");

            ResultActions result = postJson(PATH,
                    courseJson(title, CODE, TERM_START, TERM_END));

            result.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.code").value(CODE));
            assertStored(idOf(result), title, CODE, TERM_START, TERM_END);
        }

        @Test
        @DisplayName("C2: an empty code is accepted and stored as null")
        void emptyCodeIsStoredAsNull() throws Exception {
            String title = unique("Course");

            ResultActions result = postJson(PATH,
                    courseJson(title, "", TERM_START, TERM_END));

            result.andExpect(status().isCreated());
            assertStored(idOf(result), title, null, TERM_START, TERM_END);
        }

        @Test
        @DisplayName("O2: termStart after termEnd returns 400 naming "
                + "termRangeValid")
        void termStartAfterEndReturns400() throws Exception {
            String body = courseJson(unique("Course"), null,
                    LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 20));

            ResultActions result = postJson(PATH, body);

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(VALIDATION_FAILED))
                    .andExpect(jsonPath("$.fieldErrors.termRangeValid")
                            .value(BAD_TERM));
        }
    }

    /**
     * Tests for the term length limit, static analysis finding AI-6: a term
     * of any length was accepted, and the calendar export writes one event
     * per meeting day of the term.
     */
    @Nested
    @DisplayName("POST and PUT /api/courses term length")
    class TermLength {

        private static final LocalDate START = LocalDate.of(2026, 1, 1);

        @Test
        @DisplayName("C1 L2: a term of exactly 366 days is accepted")
        void termOf366DaysIsAccepted() throws Exception {
            String title = unique("Course");
            LocalDate end = LocalDate.of(2027, 1, 1);

            ResultActions result = postJson(PATH,
                    courseJson(title, null, START, end));

            result.andExpect(status().isCreated());
            assertStored(idOf(result), title, null, START, end);
        }

        @Test
        @DisplayName("L3: a term of 367 days returns 400 naming "
                + "termWithinLimit")
        void termOf367DaysReturns400() throws Exception {
            String body = courseJson(unique("Course"), null, START,
                    LocalDate.of(2027, 1, 2));

            postJson(PATH, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(VALIDATION_FAILED))
                    .andExpect(jsonPath("$.fieldErrors.termWithinLimit")
                            .value(TERM_TOO_LONG));
        }

        @Test
        @DisplayName("U1 B2: PUT cannot stretch a term past the limit "
                + "either")
        void updateToLongerTermReturns400AndChangesNothing()
                throws Exception {
            String title = unique("Course");
            long id = createCourse(title, null, TERM_START, TERM_END);

            putJson(PATH + "/" + id, courseJson(title, null, TERM_START,
                    LocalDate.of(9999, 12, 31)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.termWithinLimit")
                            .value(TERM_TOO_LONG));

            assertStored(id, title, null, TERM_START, TERM_END);
        }
    }

    /**
     * Tests for GET /api/courses, with and without filters.
     *
     * <p>Partitions:
     * <ul>
     * <li>title filter: F1 not sent; F2 a fragment in any letter case; F3 a
     *     fragment whose case differs in an accented letter (all valid).</li>
     * <li>code filter: K1 not sent; K2 a code (all valid).</li>
     * <li>Stored course, against the filters: S1 matches all; S2 has another
     *     code or none; S3 has a title without the fragment (all valid).</li>
     * </ul>
     */
    @Nested
    @DisplayName("GET /api/courses")
    class ListCourses {

        @Test
        @DisplayName("F2 K1 S1 S3: title filter is a case-insensitive "
                + "substring match")
        void titleFilterIsCaseInsensitiveSubstring() throws Exception {
            String token = unique("Topic");
            long match = createCourse("Intro to " + token + " Basics", null,
                    TERM_START, TERM_END);
            long other = createCourse();
            String query = token.toUpperCase(Locale.ROOT);

            ResultActions result =
                    mvc().perform(get(PATH).param("title", query));

            result.andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].id", hasItem(jsonInt(match))))
                    .andExpect(jsonPath("$[*].id",
                            not(hasItem(jsonInt(other)))));
        }

        // Static analysis finding AI-7: SQLite's upper() only changes
        // ASCII letters, so a title with an accented capital was not found.
        @Test
        @DisplayName("F3 K1 S1: title filter ignores case for accented "
                + "letters too")
        void titleFilterIgnoresCaseOutsideAscii() throws Exception {
            String token = unique("Topic");
            long match = createCourse("\u00c9tudes " + token, null,
                    TERM_START, TERM_END);

            ResultActions result = mvc().perform(get(PATH)
                    .param("title", "\u00e9tudes " + token));

            result.andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].id", hasItem(jsonInt(match))));
        }

        @Test
        @DisplayName("F1 K2 S1 S2: code filter alone returns only courses "
                + "with that code")
        void codeFilterAloneIsExactMatch() throws Exception {
            long match = createCourse(unique("Course"), CODE, TERM_START,
                    TERM_END);
            long otherCode = createCourse(unique("Course"), OTHER_CODE,
                    TERM_START, TERM_END);
            long noCode = createCourse();

            ResultActions result =
                    mvc().perform(get(PATH).param("code", CODE));

            result.andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].id", hasItem(jsonInt(match))))
                    .andExpect(jsonPath("$[*].id",
                            not(hasItem(jsonInt(otherCode)))))
                    .andExpect(jsonPath("$[*].id",
                            not(hasItem(jsonInt(noCode)))));
        }

        @Test
        @DisplayName("F2 K2 S1 S2 S3: title and code filters together "
                + "must both match")
        void bothFiltersAreCombinedWithAnd() throws Exception {
            String token = unique("Both");
            long match = createCourse(token + " One", CODE, TERM_START,
                    TERM_END);
            long otherCode = createCourse(token + " Two", OTHER_CODE,
                    TERM_START, TERM_END);
            long otherTitle = createCourse(unique("Course"), CODE,
                    TERM_START, TERM_END);

            ResultActions result = mvc().perform(get(PATH)
                    .param("title", token).param("code", CODE));

            result.andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].id", hasItem(jsonInt(match))))
                    .andExpect(jsonPath("$[*].id",
                            not(hasItem(jsonInt(otherCode)))))
                    .andExpect(jsonPath("$[*].id",
                            not(hasItem(jsonInt(otherTitle)))));
        }
    }

    /**
     * Tests for GET /api/courses/{id}, which reads one course.
     *
     * <p>Partitions:
     * <ul>
     * <li>id: G1 stored (valid); G2 unknown; G3 not a number; G4 zero or
     *     negative (all invalid).</li>
     * </ul>
     */
    @Nested
    @DisplayName("GET /api/courses/{id}")
    class GetById {

        @Test
        @DisplayName("G1: existing course returns 200 with its fields")
        void existingCourseReturns200() throws Exception {
            String title = unique("Course");
            long id = createCourse(title, CODE, TERM_START, TERM_END);

            ResultActions result = getCourse(id);

            result.andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.code").value(CODE))
                    .andExpect(jsonPath("$.title").value(title))
                    .andExpect(jsonPath("$.termStart")
                            .value(TERM_START.toString()))
                    .andExpect(jsonPath("$.termEnd")
                            .value(TERM_END.toString()));
        }

        @Test
        @DisplayName("G2: id that does not exist returns 404")
        void unknownIdReturns404() throws Exception {
            ResultActions result = getCourse(UNKNOWN_ID);

            result.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value(COURSE_NOT_FOUND));
        }

        @Test
        @DisplayName("G3: id that is not a number returns 400")
        void invalidIdReturns400() throws Exception {
            ResultActions result = mvc().perform(get(PATH + "/abc"));

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_ID));
        }

        @ParameterizedTest(name = "id {0}")
        @ValueSource(longs = {0, -1})
        @DisplayName("G4: zero and negative ids return 404")
        void idBelowTheFirstReturns404(final long id) throws Exception {
            ResultActions result = getCourse(id);

            result.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value(COURSE_NOT_FOUND));
        }
    }

    /**
     * Tests for PUT /api/courses/{id}, which replaces every field.
     *
     * <p>Partitions:
     * <ul>
     * <li>id: U1 stored (valid); U2 unknown (invalid).</li>
     * <li>Body: B1 every field changed (valid); B2 a term far above the
     *     366-day limit (invalid).</li>
     * </ul>
     */
    @Nested
    @DisplayName("PUT /api/courses/{id}")
    class Update {

        @Test
        @DisplayName("U1 B1: valid request replaces every field, returns "
                + "200 and is stored")
        void validRequestReplacesEveryField() throws Exception {
            long id = createCourse(unique("Course"), CODE, TERM_START,
                    TERM_END);
            String title = unique("Renamed");
            LocalDate termStart = LocalDate.of(2027, 1, 19);
            LocalDate termEnd = LocalDate.of(2027, 5, 3);

            ResultActions result = putJson(pathOf(id),
                    courseJson(title, OTHER_CODE, termStart, termEnd));

            result.andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.code").value(OTHER_CODE))
                    .andExpect(jsonPath("$.title").value(title))
                    .andExpect(jsonPath("$.termStart")
                            .value(termStart.toString()))
                    .andExpect(jsonPath("$.termEnd")
                            .value(termEnd.toString()));
            assertStored(id, title, OTHER_CODE, termStart, termEnd);
        }

        @Test
        @DisplayName("U2: unknown course returns 404")
        void unknownCourseReturns404() throws Exception {
            String body = courseJson(unique("Course"), CODE, TERM_START,
                    TERM_END);

            ResultActions result = putJson(pathOf(UNKNOWN_ID), body);

            result.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value(COURSE_NOT_FOUND));
        }
    }

    /**
     * Tests for DELETE /api/courses/{id}.
     *
     * <p>Partitions:
     * <ul>
     * <li>id: X1 stored (valid); X2 unknown (invalid).</li>
     * <li>Records that depend on the course: N1 none (valid); N2 an
     *     enrollment; N3 coursework; N4 a session (all invalid).</li>
     * </ul>
     */
    @Nested
    @DisplayName("DELETE /api/courses/{id}")
    class Delete {

        @Test
        @DisplayName("X1 N1: existing course returns 204 with an empty "
                + "body, then GET returns 404")
        void existingCourseReturns204() throws Exception {
            long id = createCourse();

            ResultActions result = mvc().perform(delete(pathOf(id)));

            result.andExpect(status().isNoContent())
                    .andExpect(content().string(""));
            getCourse(id).andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("X2: unknown course returns 404")
        void unknownCourseReturns404() throws Exception {
            ResultActions result = mvc().perform(delete(pathOf(UNKNOWN_ID)));

            result.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value(COURSE_NOT_FOUND));
        }

        @Test
        @DisplayName("N2: course with an enrollment returns 409 and is kept")
        void withEnrollmentReturns409() throws Exception {
            String title = unique("Course");
            long id = createCourse(title, CODE, TERM_START, TERM_END);
            createEnrollment(id);

            ResultActions result = mvc().perform(delete(pathOf(id)));

            result.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(HAS_ENROLLMENTS));
            assertStored(id, title, CODE, TERM_START, TERM_END);
        }

        @Test
        @DisplayName("N3: course with coursework returns 409 and is kept")
        void withCourseworkReturns409() throws Exception {
            String title = unique("Course");
            long id = createCourse(title, CODE, TERM_START, TERM_END);
            createCoursework(id);

            ResultActions result = mvc().perform(delete(pathOf(id)));

            result.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(HAS_COURSEWORK));
            assertStored(id, title, CODE, TERM_START, TERM_END);
        }

        @Test
        @DisplayName("N4: course with a session returns 409 and is kept")
        void withSessionReturns409() throws Exception {
            String title = unique("Course");
            long id = createCourse(title, CODE, TERM_START, TERM_END);
            createSession(id, 1, "14:00", "15:15");

            ResultActions result = mvc().perform(delete(pathOf(id)));

            result.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(HAS_SESSIONS));
            assertStored(id, title, CODE, TERM_START, TERM_END);
        }
    }
}
