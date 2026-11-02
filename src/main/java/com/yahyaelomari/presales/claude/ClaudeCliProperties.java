package com.yahyaelomari.presales.claude;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("presales.claude")
public record ClaudeCliProperties(String command, String model, Duration timeout, Duration idleTimeout) {
}
