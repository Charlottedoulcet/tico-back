package com.femcoders.tico.service;

import com.femcoders.tico.dto.request.ActivationRequest;
import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.exception.BadRequestException;
import com.femcoders.tico.exception.RateLimitException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.repository.ActivationTokenRepository;
import com.femcoders.tico.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ActivationServiceImplTest {

    @Mock
    private ActivationTokenRepository tokenRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private EmailService emailService;

    @Mock
    private RateLimiterService rateLimiterService;

    @Mock
    private EntityManager entityManager;

    @InjectMocks
    private ActivationServiceImpl activationService;

    private User user;
    private ActivationToken validToken;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L); 
        user.setName("Ana García");
        user.setEmail("ana@tico.com");
        user.setIsActive(false);

        // The per-email allowance of the resend has its own prefixed key; by default it has room.
        lenient().when(rateLimiterService.tryConsume(anyString())).thenReturn(true);

        validToken = new ActivationToken();
        validToken.setUser(user); 
        validToken.setCode("hash_ABC123");
        lenient().when(passwordEncoder.matches("ABC123", "hash_ABC123")).thenReturn(true);
        validToken.setType(TokenType.ACTIVATION);
        validToken.setExpiresAt(LocalDateTime.now().plusMinutes(20)); 
        validToken.setUsed(false); 
    }

    @Test
    void activateAccount_whenAllIsOk_activateAccount() {

        ActivationRequest dto = new ActivationRequest("ana@tico.com", "ABC123", "password123", "password123");

        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@tico.com", TokenType.ACTIVATION))
                .thenReturn(Optional.of(validToken));

        when(passwordEncoder.encode("password123")).thenReturn("hashed_password");

        activationService.activateAccount(dto);
        assertTrue(validToken.isUsed());
        assertTrue(user.getIsActive());
        assertEquals("hashed_password", user.getPasswordHash());

        verify(tokenRepository).save(validToken);
        verify(userRepository).save(user);
    }

    @Test
    void activateAccount_locksAndReloadsTheTokenBeforeCountingAttempts() {
        stubToken();
        when(passwordEncoder.encode("password123")).thenReturn("hashed_password");

        activationService.activateAccount(new ActivationRequest("ana@tico.com", "ABC123", "password123", "password123"));

        verify(entityManager).refresh(validToken, LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void activateAccount_whenTokenNotFound_throwsNotFoundException() {
        ActivationRequest dto = new ActivationRequest("noexiste@tico.com", "ABC123", "password123", "password123");

        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("noexiste@tico.com", TokenType.ACTIVATION))
                .thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> activationService.activateAccount(dto));
    }

    @Test
    void activateAccount_whenTokenExpired_throwsBadRequest() {
        validToken.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        ActivationRequest dto = new ActivationRequest("ana@tico.com", "ABC123", "password123", "password123");

        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@tico.com", TokenType.ACTIVATION))
                .thenReturn(Optional.of(validToken));
        assertThrows(BadRequestException.class, () -> activationService.activateAccount(dto));
    }

    @Test
    void activateAccount_whenCodeIsWrong_throwsBadRequest() {

        ActivationRequest dto = new ActivationRequest("ana@tico.com", "WRONG1", "password123", "password123");

        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@tico.com", TokenType.ACTIVATION))
                .thenReturn(Optional.of(validToken));

        assertThrows(BadRequestException.class, () -> activationService.activateAccount(dto));
    }

    @Test
    void activateAccount_whenPasswordsDontMatch_throwsBadRequest() {

        ActivationRequest dto = new ActivationRequest("ana@tico.com", "ABC123", "password123", "diferente456");

        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@tico.com", TokenType.ACTIVATION))
                .thenReturn(Optional.of(validToken));

        assertThrows(BadRequestException.class, () -> activationService.activateAccount(dto));
    }


    @Test
    void resendCode_whenUserNotFound_doesNothingAndDoesNotThrow() {
        when(userRepository.findByEmailIgnoreCase("noexiste@tico.com")).thenReturn(Optional.empty());

        assertDoesNotThrow(() -> activationService.resendCode("noexiste@tico.com"));

        verify(emailService, never()).sendActivationEmail(any(), any(), any());
        verify(tokenRepository, never()).save(any());
    }

    @Test
    void resendCode_whenAccountAlreadyActive_doesNothingAndDoesNotThrow() {
        user.setIsActive(true);
        when(userRepository.findByEmailIgnoreCase("ana@tico.com")).thenReturn(Optional.of(user));

        assertDoesNotThrow(() -> activationService.resendCode("ana@tico.com"));

        verify(emailService, never()).sendActivationEmail(any(), any(), any());
        verify(tokenRepository, never()).save(any());
    }

    @Test
    void resendCode_whenAccountInactive_invalidatesOldTokensAndSendsEmail() {
        when(rateLimiterService.tryConsume("ana@tico.com")).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("ana@tico.com")).thenReturn(Optional.of(user));

        activationService.resendCode("ana@tico.com");

        verify(tokenRepository).invalidatePendingTokens(user.getId(), TokenType.ACTIVATION);
        verify(tokenRepository).save(any(ActivationToken.class));
        verify(emailService).sendActivationEmail(eq("ana@tico.com"), eq("Ana García"), anyString());
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void resendCode_whenUserDeactivated_doesNothingAndDoesNotThrow(boolean wasActivated) {
        user.setIsActive(wasActivated);
        user.setDeactivated(true);
        when(userRepository.findByEmailIgnoreCase("ana@tico.com")).thenReturn(Optional.of(user));

        assertDoesNotThrow(() -> activationService.resendCode("ana@tico.com"));

        verify(emailService, never()).sendActivationEmail(any(), any(), any());
        verify(tokenRepository, never()).invalidatePendingTokens(any(), any());
        verify(tokenRepository, never()).save(any());
    }

    @Test
    void activateAccount_whenUserDeactivated_throwsSameErrorAsMissingTokenAndChangesNothing() {
        user.setDeactivated(true);
        user.setPasswordHash("old_hash");
        validToken.setFailedAttempts(2);
        stubToken();

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> activationService.activateAccount(
                        new ActivationRequest("ana@tico.com", "ABC123", "password123", "password123")));

        assertEquals(new ResourceNotFoundException("Token", "email", "ana@tico.com").getMessage(), ex.getMessage());
        assertEquals(2, validToken.getFailedAttempts());
        assertFalse(validToken.isUsed());
        assertFalse(user.getIsActive());
        assertEquals("old_hash", user.getPasswordHash());
        verify(tokenRepository, never()).save(any());
        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void generateCodeAndSaveToken_returns6CharCode() {
        String code = activationService.generateCodeAndSaveToken(user, TokenType.ACTIVATION);

        assertNotNull(code);

        assertEquals(6, code.length());

        verify(tokenRepository).save(any(ActivationToken.class));
    }

    // ── Intentos fallidos de código ──────────────────────────────────────────

    private void stubToken() {
        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@tico.com", TokenType.ACTIVATION))
                .thenReturn(Optional.of(validToken));
    }

    @Test
    void activateAccount_whenCodeIsWrong_incrementsFailedAttemptsAndSavesToken() {
        stubToken();
        ActivationRequest dto = new ActivationRequest("ana@tico.com", "WRONG1", "password123", "password123");

        assertThrows(BadRequestException.class, () -> activationService.activateAccount(dto));

        assertEquals(1, validToken.getFailedAttempts());
        verify(tokenRepository).save(validToken);
        assertFalse(user.getIsActive());
    }

    @Test
    void activateAccount_whenTokenExpired_incrementsFailedAttempts() {
        validToken.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        stubToken();
        ActivationRequest dto = new ActivationRequest("ana@tico.com", "ABC123", "password123", "password123");

        assertThrows(BadRequestException.class, () -> activationService.activateAccount(dto));

        assertEquals(1, validToken.getFailedAttempts());
        verify(tokenRepository).save(validToken);
    }

    @Test
    void activateAccount_whenFifthWrongCode_stillThrowsBadRequestAndCountsFive() {
        validToken.setFailedAttempts(4);
        stubToken();
        ActivationRequest dto = new ActivationRequest("ana@tico.com", "WRONG1", "password123", "password123");

        assertThrows(BadRequestException.class, () -> activationService.activateAccount(dto));

        assertEquals(5, validToken.getFailedAttempts());
    }

    @Test
    void activateAccount_whenTokenAlreadyUsed_incrementsFailedAttemptsAndStaysBadRequest() {
        validToken.setUsed(true);
        stubToken();
        ActivationRequest dto = new ActivationRequest("ana@tico.com", "ABC123", "password123", "password123");

        assertThrows(BadRequestException.class, () -> activationService.activateAccount(dto));

        assertEquals(1, validToken.getFailedAttempts());
        verify(tokenRepository).save(validToken);
        verify(userRepository, never()).save(any());
    }

    @Test
    void activateAccount_whenFourFailuresAndCorrectCode_activatesAccount() {
        validToken.setFailedAttempts(4);
        stubToken();
        when(passwordEncoder.encode("password123")).thenReturn("hashed_password");

        activationService.activateAccount(new ActivationRequest("ana@tico.com", "ABC123", "password123", "password123"));

        assertTrue(user.getIsActive());
    }

    @Test
    void activateAccount_whenFiveFailuresAndCorrectCode_throwsRateLimitAndStaysInactive() {
        validToken.setFailedAttempts(5);
        stubToken();
        ActivationRequest dto = new ActivationRequest("ana@tico.com", "ABC123", "password123", "password123");

        RateLimitException ex = assertThrows(RateLimitException.class, () -> activationService.activateAccount(dto));

        assertTrue(ex.getMessage().toLowerCase().contains("espera"));
        assertTrue(ex.getMessage().toLowerCase().contains("código"));
        assertFalse(user.getIsActive());
        assertFalse(validToken.isUsed());
        verify(userRepository, never()).save(any());
    }

    // ── Límite de emails ─────────────────────────────────────────────────────

    @Test
    void resendCode_whenEmailAllowanceExhausted_returnsSilentlyAndCreatesNothing() {
        when(rateLimiterService.tryConsume("ana@tico.com")).thenReturn(false);
        when(userRepository.findByEmailIgnoreCase("ana@tico.com")).thenReturn(Optional.of(user));

        assertDoesNotThrow(() -> activationService.resendCode("ana@tico.com"));

        verify(tokenRepository, never()).invalidatePendingTokens(any(), any());
        verify(tokenRepository, never()).save(any());
        verify(emailService, never()).sendActivationEmail(any(), any(), any());
    }

    @Test
    void resendCode_whenOwnAllowanceExceeded_throwsRateLimitBeforeLookup() {
        when(rateLimiterService.tryConsume(argThat(k -> k != null && !k.equals("ghost@tico.com")
                && k.endsWith("ghost@tico.com")))).thenReturn(false);

        assertThrows(RateLimitException.class, () -> activationService.resendCode("Ghost@Tico.com"));

        verify(userRepository, never()).findByEmailIgnoreCase(any());
        verify(rateLimiterService, never()).tryConsume("ghost@tico.com");
        verify(emailService, never()).sendActivationEmail(any(), any(), any());
    }

    @Test
    void resendCode_whenWithinLimit_sendsEmailAndNewTokenStartsWithZeroFailures() {
        when(rateLimiterService.tryConsume("ana@tico.com")).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("ana@tico.com")).thenReturn(Optional.of(user));

        activationService.resendCode("ana@tico.com");

        org.mockito.ArgumentCaptor<ActivationToken> captor = org.mockito.ArgumentCaptor.forClass(ActivationToken.class);
        verify(tokenRepository).save(captor.capture());
        assertEquals(0, captor.getValue().getFailedAttempts());
        verify(emailService).sendActivationEmail(eq("ana@tico.com"), eq("Ana García"), anyString());
    }

    @Test
    void generateCodeAndSaveToken_savesOnlyAHashOfTheReturnedCode() {
        when(passwordEncoder.encode(anyString())).thenAnswer(i -> "hash_" + i.getArgument(0));

        String plain = activationService.generateCodeAndSaveToken(user, TokenType.ACTIVATION);

        org.mockito.ArgumentCaptor<ActivationToken> captor = org.mockito.ArgumentCaptor.forClass(ActivationToken.class);
        verify(tokenRepository).save(captor.capture());
        assertNotEquals(plain, captor.getValue().getCode());
        assertEquals("hash_" + plain, captor.getValue().getCode());
    }

    @Test
    void generateCodeAndSaveToken_forReset_usesTheSameAlphabetAndExpiresInThirtyMinutes() {
        when(passwordEncoder.encode(anyString())).thenAnswer(i -> "hash_" + i.getArgument(0));
        LocalDateTime before = LocalDateTime.now();

        String code = activationService.generateCodeAndSaveToken(user, TokenType.RESET);

        org.mockito.ArgumentCaptor<ActivationToken> captor = org.mockito.ArgumentCaptor.forClass(ActivationToken.class);
        verify(tokenRepository).save(captor.capture());
        assertTrue(code.matches("[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{6}"));
        assertEquals(TokenType.RESET, captor.getValue().getType());
        assertEquals("hash_" + code, captor.getValue().getCode());
        assertFalse(captor.getValue().getExpiresAt().isBefore(before.plusMinutes(30)));
        assertFalse(captor.getValue().getExpiresAt().isAfter(LocalDateTime.now().plusMinutes(30)));
    }

    @Test
    void resendCode_emailsThePlainCodeAndSavesOnlyItsHash() {
        when(rateLimiterService.tryConsume("ana@tico.com")).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("ana@tico.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode(anyString())).thenAnswer(i -> "hash_" + i.getArgument(0));

        activationService.resendCode("ana@tico.com");

        org.mockito.ArgumentCaptor<ActivationToken> saved = org.mockito.ArgumentCaptor.forClass(ActivationToken.class);
        org.mockito.ArgumentCaptor<String> sent = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(tokenRepository).save(saved.capture());
        verify(emailService).sendActivationEmail(eq("ana@tico.com"), eq("Ana García"), sent.capture());
        assertEquals(6, sent.getValue().length());
        assertEquals("hash_" + sent.getValue(), saved.getValue().getCode());
    }

    @Test
    void activateAccount_whenTokenUsedOrExpired_doesNotCheckTheCode() {
        validToken.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        stubToken();

        assertThrows(BadRequestException.class, () -> activationService.activateAccount(
                new ActivationRequest("ana@tico.com", "ABC123", "password123", "password123")));

        assertEquals(1, validToken.getFailedAttempts());
        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    void generateCodeAndSaveToken_doesNotConsumeEmailLimit() {
        activationService.generateCodeAndSaveToken(user, TokenType.ACTIVATION);

        verify(rateLimiterService, never()).tryConsume(any());
    }

    @Test
    void should_log_user_id_and_cause_without_full_address_and_rethrow_when_resend_email_fails() {
        ch.qos.logback.classic.Logger logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory
                .getLogger(ActivationServiceImpl.class);
        ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent> appender = new ch.qos.logback.core.read.ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            user.setId(31L);
            when(rateLimiterService.tryConsume("ana@tico.com")).thenReturn(true);
            when(userRepository.findByEmailIgnoreCase("ana@tico.com")).thenReturn(Optional.of(user));
            IllegalStateException failure = new IllegalStateException("SMTP caído para ana@tico.com");
            doThrow(failure).when(emailService).sendActivationEmail(anyString(), anyString(), anyString());

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> activationService.resendCode("ana@tico.com"));

            assertSame(failure, thrown);
            java.util.List<String> logs = appender.list.stream().map(e -> e.getFormattedMessage()
                    + (e.getThrowableProxy() == null ? "" : " " + e.getThrowableProxy().getClassName() + " "
                            + e.getThrowableProxy().getMessage()))
                    .toList();
            assertTrue(logs.stream().anyMatch(l -> l.contains("31") && l.contains("IllegalStateException")
                    && l.contains("SMTP caído")));
            assertTrue(logs.stream().noneMatch(l -> l.contains("ana@tico.com")));
        } finally {
            logger.detachAppender(appender);
        }
    }
}
