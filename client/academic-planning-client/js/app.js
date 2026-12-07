/*
  AI usage: Cursor / Opus, ~40k tokens
  can you rework this so it looks like an admin tool? i should see everyone
  enrolled, not just myself, and use the work-plan generation endpoint
 */
import { ApiError, createApi } from './api.js';
import { loadConfig, randomUuid, saveBaseUrl } from './config.js';
import {
  courseStats, courseTitles, indexData, learnerSlice, shortRef,
} from './data.js';
import {
  addDays, formatDateTime, localDateOf, localToInstant, todayIso, weekStart,
} from './dates.js';
import { runDemo } from './demo.js';
import { buildCalendar } from './views/calendar.js';
import { renderChart } from './views/chart.js';
import { renderHeatmap } from './views/heatmap.js';
import { escapeHtml, hours } from './views/html.js';
import { buildDigest, renderDigest } from './views/reminders.js';
import { buildOverview, mergeWorkloads, normalizeWorkload } from './workload.js';

const DEFAULT_WINDOW_DAYS = 8 * 7 - 1;
const DEFAULT_TERM_DAYS = 16 * 7;
const DEFAULT_HOURS_PER_DAY = 3;
const ACTIVITY_ROWS = 20;
const NEW_PLAN = 'new';
const WINDOW_TABS = new Set(['overview', 'learners']);

const $ = (selector) => document.querySelector(selector);

/** Form controls nested in <label> are not always on form.elements by name. */
function field(form, name) {
  return form?.querySelector(`[name="${name}"]`);
}

function setField(form, name, value) {
  const input = field(form, name);
  if (input) {
    input.value = value;
  }
}

const config = loadConfig({ search: location.search, storage: localStorage });
const state = {
  api: createApi({ baseUrl: config.baseUrl, clientId: config.instanceId }),
  data: indexData({}),
  courseId: null,
  learnerRef: null,
  enrollmentId: null,
  plans: [],
};

function showBanner(message, kind = 'info') {
  const banner = $('#banner');
  banner.textContent = message;
  banner.className = `banner ${kind}`;
  banner.hidden = false;
}

function describe(error) {
  return error instanceof ApiError ? error.describe() : error.message;
}

/** Runs an action, disabling the trigger and reporting failures in the banner. */
async function guard(action, trigger) {
  if (trigger) {
    trigger.disabled = true;
  }
  try {
    await action();
  } catch (error) {
    showBanner(describe(error), 'error');
    console.error(error);
  } finally {
    if (trigger) {
      trigger.disabled = false;
    }
  }
}

function empty(message) {
  return `<p class="empty">${escapeHtml(message)}</p>`;
}

function table(headers, rows) {
  const head = headers.map((h) => `<th${h.startsWith('#') ? ' class="num"' : ''}>${escapeHtml(h.replace(/^#/, ''))}</th>`).join('');
  return `<table><thead><tr>${head}</tr></thead><tbody>${rows.join('')}</tbody></table>`;
}

function learnerCode(learnerRef) {
  return `<code title="${escapeHtml(learnerRef)}">${escapeHtml(shortRef(learnerRef))}</code>`;
}

function courseName(courseId) {
  return state.data.courseById.get(courseId)?.title ?? `course #${courseId}`;
}

/** Reads the whole catalog: five unfiltered list calls. */
async function loadData() {
  const { api } = state;
  const [courses, enrollments, coursework, workPlans, tasks] = await Promise.all([
    api.listCourses(), api.listEnrollments(), api.listCoursework(), api.listWorkPlans(), api.listTasks(),
  ]);
  state.data = indexData({
    courses, enrollments, coursework, workPlans, tasks,
  });
  return state.data;
}

function windowInput(name) {
  return $('#window-form')?.querySelector(`[name="${name}"]`);
}

function setWindowRange(range) {
  const from = windowInput('from');
  const to = windowInput('to');
  if (from) {
    from.value = range.start;
  }
  if (to) {
    to.value = range.end;
  }
}

function currentWindow() {
  const range = {
    start: windowInput('from')?.value,
    end: windowInput('to')?.value,
  };
  if (!range.start || !range.end) {
    throw new Error('Choose a From and To date.');
  }
  if (range.end < range.start) {
    throw new Error("'To' must not be before 'From'.");
  }
  return range;
}

async function loadOverview() {
  const data = await loadData();
  const range = currentWindow();
  const overview = await buildOverview(state.api, data, range);
  const deadlines = data.coursework.filter((c) => {
    const due = localDateOf(c.deadline);
    return due >= range.start && due <= range.end;
  });
  const stat = (value, label) => `<div><strong>${value}</strong><span>${escapeHtml(label)}</span></div>`;
  $('#overview-stats').innerHTML = stat(data.courses.length, 'courses')
    + stat(data.learners.length, 'learners')
    + stat(data.enrollments.length, 'enrollments')
    + stat(deadlines.length, 'deadlines in window')
    + stat(data.workPlans.length, 'work plans');
  $('#overview').innerHTML = renderHeatmap(overview, data.courseById);
}

function courseworkRow(item) {
  return `<tr><td>${escapeHtml(formatDateTime(item.deadline))}</td>
    <td>${item.kind === 'EXAM' ? '<span class="badge exam">EXAM</span>' : 'Assignment'}</td>
    <td>${escapeHtml(item.title)}</td><td class="num">${hours(item.estimatedEffortHours)}</td></tr>`;
}

function planButton(enrollmentId) {
  return `<button type="button" class="small" data-plan-enrollment="${enrollmentId}">Plans</button>`;
}

async function loadCourses() {
  const data = await loadData();
  const rows = data.courses.map((c) => {
    const stats = courseStats(data, c.id);
    return `<tr class="${c.id === state.courseId ? 'selected' : ''}">
      <td><button type="button" class="link" data-course="${c.id}">${escapeHtml(c.title)}</button></td>
      <td>${escapeHtml(c.code ?? '')}</td><td>${escapeHtml(c.termStart)} to ${escapeHtml(c.termEnd)}</td>
      <td class="num">${stats.enrollments.length}</td><td class="num">${stats.coursework.length}</td></tr>`;
  });
  $('#course-list').innerHTML = rows.length
    ? table(['Title', 'Code', 'Term', '#Enrolled', '#Deadlines'], rows) : empty('No courses yet.');
  renderCourseDetail();
}

function renderCourseDetail() {
  const course = state.data.courseById.get(state.courseId);
  $('#course-detail').hidden = !course;
  if (!course) {
    return;
  }
  const { data } = state;
  const stats = courseStats(data, course.id);
  $('#course-title').textContent = `${course.title}${course.code ? ` (${course.code})` : ''}`;
  const roster = stats.enrollments.map((e) => {
    const plans = data.workPlans.filter((p) => p.enrollmentId === e.id);
    const tasks = data.tasks.filter((t) => t.enrollmentId === e.id);
    return `<tr><td>${learnerCode(e.learnerRef)}</td><td class="num">#${e.id}</td>
      <td class="num">${plans.length}</td><td class="num">${tasks.length}</td><td>${planButton(e.id)}</td></tr>`;
  });
  $('#course-roster').innerHTML = roster.length
    ? table(['Learner', '#Enrollment', '#Plans', '#Tasks', ''], roster) : empty('Nobody is enrolled yet.');
  $('#course-coursework').innerHTML = stats.coursework.length
    ? table(['Due', 'Kind', 'Title', '#Effort'], stats.coursework.map(courseworkRow)) : empty('No coursework yet.');
}

async function createCourse(form) {
  const data = new FormData(form);
  const created = await state.api.createCourse({
    title: data.get('title'),
    code: data.get('code') || null,
    termStart: data.get('termStart'),
    termEnd: data.get('termEnd'),
  });
  setField(form, 'title', '');
  setField(form, 'code', '');
  state.courseId = created.id;
  showBanner(`Created course #${created.id} ${created.title}.`);
  await loadCourses();
}

async function enrollLearner(form) {
  const learnerRef = field(form, 'learnerRef').value.trim();
  const enrollment = await state.api.enroll(state.courseId, learnerRef);
  setField(form, 'learnerRef', '');
  showBanner(`Enrolled ${shortRef(learnerRef)} in ${courseName(state.courseId)} (enrollment #${enrollment.id}).`);
  await loadCourses();
}

async function createCoursework(form) {
  const data = new FormData(form);
  const created = await state.api.createCoursework({
    courseId: state.courseId,
    kind: data.get('kind'),
    title: data.get('title'),
    deadline: localToInstant(data.get('date'), data.get('time')),
    estimatedEffortHours: Number(data.get('hours')),
  });
  setField(form, 'title', '');
  showBanner(`Added ${created.title} to ${courseName(state.courseId)}.`);
  await loadCourses();
}

function download(filename, text) {
  const url = URL.createObjectURL(new Blob([text], { type: 'text/calendar' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.append(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}

function downloadCourseCalendar() {
  const course = state.data.courseById.get(state.courseId);
  const { coursework } = courseStats(state.data, course.id);
  download(`course-${course.id}-deadlines.ics`, buildCalendar({
    name: `${course.title} deadlines`, coursework, courseTitles: courseTitles(state.data),
  }));
  showBanner(`Exported ${coursework.length} deadline(s) for ${course.title}.`);
}

async function learnerWorkload(enrollments, range) {
  const reports = await Promise.all(enrollments.map(async (enrollment) => normalizeWorkload(
    await state.api.getWorkload(enrollment.id, range.start, range.end),
  )));
  return mergeWorkloads(reports);
}

async function loadLearners() {
  const data = await loadData();
  const range = currentWindow();
  const rows = [];
  for (const { learnerRef, enrollments } of data.learners) {
    const slice = learnerSlice(data, learnerRef);
    const report = await learnerWorkload(enrollments, range);
    const heavy = report.weeks.filter((week) => week.heavy);
    const planned = enrollments.filter((e) => slice.workPlans.some((p) => p.enrollmentId === e.id)).length;
    const taskHours = slice.tasks.reduce((sum, t) => sum + t.estimatedWorkHours, 0);
    rows.push(`<tr class="${learnerRef === state.learnerRef ? 'selected' : ''}">
      <td><button type="button" class="link" data-learner="${escapeHtml(learnerRef)}">${learnerCode(learnerRef)}</button></td>
      <td>${escapeHtml(enrollments.map((e) => courseName(e.courseId)).join(', '))}</td>
      <td class="num">${planned}/${enrollments.length}</td>
      <td class="num">${hours(taskHours)}</td>
      <td class="num">${heavy.length ? `<span class="badge heavy">${heavy.length}</span>` : '0'}</td></tr>`);
  }
  $('#learner-list').innerHTML = rows.length
    ? table(['Learner', 'Courses', '#Planned', '#Task hours', '#Heavy weeks'], rows)
    : empty('No learners yet. Enroll learners on the Courses tab or load demo data.');
  await renderLearnerDetail();
}

async function renderLearnerDetail() {
  const { data } = state;
  const known = data.learners.some((l) => l.learnerRef === state.learnerRef);
  $('#learner-detail').hidden = !known;
  if (!known) {
    return;
  }
  const slice = learnerSlice(data, state.learnerRef);
  $('#learner-ref').textContent = state.learnerRef;
  const rows = slice.enrollments.map((e) => {
    const plans = slice.workPlans.filter((p) => p.enrollmentId === e.id);
    const tasks = slice.tasks.filter((t) => t.enrollmentId === e.id);
    return `<tr><td>${escapeHtml(courseName(e.courseId))}</td><td class="num">#${e.id}</td>
      <td class="num">${plans.length}</td><td class="num">${tasks.length}</td><td>${planButton(e.id)}</td></tr>`;
  });
  $('#learner-enrollments').innerHTML = table(['Course', '#Enrollment', '#Plans', '#Tasks', ''], rows);
  const report = await learnerWorkload(slice.enrollments, currentWindow());
  $('#learner-chart').innerHTML = renderChart(report);
}

function downloadLearnerCalendar() {
  const slice = learnerSlice(state.data, state.learnerRef);
  download(`learner-${shortRef(state.learnerRef)}.ics`, buildCalendar({
    name: `Study plan ${shortRef(state.learnerRef)}`,
    coursework: slice.coursework,
    tasks: slice.tasks,
    courseTitles: courseTitles(state.data),
  }));
  showBanner(`Exported ${slice.coursework.length} deadline(s) and ${slice.tasks.length} task(s) `
    + `for learner ${shortRef(state.learnerRef)}.`);
}

function selectedEnrollment() {
  return state.data.enrollments.find((e) => e.id === state.enrollmentId) ?? null;
}

async function loadPlans() {
  const data = await loadData();
  if (!data.enrollments.some((e) => e.id === state.enrollmentId)) {
    state.enrollmentId = data.enrollments[0]?.id ?? null;
  }
  $('#plan-enrollment').innerHTML = data.enrollments.map((e) => `<option value="${e.id}">
    ${escapeHtml(shortRef(e.learnerRef))} &middot; ${escapeHtml(courseName(e.courseId))}</option>`).join('');
  $('#plan-enrollment').value = String(state.enrollmentId ?? '');
  await loadWorkPlans();
}

async function loadWorkPlans(selectId) {
  const enrollment = selectedEnrollment();
  if (!enrollment) {
    state.plans = [];
    $('#plan-select').innerHTML = '';
    $('#plan-create').hidden = true;
    $('#plan-tasks').innerHTML = empty('No enrollments yet.');
    return;
  }
  state.plans = await state.api.listWorkPlans({ enrollmentId: enrollment.id });
  const select = $('#plan-select');
  select.innerHTML = state.plans.map((p) => `<option value="${p.id}">#${p.id}: ${escapeHtml(p.rangeStart)} to
    ${escapeHtml(p.rangeEnd)}, ${hours(p.availableHoursPerDay)}/day</option>`).join('')
    + `<option value="${NEW_PLAN}">New plan...</option>`;
  const latest = state.plans.at(-1);
  select.value = selectId ? String(selectId) : (latest ? String(latest.id) : NEW_PLAN);
  await onPlanSelected();
}

function selectedPlan() {
  return state.plans.find((p) => String(p.id) === $('#plan-select').value) ?? null;
}

async function onPlanSelected() {
  const plan = selectedPlan();
  const form = $('#plan-create');
  form.hidden = Boolean(plan);
  if (!plan) {
    const termEnd = state.data.courseById.get(selectedEnrollment().courseId)?.termEnd;
    setField(form, 'start', todayIso());
    setField(form, 'end', termEnd && termEnd > todayIso() ? termEnd : addDays(todayIso(), DEFAULT_WINDOW_DAYS));
    setField(form, 'hours', DEFAULT_HOURS_PER_DAY);
    $('#plan-tasks').innerHTML = empty('Create a work plan first.');
    return;
  }
  await loadTasks(plan);
}

function planFields(form) {
  const data = new FormData(form);
  return {
    rangeStart: data.get('start'),
    rangeEnd: data.get('end'),
    availableHoursPerDay: Number(data.get('hours')),
  };
}

/** Stores an empty work plan for the enrollment; tasks can be added later. */
async function createPlan(form) {
  const enrollment = selectedEnrollment();
  const plan = await state.api.createWorkPlan({ enrollmentId: enrollment.id, ...planFields(form) });
  showBanner(`Created work plan #${plan.id} for ${shortRef(enrollment.learnerRef)}.`);
  await loadWorkPlans(plan.id);
}

/** Lets the service plan the enrollment's coursework and store the tasks. */
async function generatePlan(form) {
  const enrollment = selectedEnrollment();
  const { workPlan, tasks, unscheduled } = await state.api.generateWorkPlan(enrollment.id, planFields(form));
  const missed = unscheduled.map((u) => `${u.title} (${hours(u.unscheduledHours)})`);
  showBanner(`Generated work plan #${workPlan.id} with ${tasks.length} task(s).`
    + (missed.length ? ` Did not fit before the deadline: ${missed.join(', ')}.` : ''),
  missed.length ? 'error' : 'info');
  await loadWorkPlans(workPlan.id);
}

async function loadTasks(plan) {
  const tasks = await state.api.listTasks({ workPlanId: plan.id });
  const rows = tasks.map((t) => `<tr><td>${escapeHtml(t.targetDate)}</td><td>${escapeHtml(t.title)}</td>
    <td class="num">${hours(t.estimatedWorkHours)}</td></tr>`);
  $('#plan-tasks').innerHTML = rows.length
    ? table(['Day', 'Task', '#Hours'], rows) : empty('No tasks in this plan yet.');
}

async function loadReminders() {
  const days = Number(new FormData($('#reminders-form')).get('days')) || 0;
  const data = await loadData();
  $('#reminders').innerHTML = renderDigest(buildDigest(data, todayIso(), days), data.courseById);
}

async function loadActivity() {
  const [summary, requests] = await Promise.all([state.api.mySummary(), state.api.myRequests(ACTIVITY_ROWS)]);
  const rows = requests.map((r) => `<tr><td>${escapeHtml(formatDateTime(r.occurredAt))}</td>
    <td class="num">${r.status}</td><td>${escapeHtml(r.method)}</td><td>${escapeHtml(r.path)}</td></tr>`);
  $('#activity').innerHTML = `
    <p><strong>${summary.totalRequests}</strong> request(s), ${summary.successfulRequests} successful.
      First seen ${escapeHtml(formatDateTime(summary.firstSeen))},
      last seen ${escapeHtml(formatDateTime(summary.lastSeen))}.</p>
    ${rows.length ? table(['Time', '#Status', 'Method', 'Path'], rows) : empty('No requests yet.')}`;
}

function profileUrl(profile) {
  const url = new URL(location.href);
  url.searchParams.set('profile', profile);
  url.searchParams.delete('api');
  url.hash = '';
  return url.toString();
}

async function loadInstance() {
  setField($('#settings-form'), 'baseUrl', state.api.baseUrl);
  $('#settings-instance').textContent = config.instanceId;
  $('#settings-profile').textContent = config.profile;
  $('#profile-a').href = profileUrl('a');
  $('#profile-b').href = profileUrl('b');
  await loadActivity();
}

function saveSettings(form) {
  const baseUrl = saveBaseUrl(localStorage, config.profile, field(form, 'baseUrl').value);
  state.api = createApi({ baseUrl, clientId: config.instanceId });
  renderHeader();
  showBanner(`Now using ${baseUrl}.`);
}

function renderHeader() {
  $('#hdr-url').textContent = state.api.baseUrl;
  $('#hdr-profile').textContent = config.profile;
  $('#hdr-instance').textContent = config.instanceId;
}

async function loadDemo() {
  showBanner('Loading demo data...');
  const demo = await runDemo(state.api, { today: todayIso(), newLearnerRef: randomUuid });
  setWindowRange(demo.range);
  showBanner(`Demo data loaded: ${demo.courses.length} courses, ${demo.coursework.length} deadlines, `
    + `${demo.learners} learners in ${demo.enrollments.length} enrollments, ${demo.taskCount} preparation tasks.`);
  await showTab('overview');
}

const loaders = {
  overview: loadOverview,
  courses: loadCourses,
  learners: loadLearners,
  plans: loadPlans,
  reminders: loadReminders,
  instance: loadInstance,
};

let currentTab = 'overview';

async function showTab(name) {
  currentTab = loaders[name] ? name : 'overview';
  for (const button of document.querySelectorAll('.tabs button')) {
    button.classList.toggle('active', button.dataset.tab === currentTab);
  }
  for (const section of document.querySelectorAll('.tab')) {
    section.hidden = section.id !== `tab-${currentTab}`;
  }
  $('#window-form').hidden = !WINDOW_TABS.has(currentTab);
  history.replaceState(null, '', `#${currentTab}`);
  await guard(loaders[currentTab]);
}

function onSubmit(selector, handler) {
  $(selector).addEventListener('submit', (event) => {
    event.preventDefault();
    guard(() => handler(event.target), event.submitter);
  });
}

function onClick(selector, handler) {
  $(selector).addEventListener('click', (event) => guard(handler, event.currentTarget));
}

/** Delegates clicks on elements carrying a data attribute anywhere in the page. */
function onData(attribute, handler) {
  document.addEventListener('click', (event) => {
    const target = event.target.closest(`[data-${attribute}]`);
    if (target) {
      handler(target.dataset[attribute.replace(/-(\w)/g, (_, c) => c.toUpperCase())]);
    }
  });
}

function init() {
  renderHeader();
  setWindowRange({
    start: weekStart(todayIso()),
    end: addDays(weekStart(todayIso()), DEFAULT_WINDOW_DAYS),
  });
  setField($('#course-create'), 'termStart', todayIso());
  setField($('#course-create'), 'termEnd', addDays(todayIso(), DEFAULT_TERM_DAYS));

  onData('tab', (tab) => showTab(tab));
  onData('course', (id) => {
    state.courseId = Number(id);
    guard(loadCourses);
  });
  onData('learner', (ref) => {
    state.learnerRef = ref;
    showTab('learners');
  });
  onData('plan-enrollment', (id) => {
    state.enrollmentId = Number(id);
    showTab('plans');
  });

  onSubmit('#window-form', () => loaders[currentTab]());
  onSubmit('#course-create', createCourse);
  onSubmit('#enroll-form', enrollLearner);
  $('#new-learner').addEventListener('click', () => {
    setField($('#enroll-form'), 'learnerRef', randomUuid());
  });
  onSubmit('#cw-create', createCoursework);
  onClick('#course-ics', async () => downloadCourseCalendar());
  onClick('#learner-ics', async () => downloadLearnerCalendar());

  $('#plan-enrollment').addEventListener('change', (event) => {
    state.enrollmentId = Number(event.target.value);
    guard(() => loadWorkPlans());
  });
  $('#plan-select').addEventListener('change', () => guard(onPlanSelected));
  $('#plan-create').addEventListener('submit', (event) => {
    event.preventDefault();
    const generate = event.submitter?.value === 'generate';
    guard(() => (generate ? generatePlan(event.target) : createPlan(event.target)), event.submitter);
  });

  onSubmit('#reminders-form', () => loadReminders());
  onClick('#activity-refresh', loadActivity);
  onSubmit('#settings-form', saveSettings);
  onClick('#demo-button', loadDemo);

  showTab(location.hash.slice(1) || 'overview');
}

init();
