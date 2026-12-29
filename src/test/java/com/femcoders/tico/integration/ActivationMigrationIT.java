package com.femcoders.tico.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.dto.request.ActivationRequest;
import com.femcoders.tico.service.EmailService;
import org.flywaydb.core.Flyway;
import org.mockito.ArgumentCaptor;
import com.femcoders.tico.service.event.ActivationEmailEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Migrates a PostgreSQL (Docker required) to V4, stores a token with an old plain 6-character code,
 * runs the later migrations (V7 hashes the codes) and then starts the application on that database.
 */
@Tag("docker")
@Testcontainers
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
        "spring.datasource.driver-class-name=org.postgresql.Driver"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ActivationMigrationIT {

    private static final String OLD_CODE = "OLD123";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @MockitoBean private EmailService emailService;

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeAll
    static void migrateToV4StoreAnOldTokenAndUpgrade() throws SQLException {
        flyway("4").migrate();
        try (Connection c = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                Statement st = c.createStatement()) {
            st.executeUpdate("insert into users (name, email, password_hash, is_active, created_at) "
                    + "values ('Legacy', 'legacy@test.com', 'hash', false, now())");
            st.executeUpdate("insert into activation_tokens (code, type, used, created_at, expires_at, user_id) "
                    + "select '" + OLD_CODE + "', 'ACTIVATION', false, now(), now() + interval '30 minutes', id "
                    + "from users where email = 'legacy@test.com'");
            assertEquals(1, count(st), "the old token must exist before V7");

            flyway(null).migrate();

            assertEquals(0, count(st), "V7 must leave activation_tokens empty");
        }
    }

    private static int count(Statement st) throws SQLException {
        try (ResultSet rs = st.executeQuery("select count(*) from activation_tokens")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    // Both tests use the same user: a token requested by one must not be visible to the other.
    @org.junit.jupiter.api.AfterEach
    void removeRequestedTokens() {
        jdbcTemplate.update("delete from activation_tokens");
    }

    @Test
    void should_answer_an_old_code_like_an_unknown_token() throws Exception {
        MvcResult legacy = activate("legacy@test.com", OLD_CODE);
        MvcResult unknown = activate("nobody@test.com", OLD_CODE);

        assertEquals(404, unknown.getResponse().getStatus());
        assertEquals(unknown.getResponse().getStatus(), legacy.getResponse().getStatus());
        assertEquals(message(unknown).replace("nobody@test.com", "legacy@test.com"), message(legacy));
    }

    @Test
    void should_store_a_hash_wider_than_six_characters_after_a_new_code_is_requested() throws Exception {
        mockMvc.perform(post("/api/activation/resend")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"legacy@test.com\"}"))
                .andExpect(status().isOk());

        // The email is sent after commit on another thread, so wait for the event to reach the service.
        ArgumentCaptor<ActivationEmailEvent> sent = ArgumentCaptor.forClass(ActivationEmailEvent.class);
        verify(emailService, timeout(5000)).onActivationEmail(sent.capture());
        assertEquals("legacy@test.com", sent.getValue().toEmail());
        String stored = jdbcTemplate.queryForObject(
                "select code from activation_tokens where type = 'ACTIVATION'", String.class);

        assertEquals(60, stored.length());
        assertEquals(false, stored.equals(sent.getValue().code()));
    }

    private MvcResult activate(String email, String code) throws Exception {
        ActivationRequest dto = new ActivationRequest(email, code, "newPassword1", "newPassword1");
        return mockMvc.perform(post("/api/activation/activate")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andReturn();
    }

    private String message(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("mensaje").asText();
    }

    private static Flyway flyway(String target) {
        var configuration = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration");
        if (target != null) {
            configuration.target(target);
        }
        return configuration.load();
    }
}
