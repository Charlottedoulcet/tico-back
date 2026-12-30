package com.femcoders.tico.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.dto.response.AuthResponse;
import com.femcoders.tico.dto.response.CreateUserResponse;
import com.femcoders.tico.dto.response.CsrfResponse;
import com.femcoders.tico.dto.response.LabelResponse;
import com.femcoders.tico.dto.response.LabelSummary;
import com.femcoders.tico.dto.response.LabelTicketCountsResponse;
import com.femcoders.tico.dto.response.NotificationResponse;
import com.femcoders.tico.dto.response.NotificationSummaryResponse;
import com.femcoders.tico.dto.response.TicketMessageResponse;
import com.femcoders.tico.dto.response.TicketResponse;
import com.femcoders.tico.dto.response.UserResponse;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.TicketMessage;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.mapper.LabelMapper;
import com.femcoders.tico.mapper.TicketMapper;
import com.femcoders.tico.mapper.TicketMessageMapper;
import com.femcoders.tico.mapper.UserMapper;
import com.femcoders.tico.repository.TicketMessageRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.service.EmailService;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class TimestampOffsetIT {

    private static final String OFFSET = ".*(Z|[+-]\\d\\d:\\d\\d)$";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private TicketMapper ticketMapper;
    @Autowired private TicketMessageMapper ticketMessageMapper;
    @Autowired private UserMapper userMapper;
    @Autowired private LabelMapper labelMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private TicketMessageRepository ticketMessageRepository;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private EntityManager entityManager;

    @MockitoBean private EmailService emailService;

    private User admin;
    private String adminToken;

    @BeforeEach
    void setUp() {
        admin = saveUser("admin@test.com", UserRole.ADMIN);
        adminToken = jwtTokenService.createToken(
                admin.getEmail(), admin.getId(), Set.of("ROLE_ADMIN"), admin.getSessionVersion());
    }

    @Test
    void should_serialize_stored_utc_dates_with_z_and_without_shift_in_every_mapped_response() throws Exception {
        LocalDateTime created = LocalDateTime.of(2026, 1, 1, 10, 0, 0);
        LocalDateTime updated = LocalDateTime.of(2026, 1, 2, 11, 30, 0);
        LocalDateTime closed = LocalDateTime.of(2026, 1, 3, 12, 45, 0);

        Ticket ticket = new Ticket();
        ticket.setTitle("t");
        ticket.setCreatedAt(created);
        ticket.setUpdatedAt(updated);
        ticket.setClosedAt(closed);
        Ticket openTicket = new Ticket();
        openTicket.setTitle("open");
        openTicket.setCreatedAt(created);
        openTicket.setUpdatedAt(updated);

        TicketMessage message = new TicketMessage();
        message.setContent("hola");
        message.setAuthor(admin);
        message.setCreatedAt(LocalDateTime.of(2026, 1, 1, 11, 58, 0));

        Label label = new Label();
        label.setName("l");
        label.setColor("#112233");
        label.setCreatedAt(created);
        label.setUpdatedAt(updated);

        User user = new User();
        user.setName("u");
        user.setEmail("u@test.com");
        user.setCreatedAt(created);
        user.setUpdatedAt(updated);

        JsonNode ticketJson = json(ticketMapper.toResponseDTO(ticket));
        assertEquals("2026-01-01T10:00:00Z", ticketJson.get("createdAt").asText());
        assertEquals("2026-01-02T11:30:00Z", ticketJson.get("updatedAt").asText());
        assertEquals("2026-01-03T12:45:00Z", ticketJson.get("closedAt").asText());

        JsonNode openJson = json(ticketMapper.toResponseDTO(openTicket));
        assertTrue(openJson.get("closedAt").isNull());

        JsonNode messageJson = json(ticketMessageMapper.toResponseDTO(message));
        assertEquals("2026-01-01T11:58:00Z", messageJson.get("createdAt").asText());

        JsonNode labelJson = json(labelMapper.toResponseDto(label));
        assertEquals("2026-01-01T10:00:00Z", labelJson.get("createdAt").asText());

        JsonNode userJson = json(userMapper.toResponseDTO(user));
        assertEquals("2026-01-01T10:00:00Z", userJson.get("createdAt").asText());

        assertDatesHaveOffset(ticketJson, TicketResponse.class);
        assertDatesHaveOffset(openJson, TicketResponse.class);
        assertDatesHaveOffset(messageJson, TicketMessageResponse.class);
        assertDatesHaveOffset(labelJson, LabelResponse.class);
        assertDatesHaveOffset(userJson, UserResponse.class);

        // every other response DTO, including nested ones, goes through the application's ObjectMapper too
        NotificationResponse notification = new NotificationResponse(1L, 1L, "x", false, Instant.now());
        assertDatesHaveOffset(json(notification), NotificationResponse.class);
        assertDatesHaveOffset(json(new NotificationSummaryResponse(1L, List.of(notification))),
                NotificationSummaryResponse.class);
        assertNoDateWithoutOffset(json(new CsrfResponse("X-CSRF-TOKEN", "token")), CsrfResponse.class);
        assertNoDateWithoutOffset(json(new AuthResponse(1L, "u", "u@test.com", Set.of("ROLE_ADMIN"))),
                AuthResponse.class);
        assertNoDateWithoutOffset(json(new LabelSummary(1L, "l", "#112233", true)), LabelSummary.class);
        assertNoDateWithoutOffset(json(LabelTicketCountsResponse.from(List.of())), LabelTicketCountsResponse.class);
    }

    @Test
    void should_send_stored_notification_and_new_user_dates_with_offset() throws Exception {
        User recipient = saveUser("rec@test.com", UserRole.EMPLOYEE);
        String token = jwtTokenService.createToken(
                recipient.getEmail(), recipient.getId(), Set.of("ROLE_EMPLOYEE"), recipient.getSessionVersion());
        TicketMessage n = new TicketMessage();
        n.setTicketId(1L);
        n.setAuthor(admin);
        n.setContent("Nuevo mensaje");
        n.setRecipientId(recipient.getId());
        n = ticketMessageRepository.saveAndFlush(n);
        jdbcTemplate.update("UPDATE ticket_message SET created_at = TIMESTAMP '2026-01-01 10:00:00' WHERE id = ?",
                n.getId());
        entityManager.clear();

        String body = mockMvc.perform(get("/api/notifications/unread")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode first = objectMapper.readTree(body).get("content").get(0);
        assertEquals("2026-01-01T10:00:00Z", first.get("createdAt").asText());
        assertDatesHaveOffset(first, NotificationResponse.class);

        String created = mockMvc.perform(post("/api/users")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Nueva\",\"email\":\"nueva@test.com\",\"roles\":[\"EMPLOYEE\"]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode createdJson = objectMapper.readTree(created);
        assertTrue(createdJson.get("createdAt").asText().endsWith("Z"));
        assertDatesHaveOffset(createdJson, CreateUserResponse.class);
    }

    private JsonNode json(Object dto) throws Exception {
        return objectMapper.readTree(objectMapper.writeValueAsString(dto));
    }

    private void assertDatesHaveOffset(JsonNode root, Class<?> type) {
        Set<String> dateFields = dateFieldNames(type, new HashSet<>());
        assertFalse(dateFields.isEmpty(), "no date field declared in " + type);
        assertTrue(hasDate(root, dateFields), "no date found in " + root);
        assertNoDateWithoutOffset(root, type);
    }

    /** Every date field of the DTO type must be a JSON string with an offset (or null). */
    private void assertNoDateWithoutOffset(JsonNode root, Class<?> type) {
        List<String> dates = new ArrayList<>();
        collect(root, dateFieldNames(type, new HashSet<>()), dates);
        for (String d : dates) {
            assertTrue(d.matches(OFFSET), "date without offset: " + d);
        }
    }

    /** Names of the record components whose type is a date/time, looking into nested records and collections. */
    private Set<String> dateFieldNames(Type type, Set<String> out) {
        if (type instanceof ParameterizedType parameterized) {
            for (Type argument : parameterized.getActualTypeArguments()) {
                dateFieldNames(argument, out);
            }
        } else if (type instanceof Class<?> clazz && clazz.isRecord()) {
            for (RecordComponent component : clazz.getRecordComponents()) {
                Type componentType = component.getGenericType();
                if (componentType instanceof Class<?> c && isDateType(c)) {
                    out.add(component.getName());
                } else {
                    dateFieldNames(componentType, out);
                }
            }
        }
        return out;
    }

    private boolean isDateType(Class<?> c) {
        return Temporal.class.isAssignableFrom(c) || Date.class.isAssignableFrom(c);
    }

    private boolean hasDate(JsonNode node, Set<String> dateFields) {
        List<String> found = new ArrayList<>();
        collect(node, dateFields, found);
        return !found.isEmpty();
    }

    private void collect(JsonNode node, Set<String> dateFields, List<String> out) {
        if (node.isObject()) {
            node.fields().forEachRemaining(e -> {
                JsonNode v = e.getValue();
                if (dateFields.contains(e.getKey()) && !v.isNull()) {
                    assertTrue(v.isTextual(), e.getKey() + " is not an ISO string: " + v);
                    out.add(v.asText());
                } else {
                    collect(v, dateFields, out);
                }
            });
        } else if (node.isArray()) {
            node.forEach(c -> collect(c, dateFields, out));
        } else if (node.isTextual() && node.asText().matches("^\\d{4}-\\d\\d-\\d\\d.*")) {
            out.add(node.asText());
        }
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
