package com.femcoders.tico.integration;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.service.EmailService;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Applies every script in db/migration to an empty PostgreSQL (Docker required) and starts
 * the application with Hibernate ddl-auto=validate, so the scripts must match the entities.
 * Image tag: postgres:16-alpine (assumed production major version).
 */
@Tag("docker")
@Testcontainers
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
        "spring.datasource.driver-class-name=org.postgresql.Driver"
})
@ActiveProfiles("test")
class PostgresMigrationIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @MockitoBean
    private EmailService emailService;

    @Autowired
    private UserRepository userRepository;

    @BeforeAll
    static void migrateEmptyDatabase() throws SQLException {
        try (Connection c = connection(); Statement st = c.createStatement();
                ResultSet rs = st.executeQuery(
                        "select count(*) from information_schema.tables where table_schema = 'public'")) {
            assertTrue(rs.next());
            assertEquals(0, rs.getInt(1), "database must be empty before Flyway runs");
        }

        // Upgrade path: tickets that exist at V4 must come out of V5 with version 0.
        flywayConfig().target("4").load().migrate();
        insertLegacyTickets();
        flyway().migrate();
    }

    private static void insertLegacyTickets() throws SQLException {
        try (Connection c = connection(); Statement st = c.createStatement()) {
            st.execute("insert into users (name, email, password_hash, created_at) "
                    + "values ('Legacy', 'legacy@tico.com', 'hash', now())");
            st.execute("insert into tickets (title, description, priority, status, created_at, created_by) "
                    + "select 'Legacy ticket ' || n, 'Created before V5', 'LOW', 'OPEN', now(), id "
                    + "from users, generate_series(1, 2) as n where email = 'legacy@tico.com'");
        }
    }

    @Test
    void should_apply_every_script_successfully_on_postgres() throws IOException {
        int scripts = new PathMatchingResourcePatternResolver()
                .getResources("classpath:db/migration/V*.sql").length;

        MigrationInfo[] applied = flyway().info().applied();

        assertTrue(scripts >= 5);
        assertEquals(scripts, applied.length);
        for (MigrationInfo info : applied) {
            assertEquals(MigrationState.SUCCESS, info.getState(), info.getScript());
        }
    }

    @Test
    void should_have_deactivated_and_session_version_columns_not_null_with_defaults() throws SQLException {
        assertColumn("users", "deactivated", "boolean", "false");
        assertColumn("users", "session_version", "integer", "0");
    }

    @Test
    void should_have_version_column_on_tickets_bigint_not_null_default_0() throws SQLException {
        assertColumn("tickets", "version", "bigint", "0");
    }

    @Test
    void should_give_version_0_to_tickets_that_existed_before_v5() throws SQLException {
        try (Connection c = connection(); Statement st = c.createStatement();
                ResultSet rs = st.executeQuery(
                        "select count(*) as total, count(version) as with_version, "
                                + "count(*) filter (where version = 0) as zero "
                                + "from tickets where title like 'Legacy ticket %'")) {
            assertTrue(rs.next());
            assertEquals(2, rs.getInt("total"));
            assertEquals(2, rs.getInt("with_version"));
            assertEquals(2, rs.getInt("zero"));
        }
    }

    @Test
    void should_start_with_validate_and_save_and_read_back_a_user() {
        User user = new User();
        user.setName("Pg User");
        user.setEmail("pg@tico.com");
        user.setPasswordHash("hash");
        userRepository.saveAndFlush(user);

        User found = userRepository.findByEmailIgnoreCase("pg@tico.com").orElseThrow();
        assertEquals("Pg User", found.getName());
    }

    @Test
    void should_reject_second_user_whose_email_differs_only_by_case() {
        User first = new User();
        first.setName("First");
        first.setEmail("case@tico.com");
        first.setPasswordHash("hash");
        userRepository.saveAndFlush(first);

        User second = new User();
        second.setName("Second");
        second.setEmail("Case@Tico.com");
        second.setPasswordHash("hash");

        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> userRepository.saveAndFlush(second));
    }

    private static Flyway flyway() {
        return flywayConfig().load();
    }

    private static FluentConfiguration flywayConfig() {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration");
    }

    private static void assertColumn(String table, String column, String type, String defaultValue) throws SQLException {
        try (Connection c = connection(); Statement st = c.createStatement();
                ResultSet rs = st.executeQuery(
                        "select data_type, is_nullable, column_default from information_schema.columns "
                                + "where table_name = '" + table + "' and column_name = '" + column + "'")) {
            assertTrue(rs.next(), column + " column missing");
            assertEquals(type, rs.getString("data_type"));
            assertEquals("NO", rs.getString("is_nullable"));
            assertTrue(rs.getString("column_default").startsWith(defaultValue));
        }
    }

    private static Connection connection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
