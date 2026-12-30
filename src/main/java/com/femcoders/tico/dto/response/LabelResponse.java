package com.femcoders.tico.dto.response;

import java.time.Instant;

public record LabelResponse(
        Long id,
        String name,
        String color,
        Instant createdAt,
        Boolean active,
        Long activeTickets,
        Long closedTickets) {

}
