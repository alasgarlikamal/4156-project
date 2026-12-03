/*
    AI usage: Work plan generation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

/**
 * Spreads coursework effort over the days of a work plan.
 *
 * <p>Coursework is handled in deadline order. Its hours are placed in
 * sessions of at most {@link #SESSION_HOURS}, each on the least-loaded day
 * before the deadline that still has free hours, so the daily load stays
 * balanced. Hours that do not fit are reported instead of being placed
 * after the deadline. The scheduler holds no state and reads no data.
 */
@Component
public class WorkPlanScheduler {

    /** The longest block of work placed on a day in one step, in hours. */
    static final BigDecimal SESSION_HOURS = new BigDecimal("2");

    /**
     * Effort to place for one coursework item.
     *
     * @param courseworkId the coursework id
     * @param deadlineDate the day the coursework is due; work is placed
     *                     only on earlier days
     * @param hours        the hours still to be planned
     */
    public record WorkItem(Long courseworkId, LocalDate deadlineDate,
            BigDecimal hours) {
    }

    /**
     * Hours of one coursework item planned on one day.
     *
     * @param courseworkId the coursework id
     * @param date         the day the work is planned for
     * @param hours        the planned hours, always positive
     */
    public record Allocation(Long courseworkId, LocalDate date,
            BigDecimal hours) {
    }

    /**
     * Outcome of scheduling.
     *
     * @param allocations      the planned work, ordered by date and then by
     *                         deadline order of the coursework
     * @param unscheduledHours hours that did not fit, by coursework id, in
     *                         deadline order; fully placed coursework is
     *                         absent
     */
    public record Schedule(List<Allocation> allocations,
            Map<Long, BigDecimal> unscheduledHours) {
    }

    /**
     * Schedules the given work between two days.
     *
     * @param rangeStart   the first day work may be placed on
     * @param rangeEnd     the last day work may be placed on
     * @param hoursPerDay  the most hours a day may hold, existing load
     *                     included
     * @param existingLoad hours already planned, by day; days outside the
     *                     range are ignored
     * @param items        the coursework effort to place
     * @return the planned work and any hours that did not fit
     * @throws IllegalArgumentException if the range ends before it starts
     */
    public Schedule schedule(final LocalDate rangeStart,
            final LocalDate rangeEnd, final BigDecimal hoursPerDay,
            final Map<LocalDate, BigDecimal> existingLoad,
            final List<WorkItem> items) {
        if (rangeEnd.isBefore(rangeStart)) {
            throw new IllegalArgumentException(
                    "rangeEnd must not be before rangeStart");
        }
        int dayCount = Math.toIntExact(
                ChronoUnit.DAYS.between(rangeStart, rangeEnd)) + 1;
        BigDecimal[] load = new BigDecimal[dayCount];
        for (int day = 0; day < dayCount; day++) {
            load[day] = existingLoad.getOrDefault(rangeStart.plusDays(day),
                    BigDecimal.ZERO);
        }
        List<WorkItem> ordered = items.stream()
                .sorted(Comparator.comparing(WorkItem::deadlineDate)
                        .thenComparing(WorkItem::courseworkId))
                .toList();

        List<Allocation> allocations = new ArrayList<>();
        Map<Long, BigDecimal> unscheduled = new LinkedHashMap<>();
        for (WorkItem item : ordered) {
            BigDecimal[] planned = new BigDecimal[dayCount];
            BigDecimal left = place(item, lastWorkDay(item, rangeStart,
                    dayCount), hoursPerDay, load, planned);
            for (int day = 0; day < dayCount; day++) {
                if (planned[day] != null) {
                    allocations.add(new Allocation(item.courseworkId(),
                            rangeStart.plusDays(day), planned[day]));
                }
            }
            if (left.signum() > 0) {
                unscheduled.put(item.courseworkId(), left);
            }
        }
        // The sort is stable, so work on the same day keeps deadline order.
        allocations.sort(Comparator.comparing(Allocation::date));
        return new Schedule(List.copyOf(allocations),
                Collections.unmodifiableMap(unscheduled));
    }

    /**
     * Returns the index of the last day an item may be worked on: the day
     * before its deadline, or the end of the range if that comes first.
     * The result is -1 when no day in the range is early enough.
     *
     * @param item       the coursework effort being placed
     * @param rangeStart the first day of the range, which has index 0
     * @param dayCount   the number of days in the range
     * @return the index of the last usable day, or -1 if there is none
     */
    private static int lastWorkDay(final WorkItem item,
            final LocalDate rangeStart, final int dayCount) {
        long dayBeforeDeadline = ChronoUnit.DAYS.between(rangeStart,
                item.deadlineDate()) - 1;
        return (int) Math.max(-1L, Math.min(dayCount - 1L, dayBeforeDeadline));
    }

    /**
     * Places one item session by session and returns the hours left over.
     * Every step finishes the item, fills a day, or places a whole
     * session, so the loop is bounded by the capacity of the range.
     *
     * @param item        the coursework effort being placed
     * @param lastDay     the index of the last usable day, or -1
     * @param hoursPerDay the most hours a day may hold
     * @param load        hours planned per day so far; updated in place
     * @param planned     hours of this item per day, null where none;
     *                    updated in place
     * @return the hours that did not fit, zero or negative if all fit
     */
    private static BigDecimal place(final WorkItem item, final int lastDay,
            final BigDecimal hoursPerDay, final BigDecimal[] load,
            final BigDecimal[] planned) {
        BigDecimal remaining = item.hours();
        while (remaining.signum() > 0) {
            int day = leastLoadedDay(load, lastDay, hoursPerDay);
            if (day < 0) {
                break;
            }
            BigDecimal hours = remaining.min(SESSION_HOURS)
                    .min(hoursPerDay.subtract(load[day]));
            load[day] = load[day].add(hours);
            planned[day] = planned[day] == null
                    ? hours : planned[day].add(hours);
            remaining = remaining.subtract(hours);
        }
        return remaining;
    }

    /**
     * Returns the index of the day with the least load that still has free
     * hours, preferring the earliest such day, or -1 if every day is full.
     *
     * @param load        hours planned per day so far
     * @param lastDay     the index of the last usable day, or -1
     * @param hoursPerDay the most hours a day may hold
     * @return the index of the chosen day, or -1 if no day has free hours
     */
    private static int leastLoadedDay(final BigDecimal[] load,
            final int lastDay, final BigDecimal hoursPerDay) {
        int best = -1;
        for (int day = 0; day <= lastDay; day++) {
            boolean hasFreeHours = load[day].compareTo(hoursPerDay) < 0;
            if (hasFreeHours
                    && (best < 0 || load[day].compareTo(load[best]) < 0)) {
                best = day;
            }
        }
        return best;
    }

}
