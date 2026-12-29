package com.femcoders.tico.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import com.femcoders.tico.dto.request.TicketCreateRequest;
import com.femcoders.tico.dto.response.TicketResponse;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.exception.BadRequestException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.mapper.TicketMapper;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.service.event.TicketEmailEvent;

@ExtendWith(MockitoExtension.class)
class TicketServiceImplTest {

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

    @InjectMocks
    private TicketServiceImpl ticketService;

    private User employee;
    private User admin;
    private Ticket ticket;
    private TicketResponse ticketResponse;

    @BeforeEach
    void setUp() {
        employee = new User();
        employee.setId(1L);
        employee.setName("Employee Test");
        employee.setEmail("employee@test.com");
        employee.setRoles(Set.of(UserRole.EMPLOYEE));

        admin = new User();
        admin.setId(2L);
        admin.setName("Admin Test");
        admin.setEmail("admin@test.com");
        admin.setIsActive(true);
        admin.setRoles(Set.of(UserRole.ADMIN));

        ticket = new Ticket();
        ticket.setId(1L);
        ticket.setTitle("Titulo test");
        ticket.setDescription("Descripcion test larga");
        ticket.setStatus(TicketStatus.OPEN);
        ticket.setPriority(TicketPriority.MEDIUM);
        ticket.setCreatedBy(employee);
        ticket.setLabels(new HashSet<>());

        ticketResponse = new TicketResponse(
                1L, "Titulo test", "Descripcion test larga",
                TicketStatus.OPEN, TicketPriority.MEDIUM,
                "Employee Test", null, null,
                Set.of(), null, null, null, null, null);
    }

    @Test
    void whenCreateTicket_thenReturnsTicketResponse() {
        TicketCreateRequest request = new TicketCreateRequest(
                "Titulo test", "Descripcion test larga", TicketPriority.MEDIUM, List.of());

        when(authService.getAuthenticatedUser()).thenReturn(employee);
        when(ticketMapper.toEntity(request)).thenReturn(ticket);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.createTicket(request);

        assertNotNull(result);
        assertEquals("Titulo test", result.title());
        verify(ticketRepository, times(1)).save(ticket);
    }

    @Test
    void whenAssignAdmin_thenAdminIsAssigned() {
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.assignAdmin(1L, 2L);

        assertNotNull(result);
        assertEquals(admin, ticket.getAssignedTo());
        verify(ticketRepository, times(1)).save(ticket);
    }

    @Test
    void whenAssignAdmin_withInactiveAdmin_thenThrowsBadRequestException() {
        admin.setIsActive(false);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));

        assertThrows(BadRequestException.class,
                () -> ticketService.assignAdmin(1L, 2L));
    }

    @Test
    void whenAssignAdmin_withDeactivatedAdmin_thenThrowsBadRequestException() {
        admin.setDeactivated(true);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));

        assertThrows(BadRequestException.class,
                () -> ticketService.assignAdmin(1L, 2L));
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void whenAssignAdmin_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.assignAdmin(99L, 2L));
    }

    @Test
    void whenAssignAdmin_withNonExistentAdmin_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.assignAdmin(1L, 99L));
    }

    @Test
    void whenCloseTicket_thenStatusIsClosed() {
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        ticketService.closeTicket(1L, "Mensaje de cierre");

        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        assertNotNull(ticket.getClosedAt());
    }

    @Test
    void whenCloseTicket_alreadyClosed_thenReturnsWithoutSaving() {
        ticket.setAssignedTo(admin);
        ticket.setStatus(TicketStatus.CLOSED);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        ticketService.closeTicket(1L, null);

        verify(ticketRepository, never()).save(any());
    }

    private void stubClose() {
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);
    }

    private TicketEmailEvent captureSingleClosedEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, times(1)).publishEvent(captor.capture());
        TicketEmailEvent event = assertInstanceOf(TicketEmailEvent.class, captor.getValue());
        assertEquals("CLOSED", event.type());
        return event;
    }

    @Test
    void should_include_closing_message_in_closed_email_event() {
        stubClose();

        ticketService.closeTicket(1L, "Problema resuelto");

        assertEquals("Problema resuelto", captureSingleClosedEvent().extraParam());
    }

    @Test
    void should_publish_closed_event_with_null_message_when_closing_message_is_null() {
        stubClose();

        ticketService.closeTicket(1L, null);

        assertNull(captureSingleClosedEvent().extraParam());
    }

    @Test
    void should_publish_closed_event_with_null_message_when_closing_message_is_blank() {
        stubClose();

        ticketService.closeTicket(1L, "   ");

        assertNull(captureSingleClosedEvent().extraParam());
    }

    @Test
    void should_not_resend_old_closing_message_when_reclosing_reopened_ticket_without_message() {
        ticket.setClosingMessage("Mensaje anterior");
        stubClose();

        ticketService.closeTicket(1L, null);

        assertNull(captureSingleClosedEvent().extraParam());
    }

    @Test
    void should_not_publish_closed_event_when_creator_is_admin() {
        User otherAdmin = new User();
        otherAdmin.setId(3L);
        otherAdmin.setName("Other Admin");
        otherAdmin.setEmail("other@test.com");
        otherAdmin.setRoles(Set.of(UserRole.ADMIN));
        ticket.setCreatedBy(otherAdmin);
        stubClose();

        ticketService.closeTicket(1L, "Problema resuelto");

        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void should_not_publish_event_when_ticket_already_closed() {
        ticket.setAssignedTo(admin);
        ticket.setStatus(TicketStatus.CLOSED);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        ticketService.closeTicket(1L, "Problema resuelto");

        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void whenReopenTicket_thenStatusIsInProgress() {
        ticket.setStatus(TicketStatus.CLOSED);
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        ticketService.reopenTicket(1L);

        assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());
        assertNull(ticket.getClosedAt());
    }

    @Test
    void whenReopenTicket_notClosed_thenThrowsBadRequestException() {
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThrows(BadRequestException.class,
                () -> ticketService.reopenTicket(1L));
    }

    @Test
    void whenReopenTicket_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.reopenTicket(99L));
    }

    @Test
    void whenGetTicketById_asEmployee_thenReturnsOwnTicket() {
        when(authService.getAuthenticatedUser()).thenReturn(employee);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.getTicketById(1L);

        assertNotNull(result);
    }

    @Test
    void whenGetTicketById_asEmployee_withOtherUsersTicket_thenThrowsResourceNotFoundException() {
        User otherEmployee = new User();
        otherEmployee.setId(99L);
        otherEmployee.setRoles(Set.of(UserRole.EMPLOYEE));
        ticket.setCreatedBy(otherEmployee);

        when(authService.getAuthenticatedUser()).thenReturn(employee);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.getTicketById(1L));
    }

    @Test
    void should_throw_not_found_when_user_without_role_reads_ticket_of_another_user() {
        User roleless = new User();
        roleless.setId(98L);
        roleless.setRoles(Set.of());

        when(authService.getAuthenticatedUser()).thenReturn(roleless);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThrows(ResourceNotFoundException.class, () -> ticketService.getTicketById(1L));
        verify(ticketMapper, never()).toResponseDTO(any());
    }

    @Test
    void should_throw_not_found_when_non_admin_with_other_role_reads_ticket_of_another_user() {
        User other = new User();
        other.setId(97L);
        other.setRoles(Set.of(UserRole.EMPLOYEE));

        when(authService.getAuthenticatedUser()).thenReturn(other);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThrows(ResourceNotFoundException.class, () -> ticketService.getTicketById(1L));
    }

    @Test
    void should_return_ticket_when_admin_who_is_not_creator_reads_it() {
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        assertNotNull(ticketService.getTicketById(1L));
    }

    @Test
    void whenAssignLabel_thenLabelIsAssigned() {
        Label label = new Label();
        label.setId(1L);

        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(labelRepository.findById(1L)).thenReturn(Optional.of(label));
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.assignLabel(1L, 1L);

        assertNotNull(result);
        assertTrue(ticket.getLabels().contains(label));
        verify(ticketRepository, times(1)).save(ticket);
    }

    @Test
    void whenAssignLabel_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.assignLabel(99L, 1L));
    }

    @Test
    void whenAssignLabel_withNonExistentLabel_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(labelRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.assignLabel(1L, 99L));
    }

    @Test
    void whenRemoveLabel_thenLabelIsRemoved() {
        Label label = new Label();
        label.setId(1L);
        ticket.getLabels().add(label);

        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(labelRepository.findById(1L)).thenReturn(Optional.of(label));
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.removeLabel(1L, 1L);

        assertNotNull(result);
        assertFalse(ticket.getLabels().contains(label));
        verify(ticketRepository, times(1)).save(ticket);
    }

    @Test
    void whenRemoveLabel_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.removeLabel(99L, 1L));
    }

    @Test
    void whenRemoveLabel_withNonExistentLabel_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(labelRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.removeLabel(1L, 99L));
    }

    @Test
    void whenChangePriority_thenPriorityIsChanged() {
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.changePriority(1L, TicketPriority.HIGH);

        assertNotNull(result);
        assertEquals(TicketPriority.HIGH, ticket.getPriority());
        verify(ticketRepository, times(1)).save(ticket);
    }

    @Test
    void whenChangePriority_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.changePriority(99L, TicketPriority.HIGH));
    }

    @Test
    void whenChangePriority_withDifferentAssignedAdmin_thenThrowsBadRequestException() {
        User otherAdmin = new User();
        otherAdmin.setId(99L);
        ticket.setAssignedTo(otherAdmin);

        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);

        assertThrows(BadRequestException.class,
                () -> ticketService.changePriority(1L, TicketPriority.HIGH));
    }

    @Test
    void whenChangeStatus_thenStatusIsChanged() {
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.changeStatus(1L, TicketStatus.IN_PROGRESS);

        assertNotNull(result);
        assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());
        verify(ticketRepository, times(1)).save(ticket);
    }

    @Test
    void whenChangeStatus_toClosed_thenStatusIsClosed() {
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.changeStatus(1L, TicketStatus.CLOSED);

        assertNotNull(result);
        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        verify(ticketRepository, times(1)).save(ticket);
    }

    @Test
    void whenChangeStatus_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.changeStatus(99L, TicketStatus.IN_PROGRESS));
    }

    @Test
    void whenChangeStatus_withDifferentAssignedAdmin_thenThrowsBadRequestException() {
        User otherAdmin = new User();
        otherAdmin.setId(99L);
        ticket.setAssignedTo(otherAdmin);

        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);

        assertThrows(BadRequestException.class,
                () -> ticketService.changeStatus(1L, TicketStatus.IN_PROGRESS));
    }
}