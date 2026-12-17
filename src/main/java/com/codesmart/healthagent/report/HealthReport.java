package com.codesmart.healthagent.report;

import com.codesmart.healthagent.evidence.Evidence;
import java.util.List;

/** A report after {@link ReportVerifier} has been through it. */
public record HealthReport(
        Status status,
        String headline,
        String explanation,
        List<String> explanationEvidence,
        Confidence confidence,
        List<DraftReport.Finding> findings,
        List<RejectedClaim> rejected,
        List<String> nextSteps,
        List<Evidence> evidence) {

    /** Computed from the evidence, never asked of the model. */
    public enum Confidence { HIGH, MEDIUM, LOW }

    public record RejectedClaim(String claim, String reason) {
    }
}
