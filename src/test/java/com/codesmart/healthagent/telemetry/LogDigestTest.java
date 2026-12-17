package com.codesmart.healthagent.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class LogDigestTest {

    private static final Instant START = Instant.parse("2026-12-01T03:00:00Z");

    @Test
    void countsMessagesThatDifferOnlyInNumbersAndIds() {
        List<LogLine> digest = LogDigest.of(List.of(
                line(2, "Order 18 failed, trace 0d3a7fce-7f19-4f78-a59a-d0f27f8118ed"),
                line(0, "Order 17 failed, trace 43839a4c-2cf2-4f47-846b-68ad00955f4b"),
                line(1, "Disk almost full")), 10);

        assertThat(digest).containsExactly(
                new LogLine(START, "Order 17 failed, trace 43839a4c-2cf2-4f47-846b-68ad00955f4b", 2),
                new LogLine(START.plusSeconds(1), "Disk almost full", 1));
    }

    @Test
    void aFloodOfOneMessageDoesNotPushOutTheOthers() {
        List<LogLine> flood = new java.util.ArrayList<>();
        for (int i = 0; i < 500; i++) {
            flood.add(line(i, "timeout after " + i));
        }
        flood.add(line(600, "the actual cause"));

        assertThat(LogDigest.of(flood, 2)).extracting(LogLine::message)
                .containsExactly("timeout after 0", "the actual cause");
    }

    private static LogLine line(int second, String message) {
        return new LogLine(START.plusSeconds(second), message);
    }
}
