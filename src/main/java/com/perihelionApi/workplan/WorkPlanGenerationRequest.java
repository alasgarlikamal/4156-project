/*
    AI usage: Work plan generation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/**
 * Request body for generating a work plan for an enrollment.
 *
 * @param rangeStart           the first day work may be scheduled on
 * @param rangeEnd             the last day covered by the plan
 * @param availableHoursPerDay hours available each day, from 0 to 24,
 *                             written with at most two decimal places
 */
public record WorkPlanGenerationRequest(
        @NotNull LocalDate rangeStart,
        @NotNull LocalDate rangeEnd,
        @NotNull @DecimalMin("0.0") @DecimalMax("24.0")
        @Digits(integer = 2, fraction = 2, message = "must have at most "
                + "two digits before and two after the decimal point")
        BigDecimal availableHoursPerDay) {

    /** The most days a generated plan may cover, counting both ends. */
    public static final int MAX_RANGE_DAYS = 366;

    /**
     * Checks that the range starts before it ends. Null dates are treated
     * as valid here so that the not-null constraints report them instead.
     *
     * @return true if the range is valid or either date is null
     */
    @AssertTrue(message = "rangeStart must be earlier than rangeEnd")
    public boolean isRangeValid() {
        if (rangeStart == null || rangeEnd == null) {
            return true;
        }
        return rangeStart.isBefore(rangeEnd);
    }

    /**
     * Checks that the range covers no more than {@link #MAX_RANGE_DAYS}
     * days, which bounds the scheduling work. Null dates are treated as
     * valid here so that the not-null constraints report them instead.
     *
     * @return true if the range is short enough or either date is null
     */
    @AssertTrue(message = "range must not cover more than 366 days")
    public boolean isRangeWithinLimit() {
        if (rangeStart == null || rangeEnd == null) {
            return true;
        }
        return ChronoUnit.DAYS.between(rangeStart, rangeEnd) < MAX_RANGE_DAYS;
    }

}
