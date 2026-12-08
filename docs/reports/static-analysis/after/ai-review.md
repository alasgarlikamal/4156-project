<!-- AI usage: Static analysis: Claude Code subagent on Claude Opus 5.5, 257,991 tokens for this run -->
# AI static review: after the fixes

| | |
| --- | --- |
| Reviewer | Claude Code subagent on Claude Opus 5.5, read-only |
| Prompt | [ai-review-prompt.md](../ai-review-prompt.md), the same as the before run |
| Code reviewed | Branch `dev/static-analysis` at `084ea07`, which has the fixes for all seven findings of the before run |
| Date | 2026-12-07 |
| Tokens | 257,991, as reported by Claude Code for this run |

The report below is the reviewer's output, unedited. The reviewer was told not
to open the before report, so this run is independent of it. It numbers its
findings from AI-1 again: **these IDs are not the IDs of the before report.**
None of the seven before findings is reported again; the four findings here
are new. What we did with them is in [../README.md](../README.md#after).

---

# AI static review: findings

I read every file under `src/main/java/com/perihelionApi` and `src/main/resources` and checked them against `docs/api.md`. I also read `src/test/java/com/perihelionApi/client/ClientRequestFilterTest.java` and part of `CourseSessionApiTest.java` to confirm intended behaviour. I compiled, ran and changed nothing.

| ID | Severity | File and line | Description |
| --- | --- | --- | --- |
| AI-1 | medium | `src/main/java/com/perihelionApi/coursework/CourseworkRequest.java:29` (also `task/TaskRequest.java:31`) | Effort hours have no upper bound. A value beyond the double range is accepted and stored as an infinite REAL, and every later read of that row returns 500. |
| AI-2 | low | `src/main/java/com/perihelionApi/workload/WorkloadService.java:152-158`, `src/main/java/com/perihelionApi/progress/ProgressService.java:93` | Dates at the edge of `LocalDate`'s range pass validation, then overflow date arithmetic. The workload and progress endpoints return 500 instead of 400. |
| AI-3 | low | `src/main/java/com/perihelionApi/client/ClientRequestFilter.java:49-51` | The filter tests the raw request URI for `/api/`. A path such as `/api;x/courses` or `/%61pi/courses` still reaches the API but skips `X-Client-Id` validation and request logging. |
| AI-4 | low | `src/main/java/com/perihelionApi/coursesession/CourseSessionController.java:103` | `GET /courses/{id}/calendar.ics` with `Accept: text/calendar` for an unknown course cannot write the JSON error, so it ends in 500 instead of 404. |

## AI-1: unbounded effort hours can make a coursework or task row unreadable

**Trigger.**
1. `POST /api/courses` with a valid body. Say it returns course 1.
2. `POST /api/coursework` with `{"courseId":1,"kind":"ASSIGNMENT","title":"x","deadline":"2026-11-01T23:59:00Z","estimatedEffortHours":1e400}`.
3. `GET /api/coursework` or `GET /api/coursework/{id}`.

The same happens with `POST /api/tasks` and `"estimatedWorkHours":1e400`.

**Actual.** Step 2 returns 201 and echoes `1E+400` from the in-memory entity. The column is declared `numeric` (`schema.sql:41`, and `:92` for tasks), so SQLite turns the out-of-range number into an infinite REAL. Reading it back as `BigDecimal` then fails, whether the driver parses the text (`Inf`) or calls `BigDecimal.valueOf(double)`. From then on, every request that loads the row returns 500:
- the coursework list and single-coursework GET;
- `POST /submissions` for that coursework;
- workload, progress and work plan generation for any enrollment in that course.

For tasks, the failing reads are the task list and single-task GET, workload, and work plan generation for any enrollment of the same learner, because generation loads the learner's tasks in every course.

**Expected.** Either 400 at step 2, or the stored value read back unchanged. `docs/api.md:217` only says effort must be nonnegative.

**Code.**
- `CourseworkRequest.java:29` has only `@NotNull @DecimalMin("0.0")`, and `CourseworkService.java:161` stores the value.
- `TaskRequest.java:31` is the same, and `TaskService.java:173` stores it.
- By contrast, `WorkPlanRequest.java:27` and `GradeRequest.java:15` are bounded.

The same unbounded column also keeps only about 15 significant digits, so a long effort value comes back changed.

**Confidence.** Likely; needs a test to confirm. The result depends on SQLite storing the overflow as infinity and on sqlite-jdbc's `BigDecimal` read path.

## AI-2: extreme dates overflow `LocalDate` and return 500

**Trigger.** Use an existing enrollment and send `GET /api/enrollments/{id}/workload?from=%2B999999999-12-31&to=%2B999999999-12-31`. The same query on `/progress` fails too.

**Actual.** Both parsers accept the expanded-year form:
- `@DateTimeFormat(iso = ISO.DATE)` at `EnrollmentController.java:101-104`;
- the `uuuu-MM-dd` pattern at `ProgressController.java:38-41`, because `uuuu` accepts a sign and more than four digits.

`requireValidRange` passes, since the range is 0 days.
- **Workload:** in `createWeeks`, `monday.plusWeeks(1)` at `WorkloadService.java:158` runs after the last Monday and goes past `LocalDate.MAX`.
- **Progress:** `to.plusDays(1)` at `ProgressService.java:93` overflows first.

Both throw `DateTimeException`. `GlobalExceptionHandler` does not handle it, so the response is 500.

A `from` near `LocalDate.MIN` that is not a Monday fails the same way at `WorkloadService.java:152-153` (`previousOrSame(MONDAY)`).

**Expected.** 400. The docs say dates are `YYYY-MM-DD` and that invalid dates return 400 (`docs/api.md:54-55, 164-165`); 500 is reserved for unexpected failures (`:446`).

**Confidence.** Certain from the code.

## AI-3: client-id validation and request logging can be skipped through path encoding

**Trigger.**
- `GET /api;x=1/courses` (or `GET /%61pi/courses`) with header `X-Client-Id: not-a-uuid`.
- The same paths with a valid `X-Client-Id`, followed by `GET /api/clients/me/requests`.

**Actual.**
- Tomcat maps the filter (`ClientTrackingConfig.java:32`, `/api/*`) on the decoded path with path parameters removed, so the filter runs.
- `shouldNotFilter` (`ClientRequestFilter.java:49-51`) then checks the raw `getRequestURI()` (`/api;x=1/courses` or `/%61pi/courses`) with `startsWith("/api/")`. That returns false, so the filter does nothing.
- Spring MVC's path-pattern matching decodes segments and ignores `;` parameters, so the request still reaches `CourseController.list`.

As a result, the invalid header is not rejected (200 instead of 400), and a request with a valid header is never logged.

**Expected.** 400 `Invalid X-Client-Id header` "on any `/api/**` path", and every API request logged (`docs/api.md:19-24`).

**Confidence.** Likely; needs a test to confirm against the embedded Tomcat's URI handling.

## AI-4: calendar export of a missing course with `Accept: text/calendar` returns 500

**Trigger.** `GET /api/courses/999999/calendar.ics` with `Accept: text/calendar`, which is a natural header for a calendar client.

**Actual.**
1. The handler matches, because it `produces = "text/calendar"` (`CourseSessionController.java:103`).
2. `CourseSessionService.findCourse` throws `NotFoundException` (`CourseSessionService.java:133-135`).
3. `GlobalExceptionHandler.handleNotFound` (`GlobalExceptionHandler.java:104-109`) returns an `ErrorResponse`, which can only be written as JSON. The request's Accept header excludes JSON, so writing it throws `HttpMediaTypeNotAcceptableException`.
4. Spring abandons that handler and goes on with the original `NotFoundException`. No other resolver handles it, so the container answers 500.

**Expected.** 404. The docs say "An unknown course returns 404 as JSON" (`docs/api.md:144-145`). At minimum the status should be 404.

**Confidence.** Needs a test to confirm. The exact status depends on Spring's handling when an exception handler fails, but it will not be the documented 404 JSON.

## Areas checked with no defect found

- **`GlobalExceptionHandler`.** Every exception type that reaches it maps to the documented status and body: `BadRequestException`, `NotFoundException`, `ConflictException`, bean-validation failures (field and `@AssertTrue` properties), unreadable or missing bodies, path and query conversion failures, missing required parameters, and `DataIntegrityViolationException`. Empty `from`/`to` values become "Missing required parameter".
- **Courses.** Create, read, replace and delete work as documented. Code pattern and blank-to-null, the title length limit, strict start before end and the 366-day term limit all match. Trimmed AND filters, the case-insensitive title match done in Java, exact code match and title ordering are correct. Delete checks enrollments, then coursework, then sessions, and deletes nothing on a 409.
- **Course sessions.** Weekday and time validation, the duplicate 409 on POST and PUT (excluding the session itself), 404 when the session belongs to another course, and weekday/start-time ordering are correct.
- **Calendar export.** Covered apart from AI-4: one event per matching term day including both ends, New York to UTC conversion with daylight saving time, unique UIDs, the `CODE - Title` summary, text escaping, 75-octet line folding, and the headers.
- **Enrollments.** UUID parsing and lower-case normalisation, the duplicate pair checks on POST and PUT, the course-change guard when submissions or tasks exist, the delete guards (submissions, work plans, tasks), and the AND filters ordered by ID are correct.
- **Coursework.** Validation, `kind` in a body (malformed body) versus a query (invalid parameter), the course-change guard, the delete guards, and deadline-then-ID ordering are correct.
- **Submissions.** The same-course rule, duplicate pair checks on POST and PUT, `submittedAt` defaulting on POST and kept on PUT, the grade cleared when the enrollment or coursework changes, and grade validation (0–100, non-null) with replacement are correct.
- **Work plans.** Range validation, `createdAt` set on create and preserved on replace, the PUT guards for enrollment change and task dates outside the range, and the delete guard are correct.
- **Tasks.** All three consistency rules are enforced on both POST and PUT, and required fields are checked.
- **Work plan generation.**
  - Selection: deadline UTC date inside the range, not submitted, only uncovered hours, rounded to two places.
  - Scheduling: deadline day excluded, sessions of at most 2 hours, least-loaded earliest day wins, and load counted across all of the learner's courses.
  - Output: one task per item per day, part titles with surrogate-safe truncation, a plan saved even with no tasks, everything in one transaction, and tasks ordered by date then ID.
  - Both worked examples in `docs/api.md` (lines 378-401 and 510-513) reproduce exactly.
- **Workload.** Covered apart from AI-2: Monday-to-Sunday weeks, kind weights, uncovered effort placed in the deadline week, the clustering bonus, submitted coursework excluded, the 366-day limit, and the earliest week winning a tie for hardest week (null when every score is zero).
- **Progress.** Covered apart from AI-2: due, elapsed and on-time counts, the rate to 4 places half up (null when nothing has elapsed), the half split giving the extra day to the first half, and the grade change computed exactly then rounded once.
- **Grade summaries.** UTC deadline-date filtering, the mean of grades, the exact average of student averages, null and zero results when there is nothing to count, and history ordering are correct.
- **Client activity.** Covered apart from AI-3: header validation and normalisation, 500 recorded when an exception escapes, log failures kept from affecting the request, rejected-header requests deliberately not logged (as the tests intend), `limit` clamping, summary counts and first/last seen.
- **CORS.** The configuration matches the docs.
- **Concurrency and resources.** With one pooled connection and `open-in-view=false`, transactions run one at a time, so the check-then-write sequences cannot interleave and nothing needs two connections. There is no shared mutable state and nothing is left open.
- **`schema.sql`.** Every foreign-key, unique and check constraint is checked first in the service, so the database 409 handling is only a backstop.
- **`application.properties`.** No defect.
