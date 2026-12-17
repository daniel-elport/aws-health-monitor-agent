package com.codesmart.healthagent.agent;

import com.codesmart.healthagent.evidence.Evidence;
import com.codesmart.healthagent.evidence.Evidence.Kind;
import com.codesmart.healthagent.evidence.EvidenceLedger;
import com.codesmart.healthagent.evidence.Redactor;
import com.codesmart.healthagent.telemetry.Alarm;
import com.codesmart.healthagent.telemetry.Change;
import com.codesmart.healthagent.telemetry.LogLine;
import com.codesmart.healthagent.telemetry.Metric;
import com.codesmart.healthagent.telemetry.MetricSeries;
import com.codesmart.healthagent.telemetry.MetricSeries.Point;
import com.codesmart.healthagent.telemetry.Telemetry;
import com.codesmart.healthagent.telemetry.TimeWindow;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Everything the model can do. All of it reads, nothing writes.
 * There is one instance per investigation, so ledger and budget are never shared between questions.
 */
public final class InvestigationTools {

    static final int MAX_LOG_LINES = 15;
    static final String BUDGET_SPENT = "Tool budget spent. Write the report with the evidence you have.";

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneOffset.UTC);

    private static final Logger log = LoggerFactory.getLogger(InvestigationTools.class);

    private final Telemetry telemetry;
    private final TimeWindow window;
    private final EvidenceLedger ledger;
    private final ToolBudget budget;
    private final Redactor redactor = new Redactor();

    public InvestigationTools(Telemetry telemetry, TimeWindow window, EvidenceLedger ledger, ToolBudget budget) {
        this.telemetry = telemetry;
        this.window = window;
        this.ledger = ledger;
        this.budget = budget;
    }

    @Tool(name = "list_alarms", description = "Alarms of all services that changed state or were active. Start here.")
    public String listAlarms() {
        return spend(() -> {
            List<Alarm> alarms = telemetry.alarms(window);
            ledger.alarmsChecked(alarms);
            return alarms.isEmpty() ? List.of(nothing("No alarm was active")) : alarms.stream()
                    .map(a -> note(Kind.ALARM, a.at(), "%s is %s: %s".formatted(a.name(), a.state(), a.reason())))
                    .toList();
        });
    }

    @Tool(name = "list_changes", description = "Deployments and configuration changes. Most incidents start with one.")
    public String listChanges() {
        return spend(() -> {
            List<Change> changes = telemetry.changes(window);
            return changes.isEmpty() ? List.of(nothing("Nobody changed anything")) : changes.stream()
                    .map(c -> note(Kind.CHANGE, c.at(), "%s: %s on %s (%s)"
                            .formatted(c.actor(), c.action(), c.target(), c.detail())))
                    .toList();
        });
    }

    @Tool(name = "read_metric", description = "Normal value and extremes of one metric of one service.")
    public String readMetric(@ToolParam(description = "Name of the service") String service, Metric metric) {
        return known(service, () -> {
            MetricSeries series = telemetry.metric(service, metric, window);
            ledger.measured(service);
            return List.of(series.isEmpty() ? nothing("No data for %s of %s".formatted(metric, service))
                    : note(Kind.METRIC, notable(series).at(), describe(series)));
        });
    }

    @Tool(name = "search_logs", description = "Log messages of one service. Repeated messages are counted, not listed.")
    public String searchLogs(
            @ToolParam(description = "Name of the service") String service,
            @ToolParam(description = "Text the message contains. Leave empty for errors and warnings.", required = false)
            String contains) {
        String filter = contains == null ? "" : contains.strip();
        return known(service, () -> {
            List<LogLine> lines = telemetry.logs(service, filter, window, MAX_LOG_LINES);
            return lines.isEmpty() ? List.of(nothing(filter.isEmpty() ? "No errors or warnings in the logs of " + service
                    : "No log message of %s contains '%s'".formatted(service, filter))) : lines.stream()
                    .map(l -> note(Kind.LOG, l.at(), service + ": " + l.message()
                            + (l.times() > 1 ? " (%d times)".formatted(l.times()) : "")))
                    .toList();
        });
    }

    private static String describe(MetricSeries series) {
        Point high = series.highest();
        Point low = series.lowest();
        return String.format(Locale.ROOT, "%s %s: median %s, highest %s at %s, lowest %s at %s",
                series.service(), series.metric(), number(series.median()),
                number(high.value()), CLOCK.format(high.at()), number(low.value()), CLOCK.format(low.at()));
    }

    /** The point furthest away from normal, so that the evidence sits at the right place on the timeline. */
    private static Point notable(MetricSeries series) {
        double median = series.median();
        return series.highest().value() - median >= median - series.lowest().value() ? series.highest() : series.lowest();
    }

    private static String number(double value) {
        return value >= 10 || value == Math.rint(value) ? String.valueOf(Math.round(value))
                : String.format(Locale.ROOT, "%.1f", value);
    }

    private String known(String service, Supplier<List<Evidence>> call) {
        return telemetry.services().contains(service) ? spend(call)
                : "Unknown service '%s'. Known: %s".formatted(service, String.join(", ", telemetry.services()));
    }

    private String spend(Supplier<List<Evidence>> call) {
        if (!budget.trySpend()) {
            return BUDGET_SPENT;
        }
        try {
            return call.get().stream().map(Evidence::toLine).collect(Collectors.joining("\n"));
        } catch (RuntimeException e) {
            // Nothing goes into the ledger, so a failed lookup can never prove that all is well.
            log.warn("A lookup failed", e);
            return "This lookup failed. That does not mean that there is nothing to find. Say so in the notes.";
        }
    }

    private Evidence note(Kind kind, Instant at, String summary) {
        return ledger.record(kind, at, redactor.redact(summary));
    }

    /** Not finding anything is an observation too, and the only way to prove that all is well. */
    private Evidence nothing(String summary) {
        return note(Kind.NOTHING_FOUND, window.to(), "%s between %s and %s UTC"
                .formatted(summary, CLOCK.format(window.from()), CLOCK.format(window.to())));
    }
}
