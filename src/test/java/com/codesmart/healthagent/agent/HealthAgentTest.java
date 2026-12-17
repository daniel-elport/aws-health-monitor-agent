package com.codesmart.healthagent.agent;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The whole way from the HTTP contract of AgentCore to the checked report. Only the model is scripted. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class HealthAgentTest {

    @Autowired
    MockMvcTester mvc;

    @Test
    void findsTheCauseOfTheIncident() {
        MvcTestResult result = ask("""
                {"question": "Why was checkout slow last night?"}""");

        assertThat(result).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.report.status").isEqualTo("INCIDENT");
            assertThat(json).extractingPath("$.report.explanationEvidence").asArray().hasSize(3)
                    .doesNotContain("E0");
            assertThat(json).extractingPath("$.report.findings").asArray().hasSize(2);
            assertThat(json).extractingPath("$.report.rejected[0].reason").asString().contains("E42");
        });
    }

    @Test
    void confirmsThatTheMorningIsQuiet() {
        assertThat(ask("""
                {"question": "Are all services healthy?", "hours": 2}""")).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.report.status").isEqualTo("HEALTHY");
            assertThat(json).extractingPath("$.report.confidence").isEqualTo("HIGH");
            assertThat(json).extractingPath("$.report.rejected").asArray().isEmpty();
        });
    }

    @Test
    void personalDataFromLogsNeverShowsUp() {
        assertThat(ask("""
                {"question": "What happened?"}""")).hasStatusOk().bodyText()
                .contains("[email]").doesNotContain("ops@example.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"question\": \" \"}", "{\"question\": \"Why?\", \"hours\": 25}"})
    void explainsWhatIsWrongWithAQuestion(String body) {
        assertThat(ask(body)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.detail").asString().isNotBlank();
    }

    @Test
    void answersTheHealthCheckOfAgentCore() {
        assertThat(mvc.get().uri("/ping")).hasStatusOk();
    }

    private MvcTestResult ask(String body) {
        return mvc.post().uri("/invocations").contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
