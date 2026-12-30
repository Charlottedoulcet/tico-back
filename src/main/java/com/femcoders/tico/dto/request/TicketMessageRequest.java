package com.femcoders.tico.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TicketMessageRequest(

        @NotNull(message = "Se requiere el ticket")
        Long ticketId,

        @NotBlank(message = "Se requiere el mensaje") @Size(max = 2000, message = "El mensaje no puede superar los 2000 caracteres")
        String content

) {
}