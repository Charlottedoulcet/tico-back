package com.femcoders.tico.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.dto.request.ActivationRequest;
import com.femcoders.tico.dto.request.ResetPasswordConfirmRequest;
import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.ActivationTokenRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.service.EmailService;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class PasswordLengthFlowIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private ActivationTokenRepository tokenRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;

    @MockitoBean private EmailService emailService;

    private ResultActions activate(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/activation/activate")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new ActivationRequest(email, "ABC123", password, password))));
    }

    private ResultActions confirmReset(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/password/confirm")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new ResetPasswordConfirmRequest(email, "ABC123", password, password))));
    }

    @Test
    void activate_withPasswordOfExactly72AsciiCharacters_succeeds() throws Exception {
        saveToken("a72@test.com", false, TokenType.ACTIVATION);

        activate("a72@test.com", "a".repeat(72)).andExpect(status().isOk());
    }

    @Test
    void activate_withPasswordOfExactly72BytesInUtf8_succeeds() throws Exception {
        saveToken("b72@test.com", false, TokenType.ACTIVATION);

        activate("b72@test.com", "é".repeat(36)).andExpect(status().isOk());
    }

    @Test
    void activate_with73AsciiCharacters_returns400WithPasswordErrorMentioning72() throws Exception {
        saveToken("a73@test.com", false, TokenType.ACTIVATION);

        activate("a73@test.com", "a".repeat(73))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.password").value(Matchers.containsString("72")));
    }

    @Test
    void activate_with37MultiByteCharactersOf74Bytes_returns400WithPasswordError() throws Exception {
        saveToken("m74@test.com", false, TokenType.ACTIVATION);

        activate("m74@test.com", "é".repeat(37))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.password").value(Matchers.containsString("72")));
    }

    @Test
    void activate_withTooLongPassword_doesNotConsumeTokenNorCountAFailedAttempt() throws Exception {
        ActivationToken token = saveToken("keep@test.com", false, TokenType.ACTIVATION);

        activate("keep@test.com", "é".repeat(37)).andExpect(status().isBadRequest());

        ActivationToken reloaded = tokenRepository.findById(token.getId()).orElseThrow();
        assertFalse(reloaded.isUsed());
        assertEquals(0, reloaded.getFailedAttempts());
        assertFalse(userRepository.findByEmailIgnoreCase("keep@test.com").orElseThrow().getIsActive());
    }

    @Test
    void activate_withSevenCharacterPassword_keepsTheMinimumLengthMessage() throws Exception {
        saveToken("min7@test.com", false, TokenType.ACTIVATION);

        activate("min7@test.com", "abcdefg")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.password")
                        .value("La contraseña debe tener al menos 8 caracteres"));
    }

    @Test
    void confirmReset_with73AsciiCharacters_returns400WithPasswordError() throws Exception {
        saveToken("r73@test.com", true, TokenType.RESET);

        confirmReset("r73@test.com", "a".repeat(73))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.password").value(Matchers.containsString("72")));
    }

    @Test
    void confirmReset_with37MultiByteCharactersOf74Bytes_returns400AndKeepsTokenUnused() throws Exception {
        ActivationToken token = saveToken("r74@test.com", true, TokenType.RESET);

        confirmReset("r74@test.com", "é".repeat(37))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.password").value(Matchers.containsString("72")));

        ActivationToken reloaded = tokenRepository.findById(token.getId()).orElseThrow();
        assertFalse(reloaded.isUsed());
        assertEquals(0, reloaded.getFailedAttempts());
    }

    @Test
    void confirmReset_withPasswordOfExactly72Bytes_succeeds() throws Exception {
        saveToken("r72@test.com", true, TokenType.RESET);

        confirmReset("r72@test.com", "é".repeat(36)).andExpect(status().isOk());
    }

    @Test
    void login_withPasswordOver72Bytes_failsOnlyAsWrongCredentials() throws Exception {
        User user = new User();
        user.setName("Test User");
        user.setEmail("long@test.com");
        user.setPasswordHash(passwordEncoder.encode("Password1!"));
        user.setIsActive(true);
        user.getRoles().add(UserRole.EMPLOYEE);
        userRepository.save(user);

        mockMvc.perform(post("/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        java.util.Map.of("email", "long@test.com", "password", "é".repeat(40)))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errores.password").doesNotExist());
    }

    @Test
    void activate_withTooLongPasswordAndWrongCode_returnsPasswordErrorAndCountsNoFailedAttempt() throws Exception {
        ActivationToken token = saveToken("wrong1@test.com", false, TokenType.ACTIVATION);

        mockMvc.perform(post("/api/activation/activate")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new ActivationRequest("wrong1@test.com", "WRONG1", "a".repeat(73), "a".repeat(73)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.password").value(Matchers.containsString("72")));

        assertEquals(0, tokenRepository.findById(token.getId()).orElseThrow().getFailedAttempts());
    }

    @Test
    void confirmReset_withTooLongPasswordAndWrongCode_returnsPasswordErrorAndCountsNoFailedAttempt() throws Exception {
        ActivationToken token = saveToken("wrong2@test.com", true, TokenType.RESET);

        mockMvc.perform(post("/api/auth/password/confirm")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new ResetPasswordConfirmRequest("wrong2@test.com", "WRONG1", "a".repeat(73), "a".repeat(73)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.password").value(Matchers.containsString("72")));

        assertEquals(0, tokenRepository.findById(token.getId()).orElseThrow().getFailedAttempts());
    }

    private ActivationToken saveToken(String email, boolean active, TokenType type) {
        User user = new User();
        user.setName("Test User");
        user.setEmail(email);
        user.setPasswordHash("hashed_temp");
        user.setIsActive(active);
        user = userRepository.save(user);

        ActivationToken token = new ActivationToken();
        token.setUser(user);
        token.setCode(passwordEncoder.encode("ABC123"));
        token.setType(type);
        token.setUsed(false);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(30));
        return tokenRepository.save(token);
    }
}
