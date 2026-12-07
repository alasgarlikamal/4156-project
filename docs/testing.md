<!-- AI usage: Testing guide: Fable 5.2, token count unavailable -->
# Testing

How the service's tests are organised. The client's tests are described in
its [E2E.md](../client/academic-planning-client/E2E.md).

```bash
./mvnw clean verify                    # style, all tests, static analysis, coverage
./mvnw test -Dtest='*ApiTest'          # API tests only
./mvnw test -Dtest='*IntegrationTest'  # integration tests only
```

The reports of this release are committed: [test results](reports/tests/surefire.html)
and [coverage](reports/coverage/index.html).

## Levels

| Level | Meaning in this project | Test doubles |
| --- | --- | --- |
| Unit | One method or one small class. Controller tests run the controller and its request validation through MockMvc. | Mockito mocks for the services and repositories it calls |
| Class | A class with several public methods: each service, the work plan scheduler, the calendar exporter. Its unit test class covers all of them. | The same |
| API | One endpoint through the whole application, grouped by endpoint | None; SQLite in memory |
| Internal integration | Several of our classes working together | None, or a fixed clock |
| External integration | Our code with the SQLite database, the one external resource the service uses | None |

## Equivalence partitions

Each unit and API test class lists the partitions of its inputs in its class
comment, or per endpoint in the nested classes of an API test. A partition
has a short id, is marked valid or invalid, and names its boundary. Each
test's display name starts with the ids of the partitions it covers:

```java
 * <li>Range length: L1 366 days, on the limit (valid); L2 367 days, just
 *     over it (invalid); L3 a year far outside the calendar (invalid).</li>
...
    @Test
    @DisplayName("L1: a range of exactly 366 days is analyzed")
    void acceptsRangeOfExactly366Days() throws Exception {
```

## Test classes

| Test class | Level | Under test | Runs with | Tests |
| --- | --- | --- | --- | ---: |
| [ClientRequestServiceTest](../src/test/java/com/perihelionApi/client/ClientRequestServiceTest.java) | Unit, class | `ClientRequestService` | Mock repository | 40 |
| [ClientControllerTest](../src/test/java/com/perihelionApi/client/ClientControllerTest.java) | Unit | `ClientController` | MockMvc; mock service | 7 |
| [ClientRequestFilterTest](../src/test/java/com/perihelionApi/client/ClientRequestFilterTest.java) | Unit | `ClientRequestFilter` | Mock service; Spring mock request, response and chain | 14 |
| [ClientApiTest](../src/test/java/com/perihelionApi/client/ClientApiTest.java) | API | `/api/clients/me/requests`, `/api/clients/me/summary` and the `X-Client-Id` header on every `/api` path; several clients | Whole application; in-memory SQLite | 10 |
| [CorsApiTest](../src/test/java/com/perihelionApi/client/CorsApiTest.java) | API | CORS rules for browser clients | Whole application; in-memory SQLite | 7 |
| [GlobalExceptionHandlerTest](../src/test/java/com/perihelionApi/common/GlobalExceptionHandlerTest.java) | Unit | `GlobalExceptionHandler` database error handlers | No doubles needed | 13 |
| [CourseServiceTest](../src/test/java/com/perihelionApi/course/CourseServiceTest.java) | Unit, class | `CourseService` | Mock repositories | 18 |
| [CourseControllerTest](../src/test/java/com/perihelionApi/course/CourseControllerTest.java) | Unit | `CourseController` and `CourseRequest` validation | MockMvc; mock service | 15 |
| [CourseApiTest](../src/test/java/com/perihelionApi/course/CourseApiTest.java) | API | `/api/courses` | Whole application; in-memory SQLite | 22 |
| [CourseCalendarExporterTest](../src/test/java/com/perihelionApi/coursesession/CourseCalendarExporterTest.java) | Unit, class | `CourseCalendarExporter` | No doubles needed | 6 |
| [CourseSessionServiceTest](../src/test/java/com/perihelionApi/coursesession/CourseSessionServiceTest.java) | Unit, class | `CourseSessionService` | Mock repositories | 16 |
| [CourseSessionControllerTest](../src/test/java/com/perihelionApi/coursesession/CourseSessionControllerTest.java) | Unit | `CourseSessionController` and `CourseSessionRequest` validation | MockMvc; mock service and exporter | 10 |
| [CourseSessionApiTest](../src/test/java/com/perihelionApi/coursesession/CourseSessionApiTest.java) | API | `/api/courses/{courseId}/sessions` and `/api/courses/{courseId}/calendar.ics` | Whole application; in-memory SQLite | 26 |
| [CourseSessionIntegrationTest](../src/test/java/com/perihelionApi/coursesession/CourseSessionIntegrationTest.java) | Integration | Course session and course services with the calendar exporter | Real repositories; in-memory SQLite | 2 |
| [CourseworkServiceTest](../src/test/java/com/perihelionApi/coursework/CourseworkServiceTest.java) | Unit, class | `CourseworkService` | Mock repositories | 16 |
| [CourseworkControllerTest](../src/test/java/com/perihelionApi/coursework/CourseworkControllerTest.java) | Unit | `CourseworkController` and `CourseworkRequest` validation | MockMvc; mock service | 21 |
| [CourseworkApiTest](../src/test/java/com/perihelionApi/coursework/CourseworkApiTest.java) | API | `/api/coursework` | Whole application; in-memory SQLite | 23 |
| [CourseworkIntegrationTest](../src/test/java/com/perihelionApi/coursework/CourseworkIntegrationTest.java) | Integration | Course, enrollment, coursework and submission services | Real repositories; in-memory SQLite | 1 |
| [EnrollmentServiceTest](../src/test/java/com/perihelionApi/enrollment/EnrollmentServiceTest.java) | Unit, class | `EnrollmentService` | Mock repositories | 15 |
| [EnrollmentControllerTest](../src/test/java/com/perihelionApi/enrollment/EnrollmentControllerTest.java) | Unit | `EnrollmentController` and `EnrollmentRequest` validation | MockMvc; mock services | 12 |
| [EnrollmentApiTest](../src/test/java/com/perihelionApi/enrollment/EnrollmentApiTest.java) | API | `/api/enrollments` | Whole application; in-memory SQLite | 24 |
| [GradeSummaryServiceTest](../src/test/java/com/perihelionApi/gradesummary/GradeSummaryServiceTest.java) | Unit, class | `GradeSummaryService` | Mock repositories | 14 |
| [GradeSummaryApiTest](../src/test/java/com/perihelionApi/gradesummary/GradeSummaryApiTest.java) | API | `/api/courses/{id}/grade-summary` and `/api/enrollments/{id}/grade-summary` | Whole application; in-memory SQLite | 10 |
| [ProgressServiceTest](../src/test/java/com/perihelionApi/progress/ProgressServiceTest.java) | Unit, class | `ProgressService` | Mock repositories, mock grade summary and workload services, fixed clock | 9 |
| [ProgressApiTest](../src/test/java/com/perihelionApi/progress/ProgressApiTest.java) | API | `/api/enrollments/{id}/progress` | Whole application; in-memory SQLite | 8 |
| [ProgressIntegrationTest](../src/test/java/com/perihelionApi/progress/ProgressIntegrationTest.java) | Integration | Progress service with the real grade summary and workload services | Real repositories; in-memory SQLite; fixed clock | 5 |
| [SubmissionServiceTest](../src/test/java/com/perihelionApi/submission/SubmissionServiceTest.java) | Unit, class | `SubmissionService` | Mock repositories | 21 |
| [SubmissionControllerTest](../src/test/java/com/perihelionApi/submission/SubmissionControllerTest.java) | Unit | `SubmissionController`, `SubmissionRequest` and `GradeRequest` validation | MockMvc; mock service | 15 |
| [SubmissionApiTest](../src/test/java/com/perihelionApi/submission/SubmissionApiTest.java) | API | `/api/submissions` | Whole application; in-memory SQLite | 24 |
| [SubmissionGradeApiTest](../src/test/java/com/perihelionApi/submission/SubmissionGradeApiTest.java) | API | `PUT /api/submissions/{id}/grade` | Whole application; in-memory SQLite | 5 |
| [TaskServiceTest](../src/test/java/com/perihelionApi/task/TaskServiceTest.java) | Unit, class | `TaskService` | Mock repositories | 17 |
| [TaskControllerTest](../src/test/java/com/perihelionApi/task/TaskControllerTest.java) | Unit | `TaskController` and `TaskRequest` validation | MockMvc; mock service | 13 |
| [TaskApiTest](../src/test/java/com/perihelionApi/task/TaskApiTest.java) | API | `/api/tasks` | Whole application; in-memory SQLite | 37 |
| [WorkloadServiceTest](../src/test/java/com/perihelionApi/workload/WorkloadServiceTest.java) | Unit, class | `WorkloadService` | Mock repositories | 10 |
| [WorkloadApiTest](../src/test/java/com/perihelionApi/workload/WorkloadApiTest.java) | API | `/api/enrollments/{id}/workload` | Whole application; in-memory SQLite | 5 |
| [WorkPlanGenerationServiceTest](../src/test/java/com/perihelionApi/workplan/WorkPlanGenerationServiceTest.java) | Unit, class | `WorkPlanGenerationService` | Mock repositories; real scheduler | 26 |
| [WorkPlanSchedulerTest](../src/test/java/com/perihelionApi/workplan/WorkPlanSchedulerTest.java) | Unit, class | `WorkPlanScheduler` | No doubles needed | 30 |
| [WorkPlanServiceTest](../src/test/java/com/perihelionApi/workplan/WorkPlanServiceTest.java) | Unit, class | `WorkPlanService` | Mock repositories | 17 |
| [WorkPlanControllerTest](../src/test/java/com/perihelionApi/workplan/WorkPlanControllerTest.java) | Unit | `WorkPlanController` and `WorkPlanRequest` validation | MockMvc; mock service | 17 |
| [WorkPlanGenerationControllerTest](../src/test/java/com/perihelionApi/workplan/WorkPlanGenerationControllerTest.java) | Unit | `WorkPlanGenerationController` and `WorkPlanGenerationRequest` validation | MockMvc; mock service | 27 |
| [WorkPlanApiTest](../src/test/java/com/perihelionApi/workplan/WorkPlanApiTest.java) | API | `/api/workplans` | Whole application; in-memory SQLite | 27 |
| [WorkPlanGenerationApiTest](../src/test/java/com/perihelionApi/workplan/WorkPlanGenerationApiTest.java) | API | `POST /api/enrollments/{id}/work-plan` | Whole application; in-memory SQLite | 24 |
| [WorkPlanGenerationIntegrationTest](../src/test/java/com/perihelionApi/workplan/WorkPlanGenerationIntegrationTest.java) | Integration | Work plan generation service with the scheduler | Real repositories; in-memory SQLite | 14 |
| [WorkPlanIntegrationTest](../src/test/java/com/perihelionApi/workplan/WorkPlanIntegrationTest.java) | Integration | Course, enrollment, coursework, work plan and task services | Real repositories; in-memory SQLite | 1 |
| [PersistenceApiTest](../src/test/java/com/perihelionApi/PersistenceApiTest.java) | API, integration | Stored data and client logs across a restart | Application on embedded Tomcat over real HTTP; SQLite file | 5 |
| [DatabaseIntegrationTest](../src/test/java/com/perihelionApi/DatabaseIntegrationTest.java) | Integration | Repositories, the rules in `schema.sql` and the handler for database errors | In-memory SQLite; no service | 7 |
| [PerihelionApiApplicationTests](../src/test/java/com/perihelionApi/PerihelionApiApplicationTests.java) | Integration | The application context starts | Whole application; in-memory SQLite | 1 |
| **Total** | | | | **707** |

## Reuse with real parts in place of test doubles

- The API tests repeat the cases of the controller and service unit tests
  of the same resource, with the real service, repositories and SQLite in
  place of the mocks.
- [WorkPlanGenerationIntegrationTest](../src/test/java/com/perihelionApi/workplan/WorkPlanGenerationIntegrationTest.java)
  and [ProgressIntegrationTest](../src/test/java/com/perihelionApi/progress/ProgressIntegrationTest.java)
  re-run service unit tests of the same name, with the same inputs and
  expected results, on the real repositories.
- [CourseworkIntegrationTest](../src/test/java/com/perihelionApi/coursework/CourseworkIntegrationTest.java),
  [WorkPlanIntegrationTest](../src/test/java/com/perihelionApi/workplan/WorkPlanIntegrationTest.java) and
  [CourseSessionIntegrationTest](../src/test/java/com/perihelionApi/coursesession/CourseSessionIntegrationTest.java)
  repeat cases of the service unit tests in one scenario each.
- [DatabaseIntegrationTest](../src/test/java/com/perihelionApi/DatabaseIntegrationTest.java) gives the
  exception handler the errors SQLite raises, which
  [GlobalExceptionHandlerTest](../src/test/java/com/perihelionApi/common/GlobalExceptionHandlerTest.java)
  builds by hand.

## Several clients and persistent data

- [ClientApiTest](../src/test/java/com/perihelionApi/client/ClientApiTest.java)
  interleaves the requests of two clients, identified by the `X-Client-Id`
  header, and checks that each one's request log holds only its own
  requests.
- [PersistenceApiTest](../src/test/java/com/perihelionApi/PersistenceApiTest.java)
  starts the application on a database file, writes one record of each kind
  over HTTP as two clients, restarts the application on the same file and
  reads everything back. Every other test uses an in-memory database.

## Bugs found by the tests

- A row that SQLite refuses (a broken unique, foreign key or check rule)
  would have been answered with 500, because the error did not reach the
  handler as a data integrity violation. Found by
  [DatabaseIntegrationTest](../src/test/java/com/perihelionApi/DatabaseIntegrationTest.java); it is answered
  with 409.
- Deleting a course that still has coursework or sessions, and putting a
  course session on an occupied time slot, returned 500. Found by the API
  tests in the first iteration; they return 409.
- The defects found by the AI review are fixed, each with regression
  tests: see [reports/static-analysis/README.md](reports/static-analysis/README.md).

## Coverage

The full test suite covers 99.0% of the branches (311 of 314) and 99.5% of
the lines, measured by JaCoCo: see the [report](reports/coverage/index.html).
The build fails below 80% branch coverage.
