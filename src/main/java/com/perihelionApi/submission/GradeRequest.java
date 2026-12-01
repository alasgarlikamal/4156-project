/* AI usage: OpenAI GPT-6.2, token count unavailable. */
package com.perihelionApi.submission;

import java.math.BigDecimal;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Request to record an externally supplied percentage grade.
 *
 * @param grade the percentage between zero and one hundred
 */
public record GradeRequest(@NotNull @Min(0) @Max(100) BigDecimal grade) {
}
