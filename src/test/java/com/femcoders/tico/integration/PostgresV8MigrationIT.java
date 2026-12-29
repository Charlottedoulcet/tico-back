package com.femcoders.tico.integration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/** V8 (unique email ignoring case) on a database that already holds duplicates. Docker required. */
@Tag("docker")
@Testcontainers
class PostgresV8MigrationIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Test
    void should_stop_naming_the_emails_and_keep_both_rows() throws SQLException {
        flyway("7").migrate();
        try (Connection c = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                Statement st = c.createStatement()) {
            st.execute("insert into users (created_at, email, name, password_hash) values "
                    + "(now(), 'dup@tico.com', 'A', 'hash'), (now(), 'Dup@Tico.com', 'B', 'hash')");

            FlywayException ex = assertThrows(FlywayException.class, () -> flyway("latest").migrate());

            assertTrue(ex.getMessage().contains("dup@tico.com"), ex.getMessage());
            assertTrue(ex.getMessage().contains("Dup@Tico.com"), ex.getMessage());
            try (ResultSet rs = st.executeQuery("select count(*) from users")) {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt(1));
            }
        }
    }

    private static Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .target(target)
                .load();
    }
}
