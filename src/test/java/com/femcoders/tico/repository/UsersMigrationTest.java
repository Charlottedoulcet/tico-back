package com.femcoders.tico.repository;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.flywaydb.core.Flyway;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

// Flyway is off in the test profile (H2 builds the schema), so the migration script is checked directly.
class UsersMigrationTest {

    @Test
    void v3Migration_addsNotNullDeactivatedColumnDefaultFalseWithWayBack() throws Exception {
        String sql = StreamUtils.copyToString(
                new ClassPathResource("db/migration/V3__add_deactivated_to_users.sql").getInputStream(),
                StandardCharsets.UTF_8).toLowerCase().replaceAll("\\s+", " ");

        assertTrue(sql.contains("alter table users add column deactivated boolean not null default false"));
        assertTrue(sql.contains("drop column deactivated"));
    }

    @Test
    void v4Migration_addsNotNullSessionVersionColumnDefaultZeroWithWayBack() throws Exception {
        String sql = StreamUtils.copyToString(
                new ClassPathResource("db/migration/V4__add_session_version_to_users.sql").getInputStream(),
                StandardCharsets.UTF_8).toLowerCase().replaceAll("\\s+", " ");

        assertTrue(sql.contains("alter table users add column session_version integer not null default 0"));
        assertTrue(sql.contains("drop column session_version"));
    }
}
