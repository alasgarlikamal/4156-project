/*
    AI usage: Work plan generation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import java.util.List;

import com.perihelionApi.task.TaskResponse;

/**
 * Result of generating a work plan: the stored plan, the tasks created for
 * it, and any coursework effort that did not fit.
 *
 * @param workPlan    the stored work plan
 * @param tasks       the generated tasks, ordered by target date and id
 * @param unscheduled coursework with hours that could not be placed
 */
public record GeneratedWorkPlanResponse(WorkPlanResponse workPlan,
        List<TaskResponse> tasks, List<UnscheduledCoursework> unscheduled) {
}
