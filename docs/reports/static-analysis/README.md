<!-- AI usage: Static analysis: Fable 5.2, token count unavailable -->
# Static analysis: before and after

[Back to README](../../../README.md)

Two static bug finders were run on the service code
(`src/main/java/com/perihelionApi` and `src/main/resources`), once before any
fix and once after.

| Bug finder | Before | After |
| --- | --- | --- |
| PMD 7.7.0 | 21 findings | 0 findings |
| AI static review (Claude Opus 5.5) | 7 defects | None of the 7 reported again. 4 new ones reported, all fixed |

"Before" is `main` at commit `3eaa81b`. "After" is the code with the fixes
below applied. On the final code `./mvnw clean verify` passes: 513 tests (458
before), 0 Checkstyle violations, 0 PMD violations, and 95.5% branch coverage
(296 of 310 branches; 95.1% before).

## Tools and rule sets

| | PMD | AI static review |
| --- | --- | --- |
| Tool | PMD 7.7.0, run by `maven-pmd-plugin` 3.26.0 | Claude Code subagent on Claude Opus 5.5, read-only |
| Rule set | [pmd-ruleset.xml](../../../pmd-ruleset.xml): every rule of PMD's Error Prone, Best Practices, Multithreading, Performance and Security categories, less the two rules listed under [Disabled checks](#disabled-checks) | The prompt in [ai-review-prompt.md](ai-review-prompt.md), the same text for both runs |
| When it runs | In every `./mvnw verify` and in [CI](../../../.github/workflows/ci.yml); a violation fails the build | By hand, before and after the fixes |

PMD's Code Style, Design and Documentation categories are not used. They
report style, which Checkstyle already checks with
[checkstyle.xml](../../../checkstyle.xml).

Why two tools: PMD with the plugin's default rule set reported one
performance remark. With the five full categories it reported 21 findings,
all in code quality and none a wrong result. SpotBugs 4.9.3 was tried too and
not added: its 43 findings were all `EI_EXPOSE_REP` or `EI_EXPOSE_REP2`, which
is how Spring constructor injection and JPA entity references look to it. The
AI review is the tool that found behaviour defects, and PMD is the one that
runs on every build.

## Reports in this folder

| File | Content |
| --- | --- |
| [before/pmd.txt](before/pmd.txt), [before/pmd.xml](before/pmd.xml) | PMD on the code before the fixes: 21 findings |
| [before/ai-review.md](before/ai-review.md) | AI review of the code before the fixes: 7 defects |
| [before/regression-tests.txt](before/regression-tests.txt) | The new regression tests run against the old service code: 28 fail |
| [after/pmd.txt](after/pmd.txt), [after/pmd.xml](after/pmd.xml) | PMD on the fixed code: 0 findings. `pmd.txt` is empty because there is nothing to list |
| [after/pmd-excluded-rules.txt](after/pmd-excluded-rules.txt) | What the two disabled rules report on the fixed code: 12 places |
| [after/ai-review.md](after/ai-review.md) | AI review of the fixed code: none of the 7 again, 4 new |
| [after/ai-review-recheck.md](after/ai-review-recheck.md) | The same reviewer's re-check after the 4 were fixed: none of the 4 remains, 1 side effect of a fix |

Paths in the reports are relative to the repository root.

## Disabled checks

Two PMD rules are off, both in `pmd-ruleset.xml` with the reason next to
them. There is no `NOPMD` comment, no `@SuppressWarnings("PMD")` and no
excluded file anywhere in the code.

| Rule | Reported | Why it is off |
| --- | --- | --- |
| `UseConcurrentHashMap` (Multithreading) | 6 places | Every one is a map created and used inside a single method call: the field errors of one response, the weeks of one workload report, the hours of one generated plan. No other thread can reach it, so a concurrent map would add cost and fix nothing. |
| `AvoidInstantiatingObjectsInLoops` (Performance) | 6 places before, 6 after | One place was a real waste and is fixed: the calendar exporter created a `String` per character. The other five build one object per element because the result needs one: a week per Monday, a response item per task or deadline, a task per scheduled day, the planned hours of one coursework item. The exact course average added for AI-5 does the same, one `BigDecimal` per student. |

`after/pmd-excluded-rules.txt` is PMD run on the fixed code with both rules
switched back on, so the two claims above can be checked line by line.

## PMD findings

Nine findings were fixed in the code. Twelve came from the two rules above;
one of those twelve was also fixed.

| Rule | Where (before) | What we did |
| --- | --- | --- |
| `MissingSerialVersionUID` ×3 | `BadRequestException`, `ConflictException`, `NotFoundException` | Fixed: each exception declares `serialVersionUID`. |
| `AvoidReassigningLoopVariables` | `CourseCalendarExporter:118` | Fixed: the line-folding loop walks code points with a for-each loop and no longer advances its own counter. |
| `AvoidLiteralsInIfCondition` ×2 | `CourseCalendarExporter:112`, `WorkPlanGenerationService:234` | Fixed: named constants `MAX_LINE_OCTETS` and `SINGLE_PART`. |
| `AvoidDuplicateLiterals` | `GradeSummaryController:40` | Fixed: the date pattern, written four times, is one constant. |
| `BigIntegerInstantiation` | `WorkPlanScheduler:30` | Fixed: `BigDecimal.TWO`. |
| `UseVarargs` | `WorkPlanScheduler:137` | Fixed: the two day arrays now come before the hours limit, so the method no longer ends in an array parameter. Varargs would have been wrong here. |
| `AvoidInstantiatingObjectsInLoops` ×6 | `CourseCalendarExporter:109`, `WorkloadService` ×3, `WorkPlanGenerationService:216`, `WorkPlanScheduler:104` | The exporter one is fixed. Rule off for the rest; see above. |
| `UseConcurrentHashMap` ×6 | `GlobalExceptionHandler:31`, `WorkloadService` ×2, `WorkPlanGenerationService` ×2, `WorkPlanScheduler:102` | Rule off; see above. |

While the fixes were being written, the PMD build gate reported one new
finding, `UnusedPrivateMethod` on the new `averageOfAverages` method. The
method is used; PMD could not infer the type of a `var` holding a collector
result. The variable now has a declared type and the finding is gone, with no
suppression.

## AI review findings

All seven were accepted as real defects and fixed. Each has regression tests
that fail on the old code (`before/regression-tests.txt`) and pass now.

| ID | Severity | Defect | Fix | Regression tests |
| --- | --- | --- | --- | --- |
| AI-1 | medium | PUT could move an enrollment or coursework to another course, or a work plan to another enrollment or range, while submissions and tasks still depended on the old values. Tasks then broke the three task rules and grades dropped out of the grade summaries. | These updates return 409 and change nothing. `EnrollmentService.update`, `CourseworkService.update`, `WorkPlanService.update`; enrollment delete also checks for tasks. | `EnrollmentApiTest.UpdateWithDependents`, `CourseworkApiTest.UpdateWithDependents`, `WorkPlanApiTest.UpdateWithTask`, and the `update*` tests in the three service tests |
| AI-2 | medium | Workload and progress accepted any date range. A range of thousands of years built one object per week while holding the only database connection. | Both reject a range of more than 366 days with 400. `WorkloadService.requireValidRange` | `WorkloadApiTest`, `WorkloadServiceTest`, `ProgressApiTest.limitsTheRangeTo366Days` |
| AI-3 | medium | A reversed grade-summary range returned 400 with Spring's default error body, not the documented `{"message","fieldErrors"}` body. A missing `from` or `to` did the same on every endpoint with a required query parameter. | `GradeSummaryService` throws `BadRequestException`; `GlobalExceptionHandler` handles a missing parameter. | `GradeSummaryApiTest.reversedRangeUsesTheSharedErrorBody`, `missingDateUsesTheSharedErrorBody`, `WorkloadApiTest.reportsReversedMissingAndUnknownInputs` |
| AI-4 | low | A request that ended in an unhandled exception was logged with status 200 and counted as successful in the client summary. | Logged as 500. `ClientRequestFilter` | `ClientRequestFilterTest.recordsServerErrorWhenTheChainThrows` |
| AI-5 | low | The course average rounded each student's average to two places and then averaged those, so the result could be off by 0.01. | The student averages are added exactly and rounded once. `GradeSummaryService.averageOfAverages` | `GradeSummaryApiTest.courseAverageIsRoundedOnlyOnce` |
| AI-6 | low | A course term of any length was accepted, and the calendar export writes one event per meeting day of the term. | POST and PUT reject a term of more than 366 days with 400. `CourseRequest.isTermWithinLimit` | `CourseApiTest.TermLength` |
| AI-7 | low | The course `title` filter ignored case only for ASCII letters, because SQLite's `upper()` does. `title=études` did not find "Études". | The service compares titles itself. `CourseService.list` | `CourseApiTest.titleFilterIgnoresCaseOutsideAscii` |

Three of these were also reproduced before the fix was written: AI-3 by a
request to the deployed service, AI-5 and AI-7 by writing the test first and
watching it fail.

Two more defects turned up in `client/` while AI-4 was being fixed. They were
not in the review, and are fixed in the same commit:

| Defect | Fix | Regression test |
| --- | --- | --- |
| If writing the request log failed, the exception replaced the response of a request that had already succeeded. | The failure is logged and the response is kept. | `ClientRequestFilterTest.keepsTheResponseWhenTheLogWriteFails` |
| `X-Client-Id` accepted values such as `1-1-1-1-1`, which `UUID.fromString` parses. | The header must be a UUID in its 36-character form. | `ClientRequestFilterTest.rejectsClientIdThatIsNotInThe36CharacterForm` |

The behaviour changes (the 366-day limits, the new 409 responses, the error
body for a missing parameter, the client id form) are documented in
[docs/api.md](../../api.md).

## After

**PMD** reports nothing on the final code (`after/pmd.txt`, `after/pmd.xml`).

**The AI review** was run again with the same prompt, on the code with all
seven fixes, by a reviewer that was told not to open the before report.

- It reports none of the seven before findings. Its closing list names the
  fixed behaviour as checked and correct: the course-change guards on
  enrollments and coursework, the work plan guards, the 366-day limits, the
  shared error body for a missing parameter, 500 recorded for a failed
  request, the exact average of student averages, and the title match done in
  Java.
- It reports four new findings. It numbers them from AI-1 again, so they are
  called R-1 to R-4 here to keep them apart from the before findings.

Each new finding was first reproduced with a test request, then fixed, and
has regression tests:

| ID | ID in the after report | Severity | Defect, as reproduced | Fix | Regression tests |
| --- | --- | --- | --- | --- | --- |
| R-1 | AI-1 | medium | Effort hours had no upper limit. `"estimatedEffortHours":1e400` returned 201 and was stored as infinity; the coursework list and the workload report then failed with `Bad value for type BigDecimal : Inf`. The same for task hours. | Both fields are limited to 10000 hours. `CourseworkRequest`, `TaskRequest` | `CourseworkApiTest.EffortLimit`, `TaskApiTest.hoursOnTheLimitReturn201`, `hoursOverTheLimitReturn400` |
| R-2 | AI-2 | low | Workload and progress with `from` and `to` both `+999999999-12-31` passed the range check and failed with a `DateTimeException`, a 500. | Dates must be from `0001-01-01` through `9999-12-31`. `WorkloadService.requireValidRange` | `WorkloadApiTest.limitsDatesToFourDigitYears`, `ProgressApiTest.limitsDatesToFourDigitYears`, `WorkloadServiceTest.requireValidRangeLimitsDatesToTheSupportedYears` |
| R-3 | AI-3 | low | `GET /api;x=1/courses` and `GET /%61pi/courses` with an invalid `X-Client-Id` returned 200: the filter tested the raw URI for `/api/`, so these paths skipped the header check and the request log. | The filter tests the decoded path without `;` parameters, which is what Spring MVC matches. `ClientRequestFilter.matchedPath` | `ClientApiTest.malformedHeaderIsRejectedOnDisguisedApiPaths`, `requestsOnDisguisedApiPathsAreLogged`, `ClientRequestFilterTest.checksTheHeaderOnApiPathsWithParametersOrEncoding` |
| R-4 | AI-4 | low | The calendar export of an unknown course with `Accept: text/calendar` ended in a 500, not the documented 404. The same happened on any endpoint when the `Accept` header left out JSON. | Every error response is written as JSON whatever the `Accept` header. `GlobalExceptionHandler` | `CourseSessionApiTest.unknownCourseReturns404ToACalendarClient` |

One remark under the report's AI-1 is not changed: a value with more than
about 17 significant digits comes back shortened, because the column holds a
double. We reproduced it (`1.2345678901234567891` came back as
`1.2345678901234567`). Hours do not need that precision and work plan
generation rounds to two places, so the limit is now stated in `docs/api.md`
and the behaviour stays.

**The re-check.** After these four fixes the same reviewer was asked whether
each of its four findings still occurs in the current code, and whether the
changes introduce a defect. It was told not to assume anything was fixed. Its
answer is in `after/ai-review-recheck.md`: none of the four remains. It found
one side effect of the R-3 fix:

| ID | Severity | Defect, as reproduced | Fix | Regression tests |
| --- | --- | --- | --- | --- |
| N-1 | low | Decoding the path threw on a malformed escape in a path parameter (`/api/courses;x=%zz`), before the header check and outside the request log. | A path that cannot be decoded is checked and logged like any API request. `ClientRequestFilter.shouldNotFilter` | `ClientRequestFilterTest.checksTheHeaderWhenThePathCannotBeDecoded`, `logsARequestWhosePathCannotBeDecoded` |

Two remarks in the re-check are left as they are. A database that already
holds an infinite effort value from before the fix still fails on read; the
limit protects new writes, and the deployed service still reads back its full
coursework and task lists (checked on 2026-12-07), so it has no such row.
A workload week that starts in the last days of year 9999 ends in year 10000
and is written as `+10000-01-02`; the reviewer calls this cosmetic.

We stopped there. Each pass of an AI review looks further out at the
edges (a number beyond a double, the last date a `LocalDate` can hold), and a
further pass may still find something there. PMD runs on every build and
would catch a new finding of its kind; a new AI pass has to be started by
hand.

## Running it again

```bash
# PMD as the build runs it; fails on any violation
./mvnw compile pmd:check

# The text and XML reports (target/pmd.txt, target/pmd.xml)
./mvnw compile pmd:pmd -Dformat=txt
```

For the AI review, start a Claude Code subagent on Claude Opus 5.5 in the
repository and give it [ai-review-prompt.md](ai-review-prompt.md). An AI
review is not deterministic: a second run on the same code can word a finding
differently or find a different one, which is why every fix is pinned by tests
and not only by the after report.
