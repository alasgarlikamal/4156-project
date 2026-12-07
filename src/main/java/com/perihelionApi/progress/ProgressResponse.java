/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
package com.perihelionApi.progress;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.perihelionApi.workload.WorkloadResponse.HardestWeek;

/**
 * Completion, grade trend, and remaining workload for an enrollment.
 *
 * @param enrollmentId the enrollment identifier
 * @param from the first included UTC date
 * @param to the last included UTC date
 * @param itemsDue coursework deadlines in the window
 * @param itemsWithElapsedDeadlines due items whose deadlines have elapsed
 * @param onTimeSubmissionCount elapsed items submitted by their deadlines
 * @param onTimeCompletionRate fraction between zero and one, or null
 * @param averageGradePercentage average of recorded coursework grades, or null
 * @param gradeChangePercentagePoints second-half minus first-half average
 * @param weeklyWorkload remaining workload scores for the requested weeks
 * @param hardestWeek highest-scoring week of remaining workload, or null
 */
public record ProgressResponse(Long enrollmentId, LocalDate from, LocalDate to,
        long itemsDue, long itemsWithElapsedDeadlines,
        long onTimeSubmissionCount, BigDecimal onTimeCompletionRate,
        BigDecimal averageGradePercentage,
        BigDecimal gradeChangePercentagePoints,
        List<WeeklyWorkload> weeklyWorkload, HardestWeek hardestWeek) {

    /**
     * A week's remaining workload score.
     *
     * @param weekStart Monday of the week
     * @param weekEnd Sunday of the week
     * @param score remaining workload points in the week
     */
    public record WeeklyWorkload(LocalDate weekStart, LocalDate weekEnd,
            BigDecimal score) {
    }
}
