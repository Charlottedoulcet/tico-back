package com.femcoders.tico.service;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import com.femcoders.tico.mapper.InstantMappingUtils;

import lombok.RequiredArgsConstructor;

import com.femcoders.tico.dto.response.NotificationResponse;
import com.femcoders.tico.dto.response.NotificationSummaryResponse;
import com.femcoders.tico.entity.TicketMessage;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.exception.InvalidValueException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.repository.TicketMessageRepository;

@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {

  private static final int MAX_PAGE_SIZE = 100;

  private final TicketMessageRepository ticketMessageRepository;
  private final AuthService authService;

  @Override
  public void create(Long ticketId, User author, Long recipientId, String content) {
    TicketMessage notification = new TicketMessage();
    notification.setTicketId(ticketId);
    notification.setAuthor(author);
    notification.setRecipientId(recipientId);
    notification.setContent(content);
    ticketMessageRepository.save(notification);
  }

  @Override
  public Page<NotificationResponse> getUnread(int page, int size) {
    Pageable pageable = toPageable(page, size);
    Long userId = authService.getAuthenticatedUser().getId();
    return ticketMessageRepository.findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(userId, pageable)
        .map(this::toDTO);
  }

  @Override
  public List<NotificationResponse> getAll() {
    Long userId = authService.getAuthenticatedUser().getId();
    return ticketMessageRepository.findByRecipientIdOrderByCreatedAtDesc(userId)
        .stream()
        .map(this::toDTO)
        .toList();
  }

  @Override
  public NotificationSummaryResponse getPaginatedSummary(int page, int size) {
    Pageable pageable = toPageable(page, size);
    Long userId = authService.getAuthenticatedUser().getId();
    long unreadCount = ticketMessageRepository.countByRecipientIdAndIsReadFalse(userId);
    List<NotificationResponse> recentNotifications = ticketMessageRepository
        .findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(userId, pageable)
        .getContent()
        .stream()
        .map(this::toDTO)
        .toList();
    return new NotificationSummaryResponse(unreadCount, recentNotifications);
  }

  @Override
  public void markAsRead(Long notificationId) {
    Long userId = authService.getAuthenticatedUser().getId();
    int updated = ticketMessageRepository.markAsReadByIdAndRecipient(notificationId, userId);
    if (updated == 0) {
      throw new ResourceNotFoundException("Notificación", "id", notificationId);
    }
  }

  @Override
  public void markAllAsRead() {
    Long userId = authService.getAuthenticatedUser().getId();
    ticketMessageRepository.markAllAsReadByRecipient(userId);
  }

  private Pageable toPageable(int page, int size) {
    if (page < 0) {
      throw new InvalidValueException("La página no puede ser negativa");
    }
    if (size < 1) {
      throw new InvalidValueException("El tamaño de página debe ser al menos 1");
    }
    return PageRequest.of(page, Math.min(size, MAX_PAGE_SIZE));
  }

  private NotificationResponse toDTO(TicketMessage n) {
    return new NotificationResponse(
        n.getId(),
        n.getTicketId(),
        n.getContent(),
        n.getIsRead(),
        InstantMappingUtils.toInstant(n.getCreatedAt()));
  }
}
