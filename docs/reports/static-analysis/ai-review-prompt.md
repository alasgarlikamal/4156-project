<!-- AI usage: Static analysis: Fable 5.2, token count unavailable -->
# AI static review: prompt

This is the prompt given to the AI reviewer for both the before and the after
run. The reviewer was a Claude Code subagent on Claude Opus 5.5. It had read
access to the repository and was told not to build, run, or change anything.

---

Act as a static-analysis bug finder for this repository: a Java 21,
Spring Boot 4.1, SQLite REST service.

**Scope.** Every file under `src/main/java/com/perihelionApi` and
`src/main/resources` (`application.properties`, `schema.sql`). The API contract
is `docs/api.md`. The tests under `src/test` and the client under `client/` are
out of scope; you may read them to learn the intended behaviour.

**Rules.**

- Read only. Do not compile, run, or test the code, do not call a running
  service, and do not create or modify any file.
- Report real defects only: behaviour that is wrong, that contradicts
  `docs/api.md`, that loses or corrupts data, that mishandles an error path
  (wrong status code or a different error body from the documented one), that
  breaks under concurrent requests, that leaks a resource, or that lets
  reachable input cause an unhandled exception.
- Do not report style, naming, formatting, missing comments, design
  preferences, or performance remarks with no visible effect.
- Do not report behaviour that `docs/api.md` documents as intended.
- Read every file in scope before you answer. Follow each request from the
  controller through the service to the repository, and check
  `GlobalExceptionHandler` for every exception type that can reach it.

**Output.** A Markdown report with:

1. A summary table: ID (`AI-1`, `AI-2`, ...), severity (high, medium, low),
   file and line, one-line description.
2. One section per finding with: the input or call sequence that triggers it,
   actual and expected behaviour, the lines of code that lead to it, and your
   confidence (certain from the code, likely, or needs a test to confirm).
3. A closing list of the areas you checked and found no defect in.

Order the findings by severity. Do not pad the list: if an area has no defect,
say so in the closing list.
