package com.femcoders.tico.service;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import com.femcoders.tico.dto.request.LabelRequest;
import com.femcoders.tico.dto.response.LabelResponse;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.exception.BadRequestException;
import com.femcoders.tico.exception.ConflictException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.mapper.LabelMapper;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketRepository;

@ExtendWith(MockitoExtension.class)
class LabelServiceImplTest {

    @Mock
    private LabelRepository labelRepository;

    @Mock
    private LabelMapper labelMapper;

    @Mock
    private TicketRepository ticketRepository;

    @InjectMocks
    private LabelServiceImpl labelService;

    private Label mockLabel;
    private LabelRequest mockRequest;
    private LabelResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockLabel = new Label();
        mockLabel.setId(1L);
        mockLabel.setName("Software");
        mockLabel.setColor("#ff0000");
        mockLabel.setIsActive(true);

        mockRequest = new LabelRequest("Software", "#ff0000");

        mockResponse = new LabelResponse(1L, "Software", "#ff0000", null, true, 0L, 0L);
    }
    private Ticket createActiveTicket() {
    Ticket ticket = new Ticket();
    ticket.setStatus(TicketStatus.OPEN);
    return ticket;
}


    @Test
    void createLabel_ShouldReturnLabel_WhenCreatedSuccessfully() {

        when(labelRepository.existsByNameIgnoreCase("Software")).thenReturn(false);
        when(labelMapper.toEntity(mockRequest)).thenReturn(mockLabel);
        when(labelRepository.save(mockLabel)).thenReturn(mockLabel);
        when(labelMapper.toResponseDto(mockLabel, 0L, 0L)).thenReturn(mockResponse);

        LabelResponse result = labelService.createLabel(mockRequest);

        assertNotNull(result);
        assertEquals("Software", result.name());
    }

    @Test
    void createLabel_ShouldThrowException_WhenLabelAlreadyExists() {

        when(labelRepository.existsByNameIgnoreCase("Software")).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class, ()
                -> labelService.createLabel(mockRequest)
        );

        assertEquals("Ya existe una etiqueta con ese nombre.", ex.getMessage());
        verify(labelRepository, never()).save(any());
    }

    @Test
    void updateLabel_ShouldThrowConflict_WhenNameBelongsToAnotherLabel() {

        when(labelRepository.findById(1L)).thenReturn(Optional.of(mockLabel));
        when(labelRepository.existsByNameIgnoreCaseAndIdNot("Software", 1L)).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class, ()
                -> labelService.updateLabel(1L, mockRequest)
        );

        assertEquals("Ya existe una etiqueta con ese nombre.", ex.getMessage());
        verify(labelMapper, never()).updateEntity(any(), any());
        verify(labelRepository, never()).save(any());
    }

    @Test
    void updateLabel_ShouldThrowException_WhenLabelNotFound() {

        when(labelRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, ()
                -> labelService.updateLabel(99L, mockRequest)
        );
    }

    @Test
    void deactivateLabel_ShouldThrowException_WhenHasActiveTickets() {

        when(labelRepository.findById(1L)).thenReturn(Optional.of(mockLabel));
        when(ticketRepository.existsNonClosedByLabelId(1L)).thenReturn(true);
        assertThrows(BadRequestException.class, ()
                -> labelService.deactivateLabel(1L)
        );
    }

    @Test
    void filterLabelsByName_ShouldReturnLabelsWithCountsFromRepository_WhenNameMatches() {
        Pageable pageable = PageRequest.of(0, 20);
        // getTickets() would fail if the service used it (no session outside a transaction)
        Label label = new Label() {
            @Override
            public Set<Ticket> getTickets() {
                throw new IllegalStateException("tickets must not be loaded");
            }
        };
        label.setId(1L);
        label.setName("Software");
        label.setColor("#ff0000");
        label.setIsActive(true);

        when(labelRepository.findByNameContainingIgnoreCase("soft", pageable))
                .thenReturn(new PageImpl<>(List.of(label), pageable, 1));
        when(ticketRepository.countTicketsGroupedByLabelAndStatus()).thenReturn(List.of(
                new Object[]{1L, TicketStatus.OPEN, 2L},
                new Object[]{1L, TicketStatus.CLOSED, 3L}));

        Page<LabelResponse> result = labelService.filterLabelsByName("soft", pageable);

        assertEquals(1, result.getContent().size());
        LabelResponse response = result.getContent().get(0);
        assertEquals(Long.valueOf(1L), response.id());
        assertEquals("Software", response.name());
        assertEquals("#ff0000", response.color());
        assertEquals(Long.valueOf(2L), response.activeTickets());
        assertEquals(Long.valueOf(3L), response.closedTickets());
    }

    @Test
    void filterLabelsByName_ShouldReturnEmptyPage_WhenNoLabelMatches() {
        Pageable pageable = PageRequest.of(0, 20);
        when(labelRepository.findByNameContainingIgnoreCase("xyz", pageable))
                .thenReturn(Page.empty(pageable));

        Page<LabelResponse> result = labelService.filterLabelsByName("xyz", pageable);

        assertTrue(result.isEmpty());
    }
}
