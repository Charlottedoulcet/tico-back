package com.femcoders.tico.dto.response;

import java.time.Instant;

public record TicketMessageResponse(
        Long id,
        Long ticketId,
        String authorName,
        String content,
        Boolean isRead,
        Instant createdAt,
        Long recipientId) {
}