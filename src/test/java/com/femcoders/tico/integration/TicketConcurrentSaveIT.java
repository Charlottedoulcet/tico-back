package com.femcoders.tico.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.dto.request.AssignAdminRequest;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.service.EmailService;

/**
 * Not transactional on purpose: every step commits, like two real requests. A colleague's change is
 * committed between the moment the service loads the ticket and the moment it saves it.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TicketConcurrentSaveIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private JwtTokenService jwtTokenService;
    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoSpyBean
    private UserRepository userRepository;
    @MockitoBean
    private EmailService emailService;

    private User employee;
    private User admin;
    private Ticket ticket;
    private TransactionTemplate colleagueTransaction;

    @BeforeEach
    void setUp() {
        // Own transaction, so the colleague's change commits even though the request transaction is open.
        colleagueTransaction = new TransactionTemplate(transactionManager);
        colleagueTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        employee = saveUser("concurrent-employee@test.com", UserRole.EMPLOYEE);
        admin = saveUser("concurrent-admin@test.com", UserRole.ADMIN);

        Ticket created = new Ticket();
        created.setTitle("Ticket concurrente");
        created.setDescription("Descripcion suficientemente larga.");
        created.setPriority(TicketPriority.LOW);
        created.setCreatedBy(employee);
        ticket = ticketRepository.saveAndFlush(created);
    }

    @AfterEach
    void tearDown() {
        ticketRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void should_return_409_and_keep_the_first_committed_change_when_two_saves_collide() throws Exception {
        long loadedVersion = currentVersion();
        // The colleague's save lands right after this request loaded the ticket (the service looks the
        // admin up between loading the ticket and saving it).
        doAnswer(invocation -> {
            colleagueTransaction.executeWithoutResult(tx -> jdbcTemplate.update(
                    "update tickets set priority = 'HIGH', version = version + 1 where id = ?", ticket.getId()));
            return Optional.of(admin);
        }).when(userRepository).findById(admin.getId());

        String token = jwtTokenService.createToken(
                admin.getEmail(), admin.getId(), Set.of("ROLE_ADMIN"), admin.getSessionVersion());

        // No version is sent: only the real optimistic lock can refuse this save.
        mockMvc.perform(patch("/api/tickets/{id}/assign-admin", ticket.getId())
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AssignAdminRequest(admin.getId(), null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.mensaje").isNotEmpty());

        // Read in a separate transaction: the colleague's change is kept, the refused one is not stored.
        transactionTemplate.executeWithoutResult(tx -> {
            Ticket stored = ticketRepository.findById(ticket.getId()).orElseThrow();
            assertEquals(TicketPriority.HIGH, stored.getPriority());
            assertNull(stored.getAssignedTo());
            assertEquals(TicketStatus.OPEN, stored.getStatus());
            assertEquals(loadedVersion + 1, stored.getVersion());
        });
        verifyNoInteractions(emailService);
    }

    private long currentVersion() {
        return ticketRepository.findById(ticket.getId()).orElseThrow().getVersion();
    }

    private User saveUser(String email, UserRole role) {
        User user = new User();
        user.setName("Test User");
        user.setEmail(email);
        user.setPasswordHash("hashed_temp");
        user.setIsActive(true);
        user.getRoles().add(role);
        return userRepository.save(user);
    }
}
