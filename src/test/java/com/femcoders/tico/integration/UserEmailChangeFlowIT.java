package com.femcoders.tico.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.ActivationTokenRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.JwtTokenService;

import jakarta.persistence.EntityManager;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class UserEmailChangeFlowIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private ActivationTokenRepository tokenRepository;
    @Autowired
    private JwtTokenService jwtTokenService;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private EntityManager entityManager;

    @Test
    void should_refuse_old_token_after_email_change_and_after_old_email_goes_to_another_user() throws Exception {
        User admin = saveUser("admin@test.com", UserRole.ADMIN, true);
        User ana = saveUser("ana@test.com", UserRole.EMPLOYEE, true);
        String oldToken = token(ana);
        String adminToken = token(admin);
        getWith("/api/notifications", oldToken).andExpect(status().isOk());

        update(adminToken, ana.getId(), "ana.nueva@test.com").andExpect(status().isOk());

        getWith("/api/notifications", oldToken).andExpect(status().isUnauthorized());

        User newcomer = saveUser("ana@test.com", UserRole.EMPLOYEE, true);
        getWith("/api/notifications", oldToken).andExpect(status().isUnauthorized());
        getWith("/api/notifications", token(newcomer)).andExpect(status().isOk());
    }

    @Test
    void should_return_409_and_change_nothing_when_email_belongs_to_another_user_in_other_capitals() throws Exception {
        User admin = saveUser("admin@test.com", UserRole.ADMIN, true);
        User ana = saveUser("ana@test.com", UserRole.EMPLOYEE, true);
        saveUser("carlos@test.com", UserRole.EMPLOYEE, true);

        update(token(admin), ana.getId(), "Carlos@Test.COM").andExpect(status().isConflict());

        entityManager.flush();
        entityManager.clear();
        User unchanged = userRepository.findById(ana.getId()).orElseThrow();
        assertEquals("ana@test.com", unchanged.getEmail());
        assertEquals(0, unchanged.getSessionVersion());
    }

    @Test
    void should_store_lowercase_and_keep_session_version_when_email_only_changes_capitals() throws Exception {
        User admin = saveUser("admin@test.com", UserRole.ADMIN, true);
        User ana = saveUser("ana@test.com", UserRole.EMPLOYEE, true);
        String anaToken = token(ana);

        update(token(admin), ana.getId(), "ANA@Test.com").andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();
        User stored = userRepository.findById(ana.getId()).orElseThrow();
        assertEquals("ana@test.com", stored.getEmail());
        assertEquals(0, stored.getSessionVersion());
        getWith("/api/notifications", anaToken).andExpect(status().isOk());
    }

    @Test
    void should_store_lowercase_and_bump_session_version_by_one_when_email_really_changes() throws Exception {
        User admin = saveUser("admin@test.com", UserRole.ADMIN, true);
        User ana = saveUser("ana@test.com", UserRole.EMPLOYEE, true);

        update(token(admin), ana.getId(), "Nueva.Ana@Test.COM").andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();
        User stored = userRepository.findById(ana.getId()).orElseThrow();
        assertEquals("nueva.ana@test.com", stored.getEmail());
        assertEquals(1, stored.getSessionVersion());
    }

    @Test
    void should_login_when_email_is_typed_with_other_capitals() throws Exception {
        saveUser("luis@test.com", UserRole.EMPLOYEE, true);

        mockMvc.perform(post("/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"LUIS@Test.com\",\"password\":\"Password1!\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void should_confirm_password_reset_when_email_is_typed_with_other_capitals() throws Exception {
        User user = saveUser("rosa@test.com", UserRole.EMPLOYEE, true);
        saveToken(user, "ABC123", TokenType.RESET);

        mockMvc.perform(post("/api/auth/password/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"ROSA@Test.com\",\"code\":\"ABC123\","
                        + "\"password\":\"NewPassword1!\",\"confirmPassword\":\"NewPassword1!\"}"))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    void should_activate_account_when_email_is_typed_with_other_capitals() throws Exception {
        User user = saveUser("pepe@test.com", UserRole.EMPLOYEE, false);
        saveToken(user, "ACT123", TokenType.ACTIVATION);

        mockMvc.perform(post("/api/activation/activate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"PEPE@Test.com\",\"code\":\"ACT123\","
                        + "\"password\":\"newPassword1\",\"confirmPassword\":\"newPassword1\"}"))
                .andExpect(status().isOk());
    }

    private ResultActions update(String bearer, Long id, String email) throws Exception {
        return mockMvc.perform(put("/api/users/" + id)
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Ana Garcia\",\"email\":\"" + email + "\",\"roles\":[\"EMPLOYEE\"]}"));
    }

    private ResultActions getWith(String path, String bearer) throws Exception {
        return mockMvc.perform(get(path).header("Authorization", bearer));
    }

    private String token(User user) {
        return "Bearer " + jwtTokenService.createToken(user.getEmail(), user.getId(),
                Set.of("ROLE_" + user.getRoles().iterator().next().name()), user.getSessionVersion());
    }

    private void saveToken(User user, String code, TokenType type) {
        ActivationToken token = new ActivationToken();
        token.setUser(user);
        token.setCode(passwordEncoder.encode(code));
        token.setType(type);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        tokenRepository.saveAndFlush(token);
    }

    private User saveUser(String email, UserRole role, boolean active) {
        User user = new User();
        user.setName("Test User");
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password1!"));
        user.setIsActive(active);
        user.getRoles().add(role);
        return userRepository.saveAndFlush(user);
    }
}
