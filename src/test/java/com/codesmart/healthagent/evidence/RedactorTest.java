package com.codesmart.healthagent.evidence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RedactorTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            login failed for jane.doe@example.com    | login failed for [email]
            password=hunter2 rejected                | password=[secret] rejected
            using key AKIAIOSFODNN7EXAMPLE           | using key [aws-key]
            Authorization: Bearer abc.def-1          | Authorization: Bearer [token]
            token eyJhbGciOi.eyJzdWIiOi.c2lnbmF0     | token [jwt]
            payout to DE89 3704 0044 0532 0130 00    | payout to [iban]
            DB_POOL_MAX=2, 4 workers, took 30000 ms  | DB_POOL_MAX=2, 4 workers, took 30000 ms
            """)
    void removesSecretsAndKeepsTheRest(String line, String expected) {
        assertThat(new Redactor().redact(line)).isEqualTo(expected);
    }
}
