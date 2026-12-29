package com.femcoders.tico.integration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/**
 * V5 (indexes and database rules) on a real PostgreSQL (Docker required). Each test starts
 * from a database at V4, seeds it, then upgrades it.
 */
@Tag("docker")
@Testcontainers
class PostgresV5MigrationIT {

    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String UNIQUE_VIOLATION = "23505";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @BeforeEach
    void databaseAtV4WithValidData() throws SQLException {
        flyway("4").clean();
        flyway("4").migrate();
        execute("insert into users (created_at, email, name, password_hash) values "
                + "(now(), 'a@tico.com', 'A', 'hash'), (now(), 'b@tico.com', 'B', 'hash'), "
                + "(now(), 'c@tico.com', 'C', 'hash')");
        execute("insert into user_roles (user_id, role) values (1, 'ADMIN'), (1, 'EMPLOYEE'), (2, 'EMPLOYEE')");
        execute("insert into labels (is_active, color, created_at, name) values (true, '#000000', now(), 'Bug')");
        execute("insert into tickets (created_at, created_by, description, priority, status, title) "
                + "values (now(), 1, 'd', 'LOW', 'OPEN', 't')");
        // A reply (with author and recipient) and a system message (both null).
        execute("insert into ticket_message (is_read, author_id, recipient_id, ticket_id, content) "
                + "values (false, 1, 2, 1, 'reply'), (false, null, null, 1, 'system')");
    }

    @Test
    void should_upgrade_a_v4_database_and_keep_every_row() throws SQLException {
        flyway("latest").migrate();

        assertEquals("5", flyway("latest").info().current().getVersion().getVersion());
        assertEquals(3, count("users"));
        assertEquals(3, count("user_roles"));
        assertEquals(1, count("labels"));
        assertEquals(1, count("tickets"));
        assertEquals(2, count("ticket_message"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "tickets          | created_by",
            "tickets          | assigned_to",
            "tickets          | status",
            "tickets          | created_at",
            "ticket_labels    | ticket_id",
            "ticket_message   | ticket_id, created_at",
            "ticket_message   | recipient_id, is_read, created_at",
            "ticket_message   | author_id",
            "user_roles       | user_id, role",
            "activation_tokens| user_id",
    })
    void should_index_the_filter_and_sort_columns(String table, String columns) throws SQLException {
        flyway("latest").migrate();

        assertEquals(1, count("pg_indexes where tablename = '" + table + "' and indexdef like '%(" + columns + ")'"),
                "missing index on " + table + " (" + columns + ")");
    }

    @Test
    void should_reject_a_message_for_a_missing_ticket_or_recipient() {
        flyway("latest").migrate();

        assertRejected(FOREIGN_KEY_VIOLATION, "ticket_message_ticket_id_fkey",
                "insert into ticket_message (is_read, ticket_id, content) values (false, 999, 'x')");
        assertRejected(FOREIGN_KEY_VIOLATION, "ticket_message_recipient_id_fkey",
                "insert into ticket_message (is_read, ticket_id, recipient_id, content) values (false, 1, 999, 'x')");
    }

    @Test
    void should_refuse_to_delete_a_ticket_or_recipient_that_has_messages() throws SQLException {
        flyway("latest").migrate();
        // A ticket and a user referenced by nothing but one message.
        execute("insert into tickets (created_at, created_by, description, priority, status, title) "
                + "values (now(), 1, 'd', 'LOW', 'OPEN', 'only a message')");
        execute("insert into ticket_message (is_read, recipient_id, ticket_id, content) values (false, 3, 2, 'x')");

        assertRejected(FOREIGN_KEY_VIOLATION, "ticket_message_ticket_id_fkey", "delete from tickets where id = 2");
        assertRejected(FOREIGN_KEY_VIOLATION, "ticket_message_recipient_id_fkey", "delete from users where id = 3");
        assertEquals(3, count("ticket_message"));
        // 'r' is RESTRICT in the PostgreSQL catalog ('c' would be CASCADE).
        assertEquals(2, count("pg_constraint where confdeltype = 'r' and conname in "
                + "('ticket_message_ticket_id_fkey', 'ticket_message_recipient_id_fkey')"));
    }

    @Test
    void should_reject_the_same_role_twice_for_a_user() {
        flyway("latest").migrate();

        assertRejected(UNIQUE_VIOLATION, "user_roles_user_id_role_key",
                "insert into user_roles (user_id, role) values (2, 'EMPLOYEE')");
    }

    @Test
    void should_reject_label_names_that_differ_only_by_case() {
        flyway("latest").migrate();

        assertRejected(UNIQUE_VIOLATION, "labels_lower_name_key",
                "insert into labels (is_active, color, created_at, name) values (true, '#000000', now(), 'bUG')");
    }

    @Test
    void should_fail_with_a_clear_message_on_a_message_without_its_ticket() throws SQLException {
        execute("insert into ticket_message (is_read, ticket_id, content) values (false, 999, 'orphan')");

        assertUpgradeRefused("ticket_message rows point to a missing ticket", "ids: 3");
        assertEquals(3, count("ticket_message"));
    }

    @Test
    void should_fail_with_a_clear_message_on_a_message_without_its_recipient() throws SQLException {
        execute("insert into ticket_message (is_read, ticket_id, recipient_id, content) values (false, 1, 999, 'o')");

        assertUpgradeRefused("ticket_message rows point to a missing recipient", "ids: 3");
        assertEquals(3, count("ticket_message"));
    }

    @Test
    void should_fail_with_a_clear_message_on_a_duplicated_role() throws SQLException {
        execute("insert into user_roles (user_id, role) values (2, 'EMPLOYEE')");

        assertUpgradeRefused("user_roles holds the same role twice", "user_id: 2");
        assertEquals(4, count("user_roles"));
    }

    @Test
    void should_fail_with_a_clear_message_on_label_names_that_differ_only_by_case() throws SQLException {
        execute("insert into labels (is_active, color, created_at, name) values (true, '#000000', now(), 'bug')");

        assertUpgradeRefused("labels names differ only by capital letters", "ids: 1, 2");
        assertEquals(2, count("labels"));
    }

    private static void assertUpgradeRefused(String problem, String rows) {
        FlywayException e = assertThrows(FlywayException.class, () -> flyway("latest").migrate());

        assertTrue(e.getMessage().contains(problem), e.getMessage());
        assertTrue(e.getMessage().contains(rows), e.getMessage());
        assertEquals("4", flyway("latest").info().current().getVersion().getVersion());
    }

    private static void assertRejected(String sqlState, String constraint, String sql) {
        SQLException e = assertThrows(SQLException.class, () -> execute(sql));

        assertEquals(sqlState, e.getSQLState(), e.getMessage());
        assertTrue(e.getMessage().contains(constraint), e.getMessage());
    }

    private static Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .cleanDisabled(false)
                .target(target)
                .load();
    }

    private static void execute(String sql) throws SQLException {
        try (Connection c = connection(); Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    private static int count(String from) throws SQLException {
        try (Connection c = connection(); Statement st = c.createStatement();
                ResultSet rs = st.executeQuery("select count(*) from " + from)) {
            assertTrue(rs.next());
            return rs.getInt(1);
        }
    }

    private static Connection connection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
