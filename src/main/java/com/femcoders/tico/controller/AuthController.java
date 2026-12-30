package com.femcoders.tico.controller;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.femcoders.tico.dto.request.ResetPasswordConfirmRequest;
import com.femcoders.tico.dto.request.ResetPasswordRequest;
import com.femcoders.tico.dto.response.AuthResponse;
import com.femcoders.tico.dto.response.CsrfResponse;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.security.filter.CsrfFilter;
import com.femcoders.tico.security.filter.JWTAuthorizationFilter;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.service.AuthService;
import com.femcoders.tico.service.VerificationGate;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

  private final AuthService authService;
  private final VerificationGate verificationGate;
  private final JwtTokenService jwtTokenService;

  @Operation(summary = "Cierra todas las sesiones del usuario y borra la cookie de sesión")
  @ApiResponse(responseCode = "204", description = "Sesiones cerradas")
  @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
  @PostMapping("/logout")
  public ResponseEntity<Void> logout() {
    authService.logout();
    return ResponseEntity.noContent()
        .header(HttpHeaders.SET_COOKIE, jwtTokenService.clearedSessionCookie().toString())
        .build();
  }

  @Operation(summary = "Devuelve el usuario autenticado")
  @ApiResponse(responseCode = "200", description = "Usuario actual")
  @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
  @GetMapping("/me")
  public AuthResponse me() {
    User user = authService.getAuthenticatedUser();
    Set<String> roles = user.getRoles().stream().map(r -> "ROLE_" + r.name()).collect(Collectors.toSet());
    return new AuthResponse(user.getId(), user.getName(), user.getEmail(), roles);
  }

  @Operation(summary = "Devuelve la prueba anti-falsificación de la sesión actual")
  @ApiResponse(responseCode = "200", description = "Nombre de la cabecera y valor de la prueba")
  @ApiResponse(responseCode = "401", description = "Token no válido o expirado")
  @GetMapping("/csrf")
  public CsrfResponse csrf(HttpServletRequest request) {
    String sessionToken = (String) request.getAttribute(JWTAuthorizationFilter.SESSION_TOKEN_ATTRIBUTE);
    return new CsrfResponse(CsrfFilter.HEADER_NAME, jwtTokenService.csrfToken(sessionToken));
  }

  @Operation(summary = "Solicita el código para restablecer la contraseña")
  @ApiResponse(responseCode = "200", description = "Solicitud procesada")
  @ApiResponse(responseCode = "400", description = "Datos no válidos")
  @ApiResponse(responseCode = "429", description = "Demasiados intentos, hay que esperar antes de volver a intentarlo")
  @PostMapping("/password/request")
  public ResponseEntity<Void> requestReset(@Valid @RequestBody ResetPasswordRequest dto) {
    authService.requestReset(dto.email());
    return ResponseEntity.ok().build();
  }

  @Operation(summary = "Confirma el restablecimiento de contraseña con el código")
  @ApiResponse(responseCode = "200", description = "Contraseña restablecida")
  @ApiResponse(responseCode = "400", description = "Datos de confirmación no válidos")
  @ApiResponse(responseCode = "404", description = "No hay un código de restablecimiento para ese email")
  @ApiResponse(responseCode = "429", description = "Demasiados intentos, hay que esperar antes de volver a intentarlo")
  @PostMapping("/password/confirm")
  public ResponseEntity<Void> confirmReset(@Valid @RequestBody ResetPasswordConfirmRequest dto) {
    verificationGate.run(() -> authService.confirmReset(dto));
    return ResponseEntity.ok().build();
  }
}
