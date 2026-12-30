package com.femcoders.tico.controller;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.femcoders.tico.dto.request.LabelRequest;
import com.femcoders.tico.dto.response.LabelResponse;
import com.femcoders.tico.service.LabelService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("api/labels")
@RequiredArgsConstructor
public class LabelController {

    private final LabelService labelService;

    @Operation(summary = "Crea una etiqueta")
    @ApiResponse(responseCode = "201", description = "Etiqueta creada")
    @ApiResponse(responseCode = "400", description = "Datos no válidos")
    @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
    @ApiResponse(responseCode = "403", description = "No tienes permiso para realizar esta acción")
    @ApiResponse(responseCode = "409", description = "Ya existe una etiqueta con ese nombre")
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<LabelResponse> createLabel(@Valid @RequestBody LabelRequest dto) {
        return new ResponseEntity<>(labelService.createLabel(dto), HttpStatus.CREATED);
    }

    @Operation(summary = "Lista todas las etiquetas")
    @ApiResponse(responseCode = "200", description = "Página de etiquetas")
    @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
    @GetMapping
    public ResponseEntity<Page<LabelResponse>> getAllLabels(
            @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return ResponseEntity.ok(labelService.getAllLabels(pageable));
    }

    @Operation(summary = "Lista las etiquetas activas")
    @ApiResponse(responseCode = "200", description = "Etiquetas activas")
    @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
    @GetMapping("/active")
    public ResponseEntity<List<LabelResponse>> getActiveLabels() {
        return ResponseEntity.ok(labelService.getActiveLabels());
    }

    @Operation(summary = "Busca etiquetas por nombre")
    @ApiResponse(responseCode = "200", description = "Página de etiquetas")
    @ApiResponse(responseCode = "400", description = "Falta el nombre o algún parámetro no es válido")
    @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
    @GetMapping("/filter")
    public ResponseEntity<Page<LabelResponse>> searchLabels(
            @RequestParam String name,
            @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return ResponseEntity.ok(labelService.filterLabelsByName(name, pageable));
    }

    @Operation(summary = "Actualiza una etiqueta")
    @ApiResponse(responseCode = "200", description = "Etiqueta actualizada")
    @ApiResponse(responseCode = "400", description = "Datos no válidos")
    @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
    @ApiResponse(responseCode = "403", description = "No tienes permiso para realizar esta acción")
    @ApiResponse(responseCode = "404", description = "Etiqueta no encontrada")
    @ApiResponse(responseCode = "409", description = "Ya existe una etiqueta con ese nombre")
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<LabelResponse> updateLabel(
            @PathVariable Long id,
            @Valid @RequestBody LabelRequest dto) {
        return ResponseEntity.ok(labelService.updateLabel(id, dto));
    }

    @Operation(summary = "Desactiva una etiqueta")
    @ApiResponse(responseCode = "204", description = "Etiqueta desactivada")
    @ApiResponse(responseCode = "400", description = "La etiqueta está en uso por tickets activos")
    @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
    @ApiResponse(responseCode = "403", description = "No tienes permiso para realizar esta acción")
    @ApiResponse(responseCode = "404", description = "Etiqueta no encontrada")
    @PatchMapping("/{id}/deactivate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deactivateLabel(@PathVariable Long id) {
        labelService.deactivateLabel(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Activa una etiqueta")
    @ApiResponse(responseCode = "200", description = "Etiqueta activada")
    @ApiResponse(responseCode = "400", description = "El id no es válido")
    @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
    @ApiResponse(responseCode = "403", description = "No tienes permiso para realizar esta acción")
    @ApiResponse(responseCode = "404", description = "Etiqueta no encontrada")
    @PatchMapping("/{id}/activate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<LabelResponse> activateLabel(@PathVariable Long id) {
        return ResponseEntity.ok(labelService.activateLabel(id));
    }
}
