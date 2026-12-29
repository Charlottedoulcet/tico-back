package com.femcoders.tico.service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.femcoders.tico.dto.request.TicketCreateRequest;
import com.femcoders.tico.dto.response.TicketResponse;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.exception.BadRequestException;
import com.femcoders.tico.exception.ConflictException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.mapper.TicketMapper;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.service.event.TicketCreatedEvent;
import com.femcoders.tico.service.event.TicketEmailEvent;
import com.femcoders.tico.utils.TicketStatusHelper;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class TicketServiceImpl implements TicketService {

        private final TicketRepository ticketsRepository;
        private final UserRepository userRepository;
        private final LabelRepository labelRepository;
        private final TicketMapper ticketMapper;
        private final AuthService authService;
        private final ApplicationEventPublisher eventPublisher;
        private final NotificationService notificationService;

        @Override
        @Transactional
        public TicketResponse createTicket(TicketCreateRequest dto) {
                User user = authService.getAuthenticatedUser();

                Ticket ticket = ticketMapper.toEntity(dto);
                ticket.setCreatedBy(user);

                ticket.getLabels().addAll(findActiveLabels(dto.labelIds()));

                Ticket saved = ticketsRepository.save(ticket);
                ticketsRepository.flush();

                if (!user.getRoles().contains(UserRole.ADMIN)) {
                        eventPublisher.publishEvent(new TicketCreatedEvent(saved));
                        notificationService.create(
                                        saved.getId(),
                                        user,
                                        user.getId(),
                                        "Tu ticket ha sido creado: " + saved.getEmailSubject());
                }

                return ticketMapper.toResponseDTO(saved);
        }

        private List<Label> findActiveLabels(List<Long> labelIds) {
                if (labelIds == null || labelIds.isEmpty()) {
                        throw new BadRequestException("El ticket debe tener al menos una etiqueta activa");
                }

                List<Label> labels = labelRepository.findAllById(labelIds);

                Set<Long> foundIds = labels.stream().map(Label::getId).collect(Collectors.toSet());
                List<Long> missingIds = new LinkedHashSet<>(labelIds).stream()
                                .filter(id -> !foundIds.contains(id)).toList();
                List<Long> inactiveIds = labels.stream()
                                .filter(label -> !Boolean.TRUE.equals(label.getIsActive()))
                                .map(Label::getId).toList();
                if (!missingIds.isEmpty() || !inactiveIds.isEmpty()) {
                        throw new BadRequestException("Etiquetas no válidas. No encontradas: " + missingIds
                                        + ", inactivas: " + inactiveIds);
                }

                return labels;
        }

        @Override
        @Transactional(readOnly = true)
        public Page<TicketResponse> getAllTickets(Pageable pageable) {
                return ticketsRepository.findAll(pageable)
                                .map(ticketMapper::toResponseDTO);
        }

        @Override
        @Transactional(readOnly = true)
        public Page<TicketResponse> getTicketsByUser(Pageable pageable) {
                User user = authService.getAuthenticatedUser();
                return ticketsRepository.findByCreatedById(user.getId(), pageable)
                                .map(ticketMapper::toResponseDTO);
        }

        @Override
        @Transactional(readOnly = true)
        public Page<TicketResponse> getTicketsByAdmin(Pageable pageable) {
                User admin = authService.getAuthenticatedUser();
                return ticketsRepository.findByAssignedToId(admin.getId(), pageable)
                                .map(ticketMapper::toResponseDTO);
        }

        @Override
        @Transactional
        public TicketResponse assignAdmin(Long ticketId, Long adminId, Long version) {
                Ticket ticket = ticketsRepository.findById(ticketId)
                                .orElseThrow(() -> new ResourceNotFoundException("Ticket", "id", ticketId));
                checkVersion(ticket, version);

                // Same lock as demotion and deactivation: the target's role cannot change under our feet.
                userRepository.lockActiveAdmins(UserRole.ADMIN);
                User admin = userRepository.findById(adminId)
                                .orElseThrow(() -> new ResourceNotFoundException("Usuario", "id", adminId));

                if (!Boolean.TRUE.equals(admin.getIsActive()) || Boolean.TRUE.equals(admin.getDeactivated())) {
                        throw new BadRequestException("No se puede asignar el ticket a un administrador inactivo");
                }

                if (!admin.getRoles().contains(UserRole.ADMIN)) {
                        throw new BadRequestException("El usuario destino debe ser un administrador activo");
                }

                User currentUser = authService.getAuthenticatedUser();
                boolean isReassignment = ticket.getAssignedTo() != null;
                String content = isReassignment
                                ? "Te han reasignado el ticket: " + ticket.getEmailSubject()
                                : "Se te ha asignado un nuevo ticket: " + ticket.getEmailSubject();

                ticket.setAssignedTo(admin);
                if (ticket.getStatus() == TicketStatus.OPEN) {
                        ticket.setStatus(TicketStatus.IN_PROGRESS);
                }
                Ticket saved = ticketsRepository.save(ticket);
                ticketsRepository.flush();

                if (!currentUser.getId().equals(admin.getId())) {
                        notificationService.create(
                                        ticket.getId(),
                                        currentUser,
                                        admin.getId(),
                                        content);
                }

                return ticketMapper.toResponseDTO(saved);
        }

        @Override
        @Transactional
        public TicketResponse assignLabel(Long ticketId, Long labelId, Long version) {
                Ticket ticket = ticketsRepository.findById(ticketId)
                                .orElseThrow(() -> new ResourceNotFoundException("Ticket", "id", ticketId));
                checkVersion(ticket, version);

                Label label = labelRepository.findById(labelId)
                                .orElseThrow(() -> new ResourceNotFoundException("Etiqueta", "id", labelId));

                ticket.getLabels().add(label);
                Ticket saved = ticketsRepository.save(ticket);
                ticketsRepository.flush();
                return ticketMapper.toResponseDTO(saved);
        }

        @Override
        @Transactional
        public TicketResponse removeLabel(Long ticketId, Long labelId, Long version) {
                Ticket ticket = ticketsRepository.findById(ticketId)
                                .orElseThrow(() -> new ResourceNotFoundException("Ticket", "id", ticketId));
                checkVersion(ticket, version);

                Label label = labelRepository.findById(labelId)
                                .orElseThrow(() -> new ResourceNotFoundException("Etiqueta", "id", labelId));

                ticket.getLabels().remove(label);
                Ticket saved = ticketsRepository.save(ticket);
                ticketsRepository.flush();
                return ticketMapper.toResponseDTO(saved);
        }

        @Override
        @Transactional(readOnly = true)
        public TicketResponse getTicketById(Long ticketId) {
                User currentUser = authService.getAuthenticatedUser();
                Ticket ticket = ticketsRepository.findById(ticketId)
                                .orElseThrow(() -> new ResourceNotFoundException("Ticket", "id", ticketId));
                if (!isAdminOrCreator(currentUser, ticket)) {
                        throw new ResourceNotFoundException("Ticket", "id", ticketId);
                }
                return ticketMapper.toResponseDTO(ticket);
        }

        private boolean isAdminOrCreator(User user, Ticket ticket) {
                return user.getRoles().contains(UserRole.ADMIN)
                                || ticket.getCreatedBy().getId().equals(user.getId());
        }

        @Override
        @Transactional
        public TicketResponse changePriority(Long ticketId, TicketPriority priority, Long version) {
                Ticket ticket = loadTicketForAssignedAdmin(ticketId, version);
                requireNotClosed(ticket);
                User currentUser = authService.getAuthenticatedUser();

                ticket.setPriority(priority);
                Ticket saved = ticketsRepository.save(ticket);
                ticketsRepository.flush();

                boolean creatorIsAdmin = ticket.getCreatedBy().getRoles().contains(UserRole.ADMIN);
                boolean creatorDiffFromCurrent = !ticket.getCreatedBy().getId().equals(currentUser.getId());

                if (!creatorIsAdmin) {
                        eventPublisher.publishEvent(new TicketEmailEvent(
                                        "PRIORITY_CHANGED",
                                        ticket.getCreatedBy().getEmail(),
                                        ticket.getCreatedBy().getName(),
                                        ticket.getEmailSubject(),
                                        TicketStatusHelper.priorityToSpanish(priority),
                                        ticket.getId()));
                }
                if (creatorDiffFromCurrent) {
                        notificationService.create(
                                        ticket.getId(),
                                        currentUser,
                                        ticket.getCreatedBy().getId(),
                                        "Prioridad actualizada a " + TicketStatusHelper.priorityToSpanish(priority)
                                                        + ": "
                                                        + ticket.getEmailSubject());
                }

                return ticketMapper.toResponseDTO(saved);
        }

        @Override
        @Transactional
        public TicketResponse changeStatus(Long ticketId, TicketStatus status, Long version) {
                Ticket ticket = loadTicketForAssignedAdmin(ticketId, version);
                requireNotClosed(ticket);
                User currentUser = authService.getAuthenticatedUser();

                boolean creatorIsAdmin = ticket.getCreatedBy().getRoles().contains(UserRole.ADMIN);
                boolean creatorDiffFromCurrent = !ticket.getCreatedBy().getId().equals(currentUser.getId());

                if (status == TicketStatus.CLOSED) {
                        ticket.close();
                        Ticket saved = ticketsRepository.save(ticket);
                        ticketsRepository.flush();

                        if (!creatorIsAdmin) {
                                eventPublisher.publishEvent(new TicketEmailEvent(
                                                "CLOSED",
                                                ticket.getCreatedBy().getEmail(),
                                                ticket.getCreatedBy().getName(),
                                                ticket.getEmailSubject(),
                                                null,
                                        ticket.getId()));
                        }
                        if (creatorDiffFromCurrent) {
                                notificationService.create(
                                                ticket.getId(),
                                                currentUser,
                                                ticket.getCreatedBy().getId(),
                                                "Tu ticket ha sido cerrado: " + ticket.getEmailSubject());
                        }

                        return ticketMapper.toResponseDTO(saved);
                }

                ticket.setStatus(status);
                Ticket saved = ticketsRepository.save(ticket);
                ticketsRepository.flush();

                if (!creatorIsAdmin) {
                        eventPublisher.publishEvent(new TicketEmailEvent(
                                        "STATUS_CHANGED",
                                        ticket.getCreatedBy().getEmail(),
                                        ticket.getCreatedBy().getName(),
                                        ticket.getEmailSubject(),
                                        TicketStatusHelper.statusToSpanish(status),
                                        ticket.getId()));
                }
                if (creatorDiffFromCurrent) {
                        notificationService.create(
                                        ticket.getId(),
                                        currentUser,
                                        ticket.getCreatedBy().getId(),
                                        "Estado actualizado a " + TicketStatusHelper.statusToSpanish(status) + ": "
                                                        + ticket.getEmailSubject());
                }

                return ticketMapper.toResponseDTO(saved);
        }

        @Override
        @Transactional
        public TicketResponse closeTicket(Long ticketId, String closingMessage, Long version) {
                Ticket ticket = loadTicketForAssignedAdmin(ticketId, version);
                requireNotClosed(ticket);
                User currentUser = authService.getAuthenticatedUser();

                ticket.close();
                if (closingMessage != null && !closingMessage.isBlank()) {
                        ticket.setClosingMessage(closingMessage);
                }
                Ticket saved = ticketsRepository.save(ticket);
                ticketsRepository.flush();

                boolean creatorIsAdmin = ticket.getCreatedBy().getRoles().contains(UserRole.ADMIN);
                boolean creatorDiffFromCurrent = !ticket.getCreatedBy().getId().equals(currentUser.getId());

                // AC2: a closing without a message sends null, even if the ticket keeps a message from an
                // earlier closing. When a message is given, the stored value is the one sent.
                boolean hasNewMessage = closingMessage != null && !closingMessage.isBlank();
                if (!creatorIsAdmin) {
                        eventPublisher.publishEvent(new TicketEmailEvent(
                                        "CLOSED",
                                        ticket.getCreatedBy().getEmail(),
                                        ticket.getCreatedBy().getName(),
                                        ticket.getEmailSubject(),
                                        hasNewMessage ? ticket.getClosingMessage() : null,
					ticket.getId()));
                }
                if (creatorDiffFromCurrent) {
                        notificationService.create(
                                        ticket.getId(),
                                        currentUser,
                                        ticket.getCreatedBy().getId(),
                                        "Tu ticket ha sido cerrado: " + ticket.getEmailSubject());
                }

                return ticketMapper.toResponseDTO(saved);
        }

        @Override
        @Transactional
        public TicketResponse reopenTicket(Long ticketId, Long version) {
                Ticket ticket = ticketsRepository.findById(ticketId)
                                .orElseThrow(() -> new ResourceNotFoundException("Ticket", "id", ticketId));

                User currentUser = authService.getAuthenticatedUser();

                boolean isAssignedAdmin = ticket.getAssignedTo() != null
                                && ticket.getAssignedTo().getId().equals(currentUser.getId());
                boolean isCreator = ticket.getCreatedBy().getId().equals(currentUser.getId());

                if (!isAssignedAdmin && !isCreator) {
                        throw new BadRequestException(
                                        "Solo el Admin asignado o el creador del ticket pueden reactivarlo");
                }

                checkVersion(ticket, version);

                if (ticket.getStatus() != TicketStatus.CLOSED) {
                        throw new BadRequestException("El ticket no está cerrado y no puede reactivarse");
                }

                boolean creatorIsAdmin = ticket.getCreatedBy().getRoles().contains(UserRole.ADMIN);

                ticket.setStatus(TicketStatus.IN_PROGRESS);
                ticket.setClosedAt(null);
                ticket.getLabels().removeIf(label -> !Boolean.TRUE.equals(label.getIsActive()));
                Ticket saved = ticketsRepository.save(ticket);
                ticketsRepository.flush();

                if (isAssignedAdmin && !isCreator) {
                        if (!creatorIsAdmin) {
                                eventPublisher.publishEvent(new TicketEmailEvent(
                                                "REOPENED",
                                                ticket.getCreatedBy().getEmail(),
                                                ticket.getCreatedBy().getName(),
                                                ticket.getEmailSubject(),
                                                null,
                                        ticket.getId()));
                        }
                        notificationService.create(
                                        ticket.getId(),
                                        currentUser,
                                        ticket.getCreatedBy().getId(),
                                        "Tu ticket ha sido reactivado: " + ticket.getEmailSubject());
                }

                if (isCreator && !isAssignedAdmin) {
                        if (!creatorIsAdmin) {
                                eventPublisher.publishEvent(new TicketEmailEvent(
                                                "REOPENED",
                                                ticket.getCreatedBy().getEmail(),
                                                ticket.getCreatedBy().getName(),
                                                ticket.getEmailSubject(),
                                                null,
                                        ticket.getId()));
                        }
                        if (ticket.getAssignedTo() != null) {
                                notificationService.create(
                                                ticket.getId(),
                                                currentUser,
                                                ticket.getAssignedTo().getId(),
                                                "El ticket ha sido reactivado: " + ticket.getEmailSubject());
                        }
                }

                return ticketMapper.toResponseDTO(saved);
        }

        private void requireNotClosed(Ticket ticket) {
                if (ticket.getStatus() == TicketStatus.CLOSED) {
                        throw new ConflictException(
                                        "El ticket está cerrado; reábrelo antes de modificarlo");
                }
        }

        private Ticket loadTicketForAssignedAdmin(Long ticketId, Long version) {
                Ticket ticket = ticketsRepository.findById(ticketId)
                                .orElseThrow(() -> new ResourceNotFoundException("Ticket", "id", ticketId));
                User currentUser = authService.getAuthenticatedUser();
                if (ticket.getAssignedTo() != null
                                && !ticket.getAssignedTo().getId().equals(currentUser.getId())) {
                        throw new BadRequestException("Solo el admin asignado puede modificar este ticket");
                }
                checkVersion(ticket, version);
                return ticket;
        }

        private void checkVersion(Ticket ticket, Long version) {
                if (version != null && !version.equals(ticket.getVersion())) {
                        throw new ConflictException(
                                        "El ticket ha sido modificado por otra persona. Recarga el ticket e inténtalo de nuevo");
                }
        }
        
        


}
