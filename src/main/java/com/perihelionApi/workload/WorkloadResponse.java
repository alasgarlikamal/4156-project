/*
    AI usage: Enrollment workload analysis
        copilot wrote this file, 81k tokens
 */
package com.perihelionApi.workload;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.perihelionApi.coursework.CourseworkKind;

/**
 * Weekly workload analysis for an enrollment.
 *
 * @param enrollmentId the analyzed enrollment
 * @param from         the inclusive start date
 * @param to           the inclusive end date
 * @param weeks        all weeks overlapping the requested range
 * @param hardestWeek  the highest-scoring week, or null when there is no load
 */
public record WorkloadResponse(Long enrollmentId, LocalDate from, LocalDate to,
        List<Week> weeks, HardestWeek hardestWeek) {

    /**
     * Workload totals and contributing items for one calendar week.
     *
     * @param weekStart         Monday of the week
     * @param weekEnd           Sunday of the week
     * @param score             total workload points
     * @param weightedEffortHours weighted task and unplanned effort
     * @param deadlineCount     number of coursework deadlines in the week
     * @param clusteringBonus   points added for clustered deadlines
     * @param items             workload items contributing to the totals
     */
    public record Week(LocalDate weekStart, LocalDate weekEnd,
            BigDecimal score, BigDecimal weightedEffortHours,
            int deadlineCount, BigDecimal clusteringBonus,
            List<Item> items) {
    }

    /**
     * One task or coursework deadline contributing to a week's score.
     *
     * @param type                 TASK or COURSEWORK_DEADLINE
     * @param id                   task or coursework identifier
     * @param courseworkId         associated coursework identifier
     * @param title                task or coursework title
     * @param courseworkKind       EXAM or ASSIGNMENT
     * @param date                 task target date or coursework deadline date
     * @param estimatedEffortHours effort represented by this item
     * @param scoreContribution    weighted effort and any deadline bonus
     */
    public record Item(String type, Long id, Long courseworkId, String title,
            CourseworkKind courseworkKind, LocalDate date,
            BigDecimal estimatedEffortHours,
            BigDecimal scoreContribution) {
    }

    /**
     * Compact reference to the highest-scoring week.
     *
     * @param weekStart Monday of the hardest week
     * @param weekEnd   Sunday of the hardest week
     * @param score     workload points for the week
     */
    public record HardestWeek(LocalDate weekStart, LocalDate weekEnd,
            BigDecimal score) {
    }
}
