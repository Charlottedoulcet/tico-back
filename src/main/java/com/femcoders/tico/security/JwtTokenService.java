package com.femcoders.tico.security;

import java.time.Duration;
import java.util.Date;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;

@Service
public class JwtTokenService {

  public static final String SESSION_COOKIE = "tico_session";

  @Value("${JWT_SECRET}")
  private String jwtSecret;

  @Value("${JWT_EXPIRATION}")
  private long jwtExpiration;

  @Value("${app.session.cookie.secure}")
  private boolean cookieSecure;

  public String createToken(String email, Long userId, Set<String> roles, Integer sessionVersion) {
    return JWT.create()
        .withSubject(email)
        .withClaim("userId", userId)
        .withArrayClaim("roles", roles.toArray(new String[0]))
        .withClaim("sv", sessionVersion)
        .withExpiresAt(new Date(System.currentTimeMillis() + jwtExpiration))
        .sign(Algorithm.HMAC256(jwtSecret));
  }

  public ResponseCookie sessionCookie(String token) {
    return buildSessionCookie(token, Duration.ofMillis(jwtExpiration));
  }

  public ResponseCookie clearedSessionCookie() {
    return buildSessionCookie("", Duration.ZERO);
  }

  private ResponseCookie buildSessionCookie(String value, Duration maxAge) {
    return ResponseCookie.from(SESSION_COOKIE, value)
        .httpOnly(true)
        .secure(cookieSecure)
        .path("/")
        .sameSite("Lax")
        .maxAge(maxAge)
        .build();
  }

  public DecodedJWT verify(String token) {
    return JWT.require(Algorithm.HMAC256(jwtSecret))
        .build()
        .verify(token);
  }
}