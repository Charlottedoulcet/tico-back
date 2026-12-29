package com.femcoders.tico.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.femcoders.tico.dto.response.NotificationResponse;
import com.femcoders.tico.entity.TicketMessage;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.service.AuthService;
import com.femcoders.tico.service.NotificationServiceImpl;

import jakarta.persistence.EntityManager;

@DataJpaTest
@ActiveProfiles("test")
@Import(NotificationServiceImpl.class)
class NotificationUnreadPagingTest {

    @MockitoBean private AuthService authService;

    @Autowired private NotificationServiceImpl notificationService;
    @Autowired private TicketMessageRepository ticketMessageRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private EntityManager entityManager;

    private User me;
    private User other;
    private final LocalDateTime base = LocalDateTime.of(2026, 1, 1, 10, 0);

    @BeforeEach
    void setUp() {
        me = newUser("me@test.com");
        other = newUser("other@test.com");
        when(authService.getAuthenticatedUser()).thenReturn(me);
    }

    private User newUser(String email) {
        User u = new User();
        u.setName(email);
        u.setEmail(email);
        u.setPasswordHash("hash");
        return userRepository.save(u);
    }

    /** Saves a notification and sets its creation time (the entity stamps it on persist). */
    private void notification(User recipient, boolean read, String content, int minutes) {
        TicketMessage m = new TicketMessage();
        m.setTicketId(1L);
        m.setAuthor(me);
        m.setRecipientId(recipient.getId());
        m.setIsRead(read);
        m.setContent(content);
        ticketMessageRepository.saveAndFlush(m);
        jdbcTemplate.update("UPDATE ticket_message SET created_at = ? WHERE id = ?",
                base.plusMinutes(minutes), m.getId());
        entityManager.clear();
    }

    private List<String> contents(Page<NotificationResponse> page) {
        return page.getContent().stream().map(NotificationResponse::content).toList();
    }

    @Test
    void should_return_only_my_unread_notifications_newest_first_limited_to_size() {
        notification(me, false, "m0", 0);
        notification(me, false, "m3", 3);
        notification(me, true, "read-newest", 9);
        notification(other, false, "other-newest", 10);
        notification(me, false, "m1", 1);
        notification(me, false, "m2", 2);
        notification(me, false, "m4", 4);

        Page<NotificationResponse> first = notificationService.getUnread(0, 2);
        Page<NotificationResponse> second = notificationService.getUnread(1, 2);

        assertEquals(List.of("m4", "m3"), contents(first));
        assertEquals(List.of("m2", "m1"), contents(second));
        assertEquals(5, first.getTotalElements());
    }

    @Test
    void should_return_empty_page_when_user_has_no_unread_notifications() {
        notification(me, true, "read", 0);
        notification(other, false, "other", 1);

        Page<NotificationResponse> page = notificationService.getUnread(0, 20);

        assertTrue(page.getContent().isEmpty());
    }

    @Test
    void should_return_at_most_100_items_when_size_is_larger() {
        for (int i = 0; i < 105; i++) {
            TicketMessage m = new TicketMessage();
            m.setTicketId(1L);
            m.setAuthor(me);
            m.setRecipientId(me.getId());
            m.setIsRead(false);
            m.setContent("n" + i);
            ticketMessageRepository.save(m);
        }
        ticketMessageRepository.flush();
        entityManager.clear();

        assertEquals(100, notificationService.getUnread(0, 1000).getContent().size());
        assertEquals(20, notificationService.getUnread(0, 20).getContent().size());
    }
}
