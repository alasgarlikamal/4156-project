/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
package com.perihelionApi.gradesummary;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * An enrollment's recorded grades for a due-date range.
 *
 * @param enrollmentId the enrollment identifier
 * @param from the first included UTC date
 * @param to the last included UTC date
 * @param averageGradePercentage the average, or null if no grades qualify
 * @param gradedItemCount the number of qualifying grades
 * @param gradeHistory the qualifying grades, in deadline order
 */
public record GradeSummaryResponse(Long enrollmentId, LocalDate from,
        LocalDate to, BigDecimal averageGradePercentage, int gradedItemCount,
        List<GradeHistoryEntry> gradeHistory) {
}
