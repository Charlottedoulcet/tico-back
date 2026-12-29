package com.femcoders.tico.security.filter;

import java.io.IOException;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.exception.ExceptionResponseBuilder;
import com.femcoders.tico.security.JwtTokenService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Requires the anti-forgery proof on unsafe requests authenticated by the session cookie. Bearer header requests
 * and public routes have nothing to forge and are not checked.
 */
public class CsrfFilter extends OncePerRequestFilter {

  public static final String HEADER_NAME = "X-CSRF-TOKEN";
  private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

  private final JwtTokenService jwtTokenService;
  private final ExceptionResponseBuilder exceptionResponseBuilder;
  private final ObjectMapper objectMapper = new ObjectMapper();

  public CsrfFilter(JwtTokenService jwtTokenService, ExceptionResponseBuilder exceptionResponseBuilder) {
    this.jwtTokenService = jwtTokenService;
    this.exceptionResponseBuilder = exceptionResponseBuilder;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = request.getRequestURI();
    return SAFE_METHODS.contains(request.getMethod())
        || !Boolean.TRUE.equals(request.getAttribute(JWTAuthorizationFilter.FROM_COOKIE_ATTRIBUTE))
        || path.equals("/login")
        || path.startsWith("/api/activation/")
        || path.startsWith("/api/auth/password/");
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws IOException, ServletException {
    String sessionToken = (String) request.getAttribute(JWTAuthorizationFilter.SESSION_TOKEN_ATTRIBUTE);
    if (jwtTokenService.isValidCsrfToken(sessionToken, request.getHeader(HEADER_NAME))) {
      chain.doFilter(request, response);
      return;
    }
    response.setStatus(HttpStatus.FORBIDDEN.value());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.setCharacterEncoding("UTF-8");
    objectMapper.writeValue(response.getWriter(),
        exceptionResponseBuilder.build(HttpStatus.FORBIDDEN, "Prueba anti-falsificación no válida", null).getBody());
  }
}
