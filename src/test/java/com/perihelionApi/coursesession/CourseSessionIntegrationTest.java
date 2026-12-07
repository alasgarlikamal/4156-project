// Wrote file with github copilot used 7.5 credits
// AI usage: Test partition documentation: Fable 5.2, token count unavailable
package com.perihelionApi.coursesession;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.course.CourseRequest;
import com.perihelionApi.course.CourseService;

/**
 * Internal integration: {@link CourseSessionService} with the real
 * {@link CourseCalendarExporter}, {@link CourseSessionRepository} and
 * {@code CourseRepository}. The courses are created through
 * {@link CourseService}.
 *
 * <p>External integration: the SQLite database, through Spring Data JPA
 * and Hibernate.
 *
 * <p>Reuse: both tests repeat cases of {@link CourseSessionServiceTest}
 * with the real repositories in place of its mocks.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("Course sessions with the real service and SQLite")
class CourseSessionIntegrationTest {

    @Autowired
    private CourseSessionService sessionService;

    @Autowired
    private CourseService courseService;

    @Test
    @DisplayName("sessions are stored, listed, exported, updated and deleted")
    void persistsListsUpdatesDeletesAndExportsCourseSessions() {
        Long courseId = courseService.create(new CourseRequest("COMS W4156",
                "Software Engineering", LocalDate.of(2026, 11, 2),
                LocalDate.of(2026, 11, 9))).id();

        CourseSessionResponse later = sessionService.create(courseId,
                new CourseSessionRequest(3, LocalTime.of(16, 0),
                        LocalTime.of(17, 0)));
        CourseSessionResponse earlier = sessionService.create(courseId,
                new CourseSessionRequest(1, LocalTime.of(14, 0),
                        LocalTime.of(15, 15)));

        assertEquals(List.of(earlier, later), sessionService.list(courseId));

        String calendar = sessionService.exportCalendar(courseId);
        assertEquals(3, count(calendar, "BEGIN:VEVENT"));
        assertTrue(calendar.contains("DTSTART:20261102T190000Z"));
        assertTrue(calendar.contains("DTSTART:20261104T210000Z"));
        assertTrue(calendar.contains("DTEND:20261109T201500Z"));

        CourseSessionResponse updated = sessionService.update(courseId,
                later.id(), new CourseSessionRequest(5, LocalTime.of(9, 0),
                        LocalTime.of(10, 0)));
        assertEquals(5, updated.weekday());

        sessionService.delete(courseId, earlier.id());
        assertEquals(List.of(updated), sessionService.list(courseId));
        assertThrows(NotFoundException.class,
                () -> sessionService.delete(courseId, earlier.id()));
    }

    @Test
    @DisplayName("updating a session of another course is rejected")
    void rejectsUpdatingSessionOwnedByAnotherCourse() {
        Long ownerCourseId = courseService.create(new CourseRequest(
                "COMS W4156", "Software Engineering",
                LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 9))).id();
        Long otherCourseId = courseService.create(new CourseRequest(
                "COMS W4111", "Database Systems",
                LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 9))).id();
        CourseSessionResponse session = sessionService.create(ownerCourseId,
                new CourseSessionRequest(1, LocalTime.of(14, 0),
                        LocalTime.of(15, 0)));

        assertThrows(NotFoundException.class,
                () -> sessionService.update(otherCourseId, session.id(),
                        new CourseSessionRequest(2, LocalTime.of(14, 0),
                                LocalTime.of(15, 0))));
    }

    private static int count(final String text, final String substring) {
        return (text.length() - text.replace(substring, "").length())
                / substring.length();
    }
}
