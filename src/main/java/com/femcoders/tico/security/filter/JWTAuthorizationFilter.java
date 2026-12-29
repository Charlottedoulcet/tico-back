package com.femcoders.tico.security.filter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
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
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class JWTAuthorizationFilter extends BasicAuthenticationFilter {

  public static final String INVALID_TOKEN_MESSAGE = "Token no válido o expirado";
  public static final String INVALID_TOKEN_ATTRIBUTE = JWTAuthorizationFilter.class.getName() + ".invalidToken";

  public static final String SESSION_TOKEN_ATTRIBUTE = JWTAuthorizationFilter.class.getName() + ".sessionToken";
  public static final String FROM_COOKIE_ATTRIBUTE = JWTAuthorizationFilter.class.getName() + ".fromCookie";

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
    String token = null;
    boolean fromCookie = false;
    if (header != null && header.startsWith("Bearer ")) {
      token = header.replace("Bearer ", "");
    } else if (request.getCookies() != null) {
      String cookieName = jwtTokenService.cookieName();
      List<String> values = Arrays.stream(request.getCookies())
          .filter(c -> c.getName().equals(cookieName))
          .map(Cookie::getValue)
          .toList();
      if (values.size() > 1) {
        // Several session cookies (for example one injected by a sibling domain) are never trusted.
        reject(request, response, chain, true);
        return;
      }
      if (values.size() == 1) {
        token = values.get(0);
        fromCookie = true;
      }
    }

    if (token == null) {
      chain.doFilter(request, response);
      return;
    }

    try {
      DecodedJWT decodedJWT = jwtTokenService.verify(token);

      String username = decodedJWT.getSubject();

      Optional<User> found = userRepository.findByEmailIgnoreCase(username);
      Claim sv = decodedJWT.getClaim("sv");
      if (found.isEmpty() || sv.isMissing() || sv.isNull()) {
        reject(request, response, chain, fromCookie);
        return;
      }
      UserDetail userDetail = new UserDetail(found.get());
      if (!userDetail.isEnabled() || !Objects.equals(sv.asInt(), found.get().getSessionVersion())
          || !Objects.equals(decodedJWT.getClaim("userId").asLong(), found.get().getId())) {
        reject(request, response, chain, fromCookie);
        return;
      }

      List<GrantedAuthority> authorities = new ArrayList<>(userDetail.getAuthorities());

      Authentication authentication = new UsernamePasswordAuthenticationToken(username, null, authorities);

      SecurityContextHolder.getContext().setAuthentication(authentication);
      request.setAttribute(SESSION_TOKEN_ATTRIBUTE, token);
      request.setAttribute(FROM_COOKIE_ATTRIBUTE, fromCookie);

      chain.doFilter(request, response);

    } catch (JWTVerificationException e) {
      reject(request, response, chain, fromCookie);
    }
  }

  // An invalid header token is refused here. An invalid cookie is sent by the browser to every route, public ones
  // included, so the request goes on unauthenticated: public routes work and protected ones answer 401.
  private void reject(HttpServletRequest request, HttpServletResponse response, FilterChain chain,
      boolean fromCookie) throws IOException, ServletException {
    SecurityContextHolder.clearContext();
    if (fromCookie) {
      request.setAttribute(INVALID_TOKEN_ATTRIBUTE, Boolean.TRUE);
      chain.doFilter(request, response);
    } else {
      response.sendError(HttpServletResponse.SC_UNAUTHORIZED, INVALID_TOKEN_MESSAGE);
    }
  }
}
