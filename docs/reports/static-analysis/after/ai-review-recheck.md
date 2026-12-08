<!-- AI usage: Static analysis: Claude Code subagent on Claude Opus 5.5, about 52,500 tokens for this re-check -->
# AI static review: re-check of the after findings

| | |
| --- | --- |
| Reviewer | The same Claude Code subagent on Claude Opus 5.5 that wrote [ai-review.md](ai-review.md), read-only |
| Question | Does each of its four findings still occur in the current code, and do the changes introduce a new defect? It was told not to assume anything was fixed. |
| Code reviewed | Branch `dev/static-analysis` at `d1b5588`, which has the fixes for the four findings |
| Date | 2026-12-07 |
| Tokens | About 52,500. Claude Code reported 310,510 for this reviewer in total, 257,991 of them for the review itself |

This is not a third full review. It covers the four findings of the after
report and the files changed to fix them. The report below is the reviewer's
output, unedited. Its one new finding, N-1, was reproduced and fixed
afterwards; see [../README.md](../README.md#after).

---

# AI static review: re-check of the four findings

None of the four triggers still produces its defect. One new low-severity regression comes from the `ClientRequestFilter` change; it needs a test to confirm. Each trigger below was walked through the current code; nothing was compiled, run or tested.

| ID | Status | Deciding file and lines |
| --- | --- | --- |
| AI-1 | no longer present | `src/main/java/com/perihelionApi/coursework/CourseworkRequest.java:33-34`, `src/main/java/com/perihelionApi/task/TaskRequest.java:35-36`, `src/main/java/com/perihelionApi/common/GlobalExceptionHandler.java:31-43` |
| AI-2 | no longer present | `src/main/java/com/perihelionApi/workload/WorkloadService.java:157-160`, `src/main/java/com/perihelionApi/progress/ProgressService.java:86` |
| AI-3 | no longer present | `src/main/java/com/perihelionApi/client/ClientRequestFilter.java:47-52`, `:57-69` |
| AI-4 | no longer present | `src/main/java/com/perihelionApi/common/GlobalExceptionHandler.java:105-110`, `:143-146` |

**AI-1 (effort hours have no upper bound).**
- **The trigger.** `"estimatedEffortHours":1e400` now fails the new `@DecimalMax("10000.0")` at `CourseworkRequest.java:33`. `"estimatedWorkHours":1e400` on a task fails the same check at `TaskRequest.java:35`.
- **What happens now.** Bean Validation throws `MethodArgumentNotValidException`, and `GlobalExceptionHandler.java:31-43` returns 400 "Validation failed". The service is never reached and nothing is stored.
- **Other write paths.** `CourseworkService.java:161` and `TaskService.java:173` take only validated request values. The tasks that work plan generation creates are at most 2 hours each, so they are bounded too.
- **What remains.**
  - My aside about values with more than about 15 significant digits coming back changed still holds, because no scale limit was added. It is a minor precision loss, not the 500 the trigger showed.
  - A database that already holds an infinite value stored before this change still fails on read. Validation only protects new writes.

Confidence: certain from the code that the trigger now gets 400.

**AI-2 (extreme dates overflow `LocalDate` and return 500).**
- **Workload.** For `from=to=+999999999-12-31`, `requireValidRange` passes the reversed check (149) and the 366-day check (153). It then throws `BadRequestException` at 157-160 because `to` is after `MAX_DATE`. That happens at line 106, before `createWeeks` (163-175) runs, so the overflowing `plusWeeks` at 171 is never reached.
- **Progress.** `ProgressService` calls the same check at line 86, before `to.plusDays(1)` at 93. A `from` before 0001-01-01 is rejected the same way.
- **Result.** Both endpoints return 400 with the message the docs now state (`docs/api.md:168-170`, `:189-190`).
- **At the new limits.** With `to=9999-12-31`, the arithmetic stays inside `LocalDate`'s range. The last week runs from 9999-12-27 to 10000-01-02 and `plusDays(1)` gives 10000-01-01, so nothing throws. The response's `weekEnd` would then serialise as `+10000-01-02`, which is outside `YYYY-MM-DD`; this is cosmetic, not a failure.

Confidence: certain from the code.

**AI-3 (client-id validation and logging skipped through path encoding).**
- **How the filter decides now.** `shouldNotFilter` (47-52) tests `matchedPath`. That method (57-69) parses `getRequestURI()` with `RequestPath.parse` and joins each segment's `valueToMatch()`, which is percent-decoded and has `;` parameters removed, with the `/` separators.
- **Both triggers.** `/api;x=1/courses` and `/%61pi/courses` both become `/api/courses`. The filter therefore runs: an invalid `X-Client-Id` gets 400 (79-84), and a valid one is recorded (91-96).
- **Remaining gaps.** The filter now reads the path the same way Spring MVC matches it, so I see no remaining gap between them.

Confidence: likely; needs a test to confirm against the embedded Tomcat.

**AI-4 (calendar export of an unknown course returns 500 under `Accept: text/calendar`).**
- **What changed.** `handleNotFound` (105-110) now builds its response through `json()` (143-146), which sets `Content-Type: application/json` on the `ResponseEntity`.
- **Why that fixes it.** When a response already carries a concrete content type, Spring writes the body with that type and skips Accept negotiation. The `ErrorResponse` is written by Jackson, and the request returns 404 JSON instead of failing with `HttpMediaTypeNotAcceptableException`.
- **Scope.** Every other handler uses `json()` as well. `docs/api.md:465-466` now documents that errors are always JSON.

Confidence: likely; needs a test to confirm.

## New defects in the changed code

**N-1 (low): a malformed path parameter now makes the client filter itself fail, so the request is not logged and a bad `X-Client-Id` gets 500 instead of 400.**
- **Trigger.** `GET /api/courses;x=%zz`, once without the header and once with `X-Client-Id: not-a-uuid`.
- **Before the change.**
  - Tomcat removes `;x=%zz` before it percent-decodes the path, so the request reaches the filters.
  - The old filter checked the raw URI, saw it starts with `/api/`, and validated the header (400 for a bad one).
  - Without a bad header it passed the request on. Spring MVC's own path parsing then failed and the request ended in 500, which the filter's `finally` block recorded.
- **Now.**
  - `RequestPath.parse(...)` at `ClientRequestFilter.java:59-60` decodes path-parameter values. It throws `IllegalArgumentException` ("Invalid encoded sequence") inside `shouldNotFilter`.
  - That is before the header check (78-87) and outside the try/finally (91-96), so the response is 500 and no log row is written.
  - With a bad header, the response is 500 instead of the documented 400.
- **Contract broken.** `docs/api.md:21-26` says a bad header returns 400 "on any `/api/**` path" and that a request ending in a server error is logged with status 500.
- **What did not change.** Without a bad header the status is 500 both before and after. The regression is the missing log row, plus 500 instead of 400 when the header is bad.
- **Possible fix.** Catch the parse failure in `matchedPath` and fall back to filtering the request.

Confidence: needs a test to confirm. It depends on Tomcat passing an invalid escape inside a path parameter through to the filters, and on Spring's eager decoding of path parameters.
