package com.femcoders.tico.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import com.femcoders.tico.dto.request.TicketMessageRequest;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.TicketMessage;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.mapper.TicketMapper;
import com.femcoders.tico.mapper.TicketMessageMapper;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketMessageRepository;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.service.event.TicketEmailEvent;

/**
 * The email and in-app rule behind priority, status, close, reopen and reply: for each operation and each
 * kind of creator, both side effects and their exact contents.
 */
@ExtendWith(MockitoExtension.class)
class TicketNotificationRulesTest {

    private static final String SUBJECT = "[TICO-7] Asunto";

    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private LabelRepository labelRepository;
    @Mock
    private TicketMapper ticketMapper;
    @Mock
    private AuthService authService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private NotificationService notificationService;
    @Mock
    private TicketMessageRepository ticketMessageRepository;
    @Mock
    private TicketMessageMapper ticketMessageMapper;

    @InjectMocks
    private TicketServiceImpl ticketService;
    @InjectMocks
    private TicketMessageServiceImpl messageService;

    private User employee;
    private User admin;
    private User otherAdmin;
    private Ticket ticket;

    private enum Op {
        PRIORITY("PRIORITY_CHANGED", "Alta", "Prioridad actualizada a Alta: " + SUBJECT, TicketStatus.OPEN),
        STATUS("STATUS_CHANGED", "En progreso", "Estado actualizado a En progreso: " + SUBJECT, TicketStatus.OPEN),
        STATUS_TO_CLOSED("CLOSED", null, "Tu ticket ha sido cerrado: " + SUBJECT, TicketStatus.OPEN),
        CLOSE_WITH_MESSAGE("CLOSED", "Resuelto", "Tu ticket ha sido cerrado: " + SUBJECT, TicketStatus.OPEN),
        CLOSE_WITHOUT_MESSAGE("CLOSED", null, "Tu ticket ha sido cerrado: " + SUBJECT, TicketStatus.OPEN),
        REOPEN("REOPENED", null, "Tu ticket ha sido reactivado: " + SUBJECT, TicketStatus.CLOSED),
        REPLY("NEW_MESSAGE", "Respuesta del admin", "Nueva respuesta en tu ticket: " + SUBJECT, TicketStatus.OPEN);

        final String emailType;
        final String extraParam;
        final String text;
        final TicketStatus startStatus;

        Op(String emailType, String extraParam, String text, TicketStatus startStatus) {
            this.emailType = emailType;
            this.extraParam = extraParam;
            this.text = text;
            this.startStatus = startStatus;
        }
    }

    @BeforeEach
    void setUp() {
        employee = user(1L, "employee@test.com", UserRole.EMPLOYEE);
        admin = user(2L, "admin@test.com", UserRole.ADMIN);
        otherAdmin = user(3L, "other.admin@test.com", UserRole.ADMIN);

        ticket = new Ticket();
        ticket.setId(7L);
        ticket.setTitle("Asunto");
        ticket.setEmailSubject(SUBJECT);
        ticket.setLabels(new HashSet<>());
        ticket.setAssignedTo(admin);

        lenient().when(ticketRepository.findById(7L)).thenAnswer(i -> java.util.Optional.of(ticket));
        lenient().when(ticketRepository.save(any(Ticket.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(authService.getAuthenticatedUser()).thenReturn(admin);
        lenient().when(ticketMessageMapper.toEntity(any(TicketMessageRequest.class)))
                .thenAnswer(i -> new TicketMessage());
        lenient().when(ticketMessageRepository.save(any(TicketMessage.class))).thenAnswer(i -> {
            TicketMessage m = i.getArgument(0);
            m.setContent("Respuesta del admin");
            return m;
        });
    }

    private static User user(Long id, String email, UserRole role) {
        User u = new User();
        u.setId(id);
        u.setName("Name " + id);
        u.setEmail(email);
        u.setRoles(Set.of(role));
        return u;
    }

    private void run(Op op) {
        switch (op) {
            case PRIORITY -> ticketService.changePriority(7L, TicketPriority.HIGH, null);
            case STATUS -> ticketService.changeStatus(7L, TicketStatus.IN_PROGRESS, null);
            case STATUS_TO_CLOSED -> ticketService.changeStatus(7L, TicketStatus.CLOSED, null);
            case CLOSE_WITH_MESSAGE -> ticketService.closeTicket(7L, "Resuelto", null);
            case CLOSE_WITHOUT_MESSAGE -> {
                // An older closing message must not be sent again.
                ticket.setClosingMessage("Mensaje anterior");
                ticketService.closeTicket(7L, null, null);
            }
            case REOPEN -> ticketService.reopenTicket(7L, null);
            case REPLY -> messageService.createMessage(7L, org.mockito.Mockito.mock(TicketMessageRequest.class));
        }
    }

    @ParameterizedTest
    @EnumSource(Op.class)
    void should_email_and_notify_creator_when_creator_is_employee(Op op) {
        ticket.setCreatedBy(employee);
        ticket.setStatus(op.startStatus);

        run(op);

        ArgumentCaptor<TicketEmailEvent> event = ArgumentCaptor.forClass(TicketEmailEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue()).isEqualTo(new TicketEmailEvent(
                op.emailType, "employee@test.com", "Name 1", SUBJECT, op.extraParam, 7L));
        verify(notificationService).create(7L, admin, 1L, op.text);
    }

    @ParameterizedTest
    @EnumSource(Op.class)
    void should_notify_but_not_email_when_creator_is_another_admin(Op op) {
        ticket.setCreatedBy(otherAdmin);
        ticket.setStatus(op.startStatus);

        run(op);

        verify(eventPublisher, never()).publishEvent(any());
        verify(notificationService).create(7L, admin, 3L, op.text);
    }

    @ParameterizedTest
    @EnumSource(Op.class)
    void should_do_nothing_when_actor_is_the_admin_creator(Op op) {
        ticket.setCreatedBy(admin);
        ticket.setStatus(op.startStatus);

        run(op);

        verify(eventPublisher, never()).publishEvent(any());
        verify(notificationService, never()).create(any(), any(), any(), anyString());
    }

    @Test
    void should_email_the_creator_and_notify_the_assigned_admin_when_creator_reopens() {
        ticket.setCreatedBy(employee);
        ticket.setStatus(TicketStatus.CLOSED);
        lenient().when(authService.getAuthenticatedUser()).thenReturn(employee);

        ticketService.reopenTicket(7L, null);

        ArgumentCaptor<TicketEmailEvent> event = ArgumentCaptor.forClass(TicketEmailEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue()).isEqualTo(new TicketEmailEvent(
                "REOPENED", "employee@test.com", "Name 1", SUBJECT, null, 7L));
        verify(notificationService).create(7L, employee, 2L, "El ticket ha sido reactivado: " + SUBJECT);
    }

    @Test
    void should_notify_the_assigned_admin_without_email_when_creator_replies() {
        ticket.setCreatedBy(employee);
        lenient().when(authService.getAuthenticatedUser()).thenReturn(employee);

        messageService.createMessage(7L, org.mockito.Mockito.mock(TicketMessageRequest.class));

        verify(eventPublisher, never()).publishEvent(any());
        verify(notificationService).create(7L, employee, 2L, "Nueva respuesta en el ticket: " + SUBJECT);
    }

    @Test
    void should_not_notify_when_creator_reopens_an_unassigned_ticket() {
        ticket.setCreatedBy(employee);
        ticket.setAssignedTo(null);
        ticket.setStatus(TicketStatus.CLOSED);
        lenient().when(authService.getAuthenticatedUser()).thenReturn(employee);

        ticketService.reopenTicket(7L, null);

        verify(notificationService, never()).create(any(), any(), any(), anyString());
    }
}
