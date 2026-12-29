package com.femcoders.tico.security;

import java.util.UUID;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.femcoders.tico.service.UserService;

@Component
public class CustomAuthenticationManager implements AuthenticationManager {

  private static final String INVALID_CREDENTIALS = "Credenciales incorrectas";

  private final UserService userService;
  private final PasswordEncoder passwordEncoder;
  // Hash of a random password, built once with the same encoder, so an unknown email costs the same check.
  private final String dummyHash;

  public CustomAuthenticationManager(UserService userservice, PasswordEncoder passwordEncoder) {
    this.userService = userservice;
    this.passwordEncoder = passwordEncoder;
    this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
  }

  @Override
  public Authentication authenticate(Authentication authentication) throws AuthenticationException {
    String password = authentication.getCredentials().toString();
    UserDetail userDetail;
    try {
      userDetail = (UserDetail) userService.loadUserByUsername(authentication.getName());
    } catch (UsernameNotFoundException e) {
      passwordEncoder.matches(password, dummyHash);
      throw new BadCredentialsException(INVALID_CREDENTIALS);
    }

    // A disabled account is checked against the dummy hash too, so it costs the same as an unknown email.
    boolean enabled = userDetail.isEnabled();
    boolean passwordMatches = passwordEncoder.matches(password, enabled ? userDetail.getPassword() : dummyHash);
    if (!enabled || !passwordMatches) {
      throw new BadCredentialsException(INVALID_CREDENTIALS);
    }

    return new UsernamePasswordAuthenticationToken(
        userDetail,
        userDetail.getPassword(),
        userDetail.getAuthorities());
  }
}