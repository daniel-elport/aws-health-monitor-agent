package com.codesmart.healthagent.telemetry.aws;

import com.codesmart.healthagent.telemetry.Change;
import com.codesmart.healthagent.telemetry.TimeWindow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import software.amazon.awssdk.services.cloudtrail.CloudTrailClient;
import software.amazon.awssdk.services.cloudtrail.model.Event;
import software.amazon.awssdk.services.cloudtrail.model.LookupAttribute;
import software.amazon.awssdk.services.cloudtrail.model.LookupAttributeKey;
import software.amazon.awssdk.services.cloudtrail.model.Resource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Who changed what, from the CloudTrail event history. It is on in every account and reaches back 90 days. */
final class Changes {

    /** Sources that can affect a running service. Everything else in CloudTrail would be noise here. */
    private static final Set<String> SOURCES = Set.of("ecs.amazonaws.com", "rds.amazonaws.com",
            "lambda.amazonaws.com", "elasticloadbalancing.amazonaws.com", "autoscaling.amazonaws.com",
            "application-autoscaling.amazonaws.com", "secretsmanager.amazonaws.com", "ec2.amazonaws.com");

    /** Written by AWS itself all day long, without anybody having changed anything. */
    private static final Set<String> ROUTINE = Set.of("CreateNetworkInterface", "DeleteNetworkInterface",
            "SubmitTaskStateChange", "SubmitContainerStateChange", "RegisterTargets", "DeregisterTargets");

    private static final int MAX_EVENTS = 500;
    private static final int MAX_CHANGES = 25;
    private static final int MAX_DETAIL = 300;

    private final CloudTrailClient cloudTrail;
    private final JsonMapper json = new JsonMapper();

    Changes(CloudTrailClient cloudTrail) {
        this.cloudTrail = cloudTrail;
    }

    List<Change> in(TimeWindow window) {
        LookupAttribute writesOnly = LookupAttribute.builder()
                .attributeKey(LookupAttributeKey.READ_ONLY).attributeValue("false").build();
        List<Event> events = cloudTrail.lookupEventsPaginator(r -> r.lookupAttributes(writesOnly)
                        .startTime(window.from()).endTime(window.to()))
                .events().stream().limit(MAX_EVENTS).toList();

        List<Change> changes = new ArrayList<>(events.stream()
                .filter(event -> SOURCES.contains(event.eventSource()) && !ROUTINE.contains(event.eventName()))
                .limit(MAX_CHANGES)
                .map(this::toChange)
                .toList());
        if (events.size() == MAX_EVENTS || changes.size() == MAX_CHANGES) {
            // Newest events come first, so what is missing is older than the oldest one seen.
            changes.add(new Change(window.from(), "health-agent", "Incomplete", "CloudTrail",
                    "there were too many events, older changes may be missing"));
        }
        changes.sort(Comparator.comparing(Change::at));
        return changes;
    }

    private Change toChange(Event event) {
        JsonNode record = json.readTree(event.cloudTrailEvent() == null ? "{}" : event.cloudTrailEvent());
        String target = event.resources().stream().map(Resource::resourceName).findFirst()
                .orElse(event.eventSource().replace(".amazonaws.com", ""));
        String error = record.path("errorCode").asString("");
        String parameters = record.path("requestParameters").toString();
        String detail = error.isEmpty() ? parameters : "failed with " + error;
        return new Change(event.eventTime(), event.username() == null ? "AWS" : event.username(), event.eventName(),
                target, detail.length() <= MAX_DETAIL ? detail : detail.substring(0, MAX_DETAIL) + "…");
    }
}
