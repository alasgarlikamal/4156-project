/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
package com.perihelionApi.gradesummary;

import java.time.Instant;

/**
 * The current recorded grade for a coursework item.
 *
 * @param courseworkId the coursework identifier
 * @param title the coursework title
 * @param dueDate the coursework deadline
 * @param grade the recorded percentage
 */
public record GradeHistoryEntry(Long courseworkId, String title,
        Instant dueDate, Double grade) {
}
