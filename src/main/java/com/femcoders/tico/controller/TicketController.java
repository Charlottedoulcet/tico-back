package com.femcoders.tico.controller;

import java.beans.PropertyEditorSupport;
import java.util.List;
import java.util.Objects;

import org.springframework.beans.propertyeditors.CustomNumberEditor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;

import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.femcoders.tico.dto.request.AssignAdminRequest;
import com.femcoders.tico.dto.request.ChangePriorityRequest;
import com.femcoders.tico.dto.request.ChangeStatusRequest;
import com.femcoders.tico.dto.request.CloseTicketRequest;
import com.femcoders.tico.dto.request.TicketCreateRequest;
import com.femcoders.tico.dto.request.TicketFilterRequest;
import com.femcoders.tico.dto.response.TicketResponse;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.service.TicketService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("api/tickets")
@RequiredArgsConstructor
public class TicketController {

    private final TicketService ticketsService;

    // A blank value (for example "%20%20") counts as a missing parameter, not as a conversion error.
    @InitBinder
    void treatBlankParametersAsMissing(WebDataBinder binder) {
        binder.registerCustomEditor(Long.class, new CustomNumberEditor(Long.class, true));
        binder.registerCustomEditor(TicketStatus.class, blankAsNullEnumEditor(TicketStatus.class));
        binder.registerCustomEditor(TicketPriority.class, blankAsNullEnumEditor(TicketPriority.class));
    }

    private static <E extends Enum<E>> PropertyEditorSupport blankAsNullEnumEditor(Class<E> type) {
        return new PropertyEditorSupport() {
            @Override
            public void setAsText(String text) {
                setValue(StringUtils.hasText(text) ? Enum.valueOf(type, text.trim()) : null);
            }
        };
    }

    // A blank element of the status list is bound as null; it counts as missing.
    private static List<TicketStatus> withoutBlanks(List<TicketStatus> statuses) {
        if (statuses == null) {
            return null;
        }
        List<TicketStatus> present = statuses.stream().filter(Objects::nonNull).toList();
        return present.isEmpty() ? null : present;
    }

    @Operation(summary = "Create a ticket")
    @ApiResponse(responseCode = "201", description = "Ticket created")
    @ApiResponse(responseCode = "400", description = "Invalid data or labels")
    @ApiResponse(responseCode = "401", description = "Invalid or expired token")
    @PostMapping
    public ResponseEntity<TicketResponse> createTicket(
            @Valid @RequestBody TicketCreateRequest dto) {
        TicketResponse response = ticketsService.createTicket(dto);
        return new ResponseEntity<>(response, HttpStatus.CREATED);
    }

    @Operation(summary = "List all tickets, with optional filters (several statuses, unassigned); priority and status sort in business order")
    @ApiResponse(responseCode = "200", description = "Page of tickets")
    @ApiResponse(responseCode = "400", description = "A filter value is invalid, for example an unknown status in the list")
    @ApiResponse(responseCode = "401", description = "Invalid or expired token")
    @ApiResponse(responseCode = "403", description = "The caller is not an admin")
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Page<TicketResponse>> getAllTickets(
            @RequestParam(required = false) List<TicketStatus> status,
            @RequestParam(required = false) TicketPriority priority,
            @RequestParam(required = false) Long labelId,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean unassigned,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(ticketsService.getAllTickets(
                new TicketFilterRequest(withoutBlanks(status), priority, labelId, assigneeId, search, unassigned), pageable));
    }

    @Operation(summary = "List the tickets created by the caller, with optional filters (several statuses, unassigned); priority and status sort in business order")
    @ApiResponse(responseCode = "200", description = "Page of tickets")
    @ApiResponse(responseCode = "400", description = "A filter value is invalid, for example an unknown status in the list")
    @ApiResponse(responseCode = "401", description = "Invalid or expired token")
    @GetMapping("/my-tickets")
    public ResponseEntity<Page<TicketResponse>> getMyTickets(
            @RequestParam(required = false) List<TicketStatus> status,
            @RequestParam(required = false) TicketPriority priority,
            @RequestParam(required = false) Long labelId,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean unassigned,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(ticketsService.getTicketsByUser(
                new TicketFilterRequest(withoutBlanks(status), priority, labelId, assigneeId, search, unassigned), pageable));
    }

    @Operation(summary = "List the tickets assigned to the caller, with optional filters (several statuses, unassigned); priority and status sort in business order")
    @ApiResponse(responseCode = "200", description = "Page of tickets")
    @ApiResponse(responseCode = "400", description = "A filter value is invalid, for example an unknown status in the list")
    @ApiResponse(responseCode = "401", description = "Invalid or expired token")
    @GetMapping("/assigned")
    public ResponseEntity<Page<TicketResponse>> getAssignedTickets(
            @RequestParam(required = false) List<TicketStatus> status,
            @RequestParam(required = false) TicketPriority priority,
            @RequestParam(required = false) Long labelId,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean unassigned,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(ticketsService.getTicketsByAdmin(
                new TicketFilterRequest(withoutBlanks(status), priority, labelId, assigneeId, search, unassigned), pageable));
    }

    @Operation(summary = "Assign an admin to a ticket")
    @ApiResponse(responseCode = "200", description = "Ticket updated")
    @ApiResponse(responseCode = "409", description = "The sent version is outdated or the ticket was changed by someone else")
    @ApiResponse(responseCode = "400", description = "Invalid data or the target is not an active admin")
    @ApiResponse(responseCode = "401", description = "Invalid or expired token")
    @ApiResponse(responseCode = "403", description = "The caller is not an admin")
    @ApiResponse(responseCode = "404", description = "Ticket not found")
    @PatchMapping("/{id}/assign-admin")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<TicketResponse> assignAdmin(
            @PathVariable Long id,
            @Valid @RequestBody AssignAdminRequest dto) {
        return new ResponseEntity<>(ticketsService.assignAdmin(id, dto.adminId(), dto.version()), HttpStatus.OK);
    }

    @Operation(summary = "Change the priority of a ticket")
    @ApiResponse(responseCode = "200", description = "Ticket updated")
    @ApiResponse(responseCode = "409", description = "The sent version is outdated or the ticket was changed by someone else")
    @ApiResponse(responseCode = "400", description = "Invalid data or the caller is not the assigned admin")
    @ApiResponse(responseCode = "401", description = "Invalid or expired token")
    @ApiResponse(responseCode = "403", description = "The caller is not an admin")
    @ApiResponse(responseCode = "404", description = "Ticket not found")
    @PatchMapping("/{id}/priority")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<TicketResponse> changePriority(
            @PathVariable Long id,
            @Valid @RequestBody ChangePriorityRequest dto) {
        return new ResponseEntity<>(ticketsService.changePriority(id, dto.priority(), dto.version()), HttpStatus.OK);
    }

    @Operation(summary = "Change the status of a ticket")
    @ApiResponse(responseCode = "200", description = "Ticket updated")
    @ApiResponse(responseCode = "409", description = "The sent version is outdated or the ticket was changed by someone else")
    @ApiResponse(responseCode = "400", description = "Invalid data or the caller is not the assigned admin")
    @ApiResponse(responseCode = "401", description = "Invalid or expired token")
    @ApiResponse(responseCode = "403", description = "The caller is not an admin")
    @ApiResponse(responseCode = "404", description = "Ticket not found")
    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<TicketResponse> changeStatus(
            @PathVariable Long id,
            @Valid @RequestBody ChangeStatusRequest dto) {
        return new ResponseEntity<>(ticketsService.changeStatus(id, dto.status(), dto.version()), HttpStatus.OK);
    }

    @Operation(summary = "Close a ticket")
    @ApiResponse(responseCode = "200", description = "Ticket updated")
    @ApiResponse(responseCode = "409", description = "The sent version is outdated or the ticket was changed by someone else")
    @ApiResponse(responseCode = "400", description = "Invalid data or the caller is not the assigned admin")
    @ApiResponse(responseCode = "401", description = "Invalid or expired token")
    @ApiResponse(responseCode = "403", description = "The caller is not an admin")
    @ApiResponse(responseCode = "404", description = "Ticket not found")
    @PatchMapping("/{id}/close")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<TicketResponse> closeTicket(
            @PathVariable Long id,
            @Valid @RequestBody CloseTicketRequest dto) {
        return new ResponseEntity<>(ticketsService.closeTicket(id, dto.closingMessage(), dto.version()), HttpStatus.OK);
    }

    @Operation(summary = "Reopen a ticket")
    @ApiResponse(responseCode = "200", description = "Ticket updated")
    @ApiResponse(responseCode = "409", description = "The sent version is outdated or the ticket was changed by someone else")
    @ApiResponse(responseCode = "400", description = "The ticket is not closed or the caller is not its creator or assigned admin")
    @ApiResponse(responseCode = "401", description = "Invalid or expired token")
    @ApiResponse(responseCode = "404", description = "Ticket not found")
    @PatchMapping("/{id}/reopen")
    public ResponseEntity<TicketResponse> reopenTicket(@PathVariable Long id,
            @RequestParam(required = false) Long version) {
        return new ResponseEntity<>(ticketsService.reopenTicket(id, version), HttpStatus.OK);
    }

    @Operation(summary = "Add a label to a ticket")
    @ApiResponse(responseCode = "200", description = "Ticket updated")
    @ApiResponse(responseCode = "409", description = "The sent version is outdated or the ticket was changed by someone else")
    @ApiResponse(responseCode = "400", description = "Invalid label or the caller is not the assigned admin")
    @ApiResponse(responseCode = "401", description = "Invalid or expired token")
    @ApiResponse(responseCode = "403", description = "The caller is not an admin")
    @ApiResponse(responseCode = "404", description = "Ticket or label not found")
    @PostMapping("/{id}/labels/{labelId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<TicketResponse> assignLabel(
            @PathVariable Long id,
            @PathVariable Long labelId,
            @RequestParam(required = false) Long version) {
        return new ResponseEntity<>(ticketsService.assignLabel(id, labelId, version), HttpStatus.OK);
    }

    @Operation(summary = "Remove a label from a ticket")
    @ApiResponse(responseCode = "200", description = "Ticket updated")
    @ApiResponse(responseCode = "409", description = "The sent version is outdated or the ticket was changed by someone else")
    @ApiResponse(responseCode = "400", description = "The ticket must keep an active label or the caller is not the assigned admin")
    @ApiResponse(responseCode = "401", description = "Invalid or expired token")
    @ApiResponse(responseCode = "403", description = "The caller is not an admin")
    @ApiResponse(responseCode = "404", description = "Ticket or label not found")
    @DeleteMapping("/{id}/labels/{labelId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<TicketResponse> removeLabel(
            @PathVariable Long id,
            @PathVariable Long labelId,
            @RequestParam(required = false) Long version) {
        return new ResponseEntity<>(ticketsService.removeLabel(id, labelId, version), HttpStatus.OK);
    }

    @Operation(summary = "Get the detail of a ticket")
    @ApiResponse(responseCode = "200", description = "Ticket detail")
    @ApiResponse(responseCode = "400", description = "The id is not valid")
    @ApiResponse(responseCode = "401", description = "Invalid or expired token")
    @ApiResponse(responseCode = "404", description = "Ticket not found, or the caller is neither admin nor creator")
    @GetMapping("/{id}/detail")
    public ResponseEntity<TicketResponse> getTicketById(@PathVariable Long id) {
        return new ResponseEntity<>(ticketsService.getTicketById(id), HttpStatus.OK);
    }
}
