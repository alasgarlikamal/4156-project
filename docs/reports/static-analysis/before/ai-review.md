<!-- AI usage: Static analysis: Claude Code subagent on Claude Opus 5.5, 245,980 tokens for this run -->
# AI static review: before the fixes

| | |
| --- | --- |
| Reviewer | Claude Code subagent on Claude Opus 5.5, read-only |
| Prompt | [ai-review-prompt.md](../ai-review-prompt.md) |
| Code reviewed | `main` at `3eaa81b` (the PMD setup commits change no service code) |
| Date | 2026-12-07 |
| Tokens | 245,980, as reported by Claude Code for this run |

The report below is the reviewer's output. The only edit is the removal of its
opening line, which named the local checkout directory. Paths are relative to
the repository root. What we did with each finding is in
[../README.md](../README.md).

---

# AI static review: findings

I read every file under `src/main/java/com/perihelionApi` and `src/main/resources`, and compared them against `docs/api.md`. I read some of the tests to check intent. Nothing was built, run, or changed.

## Summary

| ID | Severity | File and line | Description |
| --- | --- | --- | --- |
| AI-1 | medium | `src/main/java/com/perihelionApi/enrollment/EnrollmentService.java:127-140`, `src/main/java/com/perihelionApi/coursework/CourseworkService.java:102-107,136-145`, `src/main/java/com/perihelionApi/workplan/WorkPlanService.java:100-105,130-140` | A PUT on an enrollment, coursework or work plan can break the submission and task consistency rules without any error. Grades then drop out of every grade summary, and the affected records can no longer be edited. |
| AI-2 | medium | `src/main/java/com/perihelionApi/progress/ProgressService.java:95`, `src/main/java/com/perihelionApi/workload/WorkloadService.java:127-139` | The progress and workload endpoints accept any date range. An extreme year makes progress return 500. Workload builds billions of week objects while holding the only database connection. |
| AI-3 | medium | `src/main/java/com/perihelionApi/gradesummary/GradeSummaryService.java:136-142` | When `from` is after `to`, both grade-summary routes return 400 with Spring Boot's default error body instead of the documented `{"message","fieldErrors"}` body. |
| AI-4 | low | `src/main/java/com/perihelionApi/client/ClientRequestFilter.java:70-75` | A request that fails with an unhandled exception (the client gets 500) is logged with status 200, and the summary counts it as successful. |
| AI-5 | low | `src/main/java/com/perihelionApi/gradesummary/GradeSummaryService.java:127-131,167-173` | The class average rounds each student average to 34 digits before the final half-up rounding, so it can come out 0.01 too low. |
| AI-6 | low | `src/main/java/com/perihelionApi/coursesession/CourseCalendarExporter.java:53-55,61-71`, `src/main/java/com/perihelionApi/coursesession/CourseSessionService.java:125-131` | The calendar export has no limit on term length. It builds every event in memory inside a read-only transaction that holds the only database connection. |
| AI-7 | low | `src/main/java/com/perihelionApi/course/CourseRepository.java:28,45-46` | The course `title` filter does not ignore case for letters outside ASCII (SQLite's `upper()` only changes a–z). |

---

## AI-1 (medium): a PUT on a parent record skips the consistency rules for submissions and tasks

**Trigger (enrollment variant)**
1. POST two courses (ids 1 and 2). POST enrollment E (`courseId` 1, learner L). POST coursework C (`courseId` 1, deadline `2026-11-15T23:59:00Z`). POST submission S (E, C). Then `PUT /api/submissions/S/grade` with `{"grade":90}`.
2. `PUT /api/enrollments/E` with `{"courseId":2,"learnerRef":"L"}` returns 200. `PUT /api/coursework/C` with `"courseId":2` has the same effect.
3. `GET /api/enrollments/E/grade-summary?from=2026-11-01&to=2026-11-30` returns `averageGradePercentage: null` and `gradedItemCount: 0`. `GET /api/courses/1/grade-summary?...` and `/api/courses/2/grade-summary?...` both return a count of 0. The grade of 90 is missing from every summary.
4. `PUT /api/submissions/S` with its own unchanged values, `{"enrollmentId":E,"courseworkId":C}`, now returns 409 `Coursework must belong to the enrollment's course`.

**Trigger (work plan variant)**
- Start with plan P (E, `2026-10-01`..`2026-12-15`) and task T (E, P, C, `2026-10-30`).
- `PUT /api/workplans/P` that moves P to another enrollment E2, or sets `rangeEnd` to `2026-10-15`, returns 200.
- T now breaks rule 1 (its enrollment must own the plan) or rule 3 (its date must fall inside the plan). Any `PUT /api/tasks/T` with its current values returns 409.
- After moving P to E2, and with E having no submissions, `DELETE /api/enrollments/E` passes both guards. It then fails on the `fk_task_enrollment` foreign key and returns 409 `Request conflicts with existing data`, not a guard message.

**Actual:** the parent PUT succeeds and leaves dependent rows that break the rules documented in `docs/api.md`. Those rules are: a submission's coursework must belong to the enrollment's course; a task's enrollment must own its work plan; a task's coursework must belong to the enrollment's course; a task's `targetDate` must fall inside the work plan's range.

**Expected:** the rules are enforced when submissions or tasks are created or updated (`src/main/java/com/perihelionApi/task/TaskService.java:151-166`, `src/main/java/com/perihelionApi/submission/SubmissionService.java:184-191`). A parent change that would break them should be refused (409) in the same way.

**Code**
- `EnrollmentService.update` (lines 127-140) only checks for a duplicate course/learner pair (132-136), then calls `enrollment.setCourse(course)` (137). It never looks at the enrollment's submissions, work plans or tasks.
- `CourseworkService.apply` (lines 136-145) resolves the new course and calls `setCourse` (138-140). It never looks at submissions or tasks.
- `WorkPlanService.apply` (lines 130-140) sets the enrollment and range (136-138). It never looks at the plan's tasks.
- Effect on summaries:
  - `GradeSummaryService.qualifyingGrades` (`src/main/java/com/perihelionApi/gradesummary/GradeSummaryService.java:149-150`) drops a submission when its coursework's course differs from `courseId`.
  - `SubmissionRepository.findForGradeSummaryByCourseId` (`src/main/java/com/perihelionApi/submission/SubmissionRepository.java:93-99`) selects submissions by the enrollment's course.
  - So the moved grade matches neither course's summary.
- `EnrollmentService.delete` (154-161) checks for submissions and work plans but not tasks. `TaskRepository.existsByEnrollmentId` (`src/main/java/com/perihelionApi/task/TaskRepository.java:61`) exists but is never called.

**Confidence:** certain that the code allows this. Likely a defect: the docs present the rules as invariants, and summaries silently lose grades. The docs also list no 409 for these three PUTs, so the maintainers may see it as a gap in the docs as well.

---

## AI-2 (medium): progress and workload accept unbounded date ranges

**Trigger A (certain):** `GET /api/enrollments/1/progress?from=2026-01-01&to=%2B999999999-12-31`, where enrollment 1 exists.
- `ProgressController` (`src/main/java/com/perihelionApi/progress/ProgressController.java:38-41`) parses dates with `@DateTimeFormat(pattern = "uuuu-MM-dd")`. Spring builds a strict formatter from it, and `uuuu` accepts a signed year with more than four digits.
- `ProgressService.analyze` passes the order check (86) and the enrollment lookup (90-93).
- Line 95, `to.plusDays(1)`, throws `DateTimeException` because year 1,000,000,000 is out of range.
- `GlobalExceptionHandler` has no handler for it, so the client gets 500 with the framework error body.

**Trigger B (likely):** `GET /api/enrollments/1/workload?from=2026-01-01&to=%2B999999999-12-31`.
- `@DateTimeFormat(iso = DATE)` (`src/main/java/com/perihelionApi/enrollment/EnrollmentController.java:101-104`) uses `ISO_DATE`, which accepts a signed 9-digit year.
- `WorkloadService.analyze` line 112 calls `createWeeks`. Its loop (134-137) puts a `WeekAccumulator` in a `LinkedHashMap` for each of about 5.2×10^10 weeks. The heap runs out (OutOfMemoryError, after heavy garbage-collection thrashing) long before the loop ends.
- This happens inside the class-level `@Transactional(readOnly = true)` (line 44). That transaction holds the only pooled connection (`spring.datasource.hikari.maximum-pool-size=1`, `src/main/resources/application.properties:5`). Every other request waits for Hikari's 30-second timeout and then fails.
- The same path runs through progress with `to=%2B999999999-12-30`: line 95 succeeds, then line 114 calls the workload analysis.
- Even `to=9999-12-31`, a valid `YYYY-MM-DD` value, produces about 417,000 weeks, or roughly 55 MB of JSON.

**Expected:** 400 for a range outside the documented `YYYY-MM-DD` format or above a sane size. Work plan generation already has such a limit (`src/main/java/com/perihelionApi/workplan/WorkPlanGenerationRequest.java:56-62`, at most 366 days).

**Confidence:** trigger A is certain. Trigger B: the unbounded loop is certain; the exact way it fails depends on heap size.

---

## AI-3 (medium): a reversed grade-summary range returns the wrong error body

**Trigger:** `GET /api/enrollments/1/grade-summary?from=2026-11-30&to=2026-11-01`. The course route `/api/courses/1/grade-summary` behaves the same.

**Actual:** 400 with Spring Boot's default error body:
`{"timestamp":"…","status":400,"error":"Bad Request","path":"/api/enrollments/1/grade-summary"}`.
The reason `from must be on or before to` is dropped, because `server.error.include-message` defaults to `never`. There is no `fieldErrors` field.

**Expected:** `{"message":"from must be on or before to","fieldErrors":{}}`. That is the documented shape, and it is what progress (`src/main/java/com/perihelionApi/progress/ProgressService.java:86-88`) and workload (`src/main/java/com/perihelionApi/workload/WorkloadService.java:95-98`) return for the same mistake, because they throw `BadRequestException`, which `src/main/java/com/perihelionApi/common/GlobalExceptionHandler.java:48-53` handles.

**Code**
- `GradeSummaryService.validateRange` (lines 136-142), called at lines 67 and 115, throws `ResponseStatusException(BAD_REQUEST, ...)`.
- `GlobalExceptionHandler` (lines 28-120) has no handler for `ResponseStatusException`.
- Spring's own resolver therefore calls `response.sendError(400, reason)`, and Boot's `/error` page writes the body.
- `GradeSummaryApiTest` lines 118-120 check only the status. MockMvc does not render `/error`, so the tests cannot see this difference.

**Related (less sure this is unintended):** a missing `from` or `to` on grade-summary, progress or workload raises `MissingServletRequestParameterException`. That produces the same Boot body. The docs list missing dates as a 400 for these routes, but only warn that "framework-generated errors such as 405/415" may use a different body.

**Confidence:** certain.

---

## AI-4 (low): requests that end in 500 are logged as 200

**Trigger:** send any request with `X-Client-Id: U` that ends in an exception nothing handles. Examples: AI-2 trigger A, or a request that times out waiting for the single connection (`CannotCreateTransactionException`). Then call `GET /api/clients/me/requests` and `GET /api/clients/me/summary` with the same `U`.

**Actual:** the log entry shows status 200, and `successfulRequests` counts it. The client actually received 500.

**Expected:** the log should record 500. The docs say every request is logged with its status, and the summary counts only 2xx responses.

**Code**
- The exception leaves `chain.doFilter` (`src/main/java/com/perihelionApi/client/ClientRequestFilter.java:71`) wrapped in a `ServletException`.
- The `finally` block (72-75) reads `response.getStatus()`, which is still the default 200. The container sets 500 only after the exception has left the filter chain, and then forwards to `/error`. This filter never sees that forward: it is mapped to `/api/*`, and `OncePerRequestFilter` skips error dispatches.
- `ClientRequestService.summary` counts statuses 200–299 as successful (`src/main/java/com/perihelionApi/client/ClientRequestService.java:33-36,136-137`).
- Exceptions that Spring handles itself with `sendError` (404, 405, 400 and so on) are logged correctly.

**Confidence:** certain from the code.

---

## AI-5 (low): the class average can round the wrong way

**Trigger:** one course with three enrollments and three coursework items in the range. The grades are:
- A: 80, 80, 80.016
- B: 80, 80, 80.016
- C: 80, 80, 80.013

Then call `GET /api/courses/{id}/grade-summary?...`.

**Actual:** `classAverageGradePercentage` is 80.00.
- Each student average is divided with `MathContext.DECIMAL128` (lines 128-130), which rounds down here: A and B give 80.00533333333333333333333333333333, C gives 80.00433333333333333333333333333333.
- Their sum is 240.01499999999999999999999999999999.
- `responseAverage` (167-173) divides by 3, rounding half-up to two places, which gives 80.00.

**Expected:** the exact average is (240.016 + 240.016 + 240.013) / 9 = 80.005. The docs say the student averages are averaged and the final value is rounded half-up to two places, which gives 80.01.

**Confidence:** certain (arithmetic). It only happens when repeating-decimal averages sum to exactly a `.xx5` boundary. The enrollment summary rounds once and is not affected.

---

## AI-6 (low): calendar export has no limit on term length

**Trigger:**
1. POST `/api/courses` with `{"title":"T","termStart":"2026-09-01","termEnd":"9999-12-31"}`. It is accepted, because `src/main/java/com/perihelionApi/course/CourseRequest.java:40-46` only checks that start is before end.
2. Add several sessions. There is no limit on how many distinct weekday/time pairs a course can have.
3. Call `GET /api/courses/{id}/calendar.ics`.

**Actual:**
- `appendSessionEvents` (`src/main/java/com/perihelionApi/coursesession/CourseCalendarExporter.java:61-71`) walks the term one day at a time for each session (53-55). That writes about 416,000 events per session, at about 160–200 bytes each (roughly 70–80 MB per session), into a single `StringBuilder`. The text is then copied by `toString()` and again when encoded to UTF-8.
- With about ten or more sessions this reaches gigabytes, so an OutOfMemoryError (500) is likely.
- All of this runs inside `CourseSessionService.exportCalendar`'s `@Transactional(readOnly = true)` (`src/main/java/com/perihelionApi/coursesession/CourseSessionService.java:125-131`). That transaction holds the only pooled connection, so other requests wait and then fail.

**Expected:** the service should either reject unreasonable terms or limit or stream the export.

**Confidence:** the unbounded loop and the transaction scope are certain. A test is needed to confirm at what size memory runs out.

---

## AI-7 (low): the title filter only ignores case for ASCII letters

**Trigger:** POST a course titled `Études avancées`, then call `GET /api/courses?title=études`. The response is `[]`.

**Code:**
- `CourseService.list` (`src/main/java/com/perihelionApi/course/CourseService.java:92-99`) calls the derived query `findByTitleContainingIgnoreCase…` (`src/main/java/com/perihelionApi/course/CourseRepository.java:28,45-46`).
- Spring Data turns that into `upper(title) like upper(?)`.
- SQLite's built-in `upper()` only changes ASCII a–z. The SQLite bundled with sqlite-jdbc has no ICU support.
- So `ÉTUDES AVANCéES` is compared against `%éTUDES%` and does not match.

**Expected:** a case-insensitive substring match, as the docs state.

**Confidence:** likely. It depends on the bundled SQLite being built without ICU, which is the default; a test would confirm it.

---

## Areas checked with no defect found

- **Optional use:** every lookup uses `orElseThrow` and maps a miss to `NotFoundException`.
- **Stream collectors:**
  - The `toMap` in `ProgressService` (104-107) cannot meet duplicate keys or null values: `(enrollment_id, coursework_id)` is unique and `submitted_at` is not null.
  - The `toMap` calls in work plan generation have merge functions.
  - `groupingBy` and `partitioningBy` are safe.
- **Transactions:**
  - Each controller makes a single service call.
  - Progress joins the grade-summary and workload transactions.
  - Generation stores the plan and its tasks in one transaction.
  - Every update method finishes its checks before changing the entity, so a failed check changes nothing.
- **Single-connection pool:**
  - No code runs in a nested or `REQUIRES_NEW` transaction, and none opens a second connection.
  - The filter's `record()` runs after the request's transaction has given its connection back.
  - Because all work goes through one connection, the check-then-write delete guards and duplicate checks cannot race.
- **Delete guards:** the order and messages match the docs. `PRAGMA foreign_keys=ON` backs them up, and the resulting `DataIntegrityViolationException` becomes 409.
- **`GlobalExceptionHandler`:** handles `MethodArgumentNotValid` (field errors, including `@AssertTrue` properties), `HttpMessageNotReadable` (also bad enums and times in bodies), `MethodArgumentTypeMismatch`, `NotFound`, `Conflict` and `DataIntegrityViolation`.
- **Request body validation:** checked against the docs for courses (code pattern, empty code stored as null), sessions, coursework, enrollments (canonical UUID), submissions (`submittedAt` defaults and preservation), grade (BigDecimal 0..100), work plans, tasks, and generation (366 days, two decimals).
- **`schema.sql` against entity and request checks:** the grade range, `range_end > range_start`, weekday, `end_time > start_time`, coursework kind, and the unique keys are all consistent.
- **Submission grades:** the grade is cleared when the enrollment or coursework changes and kept when only the timestamp changes.
- **Work plan generation:**
  - Remaining hours exclude submitted and already-planned work and are rounded to hundredths.
  - Days are picked by least load, with the earliest day winning ties.
  - The deadline day is never used, and the load includes the learner's tasks in other courses.
  - The `(part i of n)` titles never split a surrogate pair.
  - Tasks are returned by date, then ID.
  - I traced the docs example by hand and got the documented output.
- **Workload:** exam weighting, uncovered hours put in the deadline week, 2-point clustering, the hardest week (earliest wins a tie, null when all zero), and exclusion of submitted coursework.
- **Progress:** due and elapsed counts, the on-time check, completion rate (four places, half-up), how the window is split into halves with the extra day going to the first half, and the grade-change calculation (exact difference, rounded once).
- **Enrollment grade summary:** the eligible-grade filter, sorting, and single rounding.
- **Dates and time zones:** deadlines are grouped by UTC date, progress uses a UTC clock, and the calendar converts America/New_York to UTC. Strict date parsing rejects dates such as `2026-02-30`.
- **Calendar format:** CRLF line endings, folding at 75 octets, text escaping, unique UIDs, `Content-Type` and `Content-Disposition`.
- **CORS:** allowed methods and headers, the exposed `Content-Disposition`, preflight skipping request logging, and CORS headers on the filter's own 400.
- **Client tracking:** UUID header validation and normalization, `limit` clamped to 1..500, the 2xx count, null first/last seen, and path truncation.
- **Lazy loading:** with `open-in-view=false`, every entity is mapped to a response object inside its transaction.
