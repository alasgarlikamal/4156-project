import { shortRef } from '../data.js';
import { escapeHtml, points } from './html.js';

const LEVELS = [0.25, 0.5, 0.75];

function level(score, max) {
  if (score <= 0) {
    return 0;
  }
  const ratio = max > 0 ? score / max : 1;
  return 1 + LEVELS.filter((step) => ratio > step).length;
}

/**
 * Renders the cohort overview as a learners-by-weeks table. Cells are shaded
 * by the service workload score; heavy weeks are outlined in red.
 */
export function renderHeatmap(overview, courseById = new Map()) {
  if (!overview.rows.length) {
    return '<p class="empty">No enrollments yet. Enroll learners on the Courses tab or load demo data.</p>';
  }
  const maxScore = Math.max(0, ...overview.rows.flatMap((row) => row.report.weeks.map((w) => w.score)));
  const flagged = overview.rows.filter((row) => row.heavy.length).length;
  const head = overview.weeks.map((week) => `<th class="week-col">${escapeHtml(week.slice(5))}</th>`).join('');
  const body = overview.rows.map((row) => {
    const courses = row.enrollments
      .map((e) => courseById.get(e.courseId)?.code ?? courseById.get(e.courseId)?.title ?? `#${e.courseId}`);
    const cells = row.report.weeks.map((week) => `<td class="heat heat-${level(week.score, maxScore)}${week.heavy ? ' heavy' : ''}"
        title="${escapeHtml(week.weekStart)}: ${points(week.score)}, ${week.deadlineCount} deadline(s)${week.heavy ? ', heavy' : ''}">${week.score ? points(week.score) : ''}</td>`).join('');
    return `<tr>
      <td><button type="button" class="link" data-learner="${escapeHtml(row.learnerRef)}"
        title="${escapeHtml(row.learnerRef)}"><code>${escapeHtml(shortRef(row.learnerRef))}</code></button></td>
      <td>${escapeHtml(courses.join(', '))}</td>
      ${cells}
      <td class="num">${row.heavy.length ? `<span class="badge heavy">${row.heavy.length}</span>` : '0'}</td>
    </tr>`;
  }).join('');
  return `
    <p><strong>${flagged}</strong> of ${overview.rows.length} learner(s) have at least one heavy week
      between ${escapeHtml(overview.range.start)} and ${escapeHtml(overview.range.end)}
      (scores from the service workload endpoint).</p>
    <div class="scroll"><table class="heatmap">
      <thead><tr><th>Learner</th><th>Courses</th>${head}<th class="num">Heavy</th></tr></thead>
      <tbody>${body}</tbody>
    </table></div>`;
}
