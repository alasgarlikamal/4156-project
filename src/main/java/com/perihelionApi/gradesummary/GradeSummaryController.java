/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
/* AI usage: Static analysis fixes: Fable 5.2, token count unavailable */
package com.perihelionApi.gradesummary;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Exposes grade summaries for enrollments and courses. */
@RestController
public class GradeSummaryController {

    /** Strict ISO date pattern of the from and to parameters. */
    private static final String DATE_PATTERN = "uuuu-MM-dd";

    /** Grade summary calculations. */
    private final GradeSummaryService gradeSummaryService;

    /**
     * Creates the grade summary controller.
     *
     * @param gradeSummaryService the summary service
     */
    public GradeSummaryController(
            final GradeSummaryService gradeSummaryService) {
        this.gradeSummaryService = gradeSummaryService;
    }

    /**
     * Summarizes an enrollment's recorded grades.
     *
     * @param enrollmentId the enrollment identifier
     * @param from the start date
     * @param to the end date
     * @return the enrollment summary
     */
    @GetMapping("/api/enrollments/{enrollmentId}/grade-summary")
    public GradeSummaryResponse enrollmentSummary(
            @PathVariable final Long enrollmentId,
            @RequestParam @DateTimeFormat(pattern = DATE_PATTERN)
            final LocalDate from,
            @RequestParam @DateTimeFormat(pattern = DATE_PATTERN)
            final LocalDate to) {
        return gradeSummaryService.summarizeEnrollment(enrollmentId, from, to);
    }

    /**
     * Summarizes a course's recorded grades.
     *
     * @param courseId the course identifier
     * @param from the start date
     * @param to the end date
     * @return the course summary
     */
    @GetMapping("/api/courses/{courseId}/grade-summary")
    public CourseGradeSummaryResponse courseSummary(
            @PathVariable final Long courseId,
            @RequestParam @DateTimeFormat(pattern = DATE_PATTERN)
            final LocalDate from,
            @RequestParam @DateTimeFormat(pattern = DATE_PATTERN)
            final LocalDate to) {
        return gradeSummaryService.summarizeCourse(courseId, from, to);
    }
}
