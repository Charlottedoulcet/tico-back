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

    // The body is read (size bounded; the time is bounded by the container's connection timeout) before
    // taking the client lock, so a slow sender only holds its own thread and never blocks other clients.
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

    rateLimiterService.lockClient(ip);
    boolean admitted = key == null
        ? rateLimiterService.tryAcquireIpAttempt(ip)
        : rateLimiterService.tryAcquireLoginAttempt(ip, key);
    if (!admitted) {
      throw new LoginBlockedException(BLOCKED_MESSAGE);
    }
    if (readError != null) {
      throw new AuthenticationServiceException("Error de lectura al identificar", readError);
    }
    if (key == null) {
      throw new BadCredentialsException("Credenciales incorrectas");
    }
    request.setAttribute(LOGIN_KEY_ATTRIBUTE, key);

    Authentication authentication = new UsernamePasswordAuthenticationToken(
        loginRequest.email(),
        loginRequest.password());

    return authenticationManager.authenticate(authentication);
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
