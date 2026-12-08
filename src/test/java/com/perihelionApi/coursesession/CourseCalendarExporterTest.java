// Wrote file with github copilot used 7.5 credits
// AI usage: Test partition documentation: Fable 5.2, token count unavailable
package com.perihelionApi.coursesession;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.perihelionApi.course.Course;

/**
 * Unit tests for {@link CourseCalendarExporter#export}; together they are
 * the exporter's class test. The exporter has no collaborators, so no test
 * doubles are needed.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Course code: K1 present; K2 null; K3 blank (all valid).</li>
 * <li>Course title: T1 plain text; T2 with a comma; T3 with a semicolon, a
 *     backslash or a line break (all valid).</li>
 * <li>Length of a calendar line in UTF-8 octets, against the limit of 75:
 *     N1 below; N2 75, on the limit; N3 76, just above; N4 well above (all
 *     valid).</li>
 * <li>Sessions: S1 none; S2 one (all valid).</li>
 * <li>Days of the term on the session's weekday: D1 the first day; D2 a day
 *     inside the term; D3 the last day (all valid).</li>
 * <li>Meeting date in New York: Z1 in standard time; Z2 in daylight saving
 *     time (all valid).</li>
 * </ul>
 */
@DisplayName("CourseCalendarExporter.export")
class CourseCalendarExporterTest {

    @Test
    @DisplayName("K1 T2 N1 S2 D1 D2 D3 Z1 Z2: one event per Monday of the "
            + "term, in UTC")
    void exportsEachMatchingDateWithNewYorkDaylightSavingApplied()
            throws Exception {
        Course course = course("COMS W4156", "Software, Design");
        CourseSession session = session(1L, 1, "14:00", "15:15");

        String calendar = CourseCalendarExporter.export(course,
                List.of(session));

        assertEquals(3, count(calendar, "BEGIN:VEVENT"));
        assertTrue(calendar.contains("DTSTART:20260302T190000Z"));
        assertTrue(calendar.contains("DTEND:20260302T201500Z"));
        assertTrue(calendar.contains("DTSTART:20260309T180000Z"));
        assertTrue(calendar.contains("DTEND:20260316T191500Z"));
        assertTrue(calendar.contains("SUMMARY:COMS W4156 - "
                + "Software\\, Design"));
        assertTrue(calendar.endsWith("END:VCALENDAR\r\n"));
        for (String line : calendar.split("\r\n")) {
            assertTrue(line.getBytes(java.nio.charset.StandardCharsets.UTF_8)
                    .length <= 75);
        }
    }

    @Test
    @DisplayName("K2 K3 T1: a null or blank course code is left out of "
            + "SUMMARY")
    void omitsNullAndBlankCourseCodes() {
        Course withoutCode = course(null, "Software Design");
        Course withBlankCode = course("  ", "Software Design");
        CourseSession session = session(1L, 1, "14:00", "15:15");

        String nullCodeCalendar = CourseCalendarExporter.export(withoutCode,
                List.of(session));
        String blankCodeCalendar = CourseCalendarExporter.export(withBlankCode,
                List.of(session));

        assertTrue(nullCodeCalendar.contains("SUMMARY:Software Design"));
        assertTrue(blankCodeCalendar.contains("SUMMARY:Software Design"));
    }

    @Test
    @DisplayName("N4: a SUMMARY line of 88 octets is folded")
    void foldsLongCalendarLines() {
        String longTitle = "A".repeat(80);
        String calendar = CourseCalendarExporter.export(
                course(null, longTitle),
                List.of(session(1L, 1, "14:00", "15:15")));

        assertTrue(calendar.contains("\r\n "));
        assertTrue(calendar.replace("\r\n ", "")
                .contains("SUMMARY:" + longTitle));
        for (String line : calendar.split("\r\n")) {
            assertTrue(line.getBytes(java.nio.charset.StandardCharsets.UTF_8)
                    .length <= 75);
        }
    }

    @Test
    @DisplayName("S1: no sessions give a calendar with no events")
    void exportsNoEventsWithoutSessions() {
        String calendar = CourseCalendarExporter.export(
                course("COMS W4156", "Software Design"), List.of());

        assertEquals("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"
                + "PRODID:-//Perihelion API//Course Calendar//EN\r\n"
                + "CALSCALE:GREGORIAN\r\nMETHOD:PUBLISH\r\n"
                + "END:VCALENDAR\r\n", calendar);
    }

    @Test
    @DisplayName("N2 N3: a line of 75 octets is not folded, one of 76 is")
    void foldsOnlyLinesLongerThan75Octets() {
        // "SUMMARY:" is 8 octets, so a title of 67 letters gives 75.
        String atLimit = "A".repeat(67);
        List<CourseSession> sessions =
                List.of(session(1L, 1, "14:00", "15:15"));

        String unfolded = CourseCalendarExporter.export(
                course(null, atLimit), sessions);
        String folded = CourseCalendarExporter.export(
                course(null, atLimit + "A"), sessions);

        assertEquals(0, count(unfolded, "\r\n "));
        assertTrue(unfolded.contains("SUMMARY:" + atLimit + "\r\n"));
        // One fold in the SUMMARY line of each of the three events.
        assertEquals(3, count(folded, "\r\n "));
        assertTrue(folded.contains("SUMMARY:" + atLimit + "\r\n A\r\n"));
    }

    @Test
    @DisplayName("T3: a semicolon, a backslash and a line break are escaped")
    void escapesSemicolonBackslashAndLineBreak() {
        String calendar = CourseCalendarExporter.export(
                course(null, "A;B\\C\nD"),
                List.of(session(1L, 1, "14:00", "15:15")));

        assertTrue(calendar.contains("SUMMARY:A\\;B\\\\C\\nD\r\n"));
    }

    private static Course course(final String code, final String title) {
        Course course = new Course();
        course.setId(1L);
        course.setCode(code);
        course.setTitle(title);
        course.setTermStart(LocalDate.of(2026, 3, 2));
        course.setTermEnd(LocalDate.of(2026, 3, 16));
        return course;
    }

    private static CourseSession session(final Long id, final int weekday,
            final String start, final String end) {
        CourseSession session = new CourseSession();
        session.setId(id);
        session.setWeekday(weekday);
        session.setStartTime(LocalTime.parse(start));
        session.setEndTime(LocalTime.parse(end));
        return session;
    }

    private static int count(final String text, final String substring) {
        return (text.length() - text.replace(substring, "").length())
                / substring.length();
    }
}
