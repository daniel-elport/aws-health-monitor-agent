package com.codesmart.healthagent.report;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/** What the model hands in. Nothing in here is trusted yet. */
public record DraftReport(
        @JsonPropertyDescription("HEALTHY, INCIDENT, or UNCLEAR if the evidence does not settle it")
        Status status,
        @JsonPropertyDescription("The answer in at most eight words")
        String headline,
        @JsonPropertyDescription("For an incident its root cause, otherwise why the services are fine. Two sentences.")
        String explanation,
        @JsonPropertyDescription("Ids of the evidence for the explanation, for example E3")
        List<String> evidence,
        @JsonPropertyDescription("Further observations that help to understand the answer")
        List<Finding> findings,
        @JsonPropertyDescription("What a person should do now, most urgent first. Empty if nothing is needed.")
        List<String> nextSteps) {

    public record Finding(String claim, @JsonPropertyDescription("Ids of the evidence") List<String> evidence) {

        public Finding {
            evidence = evidence == null ? List.of() : List.copyOf(evidence);
        }
    }

    public DraftReport {
        status = status == null ? Status.UNCLEAR : status;
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
        findings = findings == null ? List.of() : List.copyOf(findings);
        nextSteps = nextSteps == null ? List.of() : List.copyOf(nextSteps);
    }
}
