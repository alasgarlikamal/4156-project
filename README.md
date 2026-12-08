# Perihelion: Academic Planning and Assessment Service

A Java/Spring Boot REST service backed by SQLite. The current MVP supports CRUD
for courses, enrollments, coursework, submissions, work plans, tasks, and weekly
course sessions, plus an iCalendar (`.ics`) export of a course's sessions,
manual submission grade recording, grade summaries, automatic work-plan
generation, workload analysis, academic progress, and per-client request
tracking. A separate [academic planning client](#client) uses it. Calendar
data leaves the service as `.ics` files. No authentication is configured.
How this differs from the [project proposal](#changes-from-the-proposal) is
below.

## Team

| Member | UNI |
| --- | --- |
| Giana Castro | gmc2196 |
| Daniel Keinan | dk3425 |
| Yabby Maelaf | ym3013 |
| Kamal Alasgarli | ka3088 |
| Wanting You | wy2470 |
| Ryan Shi | rs4669 |

## Changes from the proposal

Workload, work-plan generation, and progress shipped on the proposed paths,
under `/api`.

- **Grading is a stored percentage.** The proposal's
  `POST /submissions/{id}/grade` compared answers with a question bank, applied
  deductions, and returned raw points, final points, and a status. We store
  one percentage with `PUT /api/submissions/{id}/grade` (0–100). There is no
  question resource.
- **Grade summaries were added.** `GET /api/enrollments/{id}/grade-summary`
  and `GET /api/courses/{id}/grade-summary` average those stored grades.
  Progress uses the enrollment summary.
- **One of the three example clients.** We built the academic planning client.
- **`.ics` instead of Google Calendar.** Course meetings export from
  `GET /api/courses/{courseId}/calendar.ics`; the client exports a learner's
  deadlines and tasks. That avoids OAuth and a client secret.
- **Scoring rules made explicit.** Exams weigh 1.25, assignments 1.0, and a
  second deadline in the same week adds 2. Work plans place remaining hours
  in blocks of at most 2, on the least-loaded day before the deadline, within
  the requested hours per day. Submitted coursework is skipped. Hours are
  stored to two decimal places.
- **Added later:** weekly course sessions, `X-Client-Id` request logs, and
  CORS. API tests are JUnit `*ApiTest` classes in CI, not Postman. PMD
  reports are under [Static analysis](#static-analysis).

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

## Deploy

Cloud Run serves the API. [Dockerfile](Dockerfile) builds the jar inside
Cloud Build, because `target/` is gitignored and is not uploaded. The service
listens on the `PORT` Cloud Run sets. SQLite is a file inside the container.

From the repository root, signed in to project `coms-w4156-517017`:

```bash
gcloud config set project coms-w4156-517017
gcloud config set run/region us-east1
gcloud services enable run.googleapis.com artifactregistry.googleapis.com cloudbuild.googleapis.com

gcloud artifacts repositories create perihelion \
  --repository-format=docker --location=us-east1

gcloud builds submit \
  --tag us-east1-docker.pkg.dev/coms-w4156-517017/perihelion/api:latest

gcloud run deploy perihelion-api \
  --image us-east1-docker.pkg.dev/coms-w4156-517017/perihelion/api:latest \
  --allow-unauthenticated \
  --port 8080 \
  --memory 512Mi
```

The repository create is once. Deploy prints the service URL, currently
`https://perihelion-api-373778697784.us-east1.run.app`.
`curl https://perihelion-api-373778697784.us-east1.run.app/api/courses`
should return JSON.

The client stays on the laptop:

```
http://localhost:5173/?api=https://perihelion-api-373778697784.us-east1.run.app
```

CORS already allows that origin. A new revision replaces the container, and
the SQLite file starts empty again.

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
# open http://localhost:5173, or the Cloud Run service:
# http://localhost:5173/?api=https://perihelion-api-373778697784.us-east1.run.app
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

[docs/testing.md](docs/testing.md) lists every test class with its level and
what it runs with. Each test class lists the equivalence partitions of its
inputs in its class comment, and each test's display name starts with the ids
of the partitions it covers.

```bash
# Style checks, tests, packaging, and coverage report
./mvnw clean verify

# Tests without generating the coverage report
./mvnw test

# API tests only
./mvnw test -Dtest='*ApiTest*'

# Integration tests only
./mvnw test -Dtest='*IntegrationTest'

# Static analysis only
./mvnw compile pmd:check
```

- **Checkstyle 12.3.1**, via Maven plugin 3.6.0: custom Sun-based rules in
  [checkstyle.xml](checkstyle.xml), including 80-character lines, Javadocs, naming,
  imports, and whitespace. These are the same rules we used for the MiniProject.
  The build checks production sources; test sources are excluded in the POM.
  The Checkstyle report comes back clean.
- **PMD 7.7.0**, via Maven plugin 3.26.0: the static bug finder. It runs during
  `verify` with the rules in [pmd-ruleset.xml](pmd-ruleset.xml), and any
  violation fails the build. See [Static analysis](#static-analysis).
- **JaCoCo 0.8.15**: records coverage during tests and generates reports during
  `verify`. The build fails if the full test suite covers less than 80% of the
  branches.
- **GitHub Actions**: [ci.yml](.github/workflows/ci.yml) runs Checkstyle, PMD,
  and the unit, API and integration tests on pushes and pull requests, each as
  its own step. Every run uploads its Checkstyle, PMD, test and coverage
  reports as the `ci-reports` artifact.

| Report | Generated location |
| --- | --- |
| Test results (Surefire) | `target/surefire-reports/` |
| Style findings | `target/checkstyle-result.xml` and console output |
| Static analysis findings | `target/pmd.xml` and console output |
| Coverage HTML | `target/site/jacoco/index.html` |
| Coverage XML / CSV | `target/site/jacoco/jacoco.xml` / `jacoco.csv` |

The reports of this release are committed under [docs/reports/](docs/reports/):

| Report | Committed copy | Result |
| --- | --- | --- |
| Test results | [tests/surefire.html](docs/reports/tests/surefire.html) | 707 tests, 0 failures, 0 errors, 0 skipped |
| Coverage | [coverage/index.html](docs/reports/coverage/index.html) (summary page), with `jacoco.xml` and `jacoco.csv` | 99.0% branch coverage (311 of 314 branches) |
| Style | [checkstyle/checkstyle.html](docs/reports/checkstyle/checkstyle.html), `checkstyle-result.xml` | 90 files checked, 0 violations |
| Static analysis | [static-analysis/](docs/reports/static-analysis/) | 0 PMD violations; see [Static analysis](#static-analysis) |

Regenerate them with `./mvnw clean verify`, then
`./mvnw surefire-report:report-only` for the test results page, and
`./mvnw clean checkstyle:checkstyle` for the style report.

Bugs found by the tests are fixed. The 4 found by API testing in the first
iteration (deleting a course that still has coursework or sessions, and
creating or moving a course session onto an occupied time slot, returned 500)
return 409, and so does a row that SQLite refuses, which the database
integration test found would have been a 500.

### Static analysis

The before and after reports are committed in
[docs/reports/static-analysis/](docs/reports/static-analysis/), with a
[summary](docs/reports/static-analysis/README.md) of every finding and what we
did about it.

| Bug finder | Rule set | Before | After |
| --- | --- | --- | --- |
| PMD 7.7.0 | [pmd-ruleset.xml](pmd-ruleset.xml): all rules of PMD's Error Prone, Best Practices, Multithreading, Performance and Security categories, less two | 21 findings | 0 findings |
| AI static review, Claude Opus 5.5 | [ai-review-prompt.md](docs/reports/static-analysis/ai-review-prompt.md) | 7 defects | None of the 7 reported again. 4 new ones reported, all fixed |

PMD's findings were code quality. The AI review found the behaviour defects:
updates that left submissions and tasks pointing at the wrong course, unbounded
date ranges, a wrong error body, failed requests logged as successful, a
rounding error in the course average, and a title filter that missed accented
letters. All seven are fixed, and each fix has regression tests that fail on
the old code. The after run reported four further edge cases (an effort value
too large to store, dates at the end of the calendar, an encoded path that
skipped the client id check, and a 500 for clients that do not accept JSON);
these are fixed and tested too.

Two PMD rules are disabled, with the reason written next to each in
`pmd-ruleset.xml`:

- `UseConcurrentHashMap`: all six places it reported are maps created and used
  inside one method call, which no other thread can reach.
- `AvoidInstantiatingObjectsInLoops`: the one real case is fixed; the others
  build one object per element because the result needs one.

No finding is suppressed in the code: there are no `NOPMD` comments and no
`@SuppressWarnings("PMD")`.

## Third-party software

Application and testing libraries are downloaded through Maven; dependency
versions are declared or managed through [pom.xml](pom.xml). Run
`./mvnw dependency:tree` for the resolved list. These include Spring Boot,
Hibernate, SQLite JDBC, JUnit, and Mockito, plus Checkstyle, PMD, and JaCoCo
plugins.
No other vendored third-party application code was identified during this review.

Included third-party build scripts: `mvnw`, `mvnw.cmd`, and
`.mvn/wrapper/maven-wrapper.properties` come from
[Apache Maven Wrapper](https://github.com/apache/maven-wrapper).
[checkstyle.xml](checkstyle.xml) is a custom configuration based on Checkstyle's
[Sun ruleset](https://github.com/checkstyle/checkstyle/blob/master/src/main/resources/sun_checks.xml).
[pmd-ruleset.xml](pmd-ruleset.xml) is our own file; it selects rule categories
that ship with [PMD](https://pmd.github.io/).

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
| Static analysis: PMD setup, fixes for the findings, regression tests, reports | Claude Code (Fable 5.2), token count unavailable | |
| Static analysis: the AI review itself | Claude Code subagent (Opus 5.5): 245,980 tokens for the before run, 257,991 for the after run, about 52,500 for the re-check | The committed [ai-review-prompt.md](docs/reports/static-analysis/ai-review-prompt.md), verbatim. |
| Test documentation, missing test classes, testing guide | Claude Code (Fable 5.2), token count unavailable; its subagents for the partition documentation used 2,454,304 tokens in total | |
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
