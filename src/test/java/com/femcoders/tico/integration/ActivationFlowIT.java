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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


// application.properties fixes the PostgreSQL dialect, whose row lock syntax H2 does not know.
@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class ActivationFlowIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private ActivationTokenRepository tokenRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @MockitoBean private EmailService emailService;

    private void resend(String email, int expectedStatus) throws Exception {
        mockMvc.perform(post("/api/activation/resend")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().is(expectedStatus));
    }

    private String lastActivationCodeSentTo(String email) {
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(emailService, org.mockito.Mockito.atLeastOnce()).sendActivationEmail(org.mockito.ArgumentMatchers.eq(email), anyString(), captor.capture());
        return captor.getValue();
    }

    private void requestReset(String email, int expectedStatus) throws Exception {
        mockMvc.perform(post("/api/auth/password/request")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().is(expectedStatus));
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
        String plain = lastActivationCodeSentTo("maria@test.com");
        assertEquals(6, plain.length());
        assertNotEquals(plain, newToken.getCode());
        assertTrue(passwordEncoder.matches(plain, newToken.getCode()));
        assertFalse(passwordEncoder.matches("OLD123", newToken.getCode()));
    }

    @Test
    void activateAccount_withCodeFromBeforeTheMigration_returnsTheSameErrorAsUnknownToken() throws Exception {
        saveUser("legacy@test.com", false);
        // V5 deletes every old row, so a pre-migration code finds no pending token.
        jdbcTemplate.update("delete from activation_tokens");

        activate("legacy@test.com", "OLD123", 404);
        activate("nobody@test.com", "OLD123", 404);
    }

    @Test
    void activationFlow_codeInDatabaseIsNeverThePlainCodeFromTheEmail() throws Exception {
        saveUser("flow@test.com", false);
        resend("flow@test.com", 200);
        String plain = lastActivationCodeSentTo("flow@test.com");

        java.util.List<String> stored = jdbcTemplate.queryForList(
                "select code from activation_tokens where type = 'ACTIVATION'", String.class);
        assertFalse(stored.isEmpty());
        assertFalse(stored.contains(plain));

        activate("flow@test.com", plain, 200);
        assertTrue(userRepository.findByEmail("flow@test.com").orElseThrow().getIsActive());
    }

    @Test
    void requestReset_codeInDatabaseIsNeverThePlainCodeFromTheEmail() throws Exception {
        saveUser("rflow@test.com", true);
        requestReset("rflow@test.com", 200);
        org.mockito.ArgumentCaptor<String> captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(emailService).sendResetEmail(org.mockito.ArgumentMatchers.eq("rflow@test.com"), anyString(), captor.capture());

        java.util.List<String> stored = jdbcTemplate.queryForList(
                "select code from activation_tokens where type = 'RESET'", String.class);
        assertFalse(stored.contains(captor.getValue()));

        ResetPasswordConfirmRequest dto = new ResetPasswordConfirmRequest("rflow@test.com", captor.getValue(), "brandNew99", "brandNew99");
        mockMvc.perform(post("/api/auth/password/confirm")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk());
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
        activate("lock3@test.com", lastActivationCodeSentTo("lock3@test.com"), 200);
        assertTrue(userRepository.findByEmail("lock3@test.com").orElseThrow().getIsActive());
    }

    @Test
    void resendCode_fourthRequestWithinLimit_returns429AndSendsNoFourthEmail() throws Exception {
        saveUser("flood@test.com", false);
        for (int i = 0; i < 3; i++) {
            resend("flood@test.com", 200);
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
    void requestReset_fourthRequestWithinLimit_returns429AndSendsNoFourthEmail() throws Exception {
        saveUser("resetflood@test.com", true);
        for (int i = 0; i < 3; i++) {
            requestReset("resetflood@test.com", 200);
        }

        requestReset("resetflood@test.com", 429);

        verify(emailService, times(3)).sendResetEmail(anyString(), anyString(), anyString());
    }

    @Test
    void activationResendsAndResetRequests_shareTheLimitOfThreePerAccount() throws Exception {
        User user = saveUser("mixed@test.com", false);
        resend("mixed@test.com", 200);
        resend("mixed@test.com", 200);
        ActivationToken fresh = tokenRepository
                .findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("mixed@test.com", TokenType.ACTIVATION)
                .orElseThrow();
        activate("mixed@test.com", lastActivationCodeSentTo("mixed@test.com"), 200);
        assertTrue(userRepository.findById(user.getId()).orElseThrow().getIsActive());

        requestReset("mixed@test.com", 200);
        requestReset("mixed@test.com", 429);

        verify(emailService, times(2)).sendActivationEmail(anyString(), anyString(), anyString());
        verify(emailService, times(1)).sendResetEmail(anyString(), anyString(), anyString());
    }

    @Test
    void requestReset_forInactiveAccount_doesNotConsumeTheActivationResendAllowance() throws Exception {
        saveUser("victim@test.com", false);
        for (int i = 0; i < 3; i++) {
            requestReset("victim@test.com", 400);
        }
        // The request limit is taken before the lookup, so even an inactive or unknown email is refused.
        requestReset("victim@test.com", 429);
        requestReset("ghost@test.com", 404);

        resend("victim@test.com", 200);
    }

    @Test
    void activateAccount_whenCodeAlreadyUsed_keepsTheNotFoundOfAMissingPendingToken() throws Exception {
        User user = saveUser("used1@test.com", false);
        ActivationToken token = saveToken(user, "ABC123", TokenType.ACTIVATION, true, LocalDateTime.now().plusMinutes(30));

        activate("used1@test.com", "ABC123", 404);

        assertEquals(0, tokenRepository.findById(token.getId()).orElseThrow().getFailedAttempts());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void activateAccount_concurrentWrongCodes_areAllCounted() throws Exception {
        User user = saveUser("race@test.com", false);
        ActivationToken token = saveToken(user, "ABC123", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(30));
        int threads = 10;
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads);
        try {
            java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
            java.util.List<java.util.concurrent.Future<Integer>> results = new java.util.ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    ActivationRequest dto = new ActivationRequest("race@test.com", "WRONG1", "newPassword1", "newPassword1");
                    return mockMvc.perform(post("/api/activation/activate")
                                    .with(csrf())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(objectMapper.writeValueAsString(dto)))
                            .andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            int badRequests = 0;
            int tooMany = 0;
            for (java.util.concurrent.Future<Integer> result : results) {
                int code = result.get();
                if (code == 400) {
                    badRequests++;
                } else if (code == 429) {
                    tooMany++;
                }
            }

            assertEquals(5, badRequests);
            assertEquals(threads - 5, tooMany);
            assertEquals(5, tokenRepository.findById(token.getId()).orElseThrow().getFailedAttempts());
        } finally {
            pool.shutdown();
            tokenRepository.deleteById(token.getId());
            userRepository.deleteById(user.getId());
        }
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

    @Test
    void resendCode_forDeactivatedUser_returns404LikeUnknownEmailAndSendsNothing() throws Exception {
        User user = saveUser("off@test.com", false);
        user.setDeactivated(true);
        userRepository.save(user);

        resend("off@test.com", 404);
        resend("nobody@test.com", 404);

        verify(emailService, never()).sendActivationEmail(anyString(), anyString(), anyString());
        assertTrue(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(
                "off@test.com", TokenType.ACTIVATION).isEmpty());
    }

    @Test
    void activateAccount_forDeactivatedUserWithValidCode_returns404AndChangesNothing() throws Exception {
        User user = saveUser("off2@test.com", false);
        user.setDeactivated(true);
        userRepository.save(user);
        ActivationToken token = saveToken(user, "ABC123", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(30));

        activate("off2@test.com", "ABC123", 404);

        User after = userRepository.findByEmail("off2@test.com").orElseThrow();
        assertFalse(after.getIsActive());
        assertEquals("hashed_temp", after.getPasswordHash());
        assertEquals(0, tokenRepository.findById(token.getId()).orElseThrow().getFailedAttempts());
    }

    @Test
    void neverActivatedUser_afterReactivation_canResendCodeAndActivate() throws Exception {
        User user = saveUser("back@test.com", false);
        user.setDeactivated(true);
        userRepository.save(user);
        user.setDeactivated(false);
        userRepository.save(user);

        resend("back@test.com", 200);
        activate("back@test.com", lastActivationCodeSentTo("back@test.com"), 200);

        assertTrue(userRepository.findByEmail("back@test.com").orElseThrow().getIsActive());
    }

    @Test
    void requestReset_forDeactivatedUser_returns400AndSendsNothing() throws Exception {
        User user = saveUser("off3@test.com", true);
        user.setDeactivated(true);
        userRepository.save(user);

        requestReset("off3@test.com", 400);

        verify(emailService, never()).sendResetEmail(anyString(), anyString(), anyString());
    }

    @Test
    void confirmReset_forUserDeactivatedAfterRequestingCode_returns404AndPasswordUnchanged() throws Exception {
        User user = saveUser("off4@test.com", true);
        saveToken(user, "RST123", TokenType.RESET, false, LocalDateTime.now().plusMinutes(30));
        user.setDeactivated(true);
        userRepository.save(user);

        ResetPasswordConfirmRequest dto = new ResetPasswordConfirmRequest("off4@test.com", "RST123", "newPassword1", "newPassword1");
        mockMvc.perform(post("/api/auth/password/confirm")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isNotFound());

        assertEquals("hashed_temp", userRepository.findByEmail("off4@test.com").orElseThrow().getPasswordHash());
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
        token.setCode(passwordEncoder.encode(code));
        token.setType(type);
        token.setUsed(used);
        token.setExpiresAt(expiresAt);
        return tokenRepository.save(token);
    }
}
