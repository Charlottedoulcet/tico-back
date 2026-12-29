package com.femcoders.tico.service;

import java.security.SecureRandom;
import java.time.LocalDateTime;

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
import com.femcoders.tico.security.UserDetail;
import com.femcoders.tico.utils.EmailMaskingUtils;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final String RESET_REQUEST_KEY_PREFIX = "reset-request|";
    private static final String CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final UserRepository userRepository;
    private final ActivationTokenRepository tokenRepository;
    private final EmailService emailService;
    private final PasswordEncoder passwordEncoder;
    private final RateLimiterService rateLimiterService;
    private final EntityManager entityManager;

    @Override
    public User getAuthenticatedUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            throw new BadCredentialsException("No autorizado: Debes estar logueado.");
        }
        String email = authentication.getPrincipal().toString();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario", "email", email));
    }

    @Override
    public User getOptionalAuthenticatedUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication != null &&
                authentication.isAuthenticated() &&
                authentication.getPrincipal() instanceof UserDetail) {

            UserDetail userDetail = (UserDetail) authentication.getPrincipal();
            return userRepository.findById(userDetail.getUser().getId()).orElse(null);
        }
        return null;
    }

    @Override
    @Transactional
    public void requestReset(String email) {
        // Separate allowance, taken before the lookup so unknown and inactive emails are limited too.
        if (!rateLimiterService.tryConsume(RESET_REQUEST_KEY_PREFIX + email.toLowerCase())) {
            throw new RateLimitException("Demasiados intentos. Espera 15 minutos antes de volver a intentarlo");
        }

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario", "email", email));

        if (!Boolean.TRUE.equals(user.getIsActive()) || Boolean.TRUE.equals(user.getDeactivated())) {
            throw new BadRequestException("Activa tu cuenta antes de resetear la contraseña");
        }

        // Only an email that will really be sent consumes the allowance shared with activation resends.
        if (!rateLimiterService.tryConsume(email.toLowerCase())) {
            throw new RateLimitException("Demasiados intentos. Espera 15 minutos antes de volver a intentarlo");
        }

        tokenRepository.invalidatePendingTokens(user.getId(), TokenType.RESET);

        String code = generateCode();
        ActivationToken token = new ActivationToken();
        token.setUser(user);
        token.setCode(code);
        token.setType(TokenType.RESET);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(30));
        tokenRepository.save(token);

        try {
            emailService.sendResetEmail(user.getEmail(), user.getName(), code);
        } catch (RuntimeException e) {
            log.error("Failed to send password reset email to user {}: {}", user.getId(),
                    EmailMaskingUtils.describeCause(e, user.getEmail()));
            throw e;
        }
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

        if (token.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            throw new RateLimitException(
                    "Demasiados intentos fallidos. Espera 15 minutos y solicita un nuevo código");
        }

        if (token.isUsed() || token.getExpiresAt().isBefore(LocalDateTime.now()) || !token.getCode().equals(dto.code())) {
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

    private String generateCode() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            sb.append(CHARS.charAt(random.nextInt(CHARS.length())));
        }
        return sb.toString();
    }
}