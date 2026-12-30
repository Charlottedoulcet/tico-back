package com.femcoders.tico.controller;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.femcoders.tico.dto.request.TicketMessageRequest;
import com.femcoders.tico.dto.response.TicketMessageResponse;
import com.femcoders.tico.service.TicketMessageService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/tickets/{ticketId}/messages")
public class TicketMessageController {

    private final TicketMessageService ticketMessageService;

    public TicketMessageController(TicketMessageService ticketMessageService) {
        this.ticketMessageService = ticketMessageService;
    }

    @Operation(summary = "Lista los mensajes de un ticket")
    @ApiResponse(responseCode = "200", description = "Página de mensajes")
    @ApiResponse(responseCode = "400", description = "El id del ticket o un parámetro de página no es válido")
    @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
    @ApiResponse(responseCode = "403", description = "No tienes acceso a los mensajes de este ticket")
    @ApiResponse(responseCode = "404", description = "Ticket no encontrado")
    @GetMapping
    public ResponseEntity<Page<TicketMessageResponse>> getMessages(
            @PathVariable Long ticketId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(ticketMessageService.getMessagesByTicketId(ticketId, pageable));
    }

    @Operation(summary = "Añade un mensaje a un ticket")
    @ApiResponse(responseCode = "201", description = "Mensaje creado")
    @ApiResponse(responseCode = "400", description = "Datos no válidos o el usuario no es el admin asignado")
    @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
    @ApiResponse(responseCode = "403", description = "Solo el creador del ticket puede responder en él")
    @ApiResponse(responseCode = "404", description = "Ticket no encontrado")
    @PostMapping
    public ResponseEntity<TicketMessageResponse> createMessage(
            @PathVariable Long ticketId,
            @Valid @RequestBody TicketMessageRequest message) {
        TicketMessageResponse saved = ticketMessageService.createMessage(ticketId, message);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    

}
