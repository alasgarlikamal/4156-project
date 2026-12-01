/*
    AI usage: Submission coursework link: Grok 4.7, ~238K tokens
 */
package com.perihelionApi.submission;

import java.time.Instant;

/**
 * Submission representation returned to clients.
 *
 * @param id           the submission id
 * @param enrollmentId the id of the submitting enrollment
 * @param courseworkId the id of the submitted coursework
 * @param submittedAt  when the work was submitted
 * @param grade        recorded percentage, or null if ungraded
 */
public record SubmissionResponse(Long id, Long enrollmentId,
        Long courseworkId, Instant submittedAt, Double grade) {

    /**
     * Creates an ungraded submission response.
     *
     * @param id the submission id
     * @param enrollmentId the enrollment id
     * @param courseworkId the coursework id
     * @param submittedAt the submission time
     */
    public SubmissionResponse(final Long id, final Long enrollmentId,
            final Long courseworkId, final Instant submittedAt) {
        this(id, enrollmentId, courseworkId, submittedAt, null);
    }

    /**
     * Builds a response from an entity.
     *
     * @param submission the entity
     * @return the response
     */
    public static SubmissionResponse from(final Submission submission) {
        return new SubmissionResponse(submission.getId(),
                submission.getEnrollment().getId(),
                submission.getCoursework().getId(),
                submission.getSubmittedAt(), submission.getGrade());
    }

}
