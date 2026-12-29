package com.femcoders.tico.dto.request;

import java.util.List;

import com.femcoders.tico.enums.TicketPriority;
import java.util.List;

import com.femcoders.tico.enums.TicketStatus;

public record TicketFilterRequest(
        List<TicketStatus> status,
        TicketPriority priority,
        Long labelId,
        Long assigneeId,
        String search,
        Boolean unassigned
) {

    /** Single-status form, kept for callers that filter by one status and not by assignment. */
    public TicketFilterRequest(TicketStatus status, TicketPriority priority, Long labelId, Long assigneeId,
            String search) {
        this(status == null ? null : List.of(status), priority, labelId, assigneeId, search, null);
    }
}
