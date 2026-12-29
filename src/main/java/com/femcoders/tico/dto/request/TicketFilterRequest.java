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
) {}
