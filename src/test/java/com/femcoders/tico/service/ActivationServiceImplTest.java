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
    void resendCode_whenUserNotFound_throwsNotFoundException() {
        when(userRepository.findByEmail("noexiste@tico.com")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> activationService.resendCode("noexiste@tico.com"));
    }

    @Test
    void resendCode_whenAccountAlreadyActive_throwsIllegalState() {
        user.setIsActive(true);

        when(userRepository.findByEmail("ana@tico.com")).thenReturn(Optional.of(user));

        assertThrows(IllegalStateException.class, () -> activationService.resendCode("ana@tico.com"));
    }

    @Test
    void resendCode_whenAccountInactive_invalidatesOldTokensAndSendsEmail() {
        when(rateLimiterService.tryConsume("ana@tico.com")).thenReturn(true);
        when(userRepository.findByEmail("ana@tico.com")).thenReturn(Optional.of(user));

        activationService.resendCode("ana@tico.com");

        verify(tokenRepository).invalidatePendingTokens(user.getId(), TokenType.ACTIVATION);
        verify(tokenRepository).save(any(ActivationToken.class));
        verify(emailService).sendActivationEmail(eq("ana@tico.com"), eq("Ana García"), anyString());
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void resendCode_whenUserDeactivated_throwsSameErrorAsUnknownEmailAndDoesNothing(boolean wasActivated) {
        user.setIsActive(wasActivated);
        user.setDeactivated(true);
        when(userRepository.findByEmail("ana@tico.com")).thenReturn(Optional.of(user));

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> activationService.resendCode("ana@tico.com"));

        assertEquals(new ResourceNotFoundException("Usuario", "email", "ana@tico.com").getMessage(), ex.getMessage());
        verifyNoInteractions(rateLimiterService, emailService);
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
    void resendCode_whenRateLimitExceeded_throwsRateLimitAndCreatesNothing() {
        when(rateLimiterService.tryConsume("ana@tico.com")).thenReturn(false);
        lenient().when(userRepository.findByEmail("ana@tico.com")).thenReturn(Optional.of(user));

        RateLimitException ex = assertThrows(RateLimitException.class, () -> activationService.resendCode("ana@tico.com"));

        assertTrue(ex.getMessage().contains("Espera"));
        verify(tokenRepository, never()).invalidatePendingTokens(any(), any());
        verify(tokenRepository, never()).save(any());
        verify(emailService, never()).sendActivationEmail(any(), any(), any());
    }

    @Test
    void resendCode_whenMixedCaseEmail_usesLowercaseKeyForLimit() {
        when(rateLimiterService.tryConsume("ana@tico.com")).thenReturn(false);
        lenient().when(userRepository.findByEmail(any())).thenReturn(Optional.of(user));

        assertThrows(RateLimitException.class, () -> activationService.resendCode("Ana@Tico.com"));

        verify(rateLimiterService).tryConsume("ana@tico.com");
    }

    @Test
    void resendCode_whenWithinLimit_sendsEmailAndNewTokenStartsWithZeroFailures() {
        when(rateLimiterService.tryConsume("ana@tico.com")).thenReturn(true);
        when(userRepository.findByEmail("ana@tico.com")).thenReturn(Optional.of(user));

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
    void resendCode_emailsThePlainCodeAndSavesOnlyItsHash() {
        when(rateLimiterService.tryConsume("ana@tico.com")).thenReturn(true);
        when(userRepository.findByEmail("ana@tico.com")).thenReturn(Optional.of(user));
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
}
