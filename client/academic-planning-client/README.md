# Perihelion academic planning client

[Back to project README](../../README.md)

A planning console for a course coordinator or advisor. It manages courses,
deadlines, and enrollments in the Perihelion service and, across every
enrolled learner:

- **Overview**: a learners-by-weeks workload heatmap from
`GET /enrollments/{id}/workload`, with **heavy weeks** marked from the
service scores;
- **Courses**: create courses, add coursework, and enroll learners; view each
roster;
- **Learners**: each learner's courses, plans, workload chart, and an `.ics`
calendar of their deadlines and tasks;
- **Plans**: generate a work plan with **preparation tasks**; the service plans
each deadline's effort over the days before it within the learner's hours per
day;
- **Reminders**: upcoming deadlines with the learners who have no preparation
tasks for them, and each learner's planned load.

It is plain HTML, CSS, and JavaScript. Task generation and workload analysis
are done by the service.

## Run

Start the service (`./mvnw spring-boot:run` from the repository root), then
serve this folder over HTTP. ES modules do not load from `file://`.

```bash
python3 -m http.server 5173 -d client/academic-planning-client
# or, with JDK 18+:
"$JAVA_HOME/bin/jwebserver" -p 5173 -d "$PWD/client/academic-planning-client"
```

Open `http://localhost:5173`. **Load demo data** creates two courses with
clustered deadlines, four learners across six enrollments, and work plans with
generated tasks for all but one learner.

## Connecting to the cloud service

The app calls `http://localhost:8080` by default. To use the Cloud Run
service from the [deploy steps](../../README.md#deploy), either open

```
http://localhost:5173/?api=https://perihelion-api-373778697784.us-east1.run.app
```

or enter that URL on the **Instance** tab. The choice is saved in the browser.
The folder can also be hosted on any static host; the service allows
cross-origin requests.

## Multiple instances

Any number of console instances can run at once, on one machine or many,
against the same service. They share the same courses and learners.

- **Instance id.** On first visit the app generates a UUID and keeps it in
`localStorage`, so each browser and machine has its own id, shown in the
header. `?profile=<name>` keeps a separate id in the same browser
(`?profile=a` and `?profile=b` in two tabs are two instances).
- **Identification.** Every request carries `X-Client-Id: <instance id>`. The
service logs each `/api/**` request (method, path, status, time) against it,
so every read and write is attributable to the instance that made it. The
**Instance** tab shows this instance's log via `GET /api/clients/me/summary`
and `/requests`.

To try it on two laptops, open the app with `?api=https://perihelion-api-373778697784.us-east1.run.app`  
on each; each laptop gets its own id.

## Endpoints used

| Feature | Endpoints |
| --- | --- |
| Catalog and rosters | `GET/POST /api/courses`, `GET/POST /api/enrollments` |
| Deadlines | `GET/POST /api/coursework` (optional `courseId`) |
| Workload | `GET /api/enrollments/{id}/workload?from=&to=` |
| Work plans and tasks | `GET/POST /api/workplans` (optional `enrollmentId`), `POST /api/enrollments/{id}/work-plan` (generates a plan and its tasks), `GET/POST /api/tasks` (optional `workPlanId`) |
| Instance activity | `GET /api/clients/me/summary`, `GET /api/clients/me/requests` |

## End-to-end tests

Automated API coverage: `BASE_URL=http://localhost:8080 node e2e.mjs`
(service must be running; prefer a fresh DB). Manual browser checklist with
setup, inputs, and expected outcomes is in [E2E.md](E2E.md).
