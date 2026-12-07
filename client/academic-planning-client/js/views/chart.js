import { escapeHtml, hours, points } from './html.js';

function weekNote(week) {
  if (!week.deadlineCount && !week.heavy) {
    return '';
  }
  const count = week.deadlineCount
    ? `${week.deadlineCount} deadline${week.deadlineCount === 1 ? '' : 's'}`
    : '';
  if (!week.heavy) {
    return escapeHtml(count);
  }
  const cluster = week.clusteringBonus > 0 ? ' clustered' : '';
  return `<span class="badge heavy">HEAVY</span> ${escapeHtml(count)}${cluster}`;
}

/**
 * Renders a service workload report as a bar chart of weekly scores, then a
 * table of the contributing items.
 */
export function renderChart(report) {
  const max = Math.max(...report.weeks.map((w) => w.score), 0);
  const pct = (value) => (max <= 0 ? 0 : Math.min(100, (value / max) * 100));
  const rows = report.weeks.map((week) => `
    <div class="week">${escapeHtml(week.weekStart)}</div>
    <div class="hours">${points(week.score)}</div>
    <div class="bar-track" title="${hours(week.weightedEffortHours)} weighted effort, ${week.deadlineCount} deadline(s)">
      <div class="bar${week.heavy ? ' heavy' : ''}" style="width:${pct(week.score).toFixed(1)}%"></div>
    </div>
    <div></div><div></div><div class="chart-row-note">${weekNote(week)}</div>`).join('');

  const heavy = report.weeks.filter((week) => week.heavy);
  const items = report.weeks.flatMap((week) => week.items.map((item) => ({ ...item, weekStart: week.weekStart })));
  const itemRows = items.map((item) => `
    <tr>
      <td>${escapeHtml(item.date ?? item.weekStart)}</td>
      <td>${escapeHtml(item.type)}</td>
      <td>${item.courseworkKind === 'EXAM' ? '<span class="badge exam">EXAM</span>' : escapeHtml(item.courseworkKind ?? '')}</td>
      <td>${escapeHtml(item.title)}</td>
      <td class="num">${hours(item.estimatedEffortHours)}</td>
      <td class="num">${points(item.scoreContribution)}</td>
    </tr>`).join('');

  const hardest = report.hardestWeek
    ? ` Hardest week ${escapeHtml(report.hardestWeek.weekStart)} (${points(report.hardestWeek.score)}).`
    : '';
  return `
    <p>Scores from <code>GET /enrollments/{id}/workload</code>.
      <strong>${heavy.length} heavy week${heavy.length === 1 ? '' : 's'}</strong>${heavy.length
        ? `: ${heavy.map((w) => escapeHtml(w.weekStart)).join(', ')}` : ''}.${hardest}</p>
    <div class="chart">${rows}</div>
    <h3>Contributing items</h3>
    ${items.length ? `<table>
      <thead><tr><th>Date</th><th>Type</th><th>Kind</th><th>Title</th>
        <th class="num">Effort</th><th class="num">Score</th></tr></thead>
      <tbody>${itemRows}</tbody></table>` : '<p class="empty">No remaining workload in this range.</p>'}`;
}
