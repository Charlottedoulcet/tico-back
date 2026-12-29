package com.femcoders.tico.service;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

import com.femcoders.tico.dto.request.TicketMessageRequest;
import com.femcoders.tico.dto.response.TicketMessageResponse;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.TicketMessage;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.exception.BadRequestException;
import com.femcoders.tico.exception.ForbiddenActionException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.mapper.TicketMessageMapper;
import com.femcoders.tico.repository.TicketMessageRepository;
import com.femcoders.tico.repository.TicketRepository;

@Service
@RequiredArgsConstructor
public class TicketMessageServiceImpl implements TicketMessageService {

    private final TicketMessageRepository ticketMessageRepository;
    private final TicketMessageMapper ticketMessageMapper;
    private final TicketRepository ticketRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuthService authService;
    private final NotificationService notificationService;

    @Override
    public Page<TicketMessageResponse> getMessagesByTicketId(Long ticketId, Pageable pageable) {
        User currentUser = authService.getAuthenticatedUser();
        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", "id", ticketId));
        if (!ServiceRules.isAdminOrCreator(currentUser, ticket)) {
            throw new ForbiddenActionException("No tienes acceso a los mensajes de este ticket");
        }
        return ticketMessageRepository.findByTicketIdAndRecipientIdIsNullOrderByCreatedAtDesc(ticketId, pageable)
                .map(ticketMessageMapper::toResponseDTO);
    }

    @Override
    @Transactional
    public TicketMessageResponse createMessage(Long ticketId, TicketMessageRequest dto) {
        User currentUser = authService.getAuthenticatedUser();
        Ticket ticket = loadTicketForAuthorizedUser(ticketId, currentUser);

        TicketMessage message = ticketMessageMapper.toEntity(dto);
        message.setTicketId(ticketId);
        message.setAuthor(currentUser);
        TicketMessage saved = ticketMessageRepository.save(message);

        boolean authorIsAssignedAdmin = ticket.getAssignedTo() != null
                && ticket.getAssignedTo().getId().equals(currentUser.getId());
        boolean authorIsCreator = ticket.getCreatedBy().getId().equals(currentUser.getId());

        if (authorIsAssignedAdmin && !authorIsCreator) {
            ServiceRules.notifyTicket(eventPublisher, notificationService, ticket, currentUser, "NEW_MESSAGE",
                    saved.getContent(), ticket.getCreatedBy(),
                    "Nueva respuesta en tu ticket: " + ticket.getEmailSubject());
        }

        if (authorIsCreator && !authorIsAssignedAdmin) {
            ServiceRules.notifyTicket(eventPublisher, notificationService, ticket, currentUser, null, null,
                    ticket.getAssignedTo(), "Nueva respuesta en el ticket: " + ticket.getEmailSubject());
        }

        return ticketMessageMapper.toResponseDTO(saved);
    }

    private Ticket loadTicketForAuthorizedUser(Long ticketId, User currentUser) {
        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", "id", ticketId));
        if (!ServiceRules.isAdminOrCreator(currentUser, ticket)) {
            throw new ForbiddenActionException("Solo el creador del ticket puede responder en él");
        }
        if (currentUser.getRoles().contains(UserRole.ADMIN)
                && ticket.getAssignedTo() != null
                && !ticket.getAssignedTo().getId().equals(currentUser.getId())) {
            throw new BadRequestException("Solo el admin asignado puede escribir en este ticket");
        }
        return ticket;
    }
}
