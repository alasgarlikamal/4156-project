/* AI usage: OpenAI Codex (GPT-6), token count unavailable. */
package com.perihelionApi.progress;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Exposes the enrollment progress report. */
@RestController
public class ProgressController {

    /** Progress calculation service. */
    private final ProgressService progressService;

    /**
     * Creates the progress controller.
     *
     * @param progressService the progress calculation service
     */
    public ProgressController(final ProgressService progressService) {
        this.progressService = progressService;
    }

    /**
     * Reports progress in an inclusive UTC coursework deadline range.
     *
     * @param enrollmentId the learner's enrollment
     * @param from the first included date
     * @param to the last included date
     * @return the progress report
     */
    @GetMapping("/api/enrollments/{enrollmentId}/progress")
    public ProgressResponse progress(@PathVariable final Long enrollmentId,
            @RequestParam @DateTimeFormat(pattern = "uuuu-MM-dd")
            final LocalDate from,
            @RequestParam @DateTimeFormat(pattern = "uuuu-MM-dd")
            final LocalDate to) {
        return progressService.analyze(enrollmentId, from, to);
    }
}
