package com.femcoders.tico.service;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.lenient;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.femcoders.tico.dto.request.ResetPasswordConfirmRequest;
import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.exception.BadRequestException;
import com.femcoders.tico.exception.RateLimitException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.repository.ActivationTokenRepository;
import com.femcoders.tico.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock private UserRepository userRepository;
    @Mock private ActivationTokenRepository tokenRepository;
    @Mock private EmailService emailService;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private RateLimiterService rateLimiterService;
    @Mock private EntityManager entityManager;
    @Mock private SecurityContext securityContext;
    @Mock private Authentication authentication;

    @InjectMocks
    private AuthServiceImpl authService;

    private User mockUser;

    @BeforeEach
    void setUp() {
        mockUser = new User();
        mockUser.setId(1L);
        mockUser.setName("Ana García");
        mockUser.setEmail("ana@test.com");
        mockUser.setIsActive(true);
        mockUser.setPasswordHash("hashedPassword");

        SecurityContextHolder.setContext(securityContext);
        lenient().when(passwordEncoder.matches("ABC123", "hash_ABC123")).thenReturn(true);
        lenient().when(rateLimiterService.tryConsume(startsWith("reset-request "))).thenReturn(true);
    }

    // The mocked context lives on the test thread: left there, later integration tests cannot authenticate.
    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getAuthenticatedUser_debeRetornarUsuario_cuandoEstaAutenticado() {
        when(securityContext.getAuthentication()).thenReturn(authentication);
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("ana@test.com");
        when(userRepository.findByEmailIgnoreCase("ana@test.com")).thenReturn(Optional.of(mockUser));

        User result = authService.getAuthenticatedUser();

        assertNotNull(result);
        assertEquals("ana@test.com", result.getEmail());
    }

    @Test
    void getAuthenticatedUser_debeLanzarExcepcion_cuandoNoHayAutenticacion() {
        when(securityContext.getAuthentication()).thenReturn(null);

        assertThrows(BadCredentialsException.class, () -> authService.getAuthenticatedUser());
    }

    @Test
    void getAuthenticatedUser_debeLanzarExcepcion_cuandoUsuarioNoExiste() {
        when(securityContext.getAuthentication()).thenReturn(authentication);
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("noexiste@test.com");
        when(userRepository.findByEmailIgnoreCase("noexiste@test.com")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> authService.getAuthenticatedUser());
    }

    @Test
    void requestReset_debeEnviarEmail_cuandoDatosCorrectos() {
        when(rateLimiterService.tryConsume("ana@test.com")).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("ana@test.com")).thenReturn(Optional.of(mockUser));
        when(tokenRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        authService.requestReset("ana@test.com");

        verify(emailService).sendResetEmail(eq("ana@test.com"), eq("Ana García"), anyString());
        verify(tokenRepository).save(any(ActivationToken.class));
    }

    @Test
    void requestReset_noEnviaNadaYNoLanza_cuandoCuotaDeEmailsAgotada() {
        when(rateLimiterService.tryConsume("ana@test.com")).thenReturn(false);
        when(userRepository.findByEmailIgnoreCase("ana@test.com")).thenReturn(Optional.of(mockUser));

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> authService.requestReset("ana@test.com"));
        verify(tokenRepository, never()).save(any());
        verify(emailService, never()).sendResetEmail(any(), any(), any());
    }

    @Test
    void requestReset_noEnviaNadaYNoLanza_cuandoUsuarioNoExiste() {
        when(userRepository.findByEmailIgnoreCase("noexiste@test.com")).thenReturn(Optional.empty());

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> authService.requestReset("noexiste@test.com"));
        verify(rateLimiterService, never()).tryConsume("noexiste@test.com");
        verify(tokenRepository, never()).save(any());
        verify(emailService, never()).sendResetEmail(any(), any(), any());
    }

    @Test
    void requestReset_noEnviaNadaYNoLanza_cuandoCuentaNoActivada() {
        mockUser.setIsActive(false);
        when(userRepository.findByEmailIgnoreCase("ana@test.com")).thenReturn(Optional.of(mockUser));

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> authService.requestReset("ana@test.com"));
        verify(rateLimiterService, never()).tryConsume("ana@test.com");
        verify(tokenRepository, never()).save(any());
        verify(emailService, never()).sendResetEmail(any(), any(), any());
    }

    @Test
    void requestReset_noEnviaNadaYNoLanza_cuandoUsuarioDesactivado() {
        mockUser.setDeactivated(true);
        when(userRepository.findByEmailIgnoreCase("ana@test.com")).thenReturn(Optional.of(mockUser));

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> authService.requestReset("ana@test.com"));
        verify(rateLimiterService, never()).tryConsume("ana@test.com");
        verify(tokenRepository, never()).save(any());
        verify(emailService, never()).sendResetEmail(any(), any(), any());
    }

    @Test
    void confirmReset_debeLanzarNotFound_cuandoUsuarioDesactivadoConTokenAnterior() {
        mockUser.setDeactivated(true);
        mockUser.setPasswordHash("oldHash");
        ActivationToken token = new ActivationToken();
        token.setUser(mockUser);
        token.setCode("hash_ABC123");
        token.setUsed(false);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@test.com", TokenType.RESET))
                .thenReturn(Optional.of(token));

        assertThrows(ResourceNotFoundException.class, () -> authService.confirmReset(
                new ResetPasswordConfirmRequest("ana@test.com", "ABC123", "nuevaPass123", "nuevaPass123")));

        assertEquals("oldHash", mockUser.getPasswordHash());
        assertFalse(token.isUsed());
        assertEquals(0, token.getFailedAttempts());
        verify(userRepository, never()).save(any());
    }

    @Test
    void confirmReset_debeCambiarContrasena_cuandoDatosCorrectos() {
        ActivationToken token = new ActivationToken();
        token.setUser(mockUser);
        token.setCode("hash_ABC123");
        token.setUsed(false);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));

        ResetPasswordConfirmRequest dto = new ResetPasswordConfirmRequest("ana@test.com", "ABC123", "nuevaPass123", "nuevaPass123");

        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@test.com", TokenType.RESET))
                .thenReturn(Optional.of(token));
        when(passwordEncoder.encode("nuevaPass123")).thenReturn("hashedNuevaPass");

        authService.confirmReset(dto);

        assertTrue(token.isUsed());
        assertEquals("hashedNuevaPass", mockUser.getPasswordHash());
        verify(userRepository).incrementSessionVersion(1L);
        verify(userRepository).save(mockUser);
        verify(entityManager).refresh(token, LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void confirmReset_debeLanzarExcepcion_cuandoCodigoIncorrecto() {
        ActivationToken token = new ActivationToken();
        token.setUser(mockUser);
        token.setCode("hash_ABC123");
        token.setUsed(false);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));

        ResetPasswordConfirmRequest dto = new ResetPasswordConfirmRequest("ana@test.com", "WRONG1", "nuevaPass123", "nuevaPass123");

        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@test.com", TokenType.RESET))
                .thenReturn(Optional.of(token));

        assertThrows(BadRequestException.class, () -> authService.confirmReset(dto));
        verify(userRepository, never()).incrementSessionVersion(any());
    }

    @Test
    void confirmReset_debeLanzarExcepcion_cuandoTokenExpirado() {
        ActivationToken token = new ActivationToken();
        token.setUser(mockUser);
        token.setCode("hash_ABC123");
        token.setUsed(false);
        token.setExpiresAt(LocalDateTime.now().minusMinutes(10));

        ResetPasswordConfirmRequest dto = new ResetPasswordConfirmRequest("ana@test.com", "ABC123", "nuevaPass123", "nuevaPass123");

        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@test.com", TokenType.RESET))
                .thenReturn(Optional.of(token));

        assertThrows(BadRequestException.class, () -> authService.confirmReset(dto));
        verify(userRepository, never()).incrementSessionVersion(any());
    }

    @Test
    void confirmReset_debeLanzarExcepcion_cuandoContrasenasNoCoinciden() {
        ActivationToken token = new ActivationToken();
        token.setUser(mockUser);
        token.setCode("hash_ABC123");
        token.setUsed(false);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));

        ResetPasswordConfirmRequest dto = new ResetPasswordConfirmRequest("ana@test.com", "ABC123", "pass1", "pass2");

        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@test.com", TokenType.RESET))
                .thenReturn(Optional.of(token));

        assertThrows(BadRequestException.class, () -> authService.confirmReset(dto));
        verify(userRepository, never()).incrementSessionVersion(any());
    }

    // ── Intentos fallidos de código ──────────────────────────────────────────

    private ActivationToken resetToken(int failedAttempts) {
        ActivationToken token = new ActivationToken();
        token.setUser(mockUser);
        token.setCode("hash_ABC123");
        token.setUsed(false);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        token.setFailedAttempts(failedAttempts);
        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@test.com", TokenType.RESET))
                .thenReturn(Optional.of(token));
        return token;
    }

    @Test
    void confirmReset_debeSumarIntentoFallido_cuandoCodigoIncorrecto() {
        ActivationToken token = resetToken(0);
        ResetPasswordConfirmRequest dto = new ResetPasswordConfirmRequest("ana@test.com", "WRONG1", "nuevaPass123", "nuevaPass123");

        assertThrows(BadRequestException.class, () -> authService.confirmReset(dto));

        assertEquals(1, token.getFailedAttempts());
        verify(tokenRepository).save(token);
    }

    @Test
    void confirmReset_debeSumarIntentoFallido_cuandoTokenExpirado() {
        ActivationToken token = resetToken(0);
        token.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        ResetPasswordConfirmRequest dto = new ResetPasswordConfirmRequest("ana@test.com", "ABC123", "nuevaPass123", "nuevaPass123");

        assertThrows(BadRequestException.class, () -> authService.confirmReset(dto));

        assertEquals(1, token.getFailedAttempts());
        verify(tokenRepository).save(token);
    }

    @Test
    void confirmReset_debeCambiarContrasena_cuandoCuatroFallosYCodigoCorrecto() {
        resetToken(4);
        when(passwordEncoder.encode("nuevaPass123")).thenReturn("hashedNuevaPass");

        authService.confirmReset(new ResetPasswordConfirmRequest("ana@test.com", "ABC123", "nuevaPass123", "nuevaPass123"));

        assertEquals("hashedNuevaPass", mockUser.getPasswordHash());
    }

    @Test
    void confirmReset_debeSumarIntentoFallido_cuandoTokenYaUsado() {
        ActivationToken token = resetToken(0);
        token.setUsed(true);
        ResetPasswordConfirmRequest dto = new ResetPasswordConfirmRequest("ana@test.com", "ABC123", "nuevaPass123", "nuevaPass123");

        assertThrows(BadRequestException.class, () -> authService.confirmReset(dto));

        assertEquals(1, token.getFailedAttempts());
        verify(tokenRepository).save(token);
        verify(userRepository, never()).save(any());
    }

    @Test
    void confirmReset_debeLanzarRateLimit_cuandoCincoFallosAunqueCodigoCorrecto() {
        ActivationToken token = resetToken(5);
        ResetPasswordConfirmRequest dto = new ResetPasswordConfirmRequest("ana@test.com", "ABC123", "nuevaPass123", "nuevaPass123");

        RateLimitException ex = assertThrows(RateLimitException.class, () -> authService.confirmReset(dto));

        assertTrue(ex.getMessage().toLowerCase().contains("espera"));
        assertTrue(ex.getMessage().toLowerCase().contains("código"));
        assertEquals("hashedPassword", mockUser.getPasswordHash());
        assertFalse(token.isUsed());
        verify(userRepository, never()).save(any());
    }

    // ── Límite de emails ─────────────────────────────────────────────────────

    @Test
    void requestReset_debeUsarEmailEnMinusculasComoClave() {
        when(rateLimiterService.tryConsume("ana@test.com")).thenReturn(false);
        when(userRepository.findByEmailIgnoreCase(any())).thenReturn(Optional.of(mockUser));

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> authService.requestReset("Ana@Test.com"));

        verify(rateLimiterService).tryConsume("ana@test.com");
        verify(emailService, never()).sendResetEmail(any(), any(), any());
    }

    @Test
    void requestReset_nuevoTokenEmpiezaConCeroIntentosFallidos() {
        when(rateLimiterService.tryConsume("ana@test.com")).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("ana@test.com")).thenReturn(Optional.of(mockUser));

        authService.requestReset("ana@test.com");

        org.mockito.ArgumentCaptor<ActivationToken> captor = org.mockito.ArgumentCaptor.forClass(ActivationToken.class);
        verify(tokenRepository).save(captor.capture());
        assertEquals(0, captor.getValue().getFailedAttempts());
    }

    @Test
    void requestReset_emailsThePlainCodeAndSavesOnlyItsHash() {
        when(rateLimiterService.tryConsume("ana@test.com")).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("ana@test.com")).thenReturn(Optional.of(mockUser));
        when(passwordEncoder.encode(anyString())).thenAnswer(i -> "hash_" + i.getArgument(0));

        authService.requestReset("ana@test.com");

        org.mockito.ArgumentCaptor<ActivationToken> saved = org.mockito.ArgumentCaptor.forClass(ActivationToken.class);
        org.mockito.ArgumentCaptor<String> sent = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(tokenRepository).save(saved.capture());
        verify(emailService).sendResetEmail(eq("ana@test.com"), eq("Ana García"), sent.capture());
        assertEquals(6, sent.getValue().length());
        assertEquals("hash_" + sent.getValue(), saved.getValue().getCode());
    }

    @Test
    void confirmReset_whenTokenUsedOrExpired_doesNotCheckTheCode() {
        ActivationToken token = resetToken(0);
        token.setExpiresAt(LocalDateTime.now().minusMinutes(1));

        assertThrows(BadRequestException.class, () -> authService.confirmReset(
                new ResetPasswordConfirmRequest("ana@test.com", "ABC123", "nuevaPass123", "nuevaPass123")));

        assertEquals(1, token.getFailedAttempts());
        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    void requestReset_debeLimitarAntesDeBuscarUsuario_conCuotaPropia() {
        when(rateLimiterService.tryConsume("reset-request ghost@test.com")).thenReturn(false);

        assertThrows(RateLimitException.class, () -> authService.requestReset("Ghost@Test.com"));

        verify(userRepository, never()).findByEmailIgnoreCase(any());
        verify(rateLimiterService, never()).tryConsume("ghost@test.com");
        verify(emailService, never()).sendResetEmail(any(), any(), any());
    }

    @Test
    void requestReset_afterCodeIsLockedOut_newCodeAllowsPasswordReset() {
        resetToken(5);
        when(rateLimiterService.tryConsume("ana@test.com")).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("ana@test.com")).thenReturn(Optional.of(mockUser));
        when(passwordEncoder.encode(anyString())).thenAnswer(i -> "hash_" + i.getArgument(0));
        when(passwordEncoder.encode("nuevaPass123")).thenReturn("hashedNuevaPass");

        assertThrows(RateLimitException.class, () -> authService
                .confirmReset(new ResetPasswordConfirmRequest("ana@test.com", "ABC123", "nuevaPass123", "nuevaPass123")));
        assertEquals("hashedPassword", mockUser.getPasswordHash());

        authService.requestReset("ana@test.com");

        org.mockito.ArgumentCaptor<ActivationToken> captor = org.mockito.ArgumentCaptor.forClass(ActivationToken.class);
        verify(tokenRepository).save(captor.capture());
        ActivationToken fresh = captor.getValue();
        assertEquals(0, fresh.getFailedAttempts());
        org.mockito.ArgumentCaptor<String> sentCode = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(emailService).sendResetEmail(eq("ana@test.com"), eq("Ana García"), sentCode.capture());
        when(passwordEncoder.matches(sentCode.getValue(), fresh.getCode())).thenReturn(true);
        when(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@test.com", TokenType.RESET))
                .thenReturn(Optional.of(fresh));

        authService.confirmReset(
                new ResetPasswordConfirmRequest("ana@test.com", sentCode.getValue(), "nuevaPass123", "nuevaPass123"));

        assertEquals("hashedNuevaPass", mockUser.getPasswordHash());
        assertTrue(fresh.isUsed());
    }

    @Test
    void should_log_user_id_and_cause_without_full_address_and_rethrow_when_reset_email_fails() {
        ch.qos.logback.classic.Logger logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory
                .getLogger(AuthServiceImpl.class);
        ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent> appender = new ch.qos.logback.core.read.ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            mockUser.setId(31L);
            when(rateLimiterService.tryConsume("ana@test.com")).thenReturn(true);
            when(userRepository.findByEmailIgnoreCase("ana@test.com")).thenReturn(Optional.of(mockUser));
            when(tokenRepository.save(any())).thenAnswer(i -> i.getArgument(0));
            IllegalStateException failure = new IllegalStateException("SMTP caído para ana@test.com");
            org.mockito.Mockito.doThrow(failure).when(emailService).sendResetEmail(anyString(), anyString(),
                    anyString());

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> authService.requestReset("ana@test.com"));

            assertEquals(failure, thrown);
            java.util.List<String> logs = appender.list.stream().map(e -> e.getFormattedMessage()
                    + (e.getThrowableProxy() == null ? "" : " " + e.getThrowableProxy().getClassName() + " "
                            + e.getThrowableProxy().getMessage()))
                    .toList();
            assertTrue(logs.stream().anyMatch(l -> l.contains("31") && l.contains("IllegalStateException")
                    && l.contains("SMTP caído")));
            assertTrue(logs.stream().noneMatch(l -> l.contains("ana@test.com")));
        } finally {
            logger.detachAppender(appender);
        }
    }
}
