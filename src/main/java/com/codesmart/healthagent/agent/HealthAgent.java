package com.codesmart.healthagent.agent;

import com.codesmart.healthagent.evidence.Evidence;
import com.codesmart.healthagent.evidence.EvidenceLedger;
import com.codesmart.healthagent.report.DraftReport;
import com.codesmart.healthagent.report.HealthReport;
import com.codesmart.healthagent.report.ReportVerifier;
import com.codesmart.healthagent.telemetry.Metric;
import com.codesmart.healthagent.telemetry.MetricSeries;
import com.codesmart.healthagent.telemetry.Telemetry;
import com.codesmart.healthagent.telemetry.TimeWindow;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springaicommunity.agentcore.annotation.AgentCoreInvocation;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/**
 * Three steps: the model collects evidence with tools, writes a report from it, and the report is checked.
 *
 * <p>Investigating and writing are separate calls. A model that is asked for tools and for a fixed output format at
 * the same time tends to skip the tools, smaller ones in particular.
 */
@Service
public class HealthAgent {

    static final int MAX_TOOL_CALLS = 14;

    private static final Logger log = LoggerFactory.getLogger(HealthAgent.class);

    private final ChatClient chatClient;
    private final Resource investigatePrompt;
    private final Resource reportPrompt;
    private final Telemetry telemetry;
    private final ReportVerifier verifier;
    private final Clock clock;

    HealthAgent(ChatClient.Builder chatClient, @Value("classpath:prompts/investigate.md") Resource investigatePrompt,
                @Value("classpath:prompts/report.md") Resource reportPrompt,
                Telemetry telemetry, ReportVerifier verifier, Clock clock) {
        this.chatClient = chatClient.build();
        this.investigatePrompt = investigatePrompt;
        this.reportPrompt = reportPrompt;
        this.telemetry = telemetry;
        this.verifier = verifier;
        this.clock = clock;
    }

    /** AgentCore Runtime calls this through {@code POST /invocations}. */
    @AgentCoreInvocation
    public Answer ask(Question question) {
        question.check();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MINUTES);
        TimeWindow window = new TimeWindow(now.minus(Duration.ofHours(question.hours())), now);
        EvidenceLedger ledger = new EvidenceLedger();
        ToolBudget budget = new ToolBudget(MAX_TOOL_CALLS);

        HealthReport report = answer(question, window, ledger, budget);
        log.info("Answered with status {} and confidence {}: {} tool calls, {} observations, {} claims rejected",
                report.status(), report.confidence(), budget.used(), report.evidence().size(),
                report.rejected().size());

        List<MetricSeries> latency = telemetry.services().stream()
                .map(service -> telemetry.metric(service, Metric.LATENCY_P99_MS, window))
                .filter(series -> !series.isEmpty()).toList();
        return new Answer(question.question(), window, report, latency);
    }

    private HealthReport answer(Question question, TimeWindow window, EvidenceLedger ledger, ToolBudget budget) {
        try {
            String notes = investigate(question, new InvestigationTools(telemetry, window, ledger, budget), window);
            DraftReport draft = write(question, notes, ledger, window);
            return draft == null ? verifier.withoutAnswer(ledger) : verifier.verify(draft, ledger, telemetry.services());
        } catch (RuntimeException e) {
            // No model access, a timeout, an answer that is not JSON: the collected evidence is still useful.
            log.error("The model call failed", e);
            return verifier.withoutAnswer(ledger);
        }
    }

    private String investigate(Question question, InvestigationTools tools, TimeWindow window) {
        return chatClient.prompt()
                .system(system -> system.text(investigatePrompt)
                        .param("services", String.join(", ", telemetry.services()))
                        .param("from", window.from())
                        .param("to", window.to())
                        .param("budget", MAX_TOOL_CALLS))
                .user(user -> user.text("{question}").param("question", question.question()))
                .tools(tools)
                .call()
                .content();
    }

    private DraftReport write(Question question, String notes, EvidenceLedger ledger, TimeWindow window) {
        return chatClient.prompt()
                .system(system -> system.text(reportPrompt)
                        .param("services", String.join(", ", telemetry.services()))
                        .param("from", window.from())
                        .param("to", window.to()))
                .user(user -> user.text("""
                                Question: {question}

                                Evidence:
                                {evidence}

                                Notes:
                                {notes}
                                """)
                        .param("question", question.question())
                        .param("evidence", ledger.all().stream().map(Evidence::toLine)
                                .collect(Collectors.joining("\n")))
                        .param("notes", notes == null ? "" : notes))
                .call()
                // Sends the answer back to the model if it does not fit the schema.
                .entity(DraftReport.class, spec -> spec.validateSchema());
    }
}
