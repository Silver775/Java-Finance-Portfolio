package com.finportfolio.risklens.domain;

/**
 * Prior activity of a customer before the evaluation being created.
 *
 * @param totalPriorEvaluations all-time evaluations for the customer
 * @param velocityWindowEvaluations prior evaluations inside the velocity window
 * @param priorDeclineWindowDeclines prior DECLINE evaluations inside the prior-decline window
 */
public record CustomerHistory(
        long totalPriorEvaluations,
        long velocityWindowEvaluations,
        long priorDeclineWindowDeclines) {
}
