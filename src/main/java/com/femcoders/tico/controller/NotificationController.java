package com.femcoders.tico.controller;

import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.femcoders.tico.dto.response.NotificationResponse;
import com.femcoders.tico.dto.response.NotificationSummaryResponse;
import com.femcoders.tico.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.web.bind.annotation.RequestParam;

@RestController
@RequestMapping("api/notifications")
@RequiredArgsConstructor
public class NotificationController {

  private final NotificationService notificationService;

  @Operation(summary = "Lista las notificaciones del usuario con su resumen")
  @ApiResponse(responseCode = "200", description = "Resumen y página de notificaciones")
  @ApiResponse(responseCode = "400", description = "Página o tamaño no válidos")
  @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
  @GetMapping
  public ResponseEntity<NotificationSummaryResponse> getPaginatedNotifications(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return ResponseEntity.ok(notificationService.getPaginatedSummary(page, size));
  }

  @Operation(summary = "Lista las notificaciones sin leer")
  @ApiResponse(responseCode = "200", description = "Página de notificaciones sin leer")
  @ApiResponse(responseCode = "400", description = "Página o tamaño no válidos")
  @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
  @GetMapping("/unread")
  public ResponseEntity<Page<NotificationResponse>> getUnread(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return ResponseEntity.ok(notificationService.getUnread(page, size));
  }

  @Operation(summary = "Marca una notificación como leída")
  @ApiResponse(responseCode = "200", description = "Notificación marcada como leída")
  @ApiResponse(responseCode = "400", description = "El id no es válido")
  @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
  @ApiResponse(responseCode = "404", description = "Notificación no encontrada")
  @PutMapping("/{id}/read")
  public ResponseEntity<Void> markAsRead(@PathVariable Long id) {
    notificationService.markAsRead(id);
    return ResponseEntity.ok().build();
  }

  @Operation(summary = "Marca todas las notificaciones como leídas")
  @ApiResponse(responseCode = "200", description = "Notificaciones marcadas como leídas")
  @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
  @PutMapping("/read-all")
  public ResponseEntity<Void> markAllAsRead() {
    notificationService.markAllAsRead();
    return ResponseEntity.ok().build();
  }

}
