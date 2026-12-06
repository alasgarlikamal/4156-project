/*
    AI usage: Work plan generation: Fable 5.2, token count unavailable
 */
package com.perihelionApi.workplan;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

/**
 * REST endpoint that generates a work plan for an enrollment.
 */
@RestController
public class WorkPlanGenerationController {

    /** Business logic for generating work plans. */
    private final WorkPlanGenerationService generationService;

    /**
     * Creates the controller.
     *
     * @param generationService the work plan generation service
     */
    public WorkPlanGenerationController(
            final WorkPlanGenerationService generationService) {
        this.generationService = generationService;
    }

    /**
     * Generates and stores a work plan for an enrollment.
     *
     * @param enrollmentId the enrollment to plan for
     * @param request      the range and daily hours
     * @return a 201 response with the plan, its tasks, and any coursework
     *         effort that did not fit
     */
    @PostMapping("/api/enrollments/{enrollmentId}/work-plan")
    public ResponseEntity<GeneratedWorkPlanResponse> generate(
            @PathVariable final Long enrollmentId,
            @Valid @RequestBody final WorkPlanGenerationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(generationService.generate(enrollmentId, request));
    }

}
