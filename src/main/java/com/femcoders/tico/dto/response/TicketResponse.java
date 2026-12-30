package com.femcoders.tico.dto.response;

import java.time.Instant;
import java.util.Set;

import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;

public record TicketResponse(
        Long id,
        String title,
        String description,
        TicketStatus status,
        TicketPriority priority,
        Long createdById,
        String createdByName,
        Long assignedToId,
        String assignedToName,
        Set<LabelSummary> labels,
        String emailSubject,
        String closingMessage,
        Instant createdAt,
        Instant updatedAt,
        Instant closedAt,
        Long version) {
}