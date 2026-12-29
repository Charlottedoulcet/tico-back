package com.femcoders.tico.service;

import java.security.SecureRandom;
import java.time.LocalDateTime;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import com.femcoders.tico.dto.request.ActivationRequest;
import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.exception.BadRequestException;
import com.femcoders.tico.exception.RateLimitException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.repository.ActivationTokenRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.utils.EmailMaskingUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class ActivationServiceImpl implements ActivationService {

  private static final int MAX_FAILED_ATTEMPTS = 5;
  private static final String RESEND_KEY_PREFIX = "resend-request ";
  private static final String CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

  private final ActivationTokenRepository tokenRepository;
  private final UserRepository userRepository;
  private final PasswordEncoder passwordEncoder;
  private final EmailService emailService;
  private final RateLimiterService rateLimiterService;
  private final EntityManager entityManager;

  @Override
  @Transactional(noRollbackFor = { BadRequestException.class, RateLimitException.class })
  public void activateAccount(ActivationRequest dto) {
    ActivationToken token = tokenRepository
        .findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(dto.email(), TokenType.ACTIVATION)
        .orElseThrow(() -> new ResourceNotFoundException("Token", "email", dto.email()));
    // Row lock and reload, so concurrent code attempts are counted one after another.
    entityManager.refresh(token, LockModeType.PESSIMISTIC_WRITE);

    if (Boolean.TRUE.equals(token.getUser().getDeactivated())) {
      throw new ResourceNotFoundException("Token", "email", dto.email());
    }

    if (token.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
      throw new RateLimitException(
          "Demasiados intentos fallidos. Espera 15 minutos y solicita un nuevo código");
    }

    if (token.isUsed() || token.getExpiresAt().isBefore(LocalDateTime.now()) || !passwordEncoder.matches(dto.code(), token.getCode())) {
      token.setFailedAttempts(token.getFailedAttempts() + 1);
      tokenRepository.save(token);
      throw new BadRequestException("Los datos de activación no son válidos");
    }

    if (!dto.password().equals(dto.confirmPassword())) {
      throw new BadRequestException("Los datos de activación no son válidos");
    }

    token.setUsed(true);
    tokenRepository.save(token);

    User user = token.getUser();
    user.setPasswordHash(passwordEncoder.encode(dto.password()));
    user.setIsActive(true);
    userRepository.save(user);
  }

  @Override
  @Transactional
  public void resendCode(String email) {
    // Own allowance, taken before the lookup so the answer does not depend on the account.
    if (!rateLimiterService.tryConsume(RESEND_KEY_PREFIX + email.toLowerCase())) {
      throw new RateLimitException("Demasiados intentos. Espera 15 minutos antes de volver a intentarlo");
    }

    // Same empty answer for unknown, deactivated and already active accounts: nothing is sent.
    User user = userRepository.findByEmailIgnoreCase(email).orElse(null);
    if (user == null || Boolean.TRUE.equals(user.getDeactivated()) || Boolean.TRUE.equals(user.getIsActive())) {
      return;
    }

    // Shared allowance of real sends: when it is used up, the email is skipped silently.
    if (!rateLimiterService.tryConsume(email.toLowerCase())) {
      return;
    }

    tokenRepository.invalidatePendingTokens(user.getId(), TokenType.ACTIVATION);
    String code = generateCodeAndSaveToken(user, TokenType.ACTIVATION);
    try {
      emailService.sendActivationEmail(user.getEmail(), user.getName(), code);
    } catch (RuntimeException e) {
      log.error("Failed to resend activation email to user {}: {}", user.getId(),
          EmailMaskingUtils.describeCause(e, user.getEmail()));
      throw e;
    }
  }

  @Override
  public String generateCodeAndSaveToken(User user, TokenType type) {
    String code = generateCode();
    ActivationToken token = new ActivationToken();
    token.setUser(user);
    token.setCode(passwordEncoder.encode(code));
    token.setType(type);
    token.setExpiresAt(LocalDateTime.now().plusMinutes(30));
    tokenRepository.save(token);
    return code;
  }

  private String generateCode() {
    SecureRandom random = new SecureRandom();
    StringBuilder sb = new StringBuilder(6);
    for (int i = 0; i < 6; i++) {
      sb.append(CHARS.charAt(random.nextInt(CHARS.length())));
    }
    return sb.toString();
  }
}
