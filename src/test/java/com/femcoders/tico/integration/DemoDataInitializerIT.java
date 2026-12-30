package com.femcoders.tico.integration;

import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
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
    void should_create_one_admin_and_two_employees_that_can_log_in_with_the_public_password() throws Exception {
        List<User> users = demoUsers();

        assertEquals(3, users.size());
        assertEquals(1, users.stream().filter(u -> u.getRoles().contains(UserRole.ADMIN)).count());
        assertEquals(2, users.stream().filter(u -> u.getRoles().contains(UserRole.EMPLOYEE)
                && !u.getRoles().contains(UserRole.ADMIN)).count());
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
    void should_show_every_demo_message_in_its_ticket_history_and_notify_the_admin() {
        long visible = ticketRepository.findAll().stream()
                .mapToLong(t -> ticketMessageRepository
                        .findByTicketIdAndRecipientIdIsNullOrderByCreatedAtDesc(t.getId(), Pageable.unpaged())
                        .getTotalElements())
                .sum();
        assertEquals(4, visible);

        User admin = demoUsers().stream().filter(u -> u.getEmail().startsWith("demo-admin")).findFirst().orElseThrow();
        assertEquals(1, ticketMessageRepository.countByRecipientIdAndIsReadFalse(admin.getId()));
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
