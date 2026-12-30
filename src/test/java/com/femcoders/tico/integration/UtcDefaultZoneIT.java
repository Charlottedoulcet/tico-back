package com.femcoders.tico.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.entity.TicketMessage;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.TicketMessageRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.service.EmailService;

/** The host zone is Madrid when the application starts: the app must put the JVM back in UTC. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
@TestPropertySource(properties = "tico.test.host-zone=madrid") // own context, so the startup code runs here
class UtcDefaultZoneIT {

    private static final TimeZone ORIGINAL = TimeZone.getDefault();

    static {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Madrid"));
    }

    @AfterAll
    static void restoreZone() {
        TimeZone.setDefault(ORIGINAL);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private TicketMessageRepository ticketMessageRepository;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private EmailService emailService;

    @Test
    void should_start_in_utc_and_send_new_notification_as_real_instant_when_host_zone_is_madrid() throws Exception {
        assertEquals(0, TimeZone.getDefault().getRawOffset());
        assertEquals(0, TimeZone.getDefault().getOffset(Instant.now().toEpochMilli()));

        User author = save("author@test.com");
        User recipient = save("rec@test.com");
        TicketMessage n = new TicketMessage();
        n.setTicketId(1L);
        n.setAuthor(author);
        n.setContent("Nuevo mensaje");
        n.setRecipientId(recipient.getId());
        ticketMessageRepository.saveAndFlush(n);

        String token = jwtTokenService.createToken(
                recipient.getEmail(), recipient.getId(), Set.of("ROLE_EMPLOYEE"), recipient.getSessionVersion());
        String body = mockMvc.perform(get("/api/notifications/unread")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode first = objectMapper.readTree(body).get("content").get(0);
        String text = first.get("createdAt").asText();

        assertTrue(text.endsWith("Z"), text);
        long seconds = Math.abs(Duration.between(Instant.parse(text), Instant.now()).getSeconds());
        assertTrue(seconds < 10, "notification shifted by " + seconds + "s: " + text);
    }

    private User save(String email) {
        User user = new User();
        user.setName("Test User");
        user.setEmail(email);
        user.setPasswordHash("hashed_temp");
        user.setIsActive(true);
        user.getRoles().add(UserRole.EMPLOYEE);
        return userRepository.save(user);
    }
}
