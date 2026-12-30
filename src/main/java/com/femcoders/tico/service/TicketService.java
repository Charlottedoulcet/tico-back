package com.femcoders.tico.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.femcoders.tico.dto.request.TicketCreateRequest;
import com.femcoders.tico.dto.request.TicketFilterRequest;
import com.femcoders.tico.dto.response.TicketResponse;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;

public interface TicketService {

    public TicketResponse createTicket(TicketCreateRequest dto);

    public Page<TicketResponse> getAllTickets(TicketFilterRequest filter, Pageable pageable);

    public Page<TicketResponse> getTicketsByUser(TicketFilterRequest filter, Pageable pageable);

    public Page<TicketResponse> getTicketsByAdmin(TicketFilterRequest filter, Pageable pageable);

    public TicketResponse assignAdmin(Long ticketId, Long adminId, Long version);

    public TicketResponse assignLabel(Long ticketId, Long labelId, Long version);

    public TicketResponse removeLabel(Long ticketId, Long labelId, Long version);

    public TicketResponse changePriority(Long ticketId, TicketPriority priority, Long version);

    public TicketResponse closeTicket(Long ticketId, String closingMessage, Long version);

    public TicketResponse getTicketById(Long ticketId);

    public TicketResponse changeStatus(Long ticketId, TicketStatus status, Long version);

    public TicketResponse reopenTicket(Long ticketId, Long version);
}