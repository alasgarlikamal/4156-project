/*
    AI usage: Persistence API tests: Fable 5.2, token count unavailable
 */
package com.perihelionApi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import com.jayway.jsonpath.JsonPath;

/**
 * API tests of persistent data and several clients, over real HTTP.
 *
 * <p>The application starts as in production, on embedded Tomcat, with the
 * database in a temporary file. {@link #writeThenRestart} writes one record
 * of each kind as two clients, stops the application and starts it again
 * on the same file. Each test reads from the second run.
 *
 * <p>External integration: the SQLite database file, through the JDBC
 * driver, Hibernate and Spring Data JPA, and Tomcat, through
 * {@link HttpClient}. Nothing is mocked.
 */
@DisplayName("Stored data after a restart")
class PersistenceApiTest {

    private static final String HEADER = "X-Client-Id";

    /** The client that writes the records before the restart. */
    private static final String ALICE =
            "11111111-1111-4111-8111-111111111111";

    /** A second client that is active before the restart. */
    private static final String BOB = "22222222-2222-4222-8222-222222222222";

    /** A client that sends its first request after the restart. */
    private static final String CAROL =
            "33333333-3333-4333-8333-333333333333";

    /** A client whose only request is the read of its own summary. */
    private static final String DAVE = "44444444-4444-4444-8444-444444444444";

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @TempDir
    static Path directory;

    private static ConfigurableApplicationContext application;

    private static String baseUrl;

    /** Path of each read made before the restart, with its response body. */
    private static final Map<String, String> BEFORE = new LinkedHashMap<>();

    private static long courseId;

    private static long enrollmentId;

    private static String aliceLogBefore;

    @BeforeAll
    static void writeThenRestart() throws Exception {
        start();
        courseId = create(ALICE, "/api/courses", """
                {"title": "Persistent Systems", "code": "KEEP W4156",
                 "termStart": "2026-09-01", "termEnd": "2026-12-20"}""");
        long sessionId = create(ALICE, "/api/courses/" + courseId
                + "/sessions", """
                {"weekday": 1, "startTime": "10:10", "endTime": "11:25"}""");
        enrollmentId = create(ALICE, "/api/enrollments", """
                {"courseId": %d,
                 "learnerRef": "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"}"""
                .formatted(courseId));
        long courseworkId = create(ALICE, "/api/coursework", """
                {"courseId": %d, "kind": "ASSIGNMENT", "title": "Essay",
                 "deadline": "2026-11-15T23:59:00Z",
                 "estimatedEffortHours": 6.5}""".formatted(courseId));
        long submissionId = create(ALICE, "/api/submissions", """
                {"enrollmentId": %d, "courseworkId": %d,
                 "submittedAt": "2026-11-10T12:00:00Z"}"""
                .formatted(enrollmentId, courseworkId));
        assertEquals(200, send(ALICE, "PUT", "/api/submissions/"
                + submissionId + "/grade", "{\"grade\": 90}").statusCode());
        long workPlanId = create(ALICE, "/api/workplans", """
                {"enrollmentId": %d, "rangeStart": "2026-11-01",
                 "rangeEnd": "2026-11-14", "availableHoursPerDay": 2.5}"""
                .formatted(enrollmentId));
        long taskId = create(ALICE, "/api/tasks", """
                {"workPlanId": %d, "courseworkId": %d, "enrollmentId": %d,
                 "title": "Outline", "targetDate": "2026-11-05",
                 "estimatedWorkHours": 1.5}"""
                .formatted(workPlanId, courseworkId, enrollmentId));
        create(BOB, "/api/courses", """
                {"title": "Second Client Course", "code": "KEEP W4157",
                 "termStart": "2026-09-01", "termEnd": "2026-12-20"}""");

        for (String path : List.of(
                "/api/courses/" + courseId,
                "/api/courses?code=KEEP%20W4156",
                "/api/courses/" + courseId + "/sessions",
                "/api/enrollments/" + enrollmentId,
                "/api/coursework/" + courseworkId,
                "/api/submissions/" + submissionId,
                "/api/workplans/" + workPlanId,
                "/api/tasks/" + taskId,
                "/api/tasks?workPlanId=" + workPlanId,
                "/api/courses/" + courseId
                        + "/grade-summary?from=2026-11-01&to=2026-11-30",
                "/api/enrollments/" + enrollmentId
                        + "/grade-summary?from=2026-11-01&to=2026-11-30",
                "/api/enrollments/" + enrollmentId
                        + "/workload?from=2026-11-01&to=2026-11-30")) {
            BEFORE.put(path, read(ALICE, path));
        }
        assertEquals(sessionId, ((Number) JsonPath.read(BEFORE.get(
                "/api/courses/" + courseId + "/sessions"), "$[0].id"))
                .longValue());
        aliceLogBefore = read(ALICE, "/api/clients/me/requests?limit=500");

        application.close();
        start();
    }

    @AfterAll
    static void stop() {
        if (application != null) {
            application.close();
        }
    }

    @Test
    @DisplayName("every stored record is read back unchanged by a new "
            + "client")
    void storedRecordsAreReadBackUnchanged() throws Exception {
        assertTrue(Files.size(directory.resolve("perihelion.db")) > 0);
        for (Map.Entry<String, String> read : BEFORE.entrySet()) {
            if (!isCalculated(read.getKey())) {
                assertEquals(read.getValue(), read(CAROL, read.getKey()),
                        read.getKey());
            }
        }
        String course = read(CAROL, "/api/courses/" + courseId);
        assertEquals("Persistent Systems", JsonPath.read(course, "$.title"));
        assertEquals("KEEP W4156", JsonPath.read(course, "$.code"));
    }

    @Test
    @DisplayName("the grade summaries and the workload are calculated "
            + "from the stored records")
    void calculatedResultsUseTheStoredRecords() throws Exception {
        for (Map.Entry<String, String> read : BEFORE.entrySet()) {
            if (isCalculated(read.getKey())) {
                assertEquals(read.getValue(), read(CAROL, read.getKey()),
                        read.getKey());
            }
        }
        String summary = read(CAROL, "/api/enrollments/" + enrollmentId
                + "/grade-summary?from=2026-11-01&to=2026-11-30");
        assertEquals(1, (Integer) JsonPath.read(summary,
                "$.gradedItemCount"));
        assertEquals(90.0, ((Number) JsonPath.read(summary,
                "$.averageGradePercentage")).doubleValue());
    }

    @Test
    @DisplayName("each client's request log is kept, apart from the "
            + "other clients' logs")
    void eachClientKeepsItsOwnRequestLog() throws Exception {
        List<Map<String, Object>> before = JsonPath.read(aliceLogBefore, "$");
        List<Map<String, Object>> after = JsonPath.read(
                read(ALICE, "/api/clients/me/requests?limit=500"), "$");

        // The newest entry is the read of the log made just before the
        // restart; the rest is that read's own result.
        assertEquals(before.size() + 1, after.size());
        assertEquals("/api/clients/me/requests", after.get(0).get("path"));
        assertEquals(before, after.subList(1, after.size()));
        assertEquals("POST", before.get(before.size() - 1).get("method"));
        assertEquals("/api/courses", before.get(before.size() - 1)
                .get("path"));
        assertEquals(201, before.get(before.size() - 1).get("status"));

        // Bob's one request before the restart, and none of Alice's.
        List<Map<String, Object>> bob = JsonPath.read(
                read(BOB, "/api/clients/me/requests?limit=500"), "$");
        assertEquals(1, bob.size());
        assertEquals("POST", bob.get(0).get("method"));
        assertEquals("/api/courses", bob.get(0).get("path"));
        assertEquals(201, bob.get(0).get("status"));

        String dave = read(DAVE, "/api/clients/me/summary");
        assertEquals(0, (Integer) JsonPath.read(dave, "$.totalRequests"));
    }

    @Test
    @DisplayName("unique and reference rules apply to rows stored before "
            + "the restart")
    void rulesApplyToStoredRows() throws Exception {
        HttpResponse<String> duplicate = send(CAROL, "POST",
                "/api/enrollments", """
                {"courseId": %d,
                 "learnerRef": "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"}"""
                .formatted(courseId));
        HttpResponse<String> orphaning = send(CAROL, "DELETE",
                "/api/courses/" + courseId, null);

        assertEquals(409, duplicate.statusCode());
        assertEquals(409, orphaning.statusCode());
        assertEquals(BEFORE.get("/api/courses/" + courseId),
                read(CAROL, "/api/courses/" + courseId));
    }

    @Test
    @DisplayName("a record created after the restart is listed with the "
            + "stored ones")
    void newRecordsJoinTheStoredOnes() throws Exception {
        long created = create(CAROL, "/api/courses", """
                {"title": "Added After Restart", "code": "KEEP W4158",
                 "termStart": "2026-09-01", "termEnd": "2026-12-20"}""");

        List<Integer> ids = JsonPath.read(read(CAROL, "/api/courses"),
                "$[*].id");
        List<String> codes = JsonPath.read(read(CAROL, "/api/courses"),
                "$[*].code");
        assertNotEquals(courseId, created);
        assertEquals(ids.size(), ids.stream().distinct().count());
        assertTrue(codes.containsAll(
                List.of("KEEP W4156", "KEEP W4157", "KEEP W4158")),
                codes::toString);
    }

    // Results calculated from several records, rather than one stored row.
    private static boolean isCalculated(final String path) {
        return path.contains("grade-summary") || path.contains("workload");
    }

    private static void start() {
        application = new SpringApplicationBuilder(
                PerihelionApiApplication.class)
                .bannerMode(Banner.Mode.OFF)
                .logStartupInfo(false)
                .run("--server.port=0",
                        "--spring.datasource.url=jdbc:sqlite:"
                                + directory.resolve("perihelion.db")
                                + "?busy_timeout=5000");
        baseUrl = "http://localhost:" + application.getEnvironment()
                .getProperty("local.server.port");
    }

    private static long create(final String client, final String path,
            final String json) throws IOException, InterruptedException {
        HttpResponse<String> response = send(client, "POST", path, json);
        assertEquals(201, response.statusCode(), response.body());
        return ((Number) JsonPath.read(response.body(), "$.id")).longValue();
    }

    private static String read(final String client, final String path)
            throws IOException, InterruptedException {
        HttpResponse<String> response = send(client, "GET", path, null);
        assertEquals(200, response.statusCode(), response.body());
        return response.body();
    }

    private static HttpResponse<String> send(final String client,
            final String method, final String path, final String json)
            throws IOException, InterruptedException {
        HttpRequest.BodyPublisher body = HttpRequest.BodyPublishers.noBody();
        if (json != null) {
            body = HttpRequest.BodyPublishers.ofString(json);
        }
        return HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header(HEADER, client)
                .header("Content-Type", "application/json")
                .method(method, body).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
