package com.codesmart.healthagent.evidence;

import com.codesmart.healthagent.telemetry.Alarm;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Append-only record of one investigation: what the tools returned and what was looked at.
 * Ids are handed out here and never by the model, so a citation is either real or it is not in the ledger.
 */
public final class EvidenceLedger {

    private final Map<String, Evidence> entries = new LinkedHashMap<>();
    private final Set<String> measuredServices = new LinkedHashSet<>();
    private final Set<String> alarmsRaised = new LinkedHashSet<>();
    private boolean alarmsChecked;

    public synchronized Evidence record(Evidence.Kind kind, Instant at, String summary) {
        for (Evidence known : entries.values()) {
            if (known.kind() == kind && known.at().equals(at) && known.summary().equals(summary)) {
                return known;
            }
        }
        Evidence evidence = new Evidence("E" + (entries.size() + 1), kind, at, summary);
        entries.put(evidence.id(), evidence);
        return evidence;
    }

    public synchronized void alarmsChecked(Collection<Alarm> found) {
        alarmsChecked = true;
        found.stream().filter(alarm -> alarm.state() == Alarm.State.ALARM).map(Alarm::name).forEach(alarmsRaised::add);
    }

    public synchronized void measured(String service) {
        measuredServices.add(service);
    }

    public synchronized boolean alarmsWereChecked() {
        return alarmsChecked;
    }

    public synchronized List<String> alarmsRaised() {
        return List.copyOf(alarmsRaised);
    }

    public synchronized List<String> notMeasured(Collection<String> services) {
        return services.stream().filter(service -> !measuredServices.contains(service)).toList();
    }

    public synchronized Optional<Evidence> find(String id) {
        return Optional.ofNullable(entries.get(id));
    }

    public synchronized List<Evidence> all() {
        return List.copyOf(entries.values());
    }
}
