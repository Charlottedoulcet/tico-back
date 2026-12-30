package com.femcoders.tico.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

import com.femcoders.tico.dto.response.LabelTicketCountsResponse;
import com.femcoders.tico.mapper.InstantMappingUtils;
import com.femcoders.tico.dto.request.LabelRequest;
import com.femcoders.tico.dto.response.LabelResponse;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.exception.BadRequestException;
import com.femcoders.tico.exception.ConflictException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.mapper.LabelMapper;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketRepository;

@Service
@RequiredArgsConstructor
public class LabelServiceImpl implements LabelService {

  private final LabelRepository labelRepository;
  private final LabelMapper labelMapper;
  private final TicketRepository ticketRepository;

  private static final String NAME_TAKEN = "Ya existe una etiqueta con ese nombre.";

  @Override
  @Transactional
  public LabelResponse createLabel(LabelRequest dto) {

    if (labelRepository.existsByNameIgnoreCase(dto.name())) {
      throw new ConflictException(NAME_TAKEN);
    }
    Label labelEntity = labelMapper.toEntity(dto);

    Label savedLabel = saveAndFlushOrConflict(labelEntity);

    return toResponse(savedLabel, 0L, 0L);
  }

  @Override
  @Transactional(readOnly = true)
  public Page<LabelResponse> getAllLabels(Pageable pageable) {
    return toResponsesWithCounts(labelRepository.findAll(pageable));
  }

  private Page<LabelResponse> toResponsesWithCounts(Page<Label> labels) {
    LabelTicketCountsResponse counts = LabelTicketCountsResponse.from(
        ticketRepository.countTicketsGroupedByLabelAndStatus());
    return labels.map(label -> toResponse(label, counts.activeFor(label.getId()), counts.closedFor(label.getId())));
  }

  @Override
  @Transactional(readOnly = true)
  public List<LabelResponse> getActiveLabels() {
    LabelTicketCountsResponse counts = LabelTicketCountsResponse.from(
        ticketRepository.countTicketsGroupedByLabelAndStatus());
    return labelRepository.findByIsActiveTrue().stream()
        .map(label -> toResponse(label, counts.activeFor(label.getId()), counts.closedFor(label.getId())))
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public Page<LabelResponse> filterLabelsByName(String name, Pageable pageable) {
    return toResponsesWithCounts(labelRepository.findByNameContainingIgnoreCase(name, pageable));
  }

  @Override
  @Transactional
  public LabelResponse updateLabel(Long id, LabelRequest dto) {
    Label label = labelRepository.findById(id)
        .orElseThrow(() -> new ResourceNotFoundException("Etiqueta", "id", id));
    if (labelRepository.existsByNameIgnoreCaseAndIdNot(dto.name(), id)) {
      throw new ConflictException(NAME_TAKEN);
    }
    labelMapper.updateEntity(dto, label);
    return toResponseWithCounts(saveAndFlushOrConflict(label));
  }

  @Override
  @Transactional
  public void deactivateLabel(Long id) {
    Label label = labelRepository.findById(id)
        .orElseThrow(() -> new ResourceNotFoundException("Etiqueta", "id", id));

    if (ticketRepository.existsNonClosedByLabelId(id)) {
      throw new BadRequestException("La etiqueta está en uso por tickets activos. No se puede desactivar.");
    }

    label.setIsActive(false);
    labelRepository.save(label);
  }

  @Override
  @Transactional
  public LabelResponse activateLabel(Long id) {
    Label label = labelRepository.findById(id)
        .orElseThrow(() -> new ResourceNotFoundException("Etiqueta", "id", id));
    label.setIsActive(true);
    label.setUpdatedAt(LocalDateTime.now());
    return toResponseWithCounts(labelRepository.save(label));
  }

  // Two requests can pass the name pre-check together; the unique index on lower(name) refuses the second.
  // The name is the only unique column written here, so a violation means the name is taken.
  private Label saveAndFlushOrConflict(Label label) {
    try {
      return labelRepository.saveAndFlush(label);
    } catch (DataIntegrityViolationException e) {
      throw new ConflictException(NAME_TAKEN);
    }
  }

  private LabelResponse toResponseWithCounts(Label label) {
    LabelTicketCountsResponse counts = LabelTicketCountsResponse.from(
        ticketRepository.countTicketsByStatusForLabel(label.getId()));
    return toResponse(label, counts.activeFor(label.getId()), counts.closedFor(label.getId()));
  }

  private LabelResponse toResponse(Label label, long activeTickets, long closedTickets) {
    return new LabelResponse(
        label.getId(),
        label.getName(),
        label.getColor(),
        InstantMappingUtils.toInstant(label.getCreatedAt()),
        label.getIsActive(),
        activeTickets,
        closedTickets);
  }

}
