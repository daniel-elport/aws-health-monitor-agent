package com.codesmart.healthagent.agent;

import java.util.concurrent.atomic.AtomicInteger;

/** Stops an agent that keeps digging. Each tool call spends one unit. */
public final class ToolBudget {

    private final int limit;
    private final AtomicInteger used = new AtomicInteger();

    public ToolBudget(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("Budget must allow at least one call");
        }
        this.limit = limit;
    }

    public boolean trySpend() {
        return used.getAndUpdate(n -> Math.min(n + 1, limit)) < limit;
    }

    public int used() {
        return used.get();
    }
}
