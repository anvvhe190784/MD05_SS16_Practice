package com.example.ss16practice;

import com.example.ss16practice.filter.TraceIdFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@ExtendWith(OutputCaptureExtension.class)
class DevProfileLoggingTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldLogToConsoleWithTraceIdInDevProfileAndClearMdc(CapturedOutput output) throws Exception {
        MvcResult result = mockMvc.perform(get("/test-log"))
                .andExpect(status().isInternalServerError())
                .andReturn();

        String traceId = result.getResponse().getHeader(TraceIdFilter.TRACE_ID_HEADER);
        assertThat(traceId).isNotBlank();
        assertThat(UUID.fromString(traceId)).isNotNull();
        assertThat(MDC.get(TraceIdFilter.TRACE_ID_KEY)).isNull();

        String console = output.getOut();
        assertThat(console).contains("traceId=" + traceId);
        assertThat(console).contains("Processing /test-log request for ecommerce core service");
        assertThat(console).contains("Inventory check latency threshold approached on /test-log");
        assertThat(console).contains("IllegalStateException");
    }
}
