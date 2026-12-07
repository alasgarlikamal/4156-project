/*
    AI usage: Coursework API Tests: Opus 5.5, ~126K tokens
    AI usage: Static analysis regression tests: Fable 5.2,
    token count unavailable
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.coursework;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.perihelionApi.ApiTestSupport;

/**
 * Full-application API tests for {@code /api/coursework}, written from the
 * API description, with nothing mocked.
 *
 * <p>Each test creates its own courses and coursework over HTTP, plus any
 * enrollment, submission, work plan or task it needs, so no test depends on
 * another test, on the order the tests run in, or on the rows already in
 * the database.
 *
 * <p>Reuse: the tests repeat cases of {@link CourseworkControllerTest} and
 * {@link CourseworkServiceTest} with the real service, repositories and SQLite.
 */
@DisplayName("Coursework API")
class CourseworkApiTest extends ApiTestSupport {

    /** Base path of the coursework endpoints. */
    private static final String PATH = "/api/coursework";

    /** Error message when the course does not exist. */
    private static final String COURSE_NOT_FOUND = "Course not found";

    /** Error message when the coursework does not exist. */
    private static final String COURSEWORK_NOT_FOUND = "Coursework not found";

    /** Error message when a delete is blocked by a submission. */
    private static final String HAS_SUBMISSIONS =
            "Coursework cannot be deleted while submissions exist";

    /** Error message when a delete is blocked by a task. */
    private static final String HAS_TASKS =
            "Coursework cannot be deleted while tasks exist";

    /** Error message for a bean-validation failure. */
    private static final String VALIDATION_FAILED = "Validation failed";

    /** Field error for more than 10000 effort hours. */
    private static final String EFFORT_TOO_LARGE =
            "must be less than or equal to 10000.0";

    /** Message when dependents hold coursework in its course. */
    private static final String COURSE_LOCKED = "Coursework course cannot "
            + "change while submissions or tasks exist";

    /** Error message for an id path value of the wrong type. */
    private static final String INVALID_ID = "Invalid value for id";

    /** Error message for a body that cannot be read. */
    private static final String MALFORMED_BODY = "Malformed request body";

    /** The exam kind, as the API writes it. */
    private static final String EXAM = "EXAM";

    /** The assignment kind, as the API writes it. */
    private static final String ASSIGNMENT = "ASSIGNMENT";

    /** A deadline with whole seconds and a zone, as the API expects. */
    private static final String DEADLINE = "2026-11-15T23:59:00Z";

    /** A deadline later than {@link #DEADLINE}. */
    private static final String LATER_DEADLINE = "2026-12-10T12:00:00Z";

    /** How far apart two hour values may be and still count as equal. */
    private static final double TOLERANCE = 1e-9;

    /**
     * Returns the path of one coursework item.
     *
     * @param id the coursework id
     * @return the path, such as {@code /api/coursework/7}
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
     * Builds a valid assignment body, then leaves out one field.
     *
     * @param field the field to leave out, such as "kind"
     * @param courseId the course id to send when courseId is kept
     * @return the JSON body
     */
    private static String courseworkJsonWithout(final String field,
            final long courseId) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("courseId", String.valueOf(courseId));
        fields.put("kind", "\"" + ASSIGNMENT + "\"");
        fields.put("title", "\"" + unique("Work") + "\"");
        fields.put("deadline", "\"" + DEADLINE + "\"");
        fields.put("estimatedEffortHours", "3");
        fields.remove(field);
        StringJoiner body = new StringJoiner(", ", "{", "}");
        fields.forEach((name, value) -> body.add("\"" + name + "\": "
                + value));
        return body.toString();
    }

    /**
     * Sends a GET request for one coursework item.
     *
     * @param id the coursework id
     * @return the result, for assertions
     * @throws Exception if the request cannot be sent
     */
    private ResultActions getCoursework(final long id) throws Exception {
        return mvc().perform(get(pathOf(id)));
    }

    /**
     * Creates an assignment with the given title, the deadline
     * {@link #DEADLINE} and 3 estimated hours, so that a test knows every
     * field it should find stored later.
     *
     * @param courseId the course the assignment belongs to
     * @param title the assignment title
     * @return the new coursework id
     * @throws Exception if the request fails or does not return 201
     */
    private long createAssignment(final long courseId, final String title)
            throws Exception {
        return idOf(postJson(PATH, courseworkJson(courseId, ASSIGNMENT,
                title, DEADLINE, "3")));
    }

    /**
     * Checks that a response body holds the given coursework fields. The
     * hours are compared as numbers, since the database may send back
     * {@code 2} for {@code 2.0}.
     *
     * @param result the response to check
     * @param courseId the expected course id
     * @param kind the expected kind
     * @param title the expected title
     * @param deadline the expected deadline, as an ISO instant
     * @param hours the expected estimated effort, in hours
     * @throws Exception if a check fails
     */
    private static void expectFields(final ResultActions result,
            final long courseId, final String kind, final String title,
            final String deadline, final double hours) throws Exception {
        result.andExpect(jsonPath("$.courseId").value(courseId))
                .andExpect(jsonPath("$.kind").value(kind))
                .andExpect(jsonPath("$.title").value(title))
                .andExpect(jsonPath("$.deadline").value(deadline))
                .andExpect(jsonPath("$.estimatedEffortHours",
                        closeTo(hours, TOLERANCE), Double.class));
    }

    /**
     * Checks with a GET request that a coursework item is stored with the
     * given fields.
     *
     * @param id the coursework id
     * @param courseId the expected course id
     * @param kind the expected kind
     * @param title the expected title
     * @param deadline the expected deadline, as an ISO instant
     * @param hours the expected estimated effort, in hours
     * @throws Exception if the request cannot be sent or a check fails
     */
    private void assertStored(final long id, final long courseId,
            final String kind, final String title, final String deadline,
            final double hours) throws Exception {
        ResultActions stored = getCoursework(id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
        expectFields(stored, courseId, kind, title, deadline, hours);
    }

    /**
     * Tests for POST /api/coursework, which creates coursework.
     *
     * <p>Partitions:
     * <ul>
     * <li>Body: B1 every field present (valid); B2 a required field
     *     missing; B3 not JSON (both invalid).</li>
     * <li>courseId: C1 an existing course (valid); C2 unknown (invalid).</li>
     * <li>kind: K1 EXAM; K2 ASSIGNMENT (all valid).</li>
     * <li>title: T1 not blank and at most 255 characters (valid).</li>
     * <li>deadline: D1 an ISO-8601 instant (valid); D2 any other text
     *     (invalid).</li>
     * <li>estimatedEffortHours: E1 between the limits; E2 10000, on the
     *     upper limit (both valid); E3 10000.01, just above it; E4 1e400,
     *     beyond a double; E5 -0.01, just below 0 (all invalid).</li>
     * </ul>
     */
    @Nested
    @DisplayName("POST /api/coursework")
    class Create {

        @Test
        @DisplayName("B1 C1 K1 T1 D1 E1: valid request returns 201 with "
                + "every field, and a GET returns the same")
        void validRequestReturns201() throws Exception {
            // Assumption: the deadline comes back exactly as sent, since it
            // is sent in UTC with whole seconds.
            long courseId = createCourse();
            String title = unique("Midterm");

            ResultActions result = postJson(PATH,
                    courseworkJson(courseId, EXAM, title, DEADLINE, "4.5"));

            result.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").isNumber());
            expectFields(result, courseId, EXAM, title, DEADLINE, 4.5);
            assertStored(idOf(result), courseId, EXAM, title, DEADLINE,
                    4.5);
        }

        @Test
        @DisplayName("C2: unknown course returns 404")
        void unknownCourseReturns404() throws Exception {
            String body = courseworkJson(UNKNOWN_ID, EXAM, unique("Work"),
                    DEADLINE, "3");

            ResultActions result = postJson(PATH, body);

            result.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value(COURSE_NOT_FOUND));
        }

        @Test
        @DisplayName("B2: missing kind returns 400 naming kind")
        void missingKindReturns400() throws Exception {
            String body = courseworkJsonWithout("kind", createCourse());

            ResultActions result = postJson(PATH, body);

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(VALIDATION_FAILED))
                    .andExpect(jsonPath("$.fieldErrors.kind")
                            .value("must not be null"));
        }

        @Test
        @DisplayName("B3 D2: malformed body or deadline returns 400")
        void unreadableBodyReturns400() throws Exception {
            String badDeadline = courseworkJson(createCourse(), EXAM,
                    unique("Work"), "tomorrow", "3");

            for (String body : new String[] {"{not json", badDeadline}) {
                postJson(PATH, body)
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.message")
                                .value(MALFORMED_BODY));
            }
        }
    }

    /**
     * Tests for GET /api/coursework, with its filters.
     *
     * <p>Partitions:
     * <ul>
     * <li>courseId: L1 a course that has coursework; L2 a course that has
     *     none (both valid); L3 not a number (invalid).</li>
     * <li>kind: Q1 not sent; Q2 EXAM or ASSIGNMENT (both valid); Q3 any
     *     other text (invalid).</li>
     * </ul>
     */
    @Nested
    @DisplayName("GET /api/coursework")
    class ListCoursework {

        @Test
        @DisplayName("L1 Q1: courseId filter returns only that course's "
                + "coursework")
        void courseIdFilterReturnsOnlyThatCourse() throws Exception {
            long courseA = createCourse();
            long courseB = createCourse();
            long inA = createCoursework(courseA);
            long inB = createCoursework(courseB);

            ResultActions result = mvc().perform(get(PATH)
                    .param("courseId", String.valueOf(courseA)));

            result.andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].id", hasItem(jsonInt(inA))))
                    .andExpect(jsonPath("$[*].id",
                            not(hasItem(jsonInt(inB)))))
                    .andExpect(jsonPath("$[*].courseId",
                            everyItem(is(jsonInt(courseA)))));
        }

        @Test
        @DisplayName("L1 Q2: courseId and kind together must both match")
        void bothFiltersAreCombinedWithAnd() throws Exception {
            long course = createCourse();
            long match = createCoursework(course, EXAM, DEADLINE);
            long otherKind = createCoursework(course, ASSIGNMENT, DEADLINE);
            long otherCourse =
                    createCoursework(createCourse(), EXAM, DEADLINE);

            ResultActions result = mvc().perform(get(PATH)
                    .param("courseId", String.valueOf(course))
                    .param("kind", EXAM));

            result.andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].id", hasItem(jsonInt(match))))
                    .andExpect(jsonPath("$[*].id",
                            not(hasItem(jsonInt(otherKind)))))
                    .andExpect(jsonPath("$[*].id",
                            not(hasItem(jsonInt(otherCourse)))));
        }

        @Test
        @DisplayName("L3 Q3: non-numeric courseId or unknown kind returns "
                + "400")
        void invalidFilterValuesReturn400() throws Exception {
            mvc().perform(get(PATH).param("courseId", "abc"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("Invalid value for courseId"));
            mvc().perform(get(PATH).param("kind", "QUIZ"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message")
                            .value("Invalid value for kind"));
        }
    }

    /**
     * Tests for GET /api/coursework/{id}, which reads one item.
     *
     * <p>Partitions:
     * <ul>
     * <li>id: G1 existing coursework (valid); G2 unknown; G3 not a number
     *     (both invalid).</li>
     * </ul>
     */
    @Nested
    @DisplayName("GET /api/coursework/{id}")
    class GetById {

        @Test
        @DisplayName("G1: existing coursework returns 200 with its fields")
        void existingCourseworkReturns200() throws Exception {
            long courseId = createCourse();
            String title = unique("Final");
            long id = idOf(postJson(PATH,
                    courseworkJson(courseId, EXAM, title, DEADLINE, "2.5")));

            ResultActions result = getCoursework(id);

            result.andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id));
            expectFields(result, courseId, EXAM, title, DEADLINE, 2.5);
        }

        @Test
        @DisplayName("G2: id that does not exist returns 404")
        void unknownIdReturns404() throws Exception {
            ResultActions result = getCoursework(UNKNOWN_ID);

            result.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message")
                            .value(COURSEWORK_NOT_FOUND));
        }

        @Test
        @DisplayName("G3: id that is not a number returns 400")
        void invalidIdReturns400() throws Exception {
            ResultActions result = mvc().perform(get(PATH + "/abc"));

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(INVALID_ID));
        }
    }

    /**
     * Tests for PUT /api/coursework/{id}, which replaces every field.
     *
     * <p>Partitions:
     * <ul>
     * <li>id: U1 existing coursework (valid); U2 unknown (invalid).</li>
     * <li>Body: P1 passes validation (valid); P2 fails it (invalid).</li>
     * <li>courseId: V1 the current course; V2 another existing course
     *     (both valid); V3 unknown (invalid).</li>
     * <li>Records that refer to the coursework: W1 none (valid); W2 a
     *     submission; W3 a task (both invalid if the course changes).</li>
     * </ul>
     */
    @Nested
    @DisplayName("PUT /api/coursework/{id}")
    class Update {

        @Test
        @DisplayName("U1 P1 V2 W1: replacing every field, including the "
                + "course, returns 200 and is stored")
        void replaceEveryFieldReturns200() throws Exception {
            long id = createAssignment(createCourse(), unique("Work"));
            long newCourse = createCourse();
            String newTitle = unique("Exam");
            String body = courseworkJson(newCourse, EXAM, newTitle,
                    LATER_DEADLINE, "7.25");

            ResultActions result = putJson(pathOf(id), body);

            result.andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id));
            expectFields(result, newCourse, EXAM, newTitle, LATER_DEADLINE,
                    7.25);
            assertStored(id, newCourse, EXAM, newTitle, LATER_DEADLINE,
                    7.25);
        }

        @Test
        @DisplayName("U2: unknown coursework returns 404")
        void unknownCourseworkReturns404() throws Exception {
            String body = courseworkJson(createCourse(), EXAM,
                    unique("Work"), DEADLINE, "3");

            ResultActions result = putJson(pathOf(UNKNOWN_ID), body);

            result.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message")
                            .value(COURSEWORK_NOT_FOUND));
        }

        @Test
        @DisplayName("U1 V3: unknown course returns 404 and changes nothing")
        void unknownCourseReturns404() throws Exception {
            long courseId = createCourse();
            String title = unique("Work");
            long id = createAssignment(courseId, title);
            String body = courseworkJson(UNKNOWN_ID, EXAM, unique("New"),
                    LATER_DEADLINE, "5");

            ResultActions result = putJson(pathOf(id), body);

            result.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value(COURSE_NOT_FOUND));
            assertStored(id, courseId, ASSIGNMENT, title, DEADLINE, 3);
        }

        @Test
        @DisplayName("U1 P2 E5: effort just under 0 returns 400 and changes "
                + "nothing")
        void invalidBodyReturns400() throws Exception {
            long courseId = createCourse();
            String title = unique("Work");
            long id = createAssignment(courseId, title);
            String body = courseworkJson(courseId, EXAM, unique("New"),
                    LATER_DEADLINE, "-0.01");

            ResultActions result = putJson(pathOf(id), body);

            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(VALIDATION_FAILED))
                    .andExpect(jsonPath("$.fieldErrors.estimatedEffortHours")
                            .exists());
            assertStored(id, courseId, ASSIGNMENT, title, DEADLINE, 3);
        }
    }

    /**
     * Tests for the effort limit, finding AI-1 of the static analysis after
     * run: any number was accepted, and one beyond the range of a double was
     * stored as infinity, after which every read of the row ended in a 500.
     */
    @Nested
    @DisplayName("POST /api/coursework effort limit")
    class EffortLimit {

        @Test
        @DisplayName("E2 K2: 10000 hours is accepted and read back")
        void effortOnTheLimitIsStored() throws Exception {
            long courseId = createCourse();
            String title = unique("Work");

            ResultActions result = postJson(PATH, courseworkJson(courseId,
                    ASSIGNMENT, title, DEADLINE, "10000"));

            result.andExpect(status().isCreated());
            assertStored(idOf(result), courseId, ASSIGNMENT, title, DEADLINE,
                    10000);
        }

        @Test
        @DisplayName("E3 E4 L2: more than 10000 hours returns 400 and "
                + "stores nothing")
        void effortOverTheLimitReturns400() throws Exception {
            long courseId = createCourse();

            for (String hours : new String[] {"10000.01", "1e400"}) {
                postJson(PATH, courseworkJson(courseId, ASSIGNMENT,
                        unique("Work"), DEADLINE, hours))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.message")
                                .value(VALIDATION_FAILED))
                        .andExpect(jsonPath(
                                "$.fieldErrors.estimatedEffortHours")
                                .value(EFFORT_TOO_LARGE));
            }
            mvc().perform(get(PATH)
                    .param("courseId", String.valueOf(courseId)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(0));
        }
    }

    /**
     * Tests for PUT on coursework that other records depend on, static
     * analysis finding AI-1: the coursework could move to another course
     * while submissions and tasks from enrollments in the old course still
     * referred to it. A course change with no dependents is covered by the
     * PUT tests above.
     */
    @Nested
    @DisplayName("PUT /api/coursework/{id} with dependents")
    class UpdateWithDependents {

        @Test
        @DisplayName("U1 V2 W2: course change with a submission returns "
                + "409 and changes nothing")
        void courseChangeWithSubmissionReturns409() throws Exception {
            long courseId = createCourse();
            String title = unique("Work");
            long id = createAssignment(courseId, title);
            createSubmission(createEnrollment(courseId), id);

            ResultActions result = putJson(pathOf(id), courseworkJson(
                    createCourse(), ASSIGNMENT, title, DEADLINE, "3"));

            result.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(COURSE_LOCKED));
            assertStored(id, courseId, ASSIGNMENT, title, DEADLINE, 3);
        }

        @Test
        @DisplayName("U1 V2 W3: course change with a task returns 409 and "
                + "changes nothing")
        void courseChangeWithTaskReturns409() throws Exception {
            long courseId = createCourse();
            String title = unique("Work");
            long id = createAssignment(courseId, title);
            long enrollmentId = createEnrollment(courseId);
            LocalDate day = LocalDate.of(2026, 11, 2);
            long planId = createWorkPlan(enrollmentId, day, day.plusDays(6));
            createTask(planId, id, enrollmentId, day);

            ResultActions result = putJson(pathOf(id), courseworkJson(
                    createCourse(), ASSIGNMENT, title, DEADLINE, "3"));

            result.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(COURSE_LOCKED));
            assertStored(id, courseId, ASSIGNMENT, title, DEADLINE, 3);
        }

        @Test
        @DisplayName("U1 V1 W2: other fields change in the same course "
                + "even with a submission")
        void sameCourseEditWithSubmissionReturns200() throws Exception {
            long courseId = createCourse();
            long id = createAssignment(courseId, unique("Work"));
            createSubmission(createEnrollment(courseId), id);
            String newTitle = unique("New");

            ResultActions result = putJson(pathOf(id), courseworkJson(
                    courseId, EXAM, newTitle, LATER_DEADLINE, "5"));

            result.andExpect(status().isOk());
            assertStored(id, courseId, EXAM, newTitle, LATER_DEADLINE, 5);
        }
    }

    /**
     * Tests for DELETE /api/coursework/{id}.
     *
     * <p>Partitions:
     * <ul>
     * <li>id: X1 existing coursework (valid); X2 unknown (invalid).</li>
     * <li>Records that refer to the coursework: Y1 none (valid); Y2 a
     *     submission; Y3 a task (both invalid).</li>
     * </ul>
     */
    @Nested
    @DisplayName("DELETE /api/coursework/{id}")
    class Delete {

        @Test
        @DisplayName("X1 Y1: existing coursework returns 204, then GET "
                + "returns 404")
        void existingCourseworkReturns204() throws Exception {
            long id = createCoursework(createCourse());

            ResultActions result = mvc().perform(delete(pathOf(id)));

            result.andExpect(status().isNoContent());
            getCoursework(id).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message")
                            .value(COURSEWORK_NOT_FOUND));
        }

        @Test
        @DisplayName("X2: unknown coursework returns 404")
        void unknownCourseworkReturns404() throws Exception {
            ResultActions result = mvc().perform(delete(pathOf(UNKNOWN_ID)));

            result.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message")
                            .value(COURSEWORK_NOT_FOUND));
        }

        @Test
        @DisplayName("X1 Y2: coursework with a submission returns 409 and "
                + "is kept")
        void withSubmissionReturns409() throws Exception {
            long courseId = createCourse();
            String title = unique("Work");
            long id = createAssignment(courseId, title);
            createSubmission(createEnrollment(courseId), id);

            ResultActions result = mvc().perform(delete(pathOf(id)));

            result.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(HAS_SUBMISSIONS));
            assertStored(id, courseId, ASSIGNMENT, title, DEADLINE, 3);
        }

        @Test
        @DisplayName("X1 Y3: coursework with a task returns 409 and is "
                + "kept")
        void withTaskReturns409() throws Exception {
            long courseId = createCourse();
            String title = unique("Work");
            long id = createAssignment(courseId, title);
            long enrollmentId = createEnrollment(courseId);
            long workPlanId = createWorkPlan(enrollmentId,
                    LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 8));
            createTask(workPlanId, id, enrollmentId,
                    LocalDate.of(2026, 11, 4));

            ResultActions result = mvc().perform(delete(pathOf(id)));

            result.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(HAS_TASKS));
            assertStored(id, courseId, ASSIGNMENT, title, DEADLINE, 3);
        }
    }
}
