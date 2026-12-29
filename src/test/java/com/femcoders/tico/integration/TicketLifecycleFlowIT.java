package com.femcoders.tico.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.dto.request.AssignAdminRequest;
import com.femcoders.tico.dto.request.ChangePriorityRequest;
import com.femcoders.tico.dto.request.ChangeStatusRequest;
import com.femcoders.tico.dto.request.CloseTicketRequest;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.repository.LabelRepository;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class TicketLifecycleFlowIT {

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

    @MockitoBean
    private EmailService emailService;

    private User employee;
    private User admin;
    private String employeeToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        employee = saveUser("employee@test.com", UserRole.EMPLOYEE);
        admin = saveUser("admin@test.com", UserRole.ADMIN);
        employeeToken = jwtTokenService.createToken(
                employee.getEmail(), employee.getId(), Set.of("ROLE_EMPLOYEE"), employee.getSessionVersion());
        adminToken = jwtTokenService.createToken(
                admin.getEmail(), admin.getId(), Set.of("ROLE_ADMIN"), admin.getSessionVersion());
    }

    @Test
    void fullLifecycle_createAssignCloseReopen() throws Exception {
        
        TicketCreateRequest createDto = new TicketCreateRequest(
                "El correo corporativo no funciona",
                "Desde esta mañana no puedo acceder al correo de empresa.",
                TicketPriority.HIGH,
                List.of(saveActiveLabel().getId()));

        MvcResult createResult = mockMvc.perform(post("/api/tickets")
                .header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(createDto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.emailSubject").value(
                        org.hamcrest.Matchers.startsWith("[TICO-")))
                .andReturn();

        Long ticketId = objectMapper.readTree(
                createResult.getResponse().getContentAsString()).get("id").asLong();

        Ticket ticket = ticketRepository.findById(ticketId).orElseThrow();
        assertEquals(TicketStatus.OPEN, ticket.getStatus());
        assertNull(ticket.getAssignedTo());

        
        AssignAdminRequest assignDto = new AssignAdminRequest(admin.getId(), null);

        mockMvc.perform(patch("/api/tickets/{id}/assign-admin", ticketId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(assignDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedToName").value("Test User"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        ticketRepository.flush();
        ticket = ticketRepository.findById(ticketId).orElseThrow();
        assertEquals(admin.getId(), ticket.getAssignedTo().getId());
        assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());

        CloseTicketRequest closeDto = new CloseTicketRequest("Problema resuelto: cuenta restablecida.", null);

        mockMvc.perform(patch("/api/tickets/{id}/close", ticketId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(closeDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        ticketRepository.flush();
        ticket = ticketRepository.findById(ticketId).orElseThrow();
        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        assertNotNull(ticket.getClosedAt());
        assertEquals("Problema resuelto: cuenta restablecida.", ticket.getClosingMessage());
        java.time.LocalDateTime closedAt = ticket.getClosedAt();

        mockMvc.perform(patch("/api/tickets/{id}/close", ticketId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CloseTicketRequest("Segundo cierre", null))))
                .andExpect(status().isConflict());

        ticketRepository.flush();
        ticket = ticketRepository.findById(ticketId).orElseThrow();
        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        assertEquals(closedAt, ticket.getClosedAt());
        assertEquals("Problema resuelto: cuenta restablecida.", ticket.getClosingMessage());

      
        mockMvc.perform(patch("/api/tickets/{id}/reopen", ticketId)
                .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.closedAt").doesNotExist());

        ticketRepository.flush();
        ticket = ticketRepository.findById(ticketId).orElseThrow();
        assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());
        assertNull(ticket.getClosedAt());
    }

    @Test
    void assignAdmin_asEmployee_returns403() throws Exception {
        Ticket ticket = createTicketDirectly();
        AssignAdminRequest dto = new AssignAdminRequest(admin.getId(), null);

        mockMvc.perform(patch("/api/tickets/{id}/assign-admin", ticket.getId())
                .header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isForbidden());
    }

    @Test
    void closeTicket_asEmployee_returns403() throws Exception {
        Ticket ticket = createTicketDirectly();
        CloseTicketRequest dto = new CloseTicketRequest("Intento de cierre no autorizado", null);

        mockMvc.perform(patch("/api/tickets/{id}/close", ticket.getId())
                .header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isForbidden());
    }

    @Test
    void should_return_version_and_increase_it_by_one_after_each_change() throws Exception {
        Ticket ticket = createTicketDirectly();
        ticketRepository.flush();
        Long id = ticket.getId();
        // The @PostPersist email subject makes Hibernate update the row once after the insert.
        long initial = ticket.getVersion();

        mockMvc.perform(get("/api/tickets/{id}/detail", id)
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(initial));

        mockMvc.perform(patch("/api/tickets/{id}/priority", id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ChangePriorityRequest(TicketPriority.HIGH, initial))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.version").value(initial + 1));

        mockMvc.perform(patch("/api/tickets/{id}/status", id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ChangeStatusRequest(TicketStatus.IN_PROGRESS, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(initial + 2));
    }

    @Test
    void should_return_409_and_leave_the_ticket_unchanged_when_a_body_change_sends_an_outdated_version()
            throws Exception {
        Ticket ticket = createTicketDirectly();
        ticketRepository.flush();
        Long id = ticket.getId();
        mockMvc.perform(patch("/api/tickets/{id}/priority", id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ChangePriorityRequest(TicketPriority.HIGH, null))))
                .andExpect(status().isOk());
        ticketRepository.flush();

        mockMvc.perform(patch("/api/tickets/{id}/assign-admin", id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AssignAdminRequest(admin.getId(), 0L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.mensaje").isNotEmpty());
        mockMvc.perform(patch("/api/tickets/{id}/priority", id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ChangePriorityRequest(TicketPriority.LOW, 0L))))
                .andExpect(status().isConflict());
        mockMvc.perform(patch("/api/tickets/{id}/status", id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ChangeStatusRequest(TicketStatus.CLOSED, 0L))))
                .andExpect(status().isConflict());
        mockMvc.perform(patch("/api/tickets/{id}/close", id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CloseTicketRequest("Cierre", 0L))))
                .andExpect(status().isConflict());

        ticketRepository.flush();
        Ticket stored = ticketRepository.findById(id).orElseThrow();
        assertNull(stored.getAssignedTo());
        assertEquals(TicketStatus.OPEN, stored.getStatus());
        assertEquals(TicketPriority.HIGH, stored.getPriority());
        assertNull(stored.getClosingMessage());
        verifyNoInteractions(emailService);
    }

    @Test
    void should_return_409_when_reopen_and_label_changes_send_an_outdated_version_in_the_query() throws Exception {
        Label label = new Label();
        label.setName("Bug");
        label.setColor("#FF0000");
        labelRepository.save(label);
        Ticket ticket = createTicketDirectly();
        ticket.setStatus(TicketStatus.CLOSED);
        ticket.setAssignedTo(admin);
        ticketRepository.saveAndFlush(ticket);
        Long id = ticket.getId();
        Long current = ticket.getVersion();
        Long outdated = current + 5;

        mockMvc.perform(patch("/api/tickets/{id}/reopen", id).param("version", outdated.toString())
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/tickets/{id}/labels/{labelId}", id, label.getId())
                .param("version", outdated.toString())
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());
        mockMvc.perform(delete("/api/tickets/{id}/labels/{labelId}", id, label.getId())
                .param("version", outdated.toString())
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());

        ticketRepository.flush();
        Ticket stored = ticketRepository.findById(id).orElseThrow();
        assertEquals(TicketStatus.CLOSED, stored.getStatus());
        assertTrue(stored.getLabels().isEmpty());

        mockMvc.perform(post("/api/tickets/{id}/labels/{labelId}", id, label.getId())
                .param("version", current.toString())
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(current + 1));
    }

    @Test
    void should_return_404_when_the_ticket_does_not_exist_even_if_a_version_is_sent() throws Exception {
        mockMvc.perform(patch("/api/tickets/{id}/priority", 999999L)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ChangePriorityRequest(TicketPriority.HIGH, 3L))))
                .andExpect(status().isNotFound());
    }

    @Test
    void should_return_version_in_the_response_of_a_newly_created_ticket() throws Exception {
        TicketCreateRequest createDto = new TicketCreateRequest(
                "Ticket con version", "Descripcion suficientemente larga.", TicketPriority.LOW,
                List.of(saveActiveLabel().getId()));

        MvcResult result = mockMvc.perform(post("/api/tickets")
                .header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(createDto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").isNumber())
                .andReturn();

        long id = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        long version = objectMapper.readTree(result.getResponse().getContentAsString()).get("version").asLong();
        assertEquals(ticketRepository.findById(id).orElseThrow().getVersion(), version);
    }

    @Test
    void should_apply_every_change_and_bump_the_version_when_the_current_version_is_sent() throws Exception {
        Label label = new Label();
        label.setName("Bug");
        label.setColor("#FF0000");
        labelRepository.save(label);
        Ticket ticket = createTicketDirectly();
        ticketRepository.flush();
        Long id = ticket.getId();
        long version = ticket.getVersion();

        MvcResult result = mockMvc.perform(patch("/api/tickets/{id}/assign-admin", id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AssignAdminRequest(admin.getId(), version))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.version").value(version + 1))
                .andReturn();
        version = versionOf(result);

        result = mockMvc.perform(patch("/api/tickets/{id}/status", id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ChangeStatusRequest(TicketStatus.OPEN, version))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.version").value(version + 1))
                .andReturn();
        version = versionOf(result);

        result = mockMvc.perform(post("/api/tickets/{id}/labels/{labelId}", id, label.getId())
                .param("version", String.valueOf(version))
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.labels.length()").value(1))
                .andExpect(jsonPath("$.version").value(version + 1))
                .andReturn();
        version = versionOf(result);

        result = mockMvc.perform(delete("/api/tickets/{id}/labels/{labelId}", id, label.getId())
                .param("version", String.valueOf(version))
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.labels.length()").value(0))
                .andExpect(jsonPath("$.version").value(version + 1))
                .andReturn();
        version = versionOf(result);

        result = mockMvc.perform(patch("/api/tickets/{id}/close", id)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CloseTicketRequest("Resuelto", version))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closingMessage").value("Resuelto"))
                .andExpect(jsonPath("$.version").value(version + 1))
                .andReturn();
        version = versionOf(result);

        mockMvc.perform(patch("/api/tickets/{id}/reopen", id).param("version", String.valueOf(version))
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.version").value(version + 1));
    }

    @Test
    void should_apply_label_changes_when_no_version_is_sent() throws Exception {
        Label label = new Label();
        label.setName("Bug");
        label.setColor("#FF0000");
        labelRepository.save(label);
        Ticket ticket = createTicketDirectly();
        ticketRepository.flush();

        mockMvc.perform(post("/api/tickets/{id}/labels/{labelId}", ticket.getId(), label.getId())
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.labels.length()").value(1));

        mockMvc.perform(delete("/api/tickets/{id}/labels/{labelId}", ticket.getId(), label.getId())
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.labels.length()").value(0));
    }

    @Test
    void should_return_409_when_reopen_sends_an_outdated_version_for_a_ticket_already_reopened() throws Exception {
        Ticket ticket = createTicketDirectly();
        ticket.setAssignedTo(admin);
        ticketRepository.saveAndFlush(ticket);
        Long outdated = ticket.getVersion() - 1;

        mockMvc.perform(patch("/api/tickets/{id}/reopen", ticket.getId()).param("version", outdated.toString())
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());
    }

    private long versionOf(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("version").asLong();
    }

    private Ticket createTicketDirectly() {
        Ticket ticket = new Ticket();
        ticket.setTitle("Ticket de prueba directo");
        ticket.setDescription("Descripción de prueba suficientemente larga.");
        ticket.setPriority(TicketPriority.LOW);
        ticket.setCreatedBy(employee);
        return ticketRepository.save(ticket);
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
