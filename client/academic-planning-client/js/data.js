export function shortRef(learnerRef) {
  return learnerRef.slice(0, 8);
}

/**
 * Indexes everything the console reads from the service: courses by id and
 * learners (distinct learnerRefs) with their enrollments.
 */
export function indexData({
  courses = [], enrollments = [], coursework = [], workPlans = [], tasks = [],
}) {
  const byLearner = new Map();
  for (const enrollment of enrollments) {
    if (!byLearner.has(enrollment.learnerRef)) {
      byLearner.set(enrollment.learnerRef, []);
    }
    byLearner.get(enrollment.learnerRef).push(enrollment);
  }
  const learners = [...byLearner]
    .map(([learnerRef, list]) => ({ learnerRef, enrollments: list }))
    .sort((a, b) => a.learnerRef.localeCompare(b.learnerRef));
  return {
    courses,
    enrollments,
    coursework,
    workPlans,
    tasks,
    courseById: new Map(courses.map((c) => [c.id, c])),
    learners,
  };
}

export function courseTitles(data) {
  return new Map(data.courses.map((c) => [c.id, c.title]));
}

/** One learner's enrollments plus the coursework, plans, and tasks that apply to them. */
export function learnerSlice(data, learnerRef) {
  const enrollments = data.enrollments.filter((e) => e.learnerRef === learnerRef);
  const courseIds = new Set(enrollments.map((e) => e.courseId));
  const enrollmentIds = new Set(enrollments.map((e) => e.id));
  return {
    learnerRef,
    enrollments,
    coursework: data.coursework.filter((c) => courseIds.has(c.courseId)),
    workPlans: data.workPlans.filter((p) => enrollmentIds.has(p.enrollmentId)),
    tasks: data.tasks.filter((t) => enrollmentIds.has(t.enrollmentId)),
  };
}

/** Per-course roster and deadline counts. */
export function courseStats(data, courseId) {
  return {
    enrollments: data.enrollments.filter((e) => e.courseId === courseId),
    coursework: data.coursework.filter((c) => c.courseId === courseId),
  };
}
