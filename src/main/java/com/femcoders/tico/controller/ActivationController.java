package com.femcoders.tico.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.femcoders.tico.dto.request.ActivationRequest;
import com.femcoders.tico.dto.request.ResendCodeRequest;
import com.femcoders.tico.service.ActivationService;
import com.femcoders.tico.service.VerificationGate;

import org.springframework.web.bind.annotation.RequestBody;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("api/activation")
@RequiredArgsConstructor
public class ActivationController {

  private final ActivationService activationService;
  private final VerificationGate verificationGate;

  @Operation(summary = "Activa una cuenta con su código de activación")
  @ApiResponse(responseCode = "200", description = "Cuenta activada")
  @ApiResponse(responseCode = "400", description = "Datos de activación no válidos")
  @ApiResponse(responseCode = "404", description = "No hay un código de activación para ese email")
  @ApiResponse(responseCode = "429", description = "Demasiados intentos, hay que esperar antes de volver a intentarlo")
  @PostMapping("/activate")
  public ResponseEntity<Void> activate(@Valid @RequestBody ActivationRequest dto) {
    verificationGate.run(() -> activationService.activateAccount(dto));
    return ResponseEntity.ok().build();
  }

  @Operation(summary = "Reenvía el código de activación")
  @ApiResponse(responseCode = "200", description = "Código reenviado")
  @ApiResponse(responseCode = "400", description = "Datos no válidos")
  @ApiResponse(responseCode = "429", description = "Demasiados intentos, hay que esperar antes de volver a intentarlo")
  @PostMapping("/resend")
  public ResponseEntity<Void> resend(@Valid @RequestBody ResendCodeRequest dto) {
    activationService.resendCode(dto.email());
    return ResponseEntity.ok().build();
  }
}
