package com.example.ss16practice.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes /test-log to emit INFO, WARN, and an unhandled Exception with MDC traceId propagation.
 */
@RestController
public class LogTestController {

    private static final Logger log = LoggerFactory.getLogger(LogTestController.class);

    @GetMapping("/test-log")
    public String testLog() {
        log.info("Processing /test-log request for ecommerce core service");
        log.warn("Inventory check latency threshold approached on /test-log");
        throw new IllegalStateException("Simulated checkout failure in /test-log");
    }
}
