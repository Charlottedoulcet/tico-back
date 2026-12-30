package com.femcoders.tico.config;

import java.util.TimeZone;

import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;

/** Forces the JVM to UTC so every LocalDateTime.now() is stored as UTC, whatever the host zone. */
@Configuration
public class UtcTimeZoneConfig {

    @PostConstruct
    void setUtc() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }
}
