package com.femcoders.tico.dto.response;

import java.time.Instant;

public record NotificationResponse(
    Long id,
    Long ticketId,
    String content,
    Boolean isRead,
    Instant createdAt) {

}
