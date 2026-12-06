// Wrote file with github copilot used 6 credits
// AI usage: duplicate-session 409 checks: Claude Code (Claude Opus 5.5)
package com.perihelionApi.coursesession;

import java.time.LocalTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence operations for course meeting times.
 */
public interface CourseSessionRepository
        extends JpaRepository<CourseSession, Long> {

    /**
     * Finds a course's meeting times in weekday and start-time order.
     *
     * @param courseId the course identifier
     * @return the ordered meeting times
     */
    List<CourseSession> findByCourseIdOrderByWeekdayAscStartTimeAsc(
            Long courseId);

    /**
     * Reports whether any meeting time belongs to the given course.
     *
     * @param courseId the course identifier
     * @return true if the course has at least one session
     */
    boolean existsByCourseId(Long courseId);

    /**
     * Reports whether the course already has a session with exactly these
     * weekday and times.
     *
     * @param courseId  the course identifier
     * @param weekday   ISO weekday number
     * @param startTime the start time
     * @param endTime   the end time
     * @return true if an identical session exists
     */
    boolean existsByCourseIdAndWeekdayAndStartTimeAndEndTime(Long courseId,
            Integer weekday, LocalTime startTime, LocalTime endTime);

    /**
     * Reports whether another session of the course already has exactly
     * these weekday and times.
     *
     * @param courseId  the course identifier
     * @param weekday   ISO weekday number
     * @param startTime the start time
     * @param endTime   the end time
     * @param id        the session to ignore
     * @return true if a different identical session exists
     */
    boolean existsByCourseIdAndWeekdayAndStartTimeAndEndTimeAndIdNot(
            Long courseId, Integer weekday, LocalTime startTime,
            LocalTime endTime, Long id);
}
