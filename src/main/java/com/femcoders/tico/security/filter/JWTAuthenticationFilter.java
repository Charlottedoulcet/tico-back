package com.femcoders.tico.security.filter;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.dto.request.LoginRequest;
import com.femcoders.tico.dto.response.AuthResponse;
import com.femcoders.tico.exception.ExceptionResponseBuilder;
import com.femcoders.tico.security.CustomAuthenticationManager;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.security.UserDetail;
import com.femcoders.tico.service.RateLimiterService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class JWTAuthenticationFilter extends UsernamePasswordAuthenticationFilter {

  private static final int MAX_EMAIL_LENGTH = 254;
  private static final int MAX_BODY_BYTES = 8192;
  private static final String BLOCKED_MESSAGE = "Demasiados intentos fallidos. Espera 15 minutos antes de volver a intentarlo";

  private static class LoginBlockedException extends AuthenticationException {
    LoginBlockedException(String message) {
      super(message);
    }
  }

  private final CustomAuthenticationManager authenticationManager;
  private final JwtTokenService jwtTokenService;
  private final RateLimiterService rateLimiterService;
  private final ExceptionResponseBuilder exceptionResponseBuilder;

  public JWTAuthenticationFilter(CustomAuthenticationManager authenticationManager,
      JwtTokenService jwtTokenService, RateLimiterService rateLimiterService,
      ExceptionResponseBuilder exceptionResponseBuilder) {
    super(authenticationManager);
    this.authenticationManager = authenticationManager;
    this.jwtTokenService = jwtTokenService;
    this.rateLimiterService = rateLimiterService;
    this.exceptionResponseBuilder = exceptionResponseBuilder;
  }

  @Override
  public Authentication attemptAuthentication(HttpServletRequest request, HttpServletResponse response)
      throws AuthenticationException {
    String ip = request.getRemoteAddr();

    // The body is read with a size bound; the time is bounded by the container's connection timeout.
    LoginRequest loginRequest = null;
    IOException readError = null;
    try {
      loginRequest = readLoginRequest(request);
    } catch (IOException e) {
      readError = e;
    }

    // An unreadable body or an oversized email is counted against the IP only and never stored as a key.
    String key = null;
    if (readError == null) {
      String email = loginRequest.email() == null ? "" : loginRequest.email().toLowerCase();
      if (email.length() <= MAX_EMAIL_LENGTH) {
        key = email + "|" + ip;
      }
    }

    // The attempt is counted before the password is checked; no lock is held while authenticating.
    int attempt = rateLimiterService.countLoginAttempt(ip, key);
    if (attempt < 0) {
      throw new LoginBlockedException(BLOCKED_MESSAGE);
    }
    if (readError != null) {
      throw new AuthenticationServiceException("Error de lectura al identificar", readError);
    }
    if (key == null) {
      throw new BadCredentialsException("Credenciales incorrectas");
    }

    Authentication authentication = new UsernamePasswordAuthenticationToken(
        loginRequest.email(),
        loginRequest.password());

    Authentication result = authenticationManager.authenticate(authentication);
    rateLimiterService.loginSucceeded(ip, key, attempt);
    return result;
  }

  private LoginRequest readLoginRequest(HttpServletRequest request) throws IOException {
    byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
    if (body.length > MAX_BODY_BYTES) {
      throw new IOException("Login body too large");
    }
    LoginRequest loginRequest = new ObjectMapper().readValue(body, LoginRequest.class);
    if (loginRequest == null) {
      throw new IOException("Login body is empty");
    }
    return loginRequest;
  }

  @Override
  protected void unsuccessfulAuthentication(HttpServletRequest request, HttpServletResponse response,
      AuthenticationException failed) throws IOException {
    if (failed instanceof LoginBlockedException) {
      Map<String, Object> body = exceptionResponseBuilder
          .build(HttpStatus.TOO_MANY_REQUESTS, failed.getMessage(), null).getBody();
      response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
      response.setContentType("application/json");
      response.setCharacterEncoding("UTF-8");
      new ObjectMapper().writeValue(response.getWriter(), body);
      return;
    }
    response.sendError(HttpServletResponse.SC_UNAUTHORIZED, failed.getMessage());
  }

  @Override
  protected void successfulAuthentication(HttpServletRequest request, HttpServletResponse response,
      FilterChain chain, Authentication authentication) throws IOException {

    UserDetail userDetail = (UserDetail) authentication.getPrincipal();

    Set<String> roles = userDetail.getAuthorities().stream()
        .map(auth -> auth.getAuthority())
        .collect(Collectors.toSet());

    String token = jwtTokenService.createToken(
        userDetail.getUsername(),
        userDetail.getUser().getId(),
        roles,
        userDetail.getUser().getSessionVersion());

    AuthResponse authResponse = new AuthResponse(
        userDetail.getUser().getId(),
        userDetail.getUser().getName(),
        userDetail.getUser().getEmail(),
        roles);

    response.addHeader("Authorization", "Bearer " + token);
    response.addHeader(HttpHeaders.SET_COOKIE, jwtTokenService.sessionCookie(token).toString());
    response.setContentType("application/json");
    response.setCharacterEncoding("UTF-8");
    new ObjectMapper().writeValue(response.getWriter(), authResponse);
  }
}
