package com.femcoders.tico.security.filter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;

import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.Claim;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.security.UserDetail;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class JWTAuthorizationFilter extends BasicAuthenticationFilter {

  private static final String INVALID_TOKEN_MESSAGE = "Token no válido o expirado";

  private final JwtTokenService jwtTokenService;
  private final UserRepository userRepository;

  public JWTAuthorizationFilter(AuthenticationManager authenticationManager, JwtTokenService jwtTokenService,
      UserRepository userRepository) {
    super(authenticationManager);
    this.jwtTokenService = jwtTokenService;
    this.userRepository = userRepository;
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws IOException, ServletException {

    String header = request.getHeader("Authorization");

    if (header == null || !header.startsWith("Bearer ")) {
      chain.doFilter(request, response);
      return;
    }

    String token = header.replace("Bearer ", "");

    try {
      DecodedJWT decodedJWT = jwtTokenService.verify(token);

      String username = decodedJWT.getSubject();

      Optional<User> found = userRepository.findByEmailIgnoreCase(username);
      Claim sv = decodedJWT.getClaim("sv");
      if (found.isEmpty() || sv.isMissing() || sv.isNull()) {
        SecurityContextHolder.clearContext();
        response.sendError(HttpServletResponse.SC_UNAUTHORIZED, INVALID_TOKEN_MESSAGE);
        return;
      }
      UserDetail userDetail = new UserDetail(found.get());
      if (!userDetail.isEnabled() || !Objects.equals(sv.asInt(), found.get().getSessionVersion())
          || !Objects.equals(decodedJWT.getClaim("userId").asLong(), found.get().getId())) {
        SecurityContextHolder.clearContext();
        response.sendError(HttpServletResponse.SC_UNAUTHORIZED, INVALID_TOKEN_MESSAGE);
        return;
      }

      List<GrantedAuthority> authorities = new ArrayList<>(userDetail.getAuthorities());

      Authentication authentication = new UsernamePasswordAuthenticationToken(username, null, authorities);

      SecurityContextHolder.getContext().setAuthentication(authentication);

      chain.doFilter(request, response);

    } catch (JWTVerificationException e) {
      SecurityContextHolder.clearContext();
      response.sendError(HttpServletResponse.SC_UNAUTHORIZED, INVALID_TOKEN_MESSAGE);
    }
  }
}
