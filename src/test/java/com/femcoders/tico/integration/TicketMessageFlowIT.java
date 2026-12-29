package com.femcoders.tico.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.dto.request.AssignAdminRequest;
import com.femcoders.tico.dto.request.TicketCreateRequest;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.TicketMessageRepository;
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
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class TicketMessageFlowIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private LabelRepository labelRepository;
    @Autowired
    private TicketMessageRepository ticketMessageRepository;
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
    void assignedAdmin_canSendMessage_andEmployeeCanSendReply() throws Exception {
        Long ticketId = createTicketAndAssignAdmin();

        String adminMsg = body(ticketId, "Estamos investigando el problema.", null);

        mockMvc.perform(post("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(adminMsg))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.content").value("Estamos investigando el problema."))
                .andExpect(jsonPath("$.authorName").value("Test User"));

        String employeeMsg = body(ticketId, "Gracias, quedo a la espera.", null);

        mockMvc.perform(post("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(employeeMsg))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.content").value("Gracias, quedo a la espera."));

        ticketMessageRepository.flush();
        long messageCount = ticketMessageRepository
                .findByTicketIdAndRecipientIdIsNullOrderByCreatedAtDesc(ticketId,
                        org.springframework.data.domain.Pageable.unpaged())
                .getTotalElements();
        assertEquals(2, messageCount);
    }

    @Test
    void employee_cannotSendMessage_onAnotherEmployeesTicket() throws Exception {
        Long ticketId = createTicketAndAssignAdmin();

        User otherEmployee = saveUser("other@test.com", UserRole.EMPLOYEE);
        String otherToken = jwtTokenService.createToken(
                otherEmployee.getEmail(), otherEmployee.getId(), Set.of("ROLE_EMPLOYEE"), otherEmployee.getSessionVersion());

        String msg = body(ticketId, "Intentando escribir en ticket ajeno.", null);

        mockMvc.perform(post("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + otherToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(msg))
                .andExpect(status().isForbidden());
    }

    @Test
    void unassignedAdmin_cannotSendMessage_onTicketAssignedToOther() throws Exception {
        Long ticketId = createTicketAndAssignAdmin();

        User otherAdmin = saveUser("other.admin@test.com", UserRole.ADMIN);
        String otherAdminToken = jwtTokenService.createToken(
                otherAdmin.getEmail(), otherAdmin.getId(), Set.of("ROLE_ADMIN"), otherAdmin.getSessionVersion());

        String msg = body(ticketId, "Admin no asignado intentando escribir.", null);

        mockMvc.perform(post("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + otherAdminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(msg))
                .andExpect(status().isBadRequest());
    }

    @Test
    void sendMessage_withoutAuthentication_returns401() throws Exception {
        Long ticketId = createTicketAndAssignAdmin();

        String msg = body(ticketId, "Sin autenticación.", null);

        mockMvc.perform(post("/api/tickets/{id}/messages", ticketId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(msg))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void should_save_normal_message_without_notification_when_recipient_id_is_sent() throws Exception {
        Long ticketId = createTicketAndAssignAdmin();
        User victim = saveUser("victim@test.com", UserRole.EMPLOYEE);

        MvcResult result = mockMvc.perform(post("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(ticketId, "Mensaje con destinatario falso.", victim.getId())))
                .andExpect(status().isCreated())
                .andReturn();
        Long messageId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
        ticketMessageRepository.flush();

        assertNull(ticketMessageRepository.findById(messageId).orElseThrow().getRecipientId());

        List<String> listed = ticketMessageRepository
                .findByTicketIdAndRecipientIdIsNullOrderByCreatedAtDesc(ticketId, Pageable.unpaged())
                .map(m -> m.getContent()).getContent();
        assertTrue(listed.contains("Mensaje con destinatario falso."));

        assertTrue(ticketMessageRepository.findByRecipientIdOrderByCreatedAtDesc(victim.getId()).isEmpty());
        assertEquals(0, ticketMessageRepository.countByRecipientIdAndIsReadFalse(victim.getId()));
    }

    @Test
    void should_create_one_notification_for_creator_when_assigned_admin_replies() throws Exception {
        Long ticketId = createTicketAndAssignAdmin();
        long before = ticketMessageRepository.findByRecipientIdOrderByCreatedAtDesc(employee.getId()).size();

        mockMvc.perform(post("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(ticketId, "Respuesta del admin.", null)))
                .andExpect(status().isCreated());
        ticketMessageRepository.flush();

        assertEquals(before + 1,
                ticketMessageRepository.findByRecipientIdOrderByCreatedAtDesc(employee.getId()).size());
    }

    @Test
    void should_create_one_notification_for_admin_when_creator_replies() throws Exception {
        Long ticketId = createTicketAndAssignAdmin();
        long before = ticketMessageRepository.findByRecipientIdOrderByCreatedAtDesc(admin.getId()).size();

        mockMvc.perform(post("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(ticketId, "Respuesta del creador.", null)))
                .andExpect(status().isCreated());
        ticketMessageRepository.flush();

        assertEquals(before + 1,
                ticketMessageRepository.findByRecipientIdOrderByCreatedAtDesc(admin.getId()).size());
    }

    @Test
    void should_read_and_answer_another_users_ticket_when_user_has_admin_and_employee_roles() throws Exception {
        Long ticketId = createTicketAndAssignAdmin();
        User dual = saveUser("dual@test.com", UserRole.ADMIN);
        dual.getRoles().add(UserRole.EMPLOYEE);
        dual = userRepository.save(dual);
        ticketRepository.findById(ticketId).orElseThrow().setAssignedTo(dual);
        ticketRepository.flush();
        String dualToken = jwtTokenService.createToken(
                dual.getEmail(), dual.getId(), Set.of("ROLE_ADMIN", "ROLE_EMPLOYEE"), dual.getSessionVersion());

        mockMvc.perform(get("/api/tickets/{id}/detail", ticketId)
                .header("Authorization", "Bearer " + dualToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + dualToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + dualToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(ticketId, "Respuesta de usuario con ambos roles.", null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.content").value("Respuesta de usuario con ambos roles."));
    }

    @Test
    void should_deny_read_and_post_when_user_has_no_role() throws Exception {
        Long ticketId = createTicketAndAssignAdmin();
        User roleless = new User();
        roleless.setName("No Role");
        roleless.setEmail("norole@test.com");
        roleless.setPasswordHash("hashed_temp");
        roleless.setIsActive(true);
        roleless = userRepository.save(roleless);
        String rolelessToken = jwtTokenService.createToken(
                roleless.getEmail(), roleless.getId(), Set.of(), roleless.getSessionVersion());
        long before = ticketMessageRepository
                .findByTicketIdAndRecipientIdIsNullOrderByCreatedAtDesc(ticketId, Pageable.unpaged())
                .getTotalElements();

        mockMvc.perform(get("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + rolelessToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + rolelessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(ticketId, "Sin rol intentando escribir.", null)))
                .andExpect(status().isForbidden());

        ticketMessageRepository.flush();
        assertEquals(before, ticketMessageRepository
                .findByTicketIdAndRecipientIdIsNullOrderByCreatedAtDesc(ticketId, Pageable.unpaged())
                .getTotalElements());
    }

    @Test
    void should_accept_message_of_exactly_2000_characters() throws Exception {
        Long ticketId = createTicketAndAssignAdmin();

        mockMvc.perform(post("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(ticketId, "a".repeat(2000), null)))
                .andExpect(status().isCreated());
    }

    @Test
    void should_return_400_with_content_error_when_message_has_2001_characters() throws Exception {
        Long ticketId = createTicketAndAssignAdmin();

        mockMvc.perform(post("/api/tickets/{id}/messages", ticketId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(ticketId, "a".repeat(2001), null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.content").value(
                        org.hamcrest.Matchers.containsString("2000")));
    }

    private String body(Long ticketId, String content, Long recipientId) throws Exception {
        Map<String, Object> map = new HashMap<>();
        map.put("ticketId", ticketId);
        map.put("content", content);
        if (recipientId != null) {
            map.put("recipientId", recipientId);
        }
        return objectMapper.writeValueAsString(map);
    }

    private Long createTicketAndAssignAdmin() throws Exception {
        TicketCreateRequest createDto = new TicketCreateRequest(
                "Problema con la VPN corporativa",
                "No puedo conectarme a la VPN desde casa desde ayer.",
                TicketPriority.HIGH,
                List.of(saveActiveLabel().getId()));

        MvcResult result = mockMvc.perform(post("/api/tickets")
                .header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(createDto)))
                .andExpect(status().isCreated())
                .andReturn();

        Long ticketId = objectMapper.readTree(
                result.getResponse().getContentAsString()).get("id").asLong();

        AssignAdminRequest assignDto = new AssignAdminRequest(admin.getId(), null);
        mockMvc.perform(patch("/api/tickets/{id}/assign-admin", ticketId)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(assignDto)))
                .andExpect(status().isOk());

        return ticketId;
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
