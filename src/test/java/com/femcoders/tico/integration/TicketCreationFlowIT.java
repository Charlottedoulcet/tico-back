package com.femcoders.tico.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.dto.request.TicketCreateRequest;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.service.EmailService;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import com.femcoders.tico.repository.TicketMessageRepository;
import com.femcoders.tico.service.event.TicketCreatedEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
@RecordApplicationEvents
class TicketCreationFlowIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private LabelRepository labelRepository;
    @Autowired
    private JwtTokenService jwtTokenService;
    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TicketMessageRepository ticketMessageRepository;
    @Autowired
    private ApplicationEvents events;

    @MockitoBean
    private EmailService emailService;

    @Test
    void createTicket_withValidData_returns201AndTicketSavedInDB() throws Exception {
        User employee = saveUser("elena@test.com", UserRole.EMPLOYEE);
        String token = jwtTokenService.createToken(
                employee.getEmail(), employee.getId(), Set.of("ROLE_EMPLOYEE"), employee.getSessionVersion());

        TicketCreateRequest dto = new TicketCreateRequest(
                "Mi impresora no funciona",
                "Desde esta mañana la impresora de la planta 2 no imprime absolutamente nada.",
                TicketPriority.MEDIUM,
                List.of(saveActiveLabel().getId()));

        mockMvc.perform(post("/api/tickets")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Mi impresora no funciona"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.emailSubject").value(startsWith("[TIC-")));

        List<Ticket> tickets = ticketRepository.findByCreatedById(employee.getId());
        assertEquals(1, tickets.size());
        Ticket saved = tickets.get(0);
        assertEquals("Mi impresora no funciona", saved.getTitle());
        assertEquals(TicketStatus.OPEN, saved.getStatus());
        assertEquals(TicketPriority.MEDIUM, saved.getPriority());
        assertNotNull(saved.getEmailSubject());
        assertTrue(saved.getEmailSubject().startsWith("[TIC-"));
    }

    @Test
    void createTicket_withoutAuthentication_returns401() throws Exception {
        TicketCreateRequest dto = new TicketCreateRequest(
                "Ticket sin autenticación",
                "Este ticket no debería crearse porque no hay token JWT.",
                TicketPriority.LOW,
                List.of());

        mockMvc.perform(post("/api/tickets")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createTicket_withBlankTitle_returns400() throws Exception {
        User employee = saveUser("mario@test.com", UserRole.EMPLOYEE);
        String token = jwtTokenService.createToken(
                employee.getEmail(), employee.getId(), Set.of("ROLE_EMPLOYEE"), employee.getSessionVersion());

        TicketCreateRequest dto = new TicketCreateRequest(
                "",
                "Descripción suficientemente larga para superar el mínimo de validación.",
                TicketPriority.HIGH,
                List.of());

        mockMvc.perform(post("/api/tickets")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }

    // The test transaction never commits, so the mail listener (AFTER_COMMIT) does not run here: the
    // email subject is what the published event carries, and EmailService sends it as it is.
    @Test
    void should_use_the_stored_subject_in_the_notification_and_the_email_event_when_ticket_is_created()
            throws Exception {
        User employee = saveUser("sofia@test.com", UserRole.EMPLOYEE);
        String token = jwtTokenService.createToken(
                employee.getEmail(), employee.getId(), Set.of("ROLE_EMPLOYEE"), employee.getSessionVersion());

        mockMvc.perform(post("/api/tickets")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new TicketCreateRequest(
                        "La VPN no conecta",
                        "Desde esta mañana la VPN no conecta desde casa.",
                        TicketPriority.MEDIUM,
                        List.of(saveActiveLabel().getId())))))
                .andExpect(status().isCreated());

        Ticket saved = ticketRepository.findByCreatedById(employee.getId()).get(0);
        String subject = "[TIC-" + saved.getId() + "] La VPN no conecta";
        assertEquals(subject, saved.getEmailSubject());
        assertEquals(List.of(subject), events.stream(TicketCreatedEvent.class)
                .map(e -> e.ticket().getEmailSubject()).toList());
        ticketMessageRepository.flush();
        assertTrue(ticketMessageRepository.findAll().stream()
                .anyMatch(m -> employee.getId().equals(m.getRecipientId())
                        && ("Tu ticket ha sido creado: " + subject).equals(m.getContent())));
    }

    @Test
    void createTicket_withTitleTooShort_returns400() throws Exception {
        User employee = saveUser("lucia@test.com", UserRole.EMPLOYEE);
        String token = jwtTokenService.createToken(
                employee.getEmail(), employee.getId(), Set.of("ROLE_EMPLOYEE"), employee.getSessionVersion());

        TicketCreateRequest dto = new TicketCreateRequest(
                "Bug",
                "Descripción suficientemente larga para superar el mínimo de validación.",
                TicketPriority.LOW,
                List.of());

        mockMvc.perform(post("/api/tickets")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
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

    private Label saveActiveLabel() {
        Label label = new Label();
        label.setName("Soporte");
        label.setColor("#112233");
        label.setIsActive(true);
        return labelRepository.save(label);
    }
}
