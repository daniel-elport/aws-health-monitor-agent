package com.codesmart.healthagent.report;

import com.codesmart.healthagent.evidence.Evidence;
import java.util.List;

/** A report after {@link ReportVerifier} has been through it. */
public record HealthReport(
        Status status,
        String headline,
        String explanation,
        List<String> explanationEvidence,
        Support support,
        List<DraftReport.Finding> findings,
        List<RejectedClaim> rejected,
        List<String> nextSteps,
        List<Evidence> evidence) {

    /**
     * How well the answer is backed by evidence, computed and never asked of the model. This is deliberately not
     * called confidence: a model can misread good evidence.
     */
    public enum Support { STRONG, PARTIAL, WEAK }

    public record RejectedClaim(String claim, String reason) {
    }
}
