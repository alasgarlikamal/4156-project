/*
    AI usage: Work plan generation tests: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import static org.hamcrest.Matchers.closeTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;

import com.jayway.jsonpath.JsonPath;
import com.perihelionApi.ApiTestSupport;

/**
 * Full-application API tests for
 * {@code POST /api/enrollments/{enrollmentId}/work-plan}, with nothing
 * mocked. Each test creates its own course, enrollments and coursework
 * over HTTP through the shared {@link ApiTestSupport} helpers, so no test
 * depends on another or on rows already in the database.
 *
 * <p>Unless a test says otherwise the plan covers Monday 2026-11-02 to
 * Sunday 2026-11-08.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>enrollmentId: I1 existing (valid); I2 unknown (invalid); I3 not a
 *     number (invalid); I4 zero and negative, at and below the lowest
 *     possible id (invalid).</li>
 * <li>Body: B1 valid; B2 a field missing; B3 start equal to end, the
 *     boundary; B4 a range of 367 days, just over the limit; B5 hours per
 *     day just outside 0 to 24; B6 hours per day on the boundaries 0 and
 *     24; B7 hours per day with more than two decimal places, including
 *     an extreme exponent (invalid); B8 the shortest range, two days
 *     (valid); B9 not JSON, or a date that is not on the calendar
 *     (invalid).</li>
 * <li>Coursework deadline against the range: D1 inside; D2 on the first
 *     day; D3 the day after the last day.</li>
 * <li>Coursework state: S1 open; S2 submitted by the enrollment.</li>
 * <li>Coursework effort: E1 hundredths of an hour or coarser; E2 finer
 *     than the database keeps exactly.</li>
 * <li>Stored tasks when the plan is generated: X1 none; X2 tasks that
 *     already cover the coursework; X3 tasks that cover part of it; X4
 *     tasks in another course of the same learner; X5 tasks of a
 *     different learner in the same course.</li>
 * <li>Fit: F1 everything fits; F2 some hours do not.</li>
 * </ul>
 *
 * <p>Persistent data and multiple clients: every test reads back what an
 * earlier request stored, through this endpoint or the work plan and task
 * endpoints. {@link #keepsLearnersApart} interleaves the calls of two
 * learners, and {@link #countsTheLearnersOtherCourses} uses one learner
 * in two courses.
 */
@DisplayName("POST /api/enrollments/{enrollmentId}/work-plan")
class WorkPlanGenerationApiTest extends ApiTestSupport {

    /** The default plan: Monday to Sunday with 3 hours per day. */
    private static final String WEEK =
            body("2026-11-02", "2026-11-08", "3");

    /** Allowed difference when comparing hours as numbers. */
    private static final double TOLERANCE = 1e-9;

    private static String body(final String start, final String end,
            final String hours) {
        return "{\"rangeStart\": \"" + start + "\", \"rangeEnd\": \"" + end
                + "\", \"availableHoursPerDay\": " + hours + "}";
    }

    private static String path(final Object enrollmentId) {
        return "/api/enrollments/" + enrollmentId + "/work-plan";
    }

    private ResultActions generate(final long enrollmentId,
            final String json) throws Exception {
        return postJson(path(enrollmentId), json);
    }

    private long coursework(final long courseId, final String title,
            final String deadline, final String hours) throws Exception {
        return idOf(postJson("/api/coursework", courseworkJson(courseId,
                "ASSIGNMENT", title, deadline, hours)));
    }

    /** Matches one generated task by position. */
    private static ResultMatcher task(final int index,
            final long courseworkId, final String date, final double hours,
            final String title) {
        String at = "$.tasks[" + index + "]";
        return result -> {
            jsonPath(at + ".courseworkId").value(courseworkId).match(result);
            jsonPath(at + ".targetDate").value(date).match(result);
            jsonPath(at + ".estimatedWorkHours")
                    .value(closeTo(hours, TOLERANCE), Double.class)
                    .match(result);
            jsonPath(at + ".title").value(title).match(result);
        };
    }

    /** Reads a list of ids from a response body. */
    private static List<Integer> ids(final ResultActions result,
            final String expression) throws Exception {
        return JsonPath.read(
                result.andReturn().getResponse().getContentAsString(),
                expression);
    }

    /** Reads one id from a response body. */
    private static int intAt(final ResultActions result,
            final String expression) throws Exception {
        return JsonPath.read(
                result.andReturn().getResponse().getContentAsString(),
                expression);
    }

    @Test
    @DisplayName("I1, B1, D1, S1, X1, F1: a 5-hour essay due Thursday and "
            + "8 hours of exam prep due Sunday are balanced over the week, "
            + "stored, and readable through the work plan and task endpoints")
    void generatesBalancedPlanAndStoresIt() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        long essay = coursework(course, "Essay", "2026-11-05T23:59:00Z", "5");
        long exam = coursework(course, "Exam prep", "2026-11-08T09:00:00Z",
                "8");

        ResultActions generated = generate(enrollment, WEEK)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.workPlan.id").isNumber())
                .andExpect(jsonPath("$.workPlan.enrollmentId")
                        .value(enrollment))
                .andExpect(jsonPath("$.workPlan.rangeStart")
                        .value("2026-11-02"))
                .andExpect(jsonPath("$.workPlan.rangeEnd")
                        .value("2026-11-08"))
                .andExpect(jsonPath("$.workPlan.availableHoursPerDay")
                        .value(closeTo(3, TOLERANCE), Double.class))
                .andExpect(jsonPath("$.workPlan.createdAt").isString())
                .andExpect(jsonPath("$.tasks.length()").value(7))
                .andExpect(task(0, essay, "2026-11-02", 2,
                        "Essay (part 1 of 3)"))
                .andExpect(task(1, essay, "2026-11-03", 2,
                        "Essay (part 2 of 3)"))
                .andExpect(task(2, essay, "2026-11-04", 1,
                        "Essay (part 3 of 3)"))
                .andExpect(task(3, exam, "2026-11-04", 2,
                        "Exam prep (part 1 of 4)"))
                .andExpect(task(4, exam, "2026-11-05", 2,
                        "Exam prep (part 2 of 4)"))
                .andExpect(task(5, exam, "2026-11-06", 2,
                        "Exam prep (part 3 of 4)"))
                .andExpect(task(6, exam, "2026-11-07", 2,
                        "Exam prep (part 4 of 4)"))
                .andExpect(jsonPath("$.unscheduled").isEmpty());

        int workPlan = intAt(generated, "$.workPlan.id");
        mvc().perform(get("/api/workplans/" + workPlan))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enrollmentId").value(enrollment));
        ResultActions stored = mvc().perform(get("/api/tasks")
                .param("workPlanId", String.valueOf(workPlan)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].enrollmentId").value(enrollment))
                .andExpect(jsonPath("$[0].workPlanId").value(workPlan));
        assertEquals(ids(generated, "$.tasks[*].id"), ids(stored, "$[*].id"));
    }

    @Test
    @DisplayName("X2: generating again adds no tasks; X3: after a task is "
            + "deleted only its hours are planned again")
    void rerunOnlyTopsUpMissingHours() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        long essay = coursework(course, "Essay", "2026-11-05T23:59:00Z", "5");
        ResultActions first = generate(enrollment, WEEK)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tasks.length()").value(3));

        generate(enrollment, WEEK).andExpect(status().isCreated())
                .andExpect(jsonPath("$.workPlan.id").isNumber())
                .andExpect(jsonPath("$.tasks").isEmpty())
                .andExpect(jsonPath("$.unscheduled").isEmpty());

        // Remove Monday's 2-hour task; Tuesday (2 h) and Wednesday (1 h)
        // stay, so Monday is again the least-loaded day before Thursday.
        int monday = ids(first, "$.tasks[*].id").get(0);
        mvc().perform(delete("/api/tasks/" + monday))
                .andExpect(status().isNoContent());

        generate(enrollment, WEEK).andExpect(status().isCreated())
                .andExpect(jsonPath("$.tasks.length()").value(1))
                .andExpect(task(0, essay, "2026-11-02", 2, "Essay"));
    }

    @Test
    @DisplayName("F2: hours that do not fit before the deadline are "
            + "reported, and the days before it are filled to the limit")
    void reportsHoursThatDoNotFit() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        long thesis = coursework(course, "Thesis", "2026-11-05T12:00:00Z",
                "10");

        generate(enrollment, WEEK).andExpect(status().isCreated())
                .andExpect(jsonPath("$.tasks.length()").value(3))
                .andExpect(task(0, thesis, "2026-11-02", 3,
                        "Thesis (part 1 of 3)"))
                .andExpect(task(1, thesis, "2026-11-03", 3,
                        "Thesis (part 2 of 3)"))
                .andExpect(task(2, thesis, "2026-11-04", 3,
                        "Thesis (part 3 of 3)"))
                .andExpect(jsonPath("$.unscheduled.length()").value(1))
                .andExpect(jsonPath("$.unscheduled[0].courseworkId")
                        .value(thesis))
                .andExpect(jsonPath("$.unscheduled[0].title").value("Thesis"))
                .andExpect(jsonPath("$.unscheduled[0].unscheduledHours")
                        .value(closeTo(1, TOLERANCE), Double.class));
    }

    @Test
    @DisplayName("X4: tasks planned in another course of the same learner "
            + "fill their day, so the second plan avoids it")
    void countsTheLearnersOtherCourses() throws Exception {
        UUID learner = UUID.randomUUID();
        long firstCourse = createCourse();
        long secondCourse = createCourse();
        long firstEnrollment = createEnrollment(firstCourse, learner);
        long secondEnrollment = createEnrollment(secondCourse, learner);
        long reading = coursework(firstCourse, "Reading",
                "2026-11-04T12:00:00Z", "2");
        long problems = coursework(secondCourse, "Problem set",
                "2026-11-04T12:00:00Z", "2");
        String twoHoursPerDay = body("2026-11-02", "2026-11-08", "2");

        generate(firstEnrollment, twoHoursPerDay)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tasks.length()").value(1))
                .andExpect(task(0, reading, "2026-11-02", 2, "Reading"));

        generate(secondEnrollment, twoHoursPerDay)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tasks.length()").value(1))
                .andExpect(task(0, problems, "2026-11-03", 2,
                        "Problem set"));
    }

    @Test
    @DisplayName("X5: two learners in the same course get the same plan "
            + "independently; one learner's tasks neither fill the other's "
            + "days nor count as the other's planned effort")
    void keepsLearnersApart() throws Exception {
        long course = createCourse();
        long first = createEnrollment(course, UUID.randomUUID());
        long second = createEnrollment(course, UUID.randomUUID());
        long reading = coursework(course, "Reading", "2026-11-04T12:00:00Z",
                "4");
        String twoHoursPerDay = body("2026-11-02", "2026-11-08", "2");

        // Monday and Tuesday are the only days before the deadline, and
        // the first learner's plan fills both.
        generate(first, twoHoursPerDay).andExpect(status().isCreated())
                .andExpect(jsonPath("$.tasks.length()").value(2))
                .andExpect(task(0, reading, "2026-11-02", 2,
                        "Reading (part 1 of 2)"))
                .andExpect(task(1, reading, "2026-11-03", 2,
                        "Reading (part 2 of 2)"));

        generate(second, twoHoursPerDay).andExpect(status().isCreated())
                .andExpect(jsonPath("$.workPlan.enrollmentId").value(second))
                .andExpect(jsonPath("$.tasks.length()").value(2))
                .andExpect(task(0, reading, "2026-11-02", 2,
                        "Reading (part 1 of 2)"))
                .andExpect(task(1, reading, "2026-11-03", 2,
                        "Reading (part 2 of 2)"))
                .andExpect(jsonPath("$.unscheduled").isEmpty());

        // Each learner's own tasks still cover the coursework for them.
        generate(first, twoHoursPerDay).andExpect(status().isCreated())
                .andExpect(jsonPath("$.tasks").isEmpty());
        generate(second, twoHoursPerDay).andExpect(status().isCreated())
                .andExpect(jsonPath("$.tasks").isEmpty());
        for (long enrollment : List.of(first, second)) {
            mvc().perform(get("/api/tasks")
                    .param("enrollmentId", String.valueOf(enrollment)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[0].enrollmentId")
                            .value(enrollment))
                    .andExpect(jsonPath("$[1].enrollmentId")
                            .value(enrollment));
        }
    }

    @Test
    @DisplayName("E2: effort finer than the database keeps exactly is "
            + "planned to hundredths of an hour, stored as returned, and "
            + "generating again adds nothing")
    void plansToHundredthsAndStaysStable() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        long lab = coursework(course, "Lab", "2026-11-08T12:00:00Z",
                "5.2345678901234567");
        String plan = body("2026-11-02", "2026-11-08", "2.25");

        ResultActions generated = generate(enrollment, plan)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tasks.length()").value(3))
                .andExpect(task(0, lab, "2026-11-02", 2, "Lab (part 1 of 3)"))
                .andExpect(task(1, lab, "2026-11-03", 2, "Lab (part 2 of 3)"))
                .andExpect(task(2, lab, "2026-11-04", 1.23,
                        "Lab (part 3 of 3)"))
                .andExpect(jsonPath("$.unscheduled").isEmpty());

        mvc().perform(get("/api/tasks").param("workPlanId",
                String.valueOf(intAt(generated, "$.workPlan.id"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[2].estimatedWorkHours")
                        .value(closeTo(1.23, TOLERANCE), Double.class));
        for (int run = 0; run < 2; run++) {
            generate(enrollment, plan).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.tasks").isEmpty())
                    .andExpect(jsonPath("$.unscheduled").isEmpty());
        }
    }

    @Test
    @DisplayName("B8 the shortest range, two days: work goes on the first "
            + "day only, because the day of the deadline is never used")
    void plansShortestRange() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        long quiz = coursework(course, "Quiz", "2026-11-03T12:00:00Z", "4");

        generate(enrollment, body("2026-11-02", "2026-11-03", "3"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tasks.length()").value(1))
                .andExpect(task(0, quiz, "2026-11-02", 3, "Quiz"))
                .andExpect(jsonPath("$.unscheduled.length()").value(1))
                .andExpect(jsonPath("$.unscheduled[0].unscheduledHours")
                        .value(closeTo(1, TOLERANCE), Double.class));
    }

    @Test
    @DisplayName("S2: submitted coursework is left out; D2: coursework due "
            + "on the first day is reported as unscheduled; D3: coursework "
            + "due after the last day is ignored")
    void selectsOnlyOpenCourseworkDueInRange() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        long submitted = coursework(course, "Submitted",
                "2026-11-05T12:00:00Z", "4");
        createSubmission(enrollment, submitted);
        long dueFirstDay = coursework(course, "Due today",
                "2026-11-02T12:00:00Z", "1.5");
        coursework(course, "Next week", "2026-11-09T00:00:00Z", "4");

        generate(enrollment, WEEK).andExpect(status().isCreated())
                .andExpect(jsonPath("$.tasks").isEmpty())
                .andExpect(jsonPath("$.unscheduled.length()").value(1))
                .andExpect(jsonPath("$.unscheduled[0].courseworkId")
                        .value(dueFirstDay))
                .andExpect(jsonPath("$.unscheduled[0].unscheduledHours")
                        .value(closeTo(1.5, TOLERANCE), Double.class));
    }

    @Test
    @DisplayName("I1, B1, X1: a generated task is an ordinary task: it can "
            + "be replaced through PUT /api/tasks/{id} and blocks deleting "
            + "its plan")
    void generatedTasksFollowTaskRules() throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        long quiz = coursework(course, "Quiz", "2026-11-04T12:00:00Z", "2");
        ResultActions generated = generate(enrollment, WEEK)
                .andExpect(status().isCreated());
        int workPlan = intAt(generated, "$.workPlan.id");
        int task = intAt(generated, "$.tasks[0].id");

        putJson("/api/tasks/" + task, taskJson(workPlan, quiz, enrollment,
                "Quiz revision", LocalDate.of(2026, 11, 3), "1.5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Quiz revision"));
        mvc().perform(delete("/api/workplans/" + workPlan))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("I2 an unknown enrollment: 404; I3 an id that is not a "
            + "number: 400")
    void rejectsBadEnrollmentIds() throws Exception {
        generate(UNKNOWN_ID, WEEK).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Enrollment not found"));
        postJson(path("abc"), WEEK).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Invalid value for enrollmentId"));
    }

    @ParameterizedTest(name = "enrollment id {0}")
    @ValueSource(longs = {0, -1})
    @DisplayName("I4 zero and negative ids: 404, like any unknown "
            + "enrollment")
    void rejectsIdsBelowTheFirst(final long id) throws Exception {
        generate(id, WEEK).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Enrollment not found"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "B9 not JSON|{not json",
        "B9 rangeStart not on the calendar|{\"rangeStart\":\"2026-02-30\","
                + "\"rangeEnd\":\"2026-11-08\",\"availableHoursPerDay\":3}",
        "B9 rangeEnd not on the calendar|{\"rangeStart\":\"2026-11-02\","
                + "\"rangeEnd\":\"2026-11-31\",\"availableHoursPerDay\":3}"})
    @DisplayName("B9 bodies that cannot be read: 400 and no plan is stored")
    void rejectsUnreadableBodies(final String name, final String json)
            throws Exception {
        long enrollment = createEnrollment(createCourse());

        generate(enrollment, json).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Malformed request body"));

        mvc().perform(get("/api/workplans")
                .param("enrollmentId", String.valueOf(enrollment)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "B2 rangeStart missing|"
                + "{\"rangeEnd\":\"2026-11-08\",\"availableHoursPerDay\":3}",
        "B3 start equal to end|{\"rangeStart\":\"2026-11-02\","
                + "\"rangeEnd\":\"2026-11-02\",\"availableHoursPerDay\":3}",
        "B4 367 days|{\"rangeStart\":\"2026-01-01\","
                + "\"rangeEnd\":\"2027-01-02\",\"availableHoursPerDay\":3}",
        "B5 hours below 0|{\"rangeStart\":\"2026-11-02\","
                + "\"rangeEnd\":\"2026-11-08\",\"availableHoursPerDay\":-0.01}",
        "B5 hours above 24|{\"rangeStart\":\"2026-11-02\","
                + "\"rangeEnd\":\"2026-11-08\",\"availableHoursPerDay\":24.01}",
        "B7 three decimal places|{\"rangeStart\":\"2026-11-02\","
                + "\"rangeEnd\":\"2026-11-08\",\"availableHoursPerDay\":2.255}",
        "B7 extreme exponent|{\"rangeStart\":\"2026-11-02\",\"rangeEnd\":"
                + "\"2026-11-08\",\"availableHoursPerDay\":1e-999999999}"})
    @DisplayName("Invalid bodies: 400 and no plan is stored")
    void rejectsInvalidBodies(final String name, final String json)
            throws Exception {
        long enrollment = createEnrollment(createCourse());

        generate(enrollment, json).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));

        mvc().perform(get("/api/workplans")
                .param("enrollmentId", String.valueOf(enrollment)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @ParameterizedTest(name = "{0} hours per day: {1} task(s)")
    @CsvSource({"0, 0", "24, 1"})
    @DisplayName("B6 zero hours per day plans nothing and reports the "
            + "coursework; 24 hours per day is accepted")
    void acceptsBoundaryHours(final String hours, final int tasks)
            throws Exception {
        long course = createCourse();
        long enrollment = createEnrollment(course);
        coursework(course, "Quiz", "2026-11-04T12:00:00Z", "2");

        generate(enrollment, body("2026-11-02", "2026-11-08", hours))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tasks.length()").value(tasks))
                .andExpect(jsonPath("$.unscheduled.length()")
                        .value(1 - tasks));
    }
}
