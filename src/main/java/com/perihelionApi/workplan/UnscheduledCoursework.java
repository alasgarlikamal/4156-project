/*
    AI usage: Work plan generation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import java.math.BigDecimal;

/**
 * Coursework whose remaining effort did not fit before its deadline when a
 * work plan was generated.
 *
 * @param courseworkId     the coursework id
 * @param title            the coursework title
 * @param unscheduledHours the hours that could not be placed
 */
public record UnscheduledCoursework(Long courseworkId, String title,
        BigDecimal unscheduledHours) {
}
