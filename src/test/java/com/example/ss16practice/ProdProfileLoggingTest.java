package com.example.ss16practice;

import ch.qos.logback.classic.AsyncAppender;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.Appender;
import ch.qos.logback.core.rolling.RollingFileAppender;
import com.example.ss16practice.filter.TraceIdFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.logstash.logback.encoder.LogstashEncoder;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("prod")
class ProdProfileLoggingTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldUseAsyncRollingFileJsonAppenderAndWriteTraceIdEventsInProdProfile() throws Exception {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        Logger rootLogger = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);

        Appender<ILoggingEvent> asyncCandidate = rootLogger.getAppender("ASYNC_JSON_FILE");
        assertThat(asyncCandidate).isInstanceOf(AsyncAppender.class);

        AsyncAppender asyncAppender = (AsyncAppender) asyncCandidate;
        Appender<ILoggingEvent> fileCandidate = asyncAppender.getAppender("JSON_FILE");
        assertThat(fileCandidate).isInstanceOf(RollingFileAppender.class);

        RollingFileAppender<ILoggingEvent> rollingAppender = (RollingFileAppender<ILoggingEvent>) fileCandidate;
        assertThat(rollingAppender.getEncoder()).isInstanceOf(LogstashEncoder.class);

        MvcResult result = mockMvc.perform(get("/test-log"))
                .andExpect(status().isInternalServerError())
                .andReturn();

        String traceId = result.getResponse().getHeader(TraceIdFilter.TRACE_ID_HEADER);
        assertThat(traceId).isNotBlank();
        assertThat(UUID.fromString(traceId)).isNotNull();

        Path logFile = Path.of("logs/app-json.log");
        List<JsonNode> matchedEvents = waitForEvents(logFile, traceId);

        assertThat(matchedEvents).hasSizeGreaterThanOrEqualTo(3);
        for (JsonNode node : matchedEvents) {
            assertThat(node.path("app_name").asText()).isEqualTo("ecommerce-core-service");
            assertThat(node.path("env").asText()).isEqualTo("production");
            assertThat(node.path("traceId").asText()).isEqualTo(traceId);
        }

        assertThat(matchedEvents.stream().anyMatch(n ->
                "INFO".equals(n.path("level").asText())
                        && n.path("message").asText().contains("Processing /test-log"))).isTrue();
        assertThat(matchedEvents.stream().anyMatch(n ->
                "WARN".equals(n.path("level").asText())
                        && n.path("message").asText().contains("Inventory check latency"))).isTrue();
        assertThat(matchedEvents.stream().anyMatch(n ->
                "ERROR".equals(n.path("level").asText())
                        && n.path("stack_trace").asText().contains("Simulated checkout failure in /test-log"))).isTrue();
    }

    private List<JsonNode> waitForEvents(Path logFile, String traceId) throws Exception {
        long deadline = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < deadline) {
            if (Files.exists(logFile)) {
                List<JsonNode> matches = new ArrayList<>();
                for (String line : Files.readAllLines(logFile)) {
                    String trimmed = line.trim();
                    if (!trimmed.isEmpty()) {
                        JsonNode node = objectMapper.readTree(trimmed);
                        if (traceId.equals(node.path("traceId").asText())) {
                            matches.add(node);
                        }
                    }
                }
                boolean hasError = matches.stream().anyMatch(n -> "ERROR".equals(n.path("level").asText()));
                if (matches.size() >= 3 && hasError) {
                    return matches;
                }
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Timed out waiting for async JSON log lines for traceId=" + traceId);
    }
}
