/**
 * Turns a service workload response into the shape the console charts use.
 * A week is heavy when it is the hardest week or has a clustering bonus.
 */
export function normalizeWorkload(response) {
  const hardest = response.hardestWeek?.weekStart ?? null;
  const weeks = (response.weeks ?? []).map((week) => {
    const score = Number(week.score);
    const clusteringBonus = Number(week.clusteringBonus);
    return {
      weekStart: week.weekStart,
      weekEnd: week.weekEnd,
      score,
      weightedEffortHours: Number(week.weightedEffortHours),
      deadlineCount: week.deadlineCount,
      clusteringBonus,
      items: week.items ?? [],
      heavy: (hardest != null && week.weekStart === hardest) || clusteringBonus > 0,
    };
  });
  return {
    enrollmentId: response.enrollmentId,
    from: response.from,
    to: response.to,
    weeks,
    hardestWeek: response.hardestWeek,
  };
}

/** Adds up several enrollment reports for one learner (same date window). */
export function mergeWorkloads(reports) {
  const byWeek = new Map();
  for (const report of reports) {
    for (const week of report.weeks) {
      const current = byWeek.get(week.weekStart) ?? {
        weekStart: week.weekStart,
        weekEnd: week.weekEnd,
        score: 0,
        weightedEffortHours: 0,
        deadlineCount: 0,
        clusteringBonus: 0,
        items: [],
        heavy: false,
      };
      current.score += week.score;
      current.weightedEffortHours += week.weightedEffortHours;
      current.deadlineCount += week.deadlineCount;
      current.clusteringBonus += week.clusteringBonus;
      current.items.push(...week.items);
      current.heavy = current.heavy || week.heavy;
      byWeek.set(week.weekStart, current);
    }
  }
  const weeks = [...byWeek.values()].sort((a, b) => a.weekStart.localeCompare(b.weekStart));
  let hardest = null;
  for (const week of weeks) {
    if (week.score > 0 && (!hardest || week.score > hardest.score)) {
      hardest = week;
    }
  }
  if (hardest) {
    for (const week of weeks) {
      if (week.weekStart === hardest.weekStart) {
        week.heavy = true;
      }
    }
  }
  return {
    weeks,
    hardestWeek: hardest
      ? { weekStart: hardest.weekStart, weekEnd: hardest.weekEnd, score: hardest.score }
      : null,
  };
}

/**
 * Fetches workload for every enrollment of each learner and merges them so the
 * overview can compare learners over one window.
 */
export async function buildOverview(api, data, range) {
  const rows = [];
  for (const { learnerRef, enrollments } of data.learners) {
    const reports = await Promise.all(enrollments.map(async (enrollment) => normalizeWorkload(
      await api.getWorkload(enrollment.id, range.start, range.end),
    )));
    const report = mergeWorkloads(reports);
    rows.push({
      learnerRef,
      enrollments,
      report,
      heavy: report.weeks.filter((week) => week.heavy).map((week) => week.weekStart),
    });
  }
  return {
    range,
    weeks: rows.find((row) => row.report.weeks.length)?.report.weeks.map((w) => w.weekStart) ?? [],
    rows,
  };
}
