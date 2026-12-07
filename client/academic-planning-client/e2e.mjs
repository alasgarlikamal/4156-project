/*
  AI usage: Cursor / Opus, ~12k tokens
  write a node script that runs the same api flow as the e2e checklist
  against a live service and fails if anything looks wrong

  Usage (service must already be running):
    BASE_URL=http://localhost:8080 node client/academic-planning-client/e2e.mjs
 */
import { randomUUID } from 'node:crypto';

import { createApi } from './js/api.js';
import { indexData } from './js/data.js';
import { addDays, localToInstant, todayIso } from './js/dates.js';
import { runDemo } from './js/demo.js';
import { buildDigest } from './js/views/reminders.js';
import { buildOverview } from './js/workload.js';

const BASE = (process.env.BASE_URL || 'http://localhost:8080').replace(/\/+$/, '');
const failures = [];

function check(name, condition, detail = '') {
  if (condition) {
    console.log(`  ok  ${name}`);
    return;
  }
  failures.push(name);
  console.error(`  FAIL ${name}${detail ? ` — ${detail}` : ''}`);
}

async function catalog(api) {
  const [courses, enrollments, coursework, workPlans, tasks] = await Promise.all([
    api.listCourses(), api.listEnrollments(), api.listCoursework(), api.listWorkPlans(), api.listTasks(),
  ]);
  return indexData({
    courses, enrollments, coursework, workPlans, tasks,
  });
}

async function main() {
  console.log(`E2E against ${BASE}`);
  const instanceA = randomUUID();
  const apiA = createApi({ baseUrl: BASE, clientId: instanceA });

  // Reachability
  await apiA.listCourses();
  check('service reachable', true);

  const before = await catalog(apiA);
  const today = todayIso();
  const demo = await runDemo(apiA, { today, newLearnerRef: randomUUID });
  check('demo creates 2 courses', demo.courses.length === 2, `got ${demo.courses.length}`);
  check('demo creates 7 deadlines', demo.coursework.length === 7, `got ${demo.coursework.length}`);
  check('demo creates 4 learners / 6 enrollments',
    demo.learners === 4 && demo.enrollments.length === 6,
    `learners=${demo.learners} enrollments=${demo.enrollments.length}`);
  check('demo creates 5 work plans', demo.plans.length === 5, `got ${demo.plans.length}`);
  check('demo saves preparation tasks', demo.taskCount > 0, `got ${demo.taskCount}`);

  const afterDemo = await catalog(apiA);
  check('catalog lists the new courses',
    afterDemo.courses.length >= before.courses.length + 2);
  check('catalog lists 4 new learners',
    afterDemo.learners.length >= before.learners.length + 4);

  const overview = await buildOverview(apiA, afterDemo, demo.range);
  const demoTitleTag = instanceA.slice(0, 4);
  const demoRows = overview.rows.filter((row) => row.enrollments.some((e) => {
    const course = afterDemo.courseById.get(e.courseId);
    return course?.title?.includes(`demo ${demoTitleTag}`);
  }));
  check('workload overview returns demo learners', demoRows.length === 4, `got ${demoRows.length}`);
  check('at least one demo learner has a heavy week',
    demoRows.some((row) => row.heavy.length > 0));

  // Courses: enroll + coursework (step 3)
  const se = demo.courses[0];
  const newRef = randomUUID();
  const enrollment = await apiA.enroll(se.id, newRef);
  check('enroll new learner on SE course', enrollment.courseId === se.id);

  const tomorrow = addDays(today, 1);
  const quiz = await apiA.createCoursework({
    courseId: se.id,
    kind: 'ASSIGNMENT',
    title: 'E2E quiz',
    deadline: localToInstant(tomorrow, '23:59'),
    estimatedEffortHours: 2,
  });
  check('add E2E quiz coursework', quiz.title === 'E2E quiz');

  const seRoster = (await apiA.listEnrollments({ courseId: se.id }))
    .filter((e) => demo.enrollments.some((d) => d.courseId === se.id && d.learnerRef === e.learnerRef)
      || e.learnerRef === newRef);
  check('SE roster includes original demo learners plus new one',
    seRoster.length >= 4, `got ${seRoster.length}`);

  // Plans: generate (step 4)
  const generated = await apiA.generateWorkPlan(enrollment.id, {
    rangeStart: today,
    rangeEnd: addDays(today, 14),
    availableHoursPerDay: 3,
  });
  check('generate work plan returns a plan', Boolean(generated.workPlan?.id));
  check('generate work plan stores tasks', generated.tasks.length > 0, `got ${generated.tasks.length}`);
  const planTasks = await apiA.listTasks({ workPlanId: generated.workPlan.id });
  check('tasks list matches generated count',
    planTasks.length === generated.tasks.length,
    `listed ${planTasks.length} vs ${generated.tasks.length}`);

  // Reminders digest (step 6)
  const withQuiz = await catalog(apiA);
  const digest = buildDigest(withQuiz, today, 21);
  check('reminders include E2E quiz',
    digest.upcoming.some((item) => item.title === 'E2E quiz'));
  const unplannedDb = digest.upcoming.some((item) => item.title === 'Homework 3'
    && item.unplanned.some((ref) => afterDemo.learners.some((l) => l.learnerRef === ref
      && l.enrollments.length === 1
      && afterDemo.courseById.get(l.enrollments[0].courseId)?.code === 'COMS W4111')));
  check('reminders flag a DB learner without prep tasks for Homework 3', unplannedDb);

  // Instance activity (step 7)
  const summaryA = await apiA.mySummary();
  const requestsA = await apiA.myRequests(50);
  check('activity summary uses instance A id', summaryA.clientId === instanceA);
  check('activity logged successful requests', summaryA.successfulRequests >= 1);
  check('activity lists workload or work-plan paths',
    requestsA.some((r) => r.path.includes('/workload') || r.path.includes('/work-plan')));
  check('activity has no OPTIONS rows', requestsA.every((r) => r.method !== 'OPTIONS'));

  // Second instance (step 8)
  const instanceB = randomUUID();
  const apiB = createApi({ baseUrl: BASE, clientId: instanceB });
  const shared = await apiB.listCourses();
  check('instance B sees shared courses',
    shared.some((c) => c.title.includes(`demo ${demoTitleTag}`)));
  const summaryB = await apiB.mySummary();
  // summaryB does not count itself; listCourses was one request before summary
  check('instance B has its own activity log', summaryB.clientId === instanceB);
  check('instance A and B ids differ', instanceA !== instanceB);
  const summaryAAfter = await apiA.mySummary();
  check('instance A log is not replaced by B',
    summaryAAfter.clientId === instanceA && summaryAAfter.totalRequests >= summaryA.totalRequests);

  // Bad range on workload (client surfaces service errors)
  let badStatus = 0;
  try {
    await apiA.getWorkload(enrollment.id, addDays(today, 5), today);
  } catch (error) {
    badStatus = error.status;
  }
  check('workload rejects reversed dates with 400', badStatus === 400);

  if (failures.length) {
    console.error(`\n${failures.length} failure(s): ${failures.join('; ')}`);
    process.exit(1);
  }
  console.log('\nAll E2E checks passed.');
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
