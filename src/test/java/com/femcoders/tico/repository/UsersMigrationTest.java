package com.femcoders.tico.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;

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

    @Test
    void v5Migration_hasWayBack() throws Exception {
        String sql = StreamUtils.copyToString(
                new ClassPathResource("db/migration/V5__unique_lower_email_users.sql").getInputStream(),
                StandardCharsets.UTF_8).toLowerCase().replaceAll("\\s+", " ");

        assertTrue(sql.contains("drop index"));
    }

    @Test
    void v5Migration_onEmptyTable_rejectsSecondUserWhoseEmailDiffersOnlyByCase() throws Exception {
        String url = "jdbc:h2:mem:v5ok" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        try (Connection c = java.sql.DriverManager.getConnection(url, "sa", ""); Statement st = c.createStatement()) {
            st.execute("create table users (id bigint auto_increment primary key, email varchar(255) not null)");

            migrateV5(url);

            st.execute("insert into users (email) values ('ana@x.com')");
            assertThrows(SQLException.class, () -> st.execute("insert into users (email) values ('Ana@X.com')"));
            st.execute("insert into users (email) values ('otra@x.com')");
        }
    }

    @Test
    void v5Migration_withEmailsDifferingOnlyByCase_failsNamingThemAndKeepsBothRows() throws Exception {
        String url = "jdbc:h2:mem:v5dup" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        try (Connection c = java.sql.DriverManager.getConnection(url, "sa", ""); Statement st = c.createStatement()) {
            st.execute("create table users (id bigint auto_increment primary key, email varchar(255) not null)");
            st.execute("insert into users (email) values ('dup@x.com')");
            st.execute("insert into users (email) values ('Dup@X.com')");

            FlywayException ex = assertThrows(FlywayException.class, () -> migrateV5(url));

            StringBuilder messages = new StringBuilder();
            for (Throwable t = ex; t != null; t = t.getCause()) {
                messages.append(t.getMessage()).append('\n');
            }
            String all = messages.toString().toLowerCase();
            assertTrue(all.contains("dup@x.com"), all);

            try (ResultSet rs = st.executeQuery("select email from users order by id")) {
                assertTrue(rs.next());
                assertEquals("dup@x.com", rs.getString(1));
                assertTrue(rs.next());
                assertEquals("Dup@X.com", rs.getString(1));
                assertTrue(!rs.next());
            }
        }
    }

    private static void migrateV5(String url) {
        Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("4")
                .load()
                .migrate();
    }
}
