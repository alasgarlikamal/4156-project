# Perihelion: Academic Planning and Assessment Service

A Java/Spring Boot REST service backed by SQLite. The current MVP supports CRUD
for courses, enrollments, coursework, submissions, work plans, tasks, and weekly
course sessions, plus an iCalendar (`.ics`) export of a course's sessions,
manual submission grade recording, grade summaries, automatic work-plan
generation, workload analysis, academic progress, and per-client request
tracking. A separate [academic planning client](#client) uses it. Google
Calendar integration is planned. No authentication is configured.

## Team

| Member | UNI |
| --- | --- |
| Giana Castro | gmc2196 |
| Daniel Keinan | dk3425 |
| Yabby Maelaf | ym3013 |
| Kamal Alasgarli | ka3088 |
| Wanting You | wy2470 |
| Ryan Shi | rs4669 |

## Build and run

Requires **JDK 21** and internet access for the initial dependency download. Maven
is provided through the wrapper. Run from the repository root; on Windows, use
`mvnw.cmd` instead of `./mvnw`.

```bash
mkdir -p data
./mvnw clean verify
./mvnw spring-boot:run
```

The service runs at `http://localhost:8080`; stop it with Ctrl+C. After building,
you can also run `java -jar target/project-0.0.1-SNAPSHOT.jar`.

Development data persists in `data/perihelion.db` across restarts. Startup runs
[schema.sql](src/main/resources/schema.sql) and Hibernate schema updates.
Database and connection settings are in
[application.properties](src/main/resources/application.properties).

## API documentation

See the **[API reference and usage examples](docs/api.md)** for endpoint
fields, validation, status codes, call order, and valid/invalid usage scenarios.

| Resource | Base path | List filters |
| --- | --- | --- |
| Courses | `/api/courses` | `title`, `code` |
| Enrollments | `/api/enrollments` | `courseId`, `learnerRef` |
| Coursework | `/api/coursework` | `courseId`, `kind` (`EXAM` or `ASSIGNMENT`) |
| Submissions | `/api/submissions` | `enrollmentId`, `courseworkId` |
| Work plans | `/api/workplans` | `enrollmentId` |
| Tasks | `/api/tasks` | `enrollmentId`, `workPlanId`, `courseworkId` |
| Course sessions | `/api/courses/{courseId}/sessions` | — |
| Client activity | `/api/clients/me/requests`, `/api/clients/me/summary` | `limit` |

Each resource supports POST and GET on its base path, and GET, PUT, and DELETE
on `/{id}`. Course sessions support PUT and DELETE on `/{sessionId}`, and
`GET /api/courses/{courseId}/calendar.ics` exports them as calendar events.
`POST /api/enrollments/{enrollmentId}/work-plan` generates a work plan by
splitting the enrollment's coursework into tasks spread over the days before
each deadline. `GET /api/enrollments/{id}/workload` and
`/progress` analyze an enrollment over a date range.
Create a course before its coursework and enrollments, then a work
plan before its tasks. Delete dependent records first; there are no cascading
deletes. Field rules, ordering, and 409 cases are in the API reference.

Clients may send `X-Client-Id: <uuid>`; every `/api/**` request is logged
against it, and `/api/clients/me/*` returns only the caller's own activity.
CORS is enabled on `/api/**` so browser clients on other origins can call it.

## Client

Clients live in [client/](client/), one subfolder each.
[academic-planning-client](client/academic-planning-client/README.md) is a
static web console (HTML, CSS, JavaScript; no build step) for a course
coordinator. It manages courses, deadlines, and enrollments, shows a workload
heatmap from the service's workload endpoint, generates preparation tasks into
work plans, and offers reminders and `.ics` calendars. It talks to the service
only over HTTP.

```bash
./mvnw spring-boot:run                                       # service on :8080
python3 -m http.server 5173 -d client/academic-planning-client
# open http://localhost:5173, or for the cloud service:
# http://localhost:5173/?api=https://<cloud-service-url>
```

Each browser creates a UUID on first visit and sends it as `X-Client-Id`;
the service logs every request against it, so simultaneous instances on
different machines are told apart. See the
[client README](client/academic-planning-client/README.md) for details.
End-to-end client/service checks (manual checklist with inputs and expected
outcomes) are in
[client/academic-planning-client/E2E.md](client/academic-planning-client/E2E.md).

## Tests and code quality

Build dependencies and plugins are configured in [pom.xml](pom.xml).
Tests are grouped by resource and layer in [src/test/java](src/test/java), using
JUnit Jupiter and Mockito. MockMvc controller tests mock services; service tests
mock repositories. Integration tests use SQLite with the
[test profile](src/test/resources/application-test.properties), which selects an
in-memory database instead of the development database.

API tests (one `*ApiTest` class per resource, next to that resource's other
tests) start the whole application with `@SpringBootTest` and send real HTTP
requests through MockMvc, with nothing mocked. They use their own in-memory
database, and the shared setup is in
[ApiTestSupport](src/test/java/com/perihelionApi/ApiTestSupport.java).

```bash
# Style checks, tests, packaging, and coverage report
./mvnw clean verify

# Tests without generating the coverage report
./mvnw test

# API tests only
./mvnw test -Dtest='*ApiTest*'
```

- **Checkstyle 12.3.1**, via Maven plugin 3.6.0: custom Sun-based rules in
  [checkstyle.xml](checkstyle.xml), including 80-character lines, Javadocs, naming,
  imports, and whitespace. These are the same rules we used for the MiniProject.
  The build checks production sources; test sources are excluded in the POM.
  The Checkstyle report comes back clean.
- **JaCoCo 0.8.15**: records coverage during tests and generates reports during
  `verify`. No minimum-coverage enforcement is configured.
- **GitHub Actions**: [ci.yml](.github/workflows/ci.yml) runs Checkstyle and Maven
  verification on pushes and pull requests.

| Report | Generated location |
| --- | --- |
| Test results (Surefire) | `target/surefire-reports/` |
| Style findings | `target/checkstyle-result.xml` and console output |
| Coverage HTML | `target/site/jacoco/index.html` |
| Coverage XML / CSV | `target/site/jacoco/jacoco.xml` / `jacoco.csv` |

**Style checker report:** the Checkstyle report for this release is committed in
[docs/reports/checkstyle/](docs/reports/checkstyle/) (`checkstyle.html`,
`checkstyle-result.xml`): 71 files checked, 0 violations. Regenerate it with
`./mvnw checkstyle:checkstyle` (output in `target/reports/checkstyle.html`).

The minimum required branch coverage is 55%; the current test suite reaches
**95.3% branch coverage** (181 of 190 branches).

![JaCoCo coverage report showing 95% branch coverage](docs/images/coverage-report.png)

The 4 bugs found by API testing (deleting a course that still has coursework or
sessions, and creating or moving a course session onto an occupied time slot,
returned 500) are fixed and now return 409; their API tests are enabled.

## Third-party software

Application and testing libraries are downloaded through Maven; dependency
versions are declared or managed through [pom.xml](pom.xml). Run
`./mvnw dependency:tree` for the resolved list. These include Spring Boot,
Hibernate, SQLite JDBC, JUnit, and Mockito, plus Checkstyle and JaCoCo plugins.
No other vendored third-party application code was identified during this review.

Included third-party build scripts: `mvnw`, `mvnw.cmd`, and
`.mvn/wrapper/maven-wrapper.properties` come from
[Apache Maven Wrapper](https://github.com/apache/maven-wrapper).
[checkstyle.xml](checkstyle.xml) is a custom configuration based on Checkstyle's
[Sun ruleset](https://github.com/checkstyle/checkstyle/blob/master/src/main/resources/sun_checks.xml).

## Project management

Tasks and individual contributions are tracked on our
[Jira board](https://perihelion-4156.atlassian.net/jira/software/projects/KAN/boards/1).

## AI Usage

Files written or edited with AI help have an `AI usage:` comment at the top
naming the tool/model and the token or credit count where available. All AI
output was reviewed and tested by the team member who committed it. The prompts
below are reconstructed from memory, not copied verbatim.

| Feature | Tool / model | Prompt |
| --- | --- | --- |
| Course, Enrollment CRUD + unit tests | Grok 4.7 | "Using our `schema.sql` for `course` and `enrollment`, write the entity, repository, service and controller for each in Spring Boot. Keep business rules in the service, not the controller. `termStart` must be before `termEnd`, a blank course code should be stored as null, and one learner can only be enrolled once per course (409). Refuse to delete a course that still has enrollments instead of cascading. Follow our `checkstyle.xml` (80-char lines, Javadoc on public members). Then write Mockito unit tests for the services that mock the repositories." |
| Coursework, Submission, Task, Work plan CRUD + tests | Grok 4.7 | "Follow the same structure as our Course/Enrollment code. Return 409 when a submission's coursework belongs to a different course than its enrollment, and when a task's target date is outside its work plan's range. Block deletes while dependent records exist, since we chose not to cascade. Add list filters as optional query params combined with AND." |
| Course sessions, calendar export + tests | GitHub Copilot | "Add weekly meeting times nested under a course (`/api/courses/{courseId}/sessions`), with weekday as ISO 1–7 and end time after start time. Then export the sessions as an RFC 5545 `.ics` file with one event per matching weekday in the term. Times are New York local time, so convert to UTC with daylight saving applied." |
| Grade summaries | OpenAI Codex (GPT-6) | "Add a read-only grade summary for a course and for an enrollment over a `from`/`to` date range, using the submissions that have a grade. Reject a reversed or malformed range with 400." |
| Manual grade recording | OpenAI GPT-6.2 | "Add `PUT /submissions/{id}/grade` that only changes the grade (0–100) and leaves the other submission fields untouched." |
| Work plan generation + tests | Fable 5.2 | "Given an enrollment, a date range and available hours per day, split each coursework's remaining (not yet planned) effort into tasks on the days before its deadline, at most 2 hours per session. Never exceed the daily hours, and store the plan and its tasks together." |
| API tests (`*ApiTest`) | Claude Opus 5.5 | "Write end-to-end API tests for each resource from our `docs/api.md`, using `@SpringBootTest` + MockMvc with an in-memory database and nothing mocked. Cover the success case, every 400/404/409 case in the docs, and check that a failed request changes nothing." |
| Bug fixes, `CourseSessionServiceTest` | Claude Code (Opus 5.5) | "Our 4 disabled API tests return 500 instead of 409 (deleting a course with coursework/sessions, duplicate session slot). Check for these cases in the service and throw `ConflictException`, re-enable the tests, and add unit tests for `CourseSessionService`." |

### Academic progress

OpenAI Codex (GPT-6) generated the progress endpoint, response records,
completion and trend calculations, integration tests, and API documentation.
Token count was unavailable.

Design prompt

> based on the updates made to this repo as well as guidelines established earlier in this conversation, can you outline how you would implement the academic analysis functionality

Implementation prompt

> implement

The implementation follows the resulting outline and the follow-up confirming
that the existing workload service was available on the academic analysis
branch. Progress reuses the grade-summary and workload services.
