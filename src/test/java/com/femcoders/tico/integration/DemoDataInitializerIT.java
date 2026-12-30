package com.femcoders.tico.integration;

import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketMessageRepository;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.demo.enabled=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DemoDataInitializerIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ApplicationContext context;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private LabelRepository labelRepository;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private TicketMessageRepository ticketMessageRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private List<User> demoUsers() {
        return userRepository.findAll().stream()
                .filter(u -> u.getEmail().endsWith("@example.com"))
                .collect(Collectors.toList());
    }

    @Test
    void should_create_two_admins_and_five_employees() {
        List<User> users = demoUsers();

        assertEquals(7, users.size());
        assertEquals(2, users.stream().filter(u -> u.getRoles().contains(UserRole.ADMIN)).count());
        assertTrue(users.stream().allMatch(User::getIsActive));
    }

    @Test
    void should_let_only_the_three_documented_accounts_log_in_with_the_public_password() throws Exception {
        List<String> documented = List.of("demo-admin@example.com", "ana@example.com", "luis@example.com");
        demoUsers().stream().filter(u -> !documented.contains(u.getEmail()))
                .forEach(u -> assertFalse(passwordEncoder.matches("demo1234", u.getPasswordHash()), u.getEmail()));
        List<User> users = demoUsers().stream().filter(u -> documented.contains(u.getEmail())).toList();

        assertEquals(3, users.size());
        for (User u : users) {
            assertTrue(u.getIsActive());
            assertNotEquals("demo1234", u.getPasswordHash());
            assertTrue(passwordEncoder.matches("demo1234", u.getPasswordHash()));

            mockMvc.perform(post("/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + u.getEmail() + "\",\"password\":\"demo1234\"}"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Authorization", org.hamcrest.Matchers.startsWith("Bearer ")));
        }
    }

    @Test
    void should_create_labels_tickets_and_messages_covering_every_status() {
        assertTrue(labelRepository.count() >= 3);
        assertTrue(ticketRepository.count() >= 5);

        List<Ticket> tickets = ticketRepository.findAll();
        Set<TicketStatus> statuses = tickets.stream().map(Ticket::getStatus).collect(Collectors.toSet());
        assertEquals(EnumSet.allOf(TicketStatus.class), statuses);
        assertTrue(tickets.stream().anyMatch(t -> t.getStatus() == TicketStatus.CLOSED
                && t.getClosedAt() != null
                && t.getClosingMessage() != null && !t.getClosingMessage().isBlank()));

        assertTrue(ticketMessageRepository.count() >= 1);
        ticketMessageRepository.findAll().forEach(m -> assertFalse(m.getContent().isBlank()));
    }

    @Test
    void should_create_enough_tickets_with_every_priority_spread_over_past_weeks() {
        List<Ticket> tickets = ticketRepository.findAll();
        LocalDateTime now = LocalDateTime.now();

        assertTrue(tickets.size() >= 25);
        assertEquals(EnumSet.allOf(TicketPriority.class),
                tickets.stream().map(Ticket::getPriority).collect(Collectors.toSet()));
        assertTrue(tickets.stream().anyMatch(t -> t.getCreatedAt().isBefore(now.minusDays(14))));
        for (Ticket t : tickets) {
            assertFalse(t.getUpdatedAt().isAfter(now), t.getTitle());
            assertFalse(t.getUpdatedAt().isBefore(t.getCreatedAt()), t.getTitle());
            if (t.getStatus() == TicketStatus.CLOSED) {
                assertFalse(t.getClosedAt().isBefore(t.getCreatedAt()), t.getTitle());
                assertFalse(t.getClosedAt().isAfter(t.getUpdatedAt()), t.getTitle());
            }
        }
    }

    @Test
    void should_show_conversations_in_the_ticket_history() {
        long conversations = 0;
        for (Ticket t : ticketRepository.findAll()) {
            var history = ticketMessageRepository
                    .findByTicketIdAndRecipientIdIsNullOrderByCreatedAtDesc(t.getId(), Pageable.unpaged())
                    .getContent();
            history.forEach(m -> {
                assertFalse(m.getCreatedAt().isBefore(t.getCreatedAt()), m.getContent());
                assertFalse(m.getCreatedAt().isAfter(t.getUpdatedAt()), m.getContent());
            });
            if (history.size() >= 2) {
                conversations++;
            }
        }
        assertTrue(conversations >= 6);
    }

    @Test
    void should_leave_unread_notifications_for_the_demo_admin_and_ana() {
        assertEquals(2, unread("demo-admin@example.com"));
        assertEquals(1, unread("ana@example.com"));
    }

    private long unread(String email) {
        Long id = userRepository.findByEmailIgnoreCase(email).orElseThrow().getId();
        return ticketMessageRepository.countByRecipientIdAndIsReadFalse(id);
    }

    @Test
    void should_not_change_any_count_when_the_initializer_runs_again() throws Exception {
        long users = userRepository.count();
        long labels = labelRepository.count();
        long tickets = ticketRepository.count();
        long messages = ticketMessageRepository.count();

        ApplicationRunner runner = context.getBean("demoDataInitializer", ApplicationRunner.class);
        runner.run(new DefaultApplicationArguments());

        assertEquals(users, userRepository.count());
        assertEquals(labels, labelRepository.count());
        assertEquals(tickets, ticketRepository.count());
        assertEquals(messages, ticketMessageRepository.count());
        assertTrue(users >= 3 && tickets >= 5);
    }
}
