package com.codesmart.healthagent.evidence;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Removes secrets and personal data from log lines before they leave the process. Runs ahead of the model. */
public final class Redactor {

    private static final Map<Pattern, String> RULES = new LinkedHashMap<>();

    static {
        RULES.put(Pattern.compile("\\b(?:AKIA|ASIA)[A-Z0-9]{16}\\b"), "[aws-key]");
        RULES.put(Pattern.compile("\\beyJ[\\w-]+\\.[\\w-]+\\.[\\w-]*"), "[jwt]");
        RULES.put(Pattern.compile("(?i)\\bbearer\\s+[\\w.~+/-]+=*"), "Bearer [token]");
        RULES.put(Pattern.compile("(?i)\\b(password|passwd|secret|token|api[_-]?key)(\\s*[=:]\\s*)[^\\s,;]+"), "$1$2[secret]");
        RULES.put(Pattern.compile("\\b[A-Z]{2}\\d{2}(?: ?[A-Z0-9]{4}){3,7}(?: ?[A-Z0-9]{1,3})?\\b"), "[iban]");
        RULES.put(Pattern.compile("\\b[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+\\b"), "[email]");
    }

    public String redact(String text) {
        String result = text;
        for (Map.Entry<Pattern, String> rule : RULES.entrySet()) {
            result = rule.getKey().matcher(result).replaceAll(rule.getValue());
        }
        return result;
    }
}
