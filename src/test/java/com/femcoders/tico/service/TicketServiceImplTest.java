package com.femcoders.tico.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.*;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import com.femcoders.tico.service.event.TicketEmailEvent;
import com.femcoders.tico.exception.BadRequestException;
import com.femcoders.tico.exception.ConflictException;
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
                1L, "Employee Test", null, null,
                Set.of(), null, null, null, null, null, 0L);
    }

    private Label label(Long id, Boolean active) {
        Label l = new Label();
        l.setId(id);
        l.setName("Label " + id);
        l.setIsActive(active);
        return l;
    }

    private void lenientCreateStubs(TicketCreateRequest request) {
        lenient().when(authService.getAuthenticatedUser()).thenReturn(employee);
        lenient().when(ticketMapper.toEntity(request)).thenReturn(ticket);
    }

    private void assertCreateRefusedWithNothingSaved(TicketCreateRequest request, String... idsInMessage) {
        lenientCreateStubs(request);

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> ticketService.createTicket(request));

        for (String id : idsInMessage) {
            assertTrue(ex.getMessage().contains(id));
        }
        verify(ticketRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
        verifyNoInteractions(notificationService);
    }

    @Test
    void whenCreateTicket_thenReturnsTicketResponse() {
        Label active = label(1L, true);
        TicketCreateRequest request = new TicketCreateRequest(
                "Titulo test", "Descripcion test larga", TicketPriority.MEDIUM, List.of(1L));

        when(authService.getAuthenticatedUser()).thenReturn(employee);
        when(ticketMapper.toEntity(request)).thenReturn(ticket);
        when(labelRepository.findAllById(List.of(1L))).thenReturn(List.of(active));
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.createTicket(request);

        assertNotNull(result);
        assertEquals("Titulo test", result.title());
        assertEquals(Set.of(active), ticket.getLabels());
        verify(ticketRepository, times(1)).save(ticket);
    }

    @Test
    void should_accept_and_attach_label_once_when_ids_are_duplicated() {
        Label active = label(1L, true);
        TicketCreateRequest request = new TicketCreateRequest(
                "Titulo test", "Descripcion test larga", TicketPriority.MEDIUM, List.of(1L, 1L));

        when(authService.getAuthenticatedUser()).thenReturn(employee);
        when(ticketMapper.toEntity(request)).thenReturn(ticket);
        lenient().when(labelRepository.findAllById(any())).thenReturn(List.of(active));
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        assertNotNull(ticketService.createTicket(request));

        assertEquals(1, ticket.getLabels().size());
        assertTrue(ticket.getLabels().contains(active));
    }

    @Test
    void should_throw_bad_request_when_label_id_does_not_exist() {
        TicketCreateRequest request = new TicketCreateRequest(
                "Titulo test", "Descripcion test larga", TicketPriority.MEDIUM, List.of(99L));
        lenient().when(labelRepository.findAllById(any())).thenReturn(List.of());

        assertCreateRefusedWithNothingSaved(request, "99");
    }

    @Test
    void should_throw_bad_request_when_label_is_inactive() {
        TicketCreateRequest request = new TicketCreateRequest(
                "Titulo test", "Descripcion test larga", TicketPriority.MEDIUM, List.of(5L));
        lenient().when(labelRepository.findAllById(any())).thenReturn(List.of(label(5L, false)));

        assertCreateRefusedWithNothingSaved(request, "5");
    }

    @Test
    void should_throw_bad_request_when_label_active_flag_is_null() {
        TicketCreateRequest request = new TicketCreateRequest(
                "Titulo test", "Descripcion test larga", TicketPriority.MEDIUM, List.of(6L));
        lenient().when(labelRepository.findAllById(any())).thenReturn(List.of(label(6L, null)));

        assertCreateRefusedWithNothingSaved(request, "6");
    }

    @Test
    void should_refuse_whole_request_when_valid_and_invalid_labels_are_mixed() {
        TicketCreateRequest request = new TicketCreateRequest(
                "Titulo test", "Descripcion test larga", TicketPriority.MEDIUM, List.of(1L, 2L, 99L));
        lenient().when(labelRepository.findAllById(any()))
                .thenReturn(List.of(label(1L, true), label(2L, false)));

        assertCreateRefusedWithNothingSaved(request, "2", "99");
    }

    @Test
    void should_throw_bad_request_when_label_ids_are_null() {
        TicketCreateRequest request = new TicketCreateRequest(
                "Titulo test", "Descripcion test larga", TicketPriority.MEDIUM, null);

        assertCreateRefusedWithNothingSaved(request);
    }

    @Test
    void should_throw_bad_request_when_label_ids_are_empty() {
        TicketCreateRequest request = new TicketCreateRequest(
                "Titulo test", "Descripcion test larga", TicketPriority.MEDIUM, List.of());

        assertCreateRefusedWithNothingSaved(request);
    }

    @Test
    void whenAssignAdmin_thenAdminIsAssigned() {
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.assignAdmin(1L, 2L, null);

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
                () -> ticketService.assignAdmin(1L, 2L, null));
    }

    @Test
    void whenAssignAdmin_withDeactivatedAdmin_thenThrowsBadRequestException() {
        admin.setDeactivated(true);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));

        assertThrows(BadRequestException.class,
                () -> ticketService.assignAdmin(1L, 2L, null));
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void should_throw_bad_request_when_assignee_is_not_admin() {
        employee.setIsActive(true);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(1L)).thenReturn(Optional.of(employee));
        lenient().when(authService.getAuthenticatedUser()).thenReturn(admin);

        assertThrows(BadRequestException.class, () -> ticketService.assignAdmin(1L, 1L, null));

        assertNull(ticket.getAssignedTo());
        assertEquals(TicketStatus.OPEN, ticket.getStatus());
        verify(ticketRepository, never()).save(any());
        verifyNoInteractions(notificationService);
    }

    @Test
    void should_move_open_ticket_to_in_progress_and_notify_when_assignee_is_active_admin() {
        User caller = new User();
        caller.setId(3L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(authService.getAuthenticatedUser()).thenReturn(caller);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        ticketService.assignAdmin(1L, 2L, null);

        assertEquals(admin, ticket.getAssignedTo());
        assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());
        verify(notificationService).create(eq(1L), eq(caller), eq(2L), anyString());
    }

    @Test
    void whenAssignAdmin_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.assignAdmin(99L, 2L, null));
    }

    @Test
    void whenAssignAdmin_withNonExistentAdmin_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.assignAdmin(1L, 99L, null));
    }

    @Test
    void whenCloseTicket_thenStatusIsClosed() {
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        ticketService.closeTicket(1L, "Mensaje de cierre", null);

        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        assertNotNull(ticket.getClosedAt());
    }

    @Test
    void whenCloseTicket_alreadyClosed_thenThrowsConflictAndDoesNothing() {
        ticket.setAssignedTo(admin);
        ticket.setStatus(TicketStatus.CLOSED);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);

        assertThrows(ConflictException.class, () -> ticketService.closeTicket(1L, "otra vez", null));

        verify(ticketRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
        verifyNoInteractions(notificationService);
    }

    @Test
    void whenCloseTicket_notClosed_thenSendsClosedEmailAndNotification() {
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        ticketService.closeTicket(1L, "Resuelto", null);

        verify(eventPublisher).publishEvent(new TicketEmailEvent("CLOSED", "employee@test.com",
                "Employee Test", ticket.getEmailSubject(), "Resuelto", 1L));
        verify(notificationService).create(eq(1L), eq(admin), eq(1L),
                startsWith("Tu ticket ha sido cerrado"));
    }

    @ParameterizedTest
    @EnumSource(TicketStatus.class)
    void whenChangeStatus_onClosedTicket_thenThrowsConflictAndDoesNothing(TicketStatus requested) {
        ticket.setAssignedTo(admin);
        ticket.setStatus(TicketStatus.CLOSED);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);

        assertThrows(ConflictException.class, () -> ticketService.changeStatus(1L, requested, null));

        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        verify(ticketRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
        verifyNoInteractions(notificationService);
    }

    @Test
    void whenChangePriority_onClosedTicket_thenThrowsConflictAndDoesNothing() {
        ticket.setAssignedTo(admin);
        ticket.setStatus(TicketStatus.CLOSED);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);

        assertThrows(ConflictException.class,
                () -> ticketService.changePriority(1L, TicketPriority.HIGH, null));

        assertEquals(TicketPriority.MEDIUM, ticket.getPriority());
        verify(ticketRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(Object.class));
        verifyNoInteractions(notificationService);
    }

    @Test
    void whenChangeStatus_onClosedTicketWithOtherAdmin_thenStillBadRequest() {
        User otherAdmin = new User();
        otherAdmin.setId(99L);
        ticket.setAssignedTo(otherAdmin);
        ticket.setStatus(TicketStatus.CLOSED);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);

        assertThrows(BadRequestException.class,
                () -> ticketService.changeStatus(1L, TicketStatus.OPEN, null));
    }

    @Test
    void whenReopenedAfterClose_thenChangesWorkAgainAndCloseSetsNewClosedAt() {
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        ticketService.closeTicket(1L, "Resuelto", null);
        assertNotNull(ticket.getClosedAt());
        ticketService.reopenTicket(1L, null);
        assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());
        assertNull(ticket.getClosedAt());

        ticketService.changeStatus(1L, TicketStatus.OPEN, null);
        ticketService.changePriority(1L, TicketPriority.HIGH, null);
        assertEquals(TicketStatus.OPEN, ticket.getStatus());
        assertEquals(TicketPriority.HIGH, ticket.getPriority());

        ticketService.closeTicket(1L, "Resuelto de nuevo", null);
        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        assertNotNull(ticket.getClosedAt());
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

        ticketService.closeTicket(1L, "Problema resuelto", null);

        assertEquals("Problema resuelto", captureSingleClosedEvent().extraParam());
    }

    @Test
    void should_publish_closed_event_with_null_message_when_closing_message_is_null() {
        stubClose();

        ticketService.closeTicket(1L, null, null);

        assertNull(captureSingleClosedEvent().extraParam());
    }

    @Test
    void should_publish_closed_event_with_null_message_when_closing_message_is_blank() {
        stubClose();

        ticketService.closeTicket(1L, "   ", null);

        assertNull(captureSingleClosedEvent().extraParam());
    }

    @Test
    void should_not_resend_old_closing_message_when_reclosing_reopened_ticket_without_message() {
        ticket.setClosingMessage("Mensaje anterior");
        stubClose();

        ticketService.closeTicket(1L, null, null);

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

        ticketService.closeTicket(1L, "Problema resuelto", null);

        verify(eventPublisher, never()).publishEvent(any(Object.class));
    }

    @Test
    void should_not_publish_event_when_ticket_already_closed() {
        ticket.setAssignedTo(admin);
        ticket.setStatus(TicketStatus.CLOSED);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);

        assertThrows(ConflictException.class, () -> ticketService.closeTicket(1L, "Problema resuelto", null));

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

        ticketService.reopenTicket(1L, null);

        assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());
        assertNull(ticket.getClosedAt());
    }

    @Test
    void whenReopenTicket_notClosed_thenThrowsBadRequestException() {
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(employee);

        assertThrows(BadRequestException.class,
                () -> ticketService.reopenTicket(1L, null));
    }

    @Test
    void should_throw_conflict_when_reopen_with_outdated_version_and_ticket_was_already_reopened() {
        ticket.setVersion(3L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(employee);

        assertThrows(ConflictException.class, () -> ticketService.reopenTicket(1L, 2L));
    }

    @Test
    void whenReopenTicket_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.reopenTicket(99L, null));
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
    void should_return_ticket_when_user_with_admin_and_employee_roles_reads_ticket_of_another_user() {
        User dualRole = new User();
        dualRole.setId(96L);
        dualRole.setRoles(Set.of(UserRole.ADMIN, UserRole.EMPLOYEE));

        when(authService.getAuthenticatedUser()).thenReturn(dualRole);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        assertEquals(ticketResponse, ticketService.getTicketById(1L));
    }

    @Test
    void whenAssignLabel_thenLabelIsAssigned() {
        Label label = new Label();
        label.setId(1L);

        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(labelRepository.findById(1L)).thenReturn(Optional.of(label));
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.assignLabel(1L, 1L, null);

        assertNotNull(result);
        assertTrue(ticket.getLabels().contains(label));
        verify(ticketRepository, times(1)).save(ticket);
    }

    @Test
    void whenAssignLabel_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.assignLabel(99L, 1L, null));
    }

    @Test
    void whenAssignLabel_withNonExistentLabel_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(labelRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.assignLabel(1L, 99L, null));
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

        TicketResponse result = ticketService.removeLabel(1L, 1L, null);

        assertNotNull(result);
        assertFalse(ticket.getLabels().contains(label));
        verify(ticketRepository, times(1)).save(ticket);
    }

    @Test
    void whenRemoveLabel_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.removeLabel(99L, 1L, null));
    }

    @Test
    void whenRemoveLabel_withNonExistentLabel_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(labelRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.removeLabel(1L, 99L, null));
    }

    @Test
    void whenChangePriority_thenPriorityIsChanged() {
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.changePriority(1L, TicketPriority.HIGH, null);

        assertNotNull(result);
        assertEquals(TicketPriority.HIGH, ticket.getPriority());
        verify(ticketRepository, times(1)).save(ticket);
        verify(eventPublisher).publishEvent(argThat((Object e) -> e instanceof TicketEmailEvent t
                && t.type().equals("PRIORITY_CHANGED")));
        verify(notificationService).create(eq(1L), eq(admin), eq(1L), startsWith("Prioridad actualizada a"));
    }

    @Test
    void whenChangePriority_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.changePriority(99L, TicketPriority.HIGH, null));
    }

    @Test
    void whenChangePriority_withDifferentAssignedAdmin_thenThrowsBadRequestException() {
        User otherAdmin = new User();
        otherAdmin.setId(99L);
        ticket.setAssignedTo(otherAdmin);

        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);

        assertThrows(BadRequestException.class,
                () -> ticketService.changePriority(1L, TicketPriority.HIGH, null));
    }

    @Test
    void whenChangeStatus_thenStatusIsChanged() {
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.changeStatus(1L, TicketStatus.IN_PROGRESS, null);

        assertNotNull(result);
        assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());
        verify(ticketRepository, times(1)).save(ticket);
        verify(eventPublisher).publishEvent(argThat((Object e) -> e instanceof TicketEmailEvent t
                && t.type().equals("STATUS_CHANGED")));
        verify(notificationService).create(eq(1L), eq(admin), eq(1L), startsWith("Estado actualizado a"));
    }

    @Test
    void whenChangeStatus_toClosed_thenStatusIsClosed() {
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        TicketResponse result = ticketService.changeStatus(1L, TicketStatus.CLOSED, null);

        assertNotNull(result);
        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        verify(ticketRepository, times(1)).save(ticket);
        verify(eventPublisher).publishEvent(new TicketEmailEvent("CLOSED", "employee@test.com",
                "Employee Test", ticket.getEmailSubject(), null, 1L));
        verify(notificationService).create(eq(1L), eq(admin), eq(1L),
                startsWith("Tu ticket ha sido cerrado"));
    }

    @Test
    void whenChangeStatus_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> ticketService.changeStatus(99L, TicketStatus.IN_PROGRESS, null));
    }

    @Test
    void whenChangeStatus_withDifferentAssignedAdmin_thenThrowsBadRequestException() {
        User otherAdmin = new User();
        otherAdmin.setId(99L);
        ticket.setAssignedTo(otherAdmin);

        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);

        assertThrows(BadRequestException.class,
                () -> ticketService.changeStatus(1L, TicketStatus.IN_PROGRESS, null));
    }

    private void assertNothingSentNorSaved() {
        verify(ticketRepository, never()).save(any());
        verifyNoInteractions(eventPublisher, notificationService);
    }

    private void givenStaleTicketForAssignedAdmin() {
        ticket.setAssignedTo(admin);
        ticket.setVersion(3L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
    }

    @Test
    void should_throw_conflict_when_assign_admin_with_outdated_version() {
        ticket.setVersion(3L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThrows(ConflictException.class, () -> ticketService.assignAdmin(1L, 2L, 2L));

        assertNull(ticket.getAssignedTo());
        assertEquals(TicketStatus.OPEN, ticket.getStatus());
        assertNothingSentNorSaved();
    }

    @Test
    void should_throw_conflict_when_assign_label_with_outdated_version() {
        ticket.setVersion(3L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThrows(ConflictException.class, () -> ticketService.assignLabel(1L, 1L, 2L));

        assertTrue(ticket.getLabels().isEmpty());
        assertNothingSentNorSaved();
    }

    @Test
    void should_throw_conflict_when_remove_label_with_outdated_version() {
        Label label = new Label();
        label.setId(1L);
        ticket.getLabels().add(label);
        ticket.setVersion(3L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThrows(ConflictException.class, () -> ticketService.removeLabel(1L, 1L, 2L));

        assertEquals(1, ticket.getLabels().size());
        assertNothingSentNorSaved();
    }

    @Test
    void should_throw_conflict_when_change_priority_with_outdated_version() {
        givenStaleTicketForAssignedAdmin();

        assertThrows(ConflictException.class,
                () -> ticketService.changePriority(1L, TicketPriority.HIGH, 2L));

        assertEquals(TicketPriority.MEDIUM, ticket.getPriority());
        assertNothingSentNorSaved();
    }

    @Test
    void should_throw_conflict_when_change_status_with_outdated_version() {
        givenStaleTicketForAssignedAdmin();

        assertThrows(ConflictException.class,
                () -> ticketService.changeStatus(1L, TicketStatus.CLOSED, 2L));

        assertEquals(TicketStatus.OPEN, ticket.getStatus());
        assertNothingSentNorSaved();
    }

    @Test
    void should_throw_conflict_when_close_ticket_with_outdated_version() {
        givenStaleTicketForAssignedAdmin();

        assertThrows(ConflictException.class, () -> ticketService.closeTicket(1L, "Cierre", 2L));

        assertEquals(TicketStatus.OPEN, ticket.getStatus());
        assertNull(ticket.getClosingMessage());
        assertNothingSentNorSaved();
    }

    @Test
    void should_throw_conflict_when_closing_an_already_closed_ticket_with_outdated_version() {
        ticket.setStatus(TicketStatus.CLOSED);
        givenStaleTicketForAssignedAdmin();

        assertThrows(ConflictException.class, () -> ticketService.closeTicket(1L, null, 2L));
    }

    @Test
    void should_throw_conflict_when_reopen_ticket_with_outdated_version() {
        ticket.setStatus(TicketStatus.CLOSED);
        givenStaleTicketForAssignedAdmin();

        assertThrows(ConflictException.class, () -> ticketService.reopenTicket(1L, 2L));

        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        assertNothingSentNorSaved();
    }

    @Test
    void should_apply_change_when_version_matches_the_ticket() {
        givenStaleTicketForAssignedAdmin();
        when(ticketRepository.save(ticket)).thenReturn(ticket);
        when(ticketMapper.toResponseDTO(ticket)).thenReturn(ticketResponse);

        ticketService.changePriority(1L, TicketPriority.HIGH, 3L);

        assertEquals(TicketPriority.HIGH, ticket.getPriority());
        verify(ticketRepository).save(ticket);
    }

    @Test
    void should_keep_the_assigned_admin_error_when_version_is_also_outdated() {
        User otherAdmin = new User();
        otherAdmin.setId(99L);
        ticket.setAssignedTo(otherAdmin);
        ticket.setVersion(3L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);

        assertThrows(BadRequestException.class,
                () -> ticketService.changeStatus(1L, TicketStatus.IN_PROGRESS, 2L));
    }

    @Test
    void should_keep_the_not_found_error_when_version_is_sent() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> ticketService.assignAdmin(99L, 2L, 5L));
    }

    private com.femcoders.tico.service.event.TicketEmailEvent publishedEmailEvent() {
        org.mockito.ArgumentCaptor<com.femcoders.tico.service.event.TicketEmailEvent> captor = org.mockito.ArgumentCaptor
                .forClass(com.femcoders.tico.service.event.TicketEmailEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        return captor.getValue();
    }

    @Test
    void should_publish_event_with_ticket_id_when_priority_changes() {
        ticket.setId(42L);
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(42L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);

        ticketService.changePriority(42L, TicketPriority.HIGH, null);

        assertEquals(42L, publishedEmailEvent().ticketId());
    }

    @Test
    void should_publish_event_with_ticket_id_when_status_changes() {
        ticket.setId(42L);
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(42L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);

        ticketService.changeStatus(42L, TicketStatus.IN_PROGRESS, null);

        assertEquals(42L, publishedEmailEvent().ticketId());
    }

    @Test
    void should_publish_event_with_ticket_id_when_status_changes_to_closed() {
        ticket.setId(42L);
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(42L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);

        ticketService.changeStatus(42L, TicketStatus.CLOSED, null);

        assertEquals(42L, publishedEmailEvent().ticketId());
    }

    @Test
    void should_publish_event_with_ticket_id_when_ticket_is_closed() {
        ticket.setId(42L);
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(42L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);

        ticketService.closeTicket(42L, "Mensaje de cierre", null);

        assertEquals(42L, publishedEmailEvent().ticketId());
    }

    @Test
    void should_publish_event_with_ticket_id_when_assigned_admin_reopens_ticket() {
        ticket.setId(42L);
        ticket.setStatus(TicketStatus.CLOSED);
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(42L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        when(ticketRepository.save(ticket)).thenReturn(ticket);

        ticketService.reopenTicket(42L, null);

        assertEquals(42L, publishedEmailEvent().ticketId());
    }

    @Test
    void should_publish_event_with_ticket_id_when_creator_reopens_ticket() {
        ticket.setId(42L);
        ticket.setStatus(TicketStatus.CLOSED);
        ticket.setAssignedTo(admin);
        when(ticketRepository.findById(42L)).thenReturn(Optional.of(ticket));
        when(authService.getAuthenticatedUser()).thenReturn(employee);
        when(ticketRepository.save(ticket)).thenReturn(ticket);

        ticketService.reopenTicket(42L, null);

        assertEquals(42L, publishedEmailEvent().ticketId());
    }
}