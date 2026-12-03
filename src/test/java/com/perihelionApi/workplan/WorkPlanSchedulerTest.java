/*
    AI usage: Work plan generation tests: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.perihelionApi.workplan.WorkPlanScheduler.Allocation;
import com.perihelionApi.workplan.WorkPlanScheduler.Schedule;
import com.perihelionApi.workplan.WorkPlanScheduler.WorkItem;

/**
 * Unit tests for {@link WorkPlanScheduler#schedule}. The scheduler has no
 * collaborators, so no test doubles are needed.
 *
 * <p>Unless a test says otherwise the range is Monday 2026-11-02 to Sunday
 * 2026-11-08, written d0 to d6, with 3 hours available per day.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Range: R1 several days (valid); R2 start equals end, the lower
 *     boundary (valid); R3 end before start (invalid).</li>
 * <li>Item hours, against the 2-hour session: H1 below; H2 exactly 2;
 *     H3 just above; H4 zero; H5 negative (invalid, ignored).</li>
 * <li>Item deadline, against the range: D1 before the start; D2 on the
 *     start; D3 the day after the start; D4 inside; D5 on the end; D6 the
 *     day after the end; D7 far outside either side.</li>
 * <li>Hours per day: C1 zero; C2 below one session; C3 exactly enough for
 *     the work; C4 half an hour short; C5 exactly one session; C6 0.01,
 *     the smallest amount the endpoint accepts above zero.</li>
 * <li>Existing load: L1 none; L2 part of a day; L3 a day exactly full;
 *     L4 a day over the limit; L5 only on days outside the range.</li>
 * <li>Ordering: O1 items given out of deadline order; O2 equal deadlines;
 *     O3 days tied on load; O4 several items on one day.</li>
 * </ul>
 */
@DisplayName("WorkPlanScheduler.schedule")
class WorkPlanSchedulerTest {

    /** First day of the default range, a Monday. */
    private static final LocalDate MON = LocalDate.of(2026, 11, 2);

    /** Last day of the default range, the following Sunday. */
    private static final LocalDate SUN = MON.plusDays(6);

    private final WorkPlanScheduler scheduler = new WorkPlanScheduler();

    /** Builds an item due the given number of days after Monday. */
    private static WorkItem item(final long id, final int dueOffset,
            final String hours) {
        return new WorkItem(id, MON.plusDays(dueOffset),
                new BigDecimal(hours));
    }

    /** Runs the scheduler over the default range. */
    private Schedule run(final String hoursPerDay,
            final Map<LocalDate, BigDecimal> load, final WorkItem... items) {
        return scheduler.schedule(MON, SUN, new BigDecimal(hoursPerDay),
                load, List.of(items));
    }

    /** Builds an existing-load map from day offsets and hours. */
    private static Map<LocalDate, BigDecimal> load(final Object... pairs) {
        Map<LocalDate, BigDecimal> load = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            load.put(MON.plusDays((Integer) pairs[i]),
                    new BigDecimal((String) pairs[i + 1]));
        }
        return load;
    }

    /**
     * Writes allocations as "c&lt;coursework&gt; d&lt;day&gt; &lt;hours&gt;"
     * so that a whole plan can be compared in one assertion, whatever the
     * scale of the hour values.
     */
    private static List<String> plan(final Schedule schedule) {
        List<String> lines = new ArrayList<>();
        for (Allocation allocation : schedule.allocations()) {
            lines.add("c" + allocation.courseworkId() + " d"
                    + MON.until(allocation.date()).getDays() + " "
                    + plain(allocation.hours()));
        }
        return lines;
    }

    /** Writes the unscheduled hours as "c&lt;coursework&gt; &lt;hours&gt;". */
    private static List<String> left(final Schedule schedule) {
        List<String> lines = new ArrayList<>();
        schedule.unscheduledHours().forEach(
                (id, hours) -> lines.add("c" + id + " " + plain(hours)));
        return lines;
    }

    private static String plain(final BigDecimal hours) {
        return hours.stripTrailingZeros().toPlainString();
    }

    @Nested
    @DisplayName("item hours against the 2-hour session")
    class ItemHours {

        @Test
        @DisplayName("H1 below a session, L1 no existing load: one block "
                + "on the first day")
        void belowSession() {
            Schedule schedule = run("3", Map.of(), item(1, 7, "1.5"));

            assertEquals(List.of("c1 d0 1.5"), plan(schedule));
            assertEquals(List.of(), left(schedule));
        }

        @Test
        @DisplayName("H2 exactly a session: one 2-hour block")
        void exactlySession() {
            Schedule schedule = run("3", Map.of(), item(1, 7, "2"));

            assertEquals(List.of("c1 d0 2"), plan(schedule));
        }

        @Test
        @DisplayName("H3 just above a session: the rest moves to the next "
                + "least-loaded day")
        void justAboveSession() {
            Schedule schedule = run("3", Map.of(), item(1, 7, "2.5"));

            assertEquals(List.of("c1 d0 2", "c1 d1 0.5"), plan(schedule));
        }

        @ParameterizedTest(name = "{0} hours")
        @ValueSource(strings = {"0", "-1"})
        @DisplayName("H4 zero and H5 negative: nothing placed or reported")
        void zeroOrNegative(final String hours) {
            Schedule schedule = run("3", Map.of(), item(1, 7, hours));

            assertEquals(List.of(), plan(schedule));
            assertEquals(List.of(), left(schedule));
        }
    }

    @Nested
    @DisplayName("item deadline against the range")
    class Deadline {

        @ParameterizedTest(name = "due {0} days after the range start")
        @ValueSource(ints = {-400_000, -1, 0})
        @DisplayName("D1 before the start, D2 on the start, D7 far before: "
                + "no usable day, all hours reported")
        void noDayBeforeDeadline(final int dueOffset) {
            Schedule schedule = run("3", Map.of(), item(1, dueOffset, "2"));

            assertEquals(List.of(), plan(schedule));
            assertEquals(List.of("c1 2"), left(schedule));
        }

        @Test
        @DisplayName("D3 the day after the start: only the first day is used")
        void dayAfterStart() {
            Schedule schedule = run("3", Map.of(), item(1, 1, "4"));

            assertEquals(List.of("c1 d0 3"), plan(schedule));
            assertEquals(List.of("c1 1"), left(schedule));
        }

        @Test
        @DisplayName("D4 inside the range: only days before the deadline")
        void insideRange() {
            Schedule schedule = run("3", Map.of(), item(1, 3, "7"));

            assertEquals(List.of("c1 d0 3", "c1 d1 2", "c1 d2 2"),
                    plan(schedule));
            assertEquals(List.of(), left(schedule));
        }

        @Test
        @DisplayName("D5 on the range end: the last day is not used")
        void onRangeEnd() {
            Schedule schedule = run("3", Map.of(), item(1, 6, "19"));

            assertEquals(List.of("c1 d0 3", "c1 d1 3", "c1 d2 3", "c1 d3 3",
                    "c1 d4 3", "c1 d5 3"), plan(schedule));
            assertEquals(List.of("c1 1"), left(schedule));
        }

        @ParameterizedTest(name = "due {0} days after the range start")
        @ValueSource(ints = {7, 400_000})
        @DisplayName("D6 the day after the end and D7 far after: every day "
                + "of the range is used and none beyond it")
        void afterRangeEnd(final int dueOffset) {
            Schedule schedule = run("3", Map.of(), item(1, dueOffset, "22"));

            assertEquals(List.of("c1 d0 3", "c1 d1 3", "c1 d2 3", "c1 d3 3",
                    "c1 d4 3", "c1 d5 3", "c1 d6 3"), plan(schedule));
            assertEquals(List.of("c1 1"), left(schedule));
        }
    }

    @Nested
    @DisplayName("hours available per day")
    class Capacity {

        @Test
        @DisplayName("C1 zero: nothing fits")
        void zero() {
            Schedule schedule = run("0", Map.of(), item(1, 7, "2"));

            assertEquals(List.of(), plan(schedule));
            assertEquals(List.of("c1 2"), left(schedule));
        }

        @Test
        @DisplayName("C2 below a session: blocks shrink to the daily limit")
        void belowSession() {
            Schedule schedule = run("1.5", Map.of(), item(1, 7, "3"));

            assertEquals(List.of("c1 d0 1.5", "c1 d1 1.5"), plan(schedule));
        }

        @Test
        @DisplayName("C5 exactly a session: each day takes one whole block")
        void exactlySession() {
            Schedule schedule = run("2", Map.of(), item(1, 7, "5"));

            assertEquals(List.of("c1 d0 2", "c1 d1 2", "c1 d2 1"),
                    plan(schedule));
            assertEquals(List.of(), left(schedule));
        }

        @Test
        @DisplayName("C6 the smallest limit, 0.01: each day takes 0.01 and "
                + "the rest is reported")
        void smallestLimit() {
            Schedule schedule = run("0.01", Map.of(), item(1, 3, "0.05"));

            assertEquals(List.of("c1 d0 0.01", "c1 d1 0.01", "c1 d2 0.01"),
                    plan(schedule));
            assertEquals(List.of("c1 0.02"), left(schedule));
        }

        @ParameterizedTest(name = "{0} hours into 6 free hours leaves {1}")
        @CsvSource({"6, ''", "6.5, c1 0.5"})
        @DisplayName("C3 exactly enough: all placed; C4 half an hour short: "
                + "the shortfall is reported")
        void atAndAboveCapacity(final String hours, final String expected) {
            Schedule schedule = run("3", Map.of(), item(1, 2, hours));

            assertEquals(List.of("c1 d0 3", "c1 d1 3"), plan(schedule));
            assertEquals(expected.isEmpty() ? List.of() : List.of(expected),
                    left(schedule));
        }
    }

    @Nested
    @DisplayName("existing load")
    class ExistingLoad {

        @Test
        @DisplayName("L2 part of a day: the emptier days are used first")
        void partial() {
            Schedule schedule = run("3", load(0, "1"), item(1, 3, "2"));

            assertEquals(List.of("c1 d1 2"), plan(schedule));
        }

        @Test
        @DisplayName("L2 nearly full days: a block shrinks to the free time")
        void nearlyFull() {
            Schedule schedule = run("3", load(0, "2.5", 1, "2.5", 2, "2.5"),
                    item(1, 3, "2"));

            assertEquals(List.of("c1 d0 0.5", "c1 d1 0.5", "c1 d2 0.5"),
                    plan(schedule));
            assertEquals(List.of("c1 0.5"), left(schedule));
        }

        @Test
        @DisplayName("L3 days exactly full are skipped")
        void full() {
            Schedule schedule = run("3", load(0, "3", 1, "3"),
                    item(1, 3, "2"));

            assertEquals(List.of("c1 d2 2"), plan(schedule));
        }

        @Test
        @DisplayName("L4 a day over the limit is skipped, not used to "
                + "produce negative hours")
        void overLimit() {
            Schedule schedule = run("3", load(0, "5"), item(1, 3, "7"));

            assertEquals(List.of("c1 d1 3", "c1 d2 3"), plan(schedule));
            assertEquals(List.of("c1 1"), left(schedule));
        }

        @Test
        @DisplayName("L5 load outside the range is ignored")
        void outsideRange() {
            Schedule schedule = run("3", load(-1, "3", 7, "3"),
                    item(1, 7, "2"));

            assertEquals(List.of("c1 d0 2"), plan(schedule));
        }
    }

    @Nested
    @DisplayName("ordering")
    class Ordering {

        @Test
        @DisplayName("O1, O3, O4: a 5-hour essay due Thursday and 8 hours "
                + "of exam prep due Sunday balance to 2, 2, 3, 2, 2, 2")
        void workedExampleBalancesLoad() {
            Schedule schedule = run("3", Map.of(), item(2, 6, "8"),
                    item(1, 3, "5"));

            assertEquals(List.of("c1 d0 2", "c1 d1 2", "c1 d2 1", "c2 d2 2",
                    "c2 d3 2", "c2 d4 2", "c2 d5 2"), plan(schedule));
            assertEquals(List.of(), left(schedule));
        }

        @Test
        @DisplayName("O2 equal deadlines: the lower coursework id goes first")
        void equalDeadlines() {
            Schedule schedule = run("3", Map.of(), item(7, 1, "2"),
                    item(3, 1, "2"));

            assertEquals(List.of("c3 d0 2", "c7 d0 1"), plan(schedule));
            assertEquals(List.of("c7 1"), left(schedule));
        }

        @Test
        @DisplayName("O1 shortfalls are reported in deadline order")
        void shortfallsInDeadlineOrder() {
            Schedule schedule = run("0", Map.of(), item(2, 5, "1"),
                    item(1, 3, "4"));

            assertEquals(List.of("c1 4", "c2 1"), left(schedule));
        }
    }

    @Nested
    @DisplayName("range")
    class Range {

        @Test
        @DisplayName("R2 start equals end: the single day is used")
        void singleDay() {
            Schedule schedule = scheduler.schedule(MON, MON,
                    new BigDecimal("3"), Map.of(), List.of(item(1, 1, "2")));

            assertEquals(List.of("c1 d0 2"), plan(schedule));
        }

        @Test
        @DisplayName("R3 end before start is rejected")
        void endBeforeStart() {
            assertThrows(IllegalArgumentException.class,
                    () -> scheduler.schedule(MON, MON.minusDays(1),
                            new BigDecimal("3"), Map.of(), List.of()));
        }

        @Test
        @DisplayName("R1 with no items: an empty schedule")
        void noItems() {
            Schedule schedule = run("3", Map.of());

            assertEquals(List.of(), plan(schedule));
            assertEquals(List.of(), left(schedule));
        }
    }
}
