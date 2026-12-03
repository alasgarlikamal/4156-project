/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
package com.perihelionApi.gradesummary;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The class average for a coursework due-date range.
 *
 * @param courseId the course identifier
 * @param from the first included UTC date
 * @param to the last included UTC date
 * @param classAverageGradePercentage the average, or null if no grades qualify
 * @param contributingStudentCount the number of students with qualifying grades
 */
public record CourseGradeSummaryResponse(Long courseId, LocalDate from,
        LocalDate to, BigDecimal classAverageGradePercentage,
        int contributingStudentCount) {
}
