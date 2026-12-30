package com.femcoders.tico.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.dto.request.LabelRequest;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.service.EmailService;

/**
 * The label name rule (unique index on lower(name), V6) on a real PostgreSQL. Not transactional: each
 * request commits, like two real requests. Docker required.
 */
@Tag("docker")
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PostgresLabelNameConflictIT {

    private static final String MESSAGE = "Ya existe una etiqueta con ese nombre.";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void postgres(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
        // The real schema, with the unique index, instead of the one Hibernate generates.
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "none");
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtTokenService jwtTokenService;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @MockitoSpyBean
    private LabelRepository labelRepository;
    @MockitoBean
    private EmailService emailService;

    private String token;

    @BeforeEach
    void setUp() {
        User admin = new User();
        admin.setName("Test Admin");
        admin.setEmail("label-race-admin@test.com");
        admin.setPasswordHash("hashed_temp");
        admin.setIsActive(true);
        admin.getRoles().add(UserRole.ADMIN);
        admin = userRepository.save(admin);
        token = jwtTokenService.createToken(
                admin.getEmail(), admin.getId(), Set.of("ROLE_ADMIN"), admin.getSessionVersion());
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("delete from labels");
        userRepository.deleteAll();
    }

    @Test
    void should_return_one_201_and_one_409_when_two_requests_create_the_same_name_at_once() throws Exception {
        // Both requests pass the pre-check before either one saves.
        CountDownLatch bothChecked = new CountDownLatch(2);
        doAnswer(invocation -> {
            // "false" is what the database would answer: no label exists yet. The spy cannot call a repository method.
            bothChecked.countDown();
            bothChecked.await(5, TimeUnit.SECONDS);
            return false;
        }).when(labelRepository).existsByNameIgnoreCase(any());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Callable<Integer>> requests = new ArrayList<>();
            requests.add(() -> createStatus("Carrera"));
            requests.add(() -> createStatus("carrera"));
            for (Future<Integer> f : pool.invokeAll(requests)) {
                statuses.add(f.get());
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, statuses.stream().filter(s -> s == 201).count(), "statuses: " + statuses);
        assertEquals(1, statuses.stream().filter(s -> s == 409).count(), "statuses: " + statuses);
        assertEquals(1, jdbcTemplate.queryForObject("select count(*) from labels", Integer.class));
    }

    @Test
    void should_return_409_with_the_same_message_when_the_database_rejects_a_create_after_the_pre_check()
            throws Exception {
        jdbcTemplate.update("insert into labels (is_active, color, created_at, name) "
                + "values (true, '#000000', now(), 'Existente')");
        doReturn(false).when(labelRepository).existsByNameIgnoreCase(any());

        mockMvc.perform(post("/api/labels")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LabelRequest("EXISTENTE", "#111111"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value(MESSAGE));

        assertEquals(1, jdbcTemplate.queryForObject("select count(*) from labels", Integer.class));
    }

    @Test
    void should_return_409_with_the_same_message_when_the_database_rejects_an_update_after_the_pre_check()
            throws Exception {
        jdbcTemplate.update("insert into labels (is_active, color, created_at, name) "
                + "values (true, '#000000', now(), 'Alfa'), (true, '#000000', now(), 'Beta')");
        Long betaId = jdbcTemplate.queryForObject("select id from labels where name = 'Beta'", Long.class);
        doReturn(false).when(labelRepository).existsByNameIgnoreCaseAndIdNot(any(), any());

        mockMvc.perform(put("/api/labels/{id}", betaId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LabelRequest("ALFA", "#111111"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value(MESSAGE));

        assertEquals(1, jdbcTemplate.queryForObject("select count(*) from labels where name = 'Beta'", Integer.class));
    }

    private int createStatus(String name) throws Exception {
        return mockMvc.perform(post("/api/labels")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LabelRequest(name, "#FF5733"))))
                .andReturn().getResponse().getStatus();
    }
}
