# End-to-end client / service checklist

Repeatable manual tests for the academic planning console against a live
Perihelion service. Run them in order. Prefer a **fresh database**
(`rm -f data/perihelion.db` before starting the service) so the expected counts
match; if the DB already has data, treat counts below as *at least* those
values and match on the demo title tag instead.

## Automated API script

With the service running (any port) and Node 18+:

```bash
BASE_URL=http://localhost:8080 node client/academic-planning-client/e2e.mjs
```

This exercises demo load, catalog, workload, enroll, coursework, work-plan
generation, reminders, instance activity (two client ids), and a 400 for
reversed workload dates. Prefer a fresh SQLite file so demo counts match.

## Manual browser checklist

### Setup

1. From the repository root, start the service:
   ```bash
   ./mvnw spring-boot:run
   ```
   Expect it listening on `http://localhost:8080`.
2. Serve the client:
   ```bash
   python3 -m http.server 5173 -d client/academic-planning-client
   ```
3. Open a private / clean browser profile (or clear `localStorage` for
   `localhost:5173`) and go to:
   ```
   http://localhost:5173/?profile=e2e-a
   ```
   To point at a non-default API, add `&api=http://localhost:PORT`.
4. **Check:** header shows `Service http://localhost:8080` (or your `api=`),
   `profile e2e-a`, and a UUID instance id. Note that UUID as **Instance A**.

## 1. Load demo data

| | |
| --- | --- |
| **Input** | Click **Load demo data**. |
| **Expect** | Banner: `Demo data loaded: 2 courses, 7 deadlines, 4 learners in 6 enrollments,` plus some number of preparation tasks (`N preparation tasks` with `N > 0`). App switches to **Overview**. Date **From** / **To** are filled (From = Monday of the current week; To covers through the demo plan window). |

## 2. Overview (workload)

Uses `GET /api/enrollments/{id}/workload?from=&to=` for each enrollment.

| | |
| --- | --- |
| **Input** | Stay on Overview with the demo window. |
| **Expect** | Stats show **2** courses, **4** learners, **6** enrollments, **5** work plans (the fourth learner has no plan). Heatmap has **4** learner rows. At least one cell is outlined as heavy. Clicking a learner code opens **Learners** for that ref. |

## 3. Courses and roster

Uses `GET/POST /api/courses`, `GET/POST /api/coursework`, `GET/POST /api/enrollments`.

| | |
| --- | --- |
| **Input** | Open **Courses**. Click `Advanced Software Engineering (demo XXXX)` (XXXX = first 4 chars of Instance A). |
| **Expect** | Roster has **3** learners. Coursework lists **4** items including an **EXAM** titled `Midterm exam`. |

| | |
| --- | --- |
| **Input** | Under Roster, click **New ref**, then **Enroll**. |
| **Expect** | Banner `Enrolled … (enrollment #…)`. Roster grows to **4** learners. |

| | |
| --- | --- |
| **Input** | Under Coursework, Kind=`Assignment`, Title=`E2E quiz`, Deadline= tomorrow, Time=`23:59`, Effort=`2`, **Add coursework**. |
| **Expect** | Banner `Added E2E quiz…`. Coursework table includes `E2E quiz` with effort `2.0h`. |

## 4. Plans (work-plan generation)

Uses `POST /api/enrollments/{id}/work-plan`, `GET /api/workplans`, `GET /api/tasks`.

| | |
| --- | --- |
| **Input** | On the SE course roster, click **Plans** for the learner you just enrolled. On **Plans**, choose work plan **New plan...**. Set Start=today, End=today+14 days, Hours/day=`3`. Click **Generate tasks**. |
| **Expect** | Banner reports a new work plan id and a task count (`Generated work plan #… with K task(s)`). Task table lists those tasks with dates inside the plan range. Selecting that plan in the dropdown shows the same rows. |

## 5. Learners chart

| | |
| --- | --- |
| **Input** | Open **Learners**, click the learner you enrolled in step 3. |
| **Expect** | Detail shows the SE course enrollment, at least **1** plan and **K** tasks. Chart renders weekly scores from the workload endpoint (bars / contributing items). |

| | |
| --- | --- |
| **Input** | Click **Download study plan (.ics)**. |
| **Expect** | Browser downloads `learner-<8-char-prefix>.ics`. Banner reports exported deadline and task counts ≥ 1. |

## 6. Reminders

Uses listed coursework + tasks (no extra endpoints beyond the catalog GETs).

| | |
| --- | --- |
| **Input** | Open **Reminders**, set Look ahead=`21`, **Refresh**. |
| **Expect** | Deadlines table includes `E2E quiz` and demo items in the window. At least one DB-only demo learner appears under **No preparation tasks** for a Database Systems deadline (the learner created with no work plan). Planned-load table has a row per learner. |

## 7. Instance activity

Uses `GET /api/clients/me/summary` and `/requests`.

| | |
| --- | --- |
| **Input** | Open **Instance**, click **Refresh**. |
| **Expect** | Summary shows Instance A's UUID. `totalRequests` ≥ 1 and equals the number of successful requests shown as successful. Latest-requests table includes paths such as `/api/courses`, `/api/enrollments`, `/api/enrollments/{id}/workload`, `/api/enrollments/{id}/work-plan`. No `OPTIONS` rows. |

## 8. Second instance (same machine)

| | |
| --- | --- |
| **Input** | Open a new tab: `http://localhost:5173/?profile=e2e-b`. Note **Instance B** (must differ from A). Open **Instance** → **Refresh**. |
| **Expect** | Summary for Instance B starts near **0** requests (only the summary/list calls from this tab). Instance id ≠ Instance A. |

| | |
| --- | --- |
| **Input** | Still as profile `e2e-b`, open **Overview** (do not click Load demo data). |
| **Expect** | Same shared catalog appears (demo courses from Instance A are visible). Activity on Instance A is unchanged when you refresh A’s Instance tab: B’s requests are not mixed into A’s log. |

## 9. CORS / cross-origin (optional but recommended)

| | |
| --- | --- |
| **Input** | With the client on `:5173` and the service on `:8080`, open DevTools → Network on any Overview load. |
| **Expect** | API responses include `Access-Control-Allow-Origin`. A preflight `OPTIONS` to `/api/...` (if issued) returns 200 and is **not** listed in Instance activity. |

## Pass criteria

All steps 1–8 pass on a fresh database. Step 9 passes when testing from a non-service origin (the default `http.server` setup). Record Instance A/B UUIDs and the generated work plan id from step 4 when filing a run.
