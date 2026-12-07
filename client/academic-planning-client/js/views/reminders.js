import { addDays, daysBetween, formatDateTime, localDateOf } from '../dates.js';
import { learnerSlice, shortRef } from '../data.js';
import { escapeHtml, hours } from './html.js';

export const DEFAULT_DAYS = 7;

/**
 * Deadlines in the next `days` days across every course, with the enrolled
 * learners who have no preparation task for them, plus each learner's
 * planned load for today and the window.
 */
export function buildDigest(data, today, days, { timeZone } = {}) {
  const horizon = addDays(today, days);
  const inWindow = (day) => day >= today && day <= horizon;
  const upcoming = data.coursework
    .map((item) => ({ item, due: localDateOf(item.deadline, timeZone) }))
    .filter(({ due }) => inWindow(due))
    .sort((a, b) => new Date(a.item.deadline) - new Date(b.item.deadline) || a.item.id - b.item.id)
    .map(({ item, due }) => {
      const enrolled = data.enrollments.filter((e) => e.courseId === item.courseId);
      const planned = new Set(data.tasks.filter((t) => t.courseworkId === item.id).map((t) => t.enrollmentId));
      return {
        ...item,
        daysLeft: daysBetween(today, due),
        learners: enrolled.length,
        unplanned: enrolled.filter((e) => !planned.has(e.id)).map((e) => e.learnerRef),
      };
    });
  const learners = data.learners.map(({ learnerRef }) => {
    const slice = learnerSlice(data, learnerRef);
    const sum = (tasks) => tasks.reduce((total, t) => total + t.estimatedWorkHours, 0);
    return {
      learnerRef,
      todayHours: sum(slice.tasks.filter((t) => t.targetDate === today)),
      windowHours: sum(slice.tasks.filter((t) => inWindow(t.targetDate))),
      deadlines: slice.coursework.filter((c) => inWindow(localDateOf(c.deadline, timeZone))).length,
    };
  });
  return {
    today, days, upcoming, learners,
  };
}

function when(daysLeft) {
  if (daysLeft === 0) {
    return 'today';
  }
  return `in ${daysLeft} day${daysLeft === 1 ? '' : 's'}`;
}

export function renderDigest(digest, courseById = new Map(), { timeZone } = {}) {
  const window = `the next ${digest.days} day${digest.days === 1 ? '' : 's'}`;
  const deadlineRows = digest.upcoming.map((item) => {
    const unplanned = item.unplanned.length
      ? `<span class="warn">${item.unplanned.map((ref) => `<code title="${escapeHtml(ref)}">${escapeHtml(shortRef(ref))}</code>`).join(' ')}</span>`
      : '<span class="badge ok">all planned</span>';
    return `<tr>
      <td>${escapeHtml(formatDateTime(item.deadline, timeZone))} (${when(item.daysLeft)})</td>
      <td>${escapeHtml(courseById.get(item.courseId)?.title ?? `#${item.courseId}`)}</td>
      <td>${escapeHtml(item.title)} ${item.kind === 'EXAM' ? '<span class="badge exam">EXAM</span>' : ''}</td>
      <td class="num">${item.learners}</td>
      <td>${item.learners ? unplanned : ''}</td>
    </tr>`;
  }).join('');
  const learnerRows = digest.learners.map((l) => `<tr>
      <td><code title="${escapeHtml(l.learnerRef)}">${escapeHtml(shortRef(l.learnerRef))}</code></td>
      <td class="num">${hours(l.todayHours)}</td>
      <td class="num">${hours(l.windowHours)}</td>
      <td class="num">${l.deadlines}</td>
    </tr>`).join('');
  return `
    <h3>Deadlines in ${window}</h3>
    ${deadlineRows ? `<table><thead><tr><th>Due</th><th>Course</th><th>Coursework</th>
      <th class="num">Learners</th><th>No preparation tasks</th></tr></thead><tbody>${deadlineRows}</tbody></table>`
    : '<p class="empty">No deadlines in this window.</p>'}
    <h3>Planned load per learner</h3>
    ${learnerRows ? `<table><thead><tr><th>Learner</th><th class="num">Today</th>
      <th class="num">Next ${digest.days} days</th><th class="num">Deadlines</th></tr></thead>
      <tbody>${learnerRows}</tbody></table>` : '<p class="empty">No learners yet.</p>'}`;
}
