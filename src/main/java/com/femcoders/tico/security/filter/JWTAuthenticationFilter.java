package com.femcoders.tico.security.filter;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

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
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class JWTAuthenticationFilter extends UsernamePasswordAuthenticationFilter {

  private static final String LOGIN_KEY_ATTRIBUTE = "loginAttemptKey";
  private static final int MAX_EMAIL_LENGTH = 254;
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

  /** Holds the per-client lock for the whole attempt, so concurrent logins are checked one after another. */
  @Override
  public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
      throws IOException, ServletException {
    try {
      super.doFilter(request, response, chain);
    } finally {
      rateLimiterService.unlockClient(request.getRemoteAddr());
    }
  }

  @Override
  public Authentication attemptAuthentication(HttpServletRequest request, HttpServletResponse response)
      throws AuthenticationException {
    String ip = request.getRemoteAddr();
    rateLimiterService.lockClient(ip);
    if (!rateLimiterService.tryAcquireIpAttempt(ip)) {
      throw new LoginBlockedException(BLOCKED_MESSAGE);
    }
    try {
      LoginRequest loginRequest = new ObjectMapper()
          .readValue(request.getInputStream(), LoginRequest.class);

      String email = loginRequest.email() == null ? "" : loginRequest.email().toLowerCase();
      if (email.length() > MAX_EMAIL_LENGTH) {
        // Counted against the IP only: an oversized email is never stored as a key.
        throw new BadCredentialsException("Credenciales incorrectas");
      }
      String key = email + "|" + ip;
      if (!rateLimiterService.tryAcquireLoginAttempt(key)) {
        throw new LoginBlockedException(BLOCKED_MESSAGE);
      }
      request.setAttribute(LOGIN_KEY_ATTRIBUTE, key);

      Authentication authentication = new UsernamePasswordAuthenticationToken(
          loginRequest.email(),
          loginRequest.password());

      return authenticationManager.authenticate(authentication);

    } catch (IOException e) {
      throw new AuthenticationServiceException("Error de lectura al identificar", e);
    }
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
    // Every failed login counts for the IP, including malformed bodies and oversized emails.
    rateLimiterService.recordIpFailure(request.getRemoteAddr());
    Object key = request.getAttribute(LOGIN_KEY_ATTRIBUTE);
    if (key != null) {
      rateLimiterService.recordFailure((String) key);
    }
    response.sendError(HttpServletResponse.SC_UNAUTHORIZED, failed.getMessage());
  }

  @Override
  protected void successfulAuthentication(HttpServletRequest request, HttpServletResponse response,
      FilterChain chain, Authentication authentication) throws IOException {

    Object key = request.getAttribute(LOGIN_KEY_ATTRIBUTE);
    if (key != null) {
      rateLimiterService.reset((String) key);
    }

    UserDetail userDetail = (UserDetail) authentication.getPrincipal();

    Set<String> roles = userDetail.getAuthorities().stream()
        .map(auth -> auth.getAuthority())
        .collect(Collectors.toSet());

    String token = jwtTokenService.createToken(
        userDetail.getUsername(),
        userDetail.getUser().getId(),
        roles);

    AuthResponse authResponse = new AuthResponse(
        userDetail.getUser().getId(),
        userDetail.getUser().getName(),
        userDetail.getUser().getEmail(),
        roles);

    response.addHeader("Authorization", "Bearer " + token);
    response.setContentType("application/json");
    response.setCharacterEncoding("UTF-8");
    new ObjectMapper().writeValue(response.getWriter(), authResponse);
  }
}
