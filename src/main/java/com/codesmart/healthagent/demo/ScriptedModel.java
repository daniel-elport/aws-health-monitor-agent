package com.codesmart.healthagent.demo;

import com.codesmart.healthagent.report.DraftReport;
import com.codesmart.healthagent.report.DraftReport.Finding;
import com.codesmart.healthagent.report.Status;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.util.CollectionUtils;
import tools.jackson.databind.json.JsonMapper;

/**
 * Not a language model. It follows a fixed script, so that the demo runs without an account and the tests give the
 * same result every time. Everything around it is the real thing: tool calls, evidence and the check of the report.
 *
 * <p>Like a real model on a bad day, it also claims something it has no evidence for.
 */
final class ScriptedModel implements ChatModel {

    private final JsonMapper json = new JsonMapper();

    @Override
    public ChatResponse call(Prompt prompt) {
        boolean investigating = prompt.getOptions() instanceof ToolCallingChatOptions options
                && !CollectionUtils.isEmpty(options.getToolCallbacks());
        return investigating ? investigate(prompt) : write(prompt.getUserMessage().getText());
    }

    private ChatResponse investigate(Prompt prompt) {
        List<String> results = prompt.getInstructions().stream()
                .filter(ToolResponseMessage.class::isInstance).map(ToolResponseMessage.class::cast)
                .flatMap(message -> message.getResponses().stream())
                .map(ToolResponseMessage.ToolResponse::responseData).toList();
        boolean incident = results.stream().anyMatch(result -> result.contains("is ALARM"));

        return switch (results.size()) {
            case 0 -> calls(call("list_alarms", "{}"), call("list_changes", "{}"));
            case 2 -> calls(metric("checkout", "LATENCY_P99_MS"), metric("inventory", "LATENCY_P99_MS"),
                    metric("checkout", "DB_CONNECTIONS"));
            case 5 -> incident ? calls(logs("checkout", ""), logs("checkout", "reconciliation"))
                    : calls(logs("checkout", ""), logs("inventory", ""));
            default -> respond(new AssistantMessage("Done."));
        };
    }

    private ChatResponse write(String evidence) {
        DraftReport report = evidence.contains("is ALARM") ? incident(evidence) : healthy(evidence);
        return respond(new AssistantMessage(json.writeValueAsString(report)));
    }

    /** Tells Spring AI that this model can call tools. */
    @Override
    public ChatOptions getOptions() {
        return ToolCallingChatOptions.builder().build();
    }

    private static DraftReport incident(String evidence) {
        return new DraftReport(Status.INCIDENT, "Checkout ran out of database connections",
                "A deployment at 00:52 cut the connection pool from 20 to 2. At 03:10 the nightly reconciliation "
                        + "started 4 workers, and requests had to wait for a connection until it ended.",
                List.of(id(evidence, "DB_POOL_MAX changed"), id(evidence, "DB_CONNECTIONS"), id(evidence, "timed out")),
                List.of(
                        new Finding("Latency went from 180 ms to 5 seconds while the job was running.",
                                List.of(id(evidence, "checkout LATENCY"), id(evidence, "reconciliation started"))),
                        new Finding("It recovered without help two minutes after the job finished.",
                                List.of(id(evidence, "reconciliation finished"), id(evidence, "is OK"))),
                        new Finding("The inventory deployment at 02:05 put extra load on the database.",
                                List.of("E42"))),
                List.of("Set DB_POOL_MAX back to 20 and deploy checkout before the next run at 03:10.",
                        "Give the reconciliation job a connection pool of its own.",
                        "Add an alarm for database connections. Latency only shows the problem once users feel it."));
    }

    private static DraftReport healthy(String evidence) {
        return new DraftReport(Status.HEALTHY, "All services are healthy",
                "No alarm was active, and both services answered at their normal speed.",
                List.of(id(evidence, "No alarm was active"), id(evidence, "checkout LATENCY"),
                        id(evidence, "inventory LATENCY")),
                List.of(
                        new Finding("The logs contain no errors or warnings.",
                                List.of(id(evidence, "warnings in the logs of checkout"),
                                        id(evidence, "warnings in the logs of inventory"))),
                        new Finding("Checkout runs with only 2 database connections, which is little room.",
                                List.of(id(evidence, "DB_CONNECTIONS")))),
                List.of("Check whether 2 database connections for checkout are intended."));
    }

    /** Finds the id of the first line that contains the text. */
    private static String id(String evidence, String text) {
        return evidence.lines().filter(line -> line.startsWith("[E") && line.contains(text)).findFirst()
                .map(line -> line.substring(1, line.indexOf(']'))).orElse("E0");
    }

    private ToolCall metric(String service, String metric) {
        return call("read_metric", "{\"service\": \"%s\", \"metric\": \"%s\"}".formatted(service, metric));
    }

    private ToolCall logs(String service, String contains) {
        return call("search_logs", "{\"service\": \"%s\", \"contains\": \"%s\"}".formatted(service, contains));
    }

    private static ToolCall call(String name, String arguments) {
        return new ToolCall(UUID.randomUUID().toString(), "function", name, arguments);
    }

    private static ChatResponse calls(ToolCall... calls) {
        return respond(AssistantMessage.builder().content("").toolCalls(new ArrayList<>(List.of(calls))).build());
    }

    private static ChatResponse respond(AssistantMessage message) {
        return new ChatResponse(List.of(new Generation(message)));
    }
}
