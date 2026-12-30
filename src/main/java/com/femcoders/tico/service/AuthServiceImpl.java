package com.femcoders.tico.service;

import java.time.LocalDateTime;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import com.femcoders.tico.dto.request.ResetPasswordConfirmRequest;
import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.exception.BadRequestException;
import com.femcoders.tico.exception.RateLimitException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.repository.ActivationTokenRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.service.event.PasswordResetEmailEvent;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private static final String RESET_REQUEST_KEY_PREFIX = "reset-request ";

    private final UserRepository userRepository;
    private final ActivationTokenRepository tokenRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final PasswordEncoder passwordEncoder;
    private final RateLimiterService rateLimiterService;
    private final EntityManager entityManager;
    private final ActivationService activationService;

    @Override
    public User getAuthenticatedUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            throw new BadCredentialsException("No autorizado: Debes estar logueado.");
        }
        String email = authentication.getPrincipal().toString();
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario", "email", email));
    }

    @Override
    @Transactional
    public void logout() {
        userRepository.incrementSessionVersion(getAuthenticatedUser().getId());
    }

    @Override
    @Transactional
    public void requestReset(String email) {
        // Separate allowance, taken before the lookup so unknown and inactive emails are limited too.
        if (!rateLimiterService.tryConsume(RESET_REQUEST_KEY_PREFIX + email.toLowerCase())) {
            throw new RateLimitException("Demasiados intentos. Espera 15 minutos antes de volver a intentarlo");
        }

        // Same empty answer for unknown, inactive and deactivated accounts: nothing is sent.
        User user = userRepository.findByEmailIgnoreCase(email).orElse(null);
        if (user == null || !Boolean.TRUE.equals(user.getIsActive()) || Boolean.TRUE.equals(user.getDeactivated())) {
            return;
        }

        // Only an email that will really be sent consumes the allowance shared with activation resends;
        // when it is used up, the email is skipped silently.
        if (!rateLimiterService.tryConsume(email.toLowerCase())) {
            return;
        }

        tokenRepository.invalidatePendingTokens(user.getId(), TokenType.RESET);

        String code = activationService.generateCodeAndSaveToken(user, TokenType.RESET);

        // Sent after commit and off this thread (see EmailService), so a mail failure cannot undo the token.
        eventPublisher.publishEvent(new PasswordResetEmailEvent(user.getId(), user.getEmail(), user.getName(), code));
    }

    @Override
    @Transactional(noRollbackFor = { BadRequestException.class, RateLimitException.class })
    public void confirmReset(ResetPasswordConfirmRequest dto) {
        ActivationToken token = tokenRepository
                .findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(dto.email(), TokenType.RESET)
                .orElseThrow(() -> new ResourceNotFoundException("Token de reset", "email", dto.email()));
        // Row lock and reload, so concurrent code attempts are counted one after another.
        entityManager.refresh(token, LockModeType.PESSIMISTIC_WRITE);

        if (Boolean.TRUE.equals(token.getUser().getDeactivated())) {
            throw new ResourceNotFoundException("Token de reset", "email", dto.email());
        }

        if (token.getFailedAttempts() >= ActivationService.MAX_FAILED_ATTEMPTS) {
            throw new RateLimitException(
                    "Demasiados intentos fallidos. Espera 15 minutos y solicita un nuevo código");
        }

        if (token.isUsed() || token.getExpiresAt().isBefore(LocalDateTime.now()) || !passwordEncoder.matches(dto.code(), token.getCode())) {
            token.setFailedAttempts(token.getFailedAttempts() + 1);
            tokenRepository.save(token);
            throw new BadRequestException("Los datos de confirmación no son válidos");
        }

        if (!dto.password().equals(dto.confirmPassword())) {
            throw new BadRequestException("Los datos de confirmación no son válidos");
        }

        token.setUsed(true);
        tokenRepository.save(token);

        User user = token.getUser();
        user.setPasswordHash(passwordEncoder.encode(dto.password()));
        // Invalidates every token issued before the reset.
        userRepository.save(user);
        userRepository.incrementSessionVersion(user.getId());
    }
}
