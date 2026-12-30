package com.femcoders.tico.dto.response;

import java.time.Instant;
import java.util.Set;

public record CreateUserResponse(
        Long id,
        String name,
        String email,
        Set<String> roles,
        Boolean isActive,
        long openTickets,
        Instant createdAt,
        Boolean deactivated,
        boolean activationEmailSent,
        String message
        ) {

}
