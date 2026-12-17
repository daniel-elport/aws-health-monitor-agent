package com.codesmart.healthagent.agent;

/** @param hours how far to look back, 1 to 24, default 8 */
public record Question(String question, Integer hours) {

    static final int MAX_LENGTH = 500;

    public Question {
        hours = hours == null ? 8 : hours;
    }

    /** Called by the agent and not by the constructor, because only then AgentCore turns it into status 400. */
    void check() {
        if (question == null || question.isBlank() || question.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Ask a question of at most " + MAX_LENGTH + " characters");
        }
        if (hours < 1 || hours > 24) {
            throw new IllegalArgumentException("Look back between 1 and 24 hours");
        }
    }
}
