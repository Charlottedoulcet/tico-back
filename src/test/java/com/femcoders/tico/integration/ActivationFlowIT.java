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
import com.femcoders.tico.service.event.ActivationEmailEvent;
import com.femcoders.tico.service.event.PasswordResetEmailEvent;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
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
@RecordApplicationEvents
class ActivationFlowIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private ActivationTokenRepository tokenRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @MockitoBean private EmailService emailService;
    @Autowired private ApplicationEvents events;

    // The test transaction never commits, so the mail listeners (AFTER_COMMIT) do not run here:
    // what the services hand over is read from the published events.
    private java.util.List<ActivationEmailEvent> activationEvents() {
        return events.stream(ActivationEmailEvent.class).toList();
    }

    private java.util.List<PasswordResetEmailEvent> resetEvents() {
        return events.stream(PasswordResetEmailEvent.class).toList();
    }

    // The limiter caps new counters per remote address, so each request comes from its own address.
    private static final java.util.concurrent.atomic.AtomicInteger NEXT_ADDRESS =
            new java.util.concurrent.atomic.AtomicInteger();

    private static org.springframework.test.web.servlet.request.RequestPostProcessor freshAddress() {
        return request -> {
            int n = NEXT_ADDRESS.incrementAndGet();
            request.setRemoteAddr("10." + (n >> 16 & 255) + "." + (n >> 8 & 255) + "." + (n & 255));
            return request;
        };
    }

    private void resend(String email, int expectedStatus) throws Exception {
        mockMvc.perform(post("/api/activation/resend")
                        .with(csrf()).with(freshAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().is(expectedStatus));
    }

    private String lastActivationCodeSentTo(String email) {
        return activationEvents().stream().filter(e -> e.toEmail().equals(email))
                .reduce((first, second) -> second).orElseThrow().code();
    }

    private void resendEmptyOk(String email) throws Exception {
        mockMvc.perform(post("/api/activation/resend")
                        .with(csrf()).with(freshAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(""));
    }

    private void requestResetEmptyOk(String email) throws Exception {
        mockMvc.perform(post("/api/auth/password/request")
                        .with(csrf()).with(freshAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(""));
    }

    private void requestReset(String email, int expectedStatus) throws Exception {
        mockMvc.perform(post("/api/auth/password/request")
                        .with(csrf()).with(freshAddress())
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

        User updated = userRepository.findByEmailIgnoreCase("ana@test.com").orElseThrow();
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

        assertFalse(userRepository.findByEmailIgnoreCase("carlos@test.com").orElseThrow().getIsActive());
    }

    @Test
    void resendCode_createsNewToken_withDifferentCode() throws Exception {
        User user = saveUser("maria@test.com", false);
        saveToken(user, "OLD123", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(30));

        mockMvc.perform(post("/api/activation/resend")
                        .with(csrf()).with(freshAddress())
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
    void activationFlow_codeInDatabaseIsNeverThePlainCodeFromTheEmail() throws Exception {
        saveUser("flow@test.com", false);
        resend("flow@test.com", 200);
        String plain = lastActivationCodeSentTo("flow@test.com");

        java.util.List<String> stored = jdbcTemplate.queryForList(
                "select code from activation_tokens where type = 'ACTIVATION'", String.class);
        assertFalse(stored.isEmpty());
        assertFalse(stored.contains(plain));

        activate("flow@test.com", plain, 200);
        assertTrue(userRepository.findByEmailIgnoreCase("flow@test.com").orElseThrow().getIsActive());
    }

    @Test
    void requestReset_codeInDatabaseIsNeverThePlainCodeFromTheEmail() throws Exception {
        saveUser("rflow@test.com", true);
        requestReset("rflow@test.com", 200);
        String sentCode = resetEvents().stream().filter(e -> e.toEmail().equals("rflow@test.com"))
                .reduce((first, second) -> second).orElseThrow().code();

        java.util.List<String> stored = jdbcTemplate.queryForList(
                "select code from activation_tokens where type = 'RESET'", String.class);
        assertFalse(stored.contains(sentCode));

        ResetPasswordConfirmRequest dto = new ResetPasswordConfirmRequest("rflow@test.com", sentCode, "brandNew99", "brandNew99");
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

        User updated = userRepository.findByEmailIgnoreCase("pedro@test.com").orElseThrow();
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
        assertFalse(userRepository.findByEmailIgnoreCase("lock1@test.com").orElseThrow().getIsActive());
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

        User unchanged = userRepository.findByEmailIgnoreCase("lock2@test.com").orElseThrow();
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
                        .with(csrf()).with(freshAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"lock3@test.com\"}"))
                .andExpect(status().isOk());

        ActivationToken fresh = tokenRepository
                .findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("lock3@test.com", TokenType.ACTIVATION)
                .orElseThrow();
        assertEquals(0, fresh.getFailedAttempts());
        activate("lock3@test.com", lastActivationCodeSentTo("lock3@test.com"), 200);
        assertTrue(userRepository.findByEmailIgnoreCase("lock3@test.com").orElseThrow().getIsActive());
    }

    @Test
    void resendCode_fourthRequestWithinLimit_returns429AndSendsNoFourthEmail() throws Exception {
        saveUser("flood@test.com", false);
        for (int i = 0; i < 3; i++) {
            resend("flood@test.com", 200);
        }
        long tokensBefore = tokenRepository.count();

        mockMvc.perform(post("/api/activation/resend")
                        .with(csrf()).with(freshAddress())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"flood@test.com\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.mensaje").value(org.hamcrest.Matchers.containsString("Espera")));

        assertEquals(3, activationEvents().size());
        assertEquals(tokensBefore, tokenRepository.count());
    }

    @Test
    void resendCode_fourthRequestForUnknownEmail_returns429LikeAnExistingOne() throws Exception {
        for (int i = 0; i < 3; i++) {
            resendEmptyOk("nobody-flood@test.com");
        }

        resend("nobody-flood@test.com", 429);
    }

    @Test
    void requestReset_fourthRequestForUnknownEmail_returns429LikeAnExistingOne() throws Exception {
        for (int i = 0; i < 3; i++) {
            requestResetEmptyOk("nobody-reset@test.com");
        }

        requestReset("nobody-reset@test.com", 429);
    }

    @Test
    void requestReset_fourthRequestWithinLimit_returns429AndSendsNoFourthEmail() throws Exception {
        saveUser("resetflood@test.com", true);
        for (int i = 0; i < 3; i++) {
            requestReset("resetflood@test.com", 200);
        }

        requestReset("resetflood@test.com", 429);

        assertEquals(3, resetEvents().size());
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

        requestResetEmptyOk("mixed@test.com");
        requestResetEmptyOk("mixed@test.com");

        assertEquals(2, activationEvents().size());
        assertEquals(1, resetEvents().size());
    }

    @Test
    void requestReset_forInactiveOrUnknownEmail_doesNotConsumeTheActivationResendAllowance() throws Exception {
        saveUser("victim@test.com", false);
        for (int i = 0; i < 3; i++) {
            requestResetEmptyOk("victim@test.com");
        }
        // The request limit is taken before the lookup, so even an inactive or unknown email is refused.
        requestReset("victim@test.com", 429);
        requestResetEmptyOk("ghost@test.com");

        resend("victim@test.com", 200);
        assertEquals(1, activationEvents().size());
    }

    private int freshEmailsAllowedFromOneAddress(String address, String prefix, boolean existing, String path)
            throws Exception {
        int allowed = 0;
        for (int i = 0; i < 40; i++) {
            String email = prefix + i + "@test.com";
            if (existing) {
                saveUser(email, path.contains("password"));
            }
            int status = mockMvc.perform(post(path)
                            .with(csrf())
                            .with(request -> {
                                request.setRemoteAddr(address);
                                return request;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\"}"))
                    .andReturn().getResponse().getStatus();
            if (status == 429) {
                break;
            }
            allowed++;
        }
        return allowed;
    }

    @Test
    void resendAndReset_fromOneAddress_consumeTheSameAddressAllowanceForEligibleAndUnknownEmails() throws Exception {
        assertEquals(
                freshEmailsAllowedFromOneAddress("172.16.0.1", "res-real", true, "/api/activation/resend"),
                freshEmailsAllowedFromOneAddress("172.16.0.2", "res-ghost", false, "/api/activation/resend"));
        assertEquals(
                freshEmailsAllowedFromOneAddress("172.16.0.3", "rst-real", true, "/api/auth/password/request"),
                freshEmailsAllowedFromOneAddress("172.16.0.4", "rst-ghost", false, "/api/auth/password/request"));
    }

    private int postFromAddress(String address, String path, String email) throws Exception {
        return mockMvc.perform(post(path)
                        .with(csrf())
                        .with(request -> {
                            request.setRemoteAddr(address);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andReturn().getResponse().getStatus();
    }

    private int freshEmailsAllowedAfter(String address, String path, String probedEmail, String prefix) throws Exception {
        for (int i = 0; i < 19; i++) {
            assertEquals(200, postFromAddress(address, path, prefix + "fill" + i + "@test.com"));
        }
        assertEquals(200, postFromAddress(address, path, probedEmail));
        int allowed = 0;
        while (allowed < 40 && postFromAddress(address, path, prefix + "after" + allowed + "@test.com") != 429) {
            allowed++;
        }
        return allowed;
    }

    @Test
    void resendAndReset_fromOneAddress_sameAddressAllowanceWhenTheSharedCounterOrAnotherCaseAlreadyExists()
            throws Exception {
        // Resend: an account that got reset emails (shared counter exists) and then became inactive.
        User wasActive = saveUser("was-active@test.com", true);
        requestResetEmptyOk("was-active@test.com");
        assertEquals(1, resetEvents().size());
        wasActive.setIsActive(false);
        userRepository.save(wasActive);
        assertEquals(
                freshEmailsAllowedAfter("172.16.1.1", "/api/activation/resend", "was-active@test.com", "ra"),
                freshEmailsAllowedAfter("172.16.1.2", "/api/activation/resend", "never-was@test.com", "rb"));

        // Reset request: an account that got activation emails and then became active.
        User wasInactive = saveUser("was-inactive@test.com", false);
        resendEmptyOk("was-inactive@test.com");
        assertEquals(1, activationEvents().stream().filter(e -> e.toEmail().equals("was-inactive@test.com")).count());
        wasInactive.setIsActive(true);
        userRepository.save(wasInactive);
        assertEquals(
                freshEmailsAllowedAfter("172.16.1.3", "/api/auth/password/request", "was-inactive@test.com", "qa"),
                freshEmailsAllowedAfter("172.16.1.4", "/api/auth/password/request", "never-was2@test.com", "qb"));
    }

    @Test
    void resendCode_whenSharedEmailAllowanceIsUsedUp_returns200AndSendsNothing() throws Exception {
        User user = saveUser("busy@test.com", true);
        for (int i = 0; i < 3; i++) {
            requestResetEmptyOk("busy@test.com");
        }
        assertEquals(3, resetEvents().size());
        user.setIsActive(false);
        userRepository.save(user);

        resendEmptyOk("busy@test.com");

        assertEquals(0, activationEvents().size());
        assertTrue(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(
                "busy@test.com", TokenType.ACTIVATION).isEmpty());
    }

    @Test
    void resendAndResetRequest_return200WithEmptyBodyAndSendNothing_forUnknownActiveInactiveAndDeactivatedAccounts()
            throws Exception {
        saveUser("inactive-x@test.com", false);
        saveUser("active-x@test.com", true);
        User off = saveUser("off-x@test.com", true);
        off.setDeactivated(true);
        userRepository.save(off);
        User offInactive = saveUser("off-y@test.com", false);
        offInactive.setDeactivated(true);
        userRepository.save(offInactive);

        resendEmptyOk("ghost-x@test.com");
        resendEmptyOk("active-x@test.com");
        resendEmptyOk("off-x@test.com");
        resendEmptyOk("off-y@test.com");
        requestResetEmptyOk("ghost-x@test.com");
        requestResetEmptyOk("inactive-x@test.com");
        requestResetEmptyOk("off-x@test.com");
        requestResetEmptyOk("off-y@test.com");

        assertEquals(0, activationEvents().size());
        assertEquals(0, resetEvents().size());
        assertEquals(0, tokenRepository.count());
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
    void resendCode_forDeactivatedUser_returns200LikeUnknownEmailAndSendsNothing() throws Exception {
        User user = saveUser("off@test.com", false);
        user.setDeactivated(true);
        userRepository.save(user);

        resendEmptyOk("off@test.com");
        resendEmptyOk("nobody@test.com");

        assertEquals(0, activationEvents().size());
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

        User after = userRepository.findByEmailIgnoreCase("off2@test.com").orElseThrow();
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

        assertTrue(userRepository.findByEmailIgnoreCase("back@test.com").orElseThrow().getIsActive());
    }

    @Test
    void requestReset_forDeactivatedUser_returns200AndSendsNothing() throws Exception {
        User user = saveUser("off3@test.com", true);
        user.setDeactivated(true);
        userRepository.save(user);

        requestResetEmptyOk("off3@test.com");

        assertEquals(0, resetEvents().size());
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

        assertEquals("hashed_temp", userRepository.findByEmailIgnoreCase("off4@test.com").orElseThrow().getPasswordHash());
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
