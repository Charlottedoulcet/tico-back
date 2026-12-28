package com.femcoders.tico.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.dto.request.ResetPasswordConfirmRequest;
import com.femcoders.tico.dto.request.ActivationRequest;
import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.repository.ActivationTokenRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.service.EmailService;
import com.femcoders.tico.service.RateLimiterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class ActivationFlowIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private ActivationTokenRepository tokenRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;

    @MockitoBean private EmailService emailService;
    @MockitoBean private RateLimiterService rateLimiterService;

    @BeforeEach
    void setUp() {
        when(rateLimiterService.tryConsume(anyString())).thenReturn(true);
    }

    @Test
    void activateAccount_withValidToken_userBecomesActiveAndPasswordIsSet() throws Exception {
        User user = saveUser("ana@test.com", false);
        saveToken(user, "ABC123", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(30));

        ActivationRequest dto = new ActivationRequest("ana@test.com", "ABC123", "newPassword1", "newPassword1");

        mockMvc.perform(post("/api/activation/activate")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk());

        User updated = userRepository.findByEmail("ana@test.com").orElseThrow();
        assertTrue(updated.getIsActive());
        assertTrue(passwordEncoder.matches("newPassword1", updated.getPasswordHash()));
    }

    @Test
    void activateAccount_withExpiredToken_returns400AndUserStaysInactive() throws Exception {
        User user = saveUser("carlos@test.com", false);
        saveToken(user, "EXP123", TokenType.ACTIVATION, false, LocalDateTime.now().minusMinutes(1));

        ActivationRequest dto = new ActivationRequest("carlos@test.com", "EXP123", "newPassword1", "newPassword1");

        mockMvc.perform(post("/api/activation/activate")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());

        assertFalse(userRepository.findByEmail("carlos@test.com").orElseThrow().getIsActive());
    }

    @Test
    void resendCode_createsNewToken_withDifferentCode() throws Exception {
        User user = saveUser("maria@test.com", false);
        saveToken(user, "OLD123", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(30));

        mockMvc.perform(post("/api/activation/resend")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"maria@test.com\"}"))
                .andExpect(status().isOk());

        ActivationToken newToken = tokenRepository
                .findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("maria@test.com", TokenType.ACTIVATION)
                .orElseThrow();
        assertNotEquals("OLD123", newToken.getCode());
        assertEquals(6, newToken.getCode().length());
    }

    @Test
    void confirmReset_withValidToken_passwordChangesInDB() throws Exception {
        User user = saveUser("pedro@test.com", true);
        saveToken(user, "RST456", TokenType.RESET, false, LocalDateTime.now().plusMinutes(30));

        ResetPasswordConfirmRequest dto = new ResetPasswordConfirmRequest("pedro@test.com", "RST456", "brandNew99", "brandNew99");

        mockMvc.perform(post("/api/auth/password/confirm")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk());

        User updated = userRepository.findByEmail("pedro@test.com").orElseThrow();
        assertTrue(passwordEncoder.matches("brandNew99", updated.getPasswordHash()));
    }

    private void activate(String email, String code, int expectedStatus) throws Exception {
        ActivationRequest dto = new ActivationRequest(email, code, "newPassword1", "newPassword1");
        mockMvc.perform(post("/api/activation/activate")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    void activateAccount_afterFiveWrongCodes_correctCodeReturns429AndUserStaysInactive() throws Exception {
        User user = saveUser("lock1@test.com", false);
        saveToken(user, "ABC123", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(30));

        for (int i = 0; i < 5; i++) {
            activate("lock1@test.com", "WRONG1", 400);
        }

        ActivationRequest dto = new ActivationRequest("lock1@test.com", "ABC123", "newPassword1", "newPassword1");
        mockMvc.perform(post("/api/activation/activate")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.mensaje").value(org.hamcrest.Matchers.containsString("Espera")));
        assertFalse(userRepository.findByEmail("lock1@test.com").orElseThrow().getIsActive());
    }

    @Test
    void confirmReset_afterFiveWrongCodes_correctCodeReturns429AndPasswordUnchanged() throws Exception {
        User user = saveUser("lock2@test.com", true);
        saveToken(user, "RST456", TokenType.RESET, false, LocalDateTime.now().plusMinutes(30));

        for (int i = 0; i < 5; i++) {
            ResetPasswordConfirmRequest bad = new ResetPasswordConfirmRequest("lock2@test.com", "WRONG1", "brandNew99", "brandNew99");
            mockMvc.perform(post("/api/auth/password/confirm")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(bad)))
                    .andExpect(status().isBadRequest());
        }

        ResetPasswordConfirmRequest good = new ResetPasswordConfirmRequest("lock2@test.com", "RST456", "brandNew99", "brandNew99");
        mockMvc.perform(post("/api/auth/password/confirm")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(good)))
                .andExpect(status().isTooManyRequests());

        User unchanged = userRepository.findByEmail("lock2@test.com").orElseThrow();
        assertEquals("hashed_temp", unchanged.getPasswordHash());
    }

    @Test
    void resendCode_afterFiveWrongCodes_newTokenStartsAtZeroAndWorks() throws Exception {
        User user = saveUser("lock3@test.com", false);
        saveToken(user, "ABC123", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(30));
        for (int i = 0; i < 5; i++) {
            activate("lock3@test.com", "WRONG1", 400);
        }

        mockMvc.perform(post("/api/activation/resend")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"lock3@test.com\"}"))
                .andExpect(status().isOk());

        ActivationToken fresh = tokenRepository
                .findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("lock3@test.com", TokenType.ACTIVATION)
                .orElseThrow();
        assertEquals(0, fresh.getFailedAttempts());
        activate("lock3@test.com", fresh.getCode(), 200);
        assertTrue(userRepository.findByEmail("lock3@test.com").orElseThrow().getIsActive());
    }

    @Test
    void resendCode_fourthRequestWithinLimit_returns429AndSendsNoFourthEmail() throws Exception {
        User user = saveUser("flood@test.com", false);
        when(rateLimiterService.tryConsume("flood@test.com")).thenReturn(true, true, true, false);

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/activation/resend")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"flood@test.com\"}"))
                    .andExpect(status().isOk());
        }
        long tokensBefore = tokenRepository.count();

        mockMvc.perform(post("/api/activation/resend")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"flood@test.com\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.mensaje").value(org.hamcrest.Matchers.containsString("Espera")));

        verify(emailService, times(3)).sendActivationEmail(anyString(), anyString(), anyString());
        assertEquals(tokensBefore, tokenRepository.count());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void activateAccount_wrongCode_failedAttemptsArePersistedAfterFailedRequest() throws Exception {
        User user = saveUser("persist@test.com", false);
        ActivationToken token = saveToken(user, "ABC123", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(30));
        try {
            activate("persist@test.com", "WRONG1", 400);
            activate("persist@test.com", "WRONG2", 400);

            ActivationToken stored = tokenRepository.findById(token.getId()).orElseThrow();
            assertEquals(2, stored.getFailedAttempts());
        } finally {
            tokenRepository.deleteById(token.getId());
            userRepository.deleteById(user.getId());
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void confirmReset_wrongCode_failedAttemptsArePersistedAfterFailedRequest() throws Exception {
        User user = saveUser("persist2@test.com", true);
        ActivationToken token = saveToken(user, "RST456", TokenType.RESET, false, LocalDateTime.now().plusMinutes(30));
        try {
            ResetPasswordConfirmRequest bad = new ResetPasswordConfirmRequest("persist2@test.com", "WRONG1", "brandNew99", "brandNew99");
            mockMvc.perform(post("/api/auth/password/confirm")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(bad)))
                    .andExpect(status().isBadRequest());

            ActivationToken stored = tokenRepository.findById(token.getId()).orElseThrow();
            assertEquals(1, stored.getFailedAttempts());
        } finally {
            tokenRepository.deleteById(token.getId());
            userRepository.deleteById(user.getId());
        }
    }

    private User saveUser(String email, boolean active) {
        User user = new User();
        user.setName("Test User");
        user.setEmail(email);
        user.setPasswordHash("hashed_temp");
        user.setIsActive(active);
        return userRepository.save(user);
    }

    private ActivationToken saveToken(User owner, String code, TokenType type,
                                      boolean used, LocalDateTime expiresAt) {
        ActivationToken token = new ActivationToken();
        token.setUser(owner);
        token.setCode(code);
        token.setType(type);
        token.setUsed(used);
        token.setExpiresAt(expiresAt);
        return tokenRepository.save(token);
    }
}
