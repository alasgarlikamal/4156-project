/*
    AI usage: Course session service unit tests: Claude Code (Claude Opus 5.5)
    AI usage: Test partition documentation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.coursesession;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.perihelionApi.common.ConflictException;
import com.perihelionApi.common.NotFoundException;
import com.perihelionApi.course.Course;
import com.perihelionApi.course.CourseRepository;

/**
 * Unit tests for {@link CourseSessionService}; together they are its class
 * test. The repositories are Mockito mocks.
 *
 * <p>Equivalence partitions, by input. Each test names the ones it covers.
 * <ul>
 * <li>Course id, on create: C1 existing (valid); C2 unknown (invalid).</li>
 * <li>Sessions the course holds, on create: C3 none with the requested
 *     weekday and times (valid); C4 one with them (invalid).</li>
 * <li>Course id, on list: L1 existing (valid); L2 unknown (invalid).</li>
 * <li>Stored sessions, on list: L3 several (valid).</li>
 * <li>Course id, on update: U1 existing (valid); U2 unknown (invalid).</li>
 * <li>Session id, on update: U3 of the course (valid); U4 unknown; U5 of
 *     another course (both invalid).</li>
 * <li>Other sessions of the course, on update: U6 none with the requested
 *     weekday and times (valid); U7 one with them (invalid).</li>
 * <li>Course id, on delete: D1 existing (valid); D2 unknown (invalid).</li>
 * <li>Session id, on delete: D3 of the course (valid); D4 unknown; D5 of
 *     another course (both invalid).</li>
 * <li>Course id, on export: X1 existing (valid); X2 unknown (invalid).</li>
 * <li>Stored sessions, on export: X3 one or more (valid).</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CourseSessionService")
class CourseSessionServiceTest {

    private static final long COURSE_ID = 1L;
    private static final long OTHER_COURSE_ID = 2L;
    private static final long SESSION_ID = 10L;
    private static final LocalTime START = LocalTime.of(14, 0);
    private static final LocalTime END = LocalTime.of(15, 15);

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private CourseSessionRepository sessionRepository;

    @InjectMocks
    private CourseSessionService service;

    private Course course;

    @BeforeEach
    void setUp() {
        course = course(COURSE_ID);
    }

    @Nested
    @DisplayName("create")
    class Create {

        @Test
        @DisplayName("C1 C3: saves the session for the course and returns "
                + "it")
        void savesSessionForExistingCourse() {
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.of(course));
            when(sessionRepository.save(any(CourseSession.class)))
                    .thenAnswer(invocation -> {
                        CourseSession saved = invocation.getArgument(0);
                        saved.setId(SESSION_ID);
                        return saved;
                    });

            CourseSessionResponse response = service.create(COURSE_ID,
                    new CourseSessionRequest(1, START, END));

            assertEquals(new CourseSessionResponse(SESSION_ID, COURSE_ID, 1,
                    START, END), response);
            ArgumentCaptor<CourseSession> captor =
                    ArgumentCaptor.forClass(CourseSession.class);
            verify(sessionRepository).save(captor.capture());
            assertSame(course, captor.getValue().getCourse());
        }

        @Test
        @DisplayName("C2: unknown course is rejected and nothing is saved")
        void rejectsUnknownCourse() {
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.empty());

            NotFoundException exception = assertThrows(
                    NotFoundException.class, () -> service.create(COURSE_ID,
                            new CourseSessionRequest(1, START, END)));

            assertEquals("Course not found", exception.getMessage());
            verify(sessionRepository, never()).save(any());
        }

        @Test
        @DisplayName("C1 C4: a duplicate session is rejected and nothing is "
                + "saved")
        void rejectsIdenticalSessionInSameCourse() {
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.of(course));
            when(sessionRepository
                    .existsByCourseIdAndWeekdayAndStartTimeAndEndTime(
                            COURSE_ID, 1, START, END))
                    .thenReturn(true);

            ConflictException exception = assertThrows(
                    ConflictException.class, () -> service.create(COURSE_ID,
                            new CourseSessionRequest(1, START, END)));

            assertEquals(CourseSessionService.DUPLICATE_SESSION,
                    exception.getMessage());
            verify(sessionRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("list")
    class ListSessions {

        @Test
        @DisplayName("L1 L3: returns the sessions in the order the "
                + "repository gives them")
        void returnsSessionsInRepositoryOrder() {
            CourseSession monday = session(SESSION_ID, course, 1);
            CourseSession friday = session(SESSION_ID + 1, course, 5);
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.of(course));
            when(sessionRepository
                    .findByCourseIdOrderByWeekdayAscStartTimeAsc(COURSE_ID))
                    .thenReturn(List.of(monday, friday));

            List<CourseSessionResponse> sessions = service.list(COURSE_ID);

            assertEquals(List.of(SESSION_ID, SESSION_ID + 1),
                    sessions.stream().map(CourseSessionResponse::id)
                            .toList());
        }

        @Test
        @DisplayName("L2: unknown course is rejected")
        void rejectsUnknownCourse() {
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.empty());

            assertThrows(NotFoundException.class,
                    () -> service.list(COURSE_ID));
        }
    }

    @Nested
    @DisplayName("update")
    class Update {

        @Test
        @DisplayName("U1 U3 U6: replaces the weekday and times and keeps "
                + "the id")
        void replacesWeekdayAndTimes() {
            CourseSession existing = session(SESSION_ID, course, 1);
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.of(course));
            when(sessionRepository.findById(SESSION_ID))
                    .thenReturn(Optional.of(existing));
            when(sessionRepository.save(existing)).thenReturn(existing);
            LocalTime newStart = LocalTime.of(9, 0);
            LocalTime newEnd = LocalTime.of(10, 0);

            CourseSessionResponse response = service.update(COURSE_ID,
                    SESSION_ID, new CourseSessionRequest(3, newStart, newEnd));

            assertEquals(new CourseSessionResponse(SESSION_ID, COURSE_ID, 3,
                    newStart, newEnd), response);
        }

        @Test
        @DisplayName("U1 U3 U7: a move onto another session's slot is "
                + "rejected and nothing is saved")
        void rejectsMoveOntoAnotherSessionsSlot() {
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.of(course));
            when(sessionRepository.findById(SESSION_ID))
                    .thenReturn(Optional.of(session(SESSION_ID, course, 2)));
            when(sessionRepository
                    .existsByCourseIdAndWeekdayAndStartTimeAndEndTimeAndIdNot(
                            COURSE_ID, 1, START, END, SESSION_ID))
                    .thenReturn(true);

            assertThrows(ConflictException.class, () -> service.update(
                    COURSE_ID, SESSION_ID,
                    new CourseSessionRequest(1, START, END)));
            verify(sessionRepository, never()).save(any());
        }

        @Test
        @DisplayName("U1 U4: unknown session is rejected")
        void rejectsUnknownSession() {
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.of(course));
            when(sessionRepository.findById(SESSION_ID))
                    .thenReturn(Optional.empty());

            NotFoundException exception = assertThrows(
                    NotFoundException.class, () -> service.update(COURSE_ID,
                            SESSION_ID,
                            new CourseSessionRequest(1, START, END)));

            assertEquals("Course session not found", exception.getMessage());
        }

        @Test
        @DisplayName("U1 U5: session of another course is rejected and "
                + "nothing is saved")
        void rejectsSessionOfAnotherCourse() {
            CourseSession foreign =
                    session(SESSION_ID, course(OTHER_COURSE_ID), 1);
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.of(course));
            when(sessionRepository.findById(SESSION_ID))
                    .thenReturn(Optional.of(foreign));

            assertThrows(NotFoundException.class, () -> service.update(
                    COURSE_ID, SESSION_ID,
                    new CourseSessionRequest(1, START, END)));
            verify(sessionRepository, never()).save(any());
        }

        @Test
        @DisplayName("U2: unknown course is rejected and nothing is saved")
        void rejectsUnknownCourse() {
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.empty());

            NotFoundException exception = assertThrows(
                    NotFoundException.class, () -> service.update(COURSE_ID,
                            SESSION_ID,
                            new CourseSessionRequest(1, START, END)));

            assertEquals("Course not found", exception.getMessage());
            verify(sessionRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("delete")
    class Delete {

        @Test
        @DisplayName("D1 D3: deletes the session of the course")
        void deletesSessionOfCourse() {
            CourseSession existing = session(SESSION_ID, course, 1);
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.of(course));
            when(sessionRepository.findById(SESSION_ID))
                    .thenReturn(Optional.of(existing));

            service.delete(COURSE_ID, SESSION_ID);

            verify(sessionRepository).delete(existing);
        }

        @Test
        @DisplayName("D2: unknown course is rejected and nothing is "
                + "deleted")
        void rejectsUnknownCourse() {
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.empty());

            assertThrows(NotFoundException.class,
                    () -> service.delete(COURSE_ID, SESSION_ID));
            verify(sessionRepository, never()).delete(any());
        }

        @Test
        @DisplayName("D1 D4: unknown session is rejected and nothing is "
                + "deleted")
        void rejectsUnknownSession() {
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.of(course));
            when(sessionRepository.findById(SESSION_ID))
                    .thenReturn(Optional.empty());

            NotFoundException exception = assertThrows(
                    NotFoundException.class,
                    () -> service.delete(COURSE_ID, SESSION_ID));

            assertEquals("Course session not found", exception.getMessage());
            verify(sessionRepository, never()).delete(any());
        }

        @Test
        @DisplayName("D1 D5: session of another course is rejected and "
                + "nothing is deleted")
        void rejectsSessionOfAnotherCourse() {
            CourseSession foreign =
                    session(SESSION_ID, course(OTHER_COURSE_ID), 1);
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.of(course));
            when(sessionRepository.findById(SESSION_ID))
                    .thenReturn(Optional.of(foreign));

            assertThrows(NotFoundException.class,
                    () -> service.delete(COURSE_ID, SESSION_ID));
            verify(sessionRepository, never()).delete(any());
        }
    }

    @Nested
    @DisplayName("exportCalendar")
    class ExportCalendar {

        @Test
        @DisplayName("X1 X3: exports one event per meeting date of the "
                + "term")
        void exportsOneEventPerMeetingDate() {
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.of(course));
            when(sessionRepository
                    .findByCourseIdOrderByWeekdayAscStartTimeAsc(COURSE_ID))
                    .thenReturn(List.of(session(SESSION_ID, course, 1)));

            String calendar = service.exportCalendar(COURSE_ID);

            assertTrue(calendar.startsWith("BEGIN:VCALENDAR\r\n"));
            // The term 2026-03-02..2026-03-16 contains three Mondays.
            assertEquals(3, calendar.split("BEGIN:VEVENT", -1).length - 1);
        }

        @Test
        @DisplayName("X2: unknown course is rejected")
        void rejectsUnknownCourse() {
            when(courseRepository.findById(COURSE_ID))
                    .thenReturn(Optional.empty());

            assertThrows(NotFoundException.class,
                    () -> service.exportCalendar(COURSE_ID));
        }
    }

    private static Course course(final long id) {
        Course result = new Course();
        result.setId(id);
        result.setCode("COMS W4156");
        result.setTitle("Advanced Software Engineering");
        result.setTermStart(LocalDate.of(2026, 3, 2));
        result.setTermEnd(LocalDate.of(2026, 3, 16));
        return result;
    }

    private static CourseSession session(final long id, final Course owner,
            final int weekday) {
        CourseSession result = new CourseSession();
        result.setId(id);
        result.setCourse(owner);
        result.setWeekday(weekday);
        result.setStartTime(START);
        result.setEndTime(END);
        return result;
    }
}
