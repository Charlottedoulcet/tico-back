package com.femcoders.tico.integration;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.UserRepository;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.repository.ActivationTokenRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class LoginFlowIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void login_withCorrectCredentials_returns200AndJwtInHeader() throws Exception {
        saveActiveUser("ana@test.com", "Password1!", UserRole.EMPLOYEE);

        mockMvc.perform(post("/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"ana@test.com\",\"password\":\"Password1!\"}"))
                .andExpect(status().isOk())
                .andExpect(header().exists("Authorization"))
                .andExpect(header().string("Authorization", org.hamcrest.Matchers.startsWith("Bearer ")))
                .andExpect(jsonPath("$.email").value("ana@test.com"))
                .andExpect(jsonPath("$.name").value("Test User"));
    }

    @Test
    void login_withWrongPassword_returns401() throws Exception {
        saveActiveUser("carlos@test.com", "correct-pass", UserRole.EMPLOYEE);

        mockMvc.perform(post("/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"carlos@test.com\",\"password\":\"wrong-pass\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void login_withInactiveUser_returns401() throws Exception {
        saveInactiveUser("inactive@test.com", "Password1!");

        mockMvc.perform(post("/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"inactive@test.com\",\"password\":\"Password1!\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void login_withDeactivatedButActivatedUserAndCorrectPassword_returns401() throws Exception {
        User user = saveActiveUser("off@test.com", "Password1!", UserRole.EMPLOYEE);
        user.setDeactivated(true);
        userRepository.save(user);

        mockMvc.perform(post("/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"off@test.com\",\"password\":\"Password1!\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void login_afterReactivationOfActivatedUser_returns200() throws Exception {
        User user = saveActiveUser("again@test.com", "Password1!", UserRole.EMPLOYEE);
        user.setDeactivated(true);
        userRepository.save(user);
        user.setDeactivated(false);
        userRepository.save(user);

        mockMvc.perform(post("/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"again@test.com\",\"password\":\"Password1!\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void login_withNonExistentEmail_returns401() throws Exception {
        mockMvc.perform(post("/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"ghost@test.com\",\"password\":\"anypassword\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void login_failures_giveTheSame401MessageWithoutTheEmail_forUnknownWrongPasswordAndDisabled() throws Exception {
        saveActiveUser("known@test.com", "Password1!", UserRole.EMPLOYEE);
        User off = saveActiveUser("disabled@test.com", "Password1!", UserRole.EMPLOYEE);
        off.setDeactivated(true);
        userRepository.save(off);

        var unknown = login("ghost@test.com", "Password1!", "10.0.0.1").andExpect(status().isUnauthorized()).andReturn();
        var wrong = login("known@test.com", "wrong-pass", "10.0.0.2").andExpect(status().isUnauthorized()).andReturn();
        var disabled = login("disabled@test.com", "Password1!", "10.0.0.3").andExpect(status().isUnauthorized()).andReturn();

        String unknownMessage = unknown.getResponse().getErrorMessage();
        org.junit.jupiter.api.Assertions.assertNotNull(unknownMessage);
        org.junit.jupiter.api.Assertions.assertEquals(unknownMessage, wrong.getResponse().getErrorMessage());
        org.junit.jupiter.api.Assertions.assertEquals(unknownMessage, disabled.getResponse().getErrorMessage());
        for (var result : java.util.List.of(unknown, wrong, disabled)) {
            String all = result.getResponse().getContentAsString() + result.getResponse().getErrorMessage();
            org.junit.jupiter.api.Assertions.assertFalse(all.contains("ghost@test.com"));
            org.junit.jupiter.api.Assertions.assertFalse(all.contains("known@test.com"));
            org.junit.jupiter.api.Assertions.assertFalse(all.contains("disabled@test.com"));
        }
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor fromIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private org.springframework.test.web.servlet.ResultActions login(String email, String password, String ip)
            throws Exception {
        return mockMvc.perform(post("/login")
                .with(fromIp(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    @Test
    void login_afterFiveFailures_sixthTryReturns429WithWaitMessage() throws Exception {
        saveActiveUser("limit1@test.com", "Password1!", UserRole.EMPLOYEE);

        for (int i = 0; i < 5; i++) {
            login("limit1@test.com", "bad-pass", "10.0.0.1").andExpect(status().isUnauthorized());
        }

        login("limit1@test.com", "bad-pass", "10.0.0.1")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.mensaje").value(org.hamcrest.Matchers.containsString("15 minutos")));
    }

    @Test
    void login_whileBlocked_correctPasswordReturns429_butOtherEmailAndOtherIpAreNotBlocked() throws Exception {
        saveActiveUser("limit2@test.com", "Password1!", UserRole.EMPLOYEE);
        saveActiveUser("limit3@test.com", "Password1!", UserRole.EMPLOYEE);

        for (int i = 0; i < 5; i++) {
            login("limit2@test.com", "bad-pass", "10.0.0.2").andExpect(status().isUnauthorized());
        }

        login("limit2@test.com", "Password1!", "10.0.0.2").andExpect(status().isTooManyRequests());
        login("limit3@test.com", "Password1!", "10.0.0.2").andExpect(status().isOk());
        login("limit2@test.com", "Password1!", "10.0.0.3").andExpect(status().isOk());
    }

    @Test
    void login_successBeforeFifthFailure_resetsFailureCount() throws Exception {
        saveActiveUser("limit4@test.com", "Password1!", UserRole.EMPLOYEE);

        for (int i = 0; i < 4; i++) {
            login("limit4@test.com", "bad-pass", "10.0.0.4").andExpect(status().isUnauthorized());
        }
        login("limit4@test.com", "Password1!", "10.0.0.4").andExpect(status().isOk());

        for (int i = 0; i < 4; i++) {
            login("limit4@test.com", "bad-pass", "10.0.0.4").andExpect(status().isUnauthorized());
        }
        login("limit4@test.com", "Password1!", "10.0.0.4").andExpect(status().isOk());
    }

    // ── Session checks on each request ───────────────────────────────────────

    @Autowired
    private ActivationTokenRepository tokenRepository;
    @Autowired
    private EntityManager entityManager;
    @Value("${JWT_SECRET}")
    private String jwtSecret;

    private String loginToken(String email, String password) throws Exception {
        return login(email, password, "10.1.0." + Math.abs(email.hashCode() % 200))
                .andExpect(status().isOk())
                .andReturn().getResponse().getHeader("Authorization");
    }

    private ResultActions get(String path, String bearer) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.get(path).header("Authorization", bearer));
    }

    @Test
    void should_accept_token_when_user_active_and_version_same() throws Exception {
        saveActiveUser("s1@test.com", "Password1!", UserRole.EMPLOYEE);
        String bearer = loginToken("s1@test.com", "Password1!");

        get("/api/notifications", bearer).andExpect(status().isOk());
    }

    @Test
    void should_return_401_when_user_deactivated_after_login() throws Exception {
        User user = saveActiveUser("s2@test.com", "Password1!", UserRole.EMPLOYEE);
        String bearer = loginToken("s2@test.com", "Password1!");

        user.setDeactivated(true);
        userRepository.saveAndFlush(user);

        get("/api/notifications", bearer).andExpect(status().isUnauthorized());
    }

    @Test
    void should_return_401_when_user_is_not_active_after_login() throws Exception {
        User user = saveActiveUser("s3@test.com", "Password1!", UserRole.EMPLOYEE);
        String bearer = loginToken("s3@test.com", "Password1!");

        user.setIsActive(false);
        userRepository.saveAndFlush(user);

        get("/api/notifications", bearer).andExpect(status().isUnauthorized());
    }

    @Test
    void should_return_401_when_user_deleted_after_login() throws Exception {
        User user = saveActiveUser("s4@test.com", "Password1!", UserRole.EMPLOYEE);
        String bearer = loginToken("s4@test.com", "Password1!");

        userRepository.delete(user);
        userRepository.flush();

        get("/api/notifications", bearer).andExpect(status().isUnauthorized());
    }

    @Test
    void should_return_403_on_admin_endpoint_and_200_on_open_endpoint_when_admin_role_removed() throws Exception {
        User user = saveActiveUser("s5@test.com", "Password1!", UserRole.ADMIN);
        String bearer = loginToken("s5@test.com", "Password1!");
        get("/api/users", bearer).andExpect(status().isOk());

        user.getRoles().clear();
        user.getRoles().add(UserRole.EMPLOYEE);
        userRepository.saveAndFlush(user);

        get("/api/users", bearer).andExpect(status().isForbidden());
        get("/api/notifications", bearer).andExpect(status().isOk());
    }

    @Test
    void should_grant_new_role_on_next_request_when_role_added_after_login() throws Exception {
        User user = saveActiveUser("s6@test.com", "Password1!", UserRole.EMPLOYEE);
        String bearer = loginToken("s6@test.com", "Password1!");
        get("/api/users", bearer).andExpect(status().isForbidden());

        user.getRoles().add(UserRole.ADMIN);
        userRepository.saveAndFlush(user);

        get("/api/users", bearer).andExpect(status().isOk());
    }

    @Test
    void should_return_401_for_old_token_and_accept_new_login_when_password_reset_confirmed() throws Exception {
        User user = saveActiveUser("s7@test.com", "Password1!", UserRole.EMPLOYEE);
        String oldBearer = loginToken("s7@test.com", "Password1!");

        saveResetToken(user, "ABC123");
        mockMvc.perform(post("/api/auth/password/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"s7@test.com\",\"code\":\"ABC123\","
                        + "\"password\":\"NewPassword1!\",\"confirmPassword\":\"NewPassword1!\"}"))
                .andExpect(status().is2xxSuccessful());
        entityManager.flush();
        entityManager.clear();

        get("/api/notifications", oldBearer).andExpect(status().isUnauthorized());
        String newBearer = loginToken("s7@test.com", "NewPassword1!");
        get("/api/notifications", newBearer).andExpect(status().isOk());
    }

    @Test
    void should_keep_old_token_valid_when_password_reset_fails() throws Exception {
        User user = saveActiveUser("s8@test.com", "Password1!", UserRole.EMPLOYEE);
        String bearer = loginToken("s8@test.com", "Password1!");

        saveResetToken(user, "ABC123");
        mockMvc.perform(post("/api/auth/password/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"s8@test.com\",\"code\":\"WRONG1\","
                        + "\"password\":\"NewPassword1!\",\"confirmPassword\":\"NewPassword1!\"}"))
                .andExpect(status().isBadRequest());

        get("/api/notifications", bearer).andExpect(status().isOk());
    }

    @Test
    void should_keep_session_version_bump_when_stale_user_is_saved_after_reset() throws Exception {
        User user = saveActiveUser("s10@test.com", "Password1!", UserRole.EMPLOYEE);
        entityManager.flush();
        entityManager.clear();
        User stale = userRepository.findById(user.getId()).orElseThrow();

        userRepository.incrementSessionVersion(user.getId());
        stale.setName("Renamed");
        userRepository.saveAndFlush(stale);
        entityManager.clear();

        User reloaded = userRepository.findById(user.getId()).orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals(1, reloaded.getSessionVersion());
        org.junit.jupiter.api.Assertions.assertEquals("Renamed", reloaded.getName());
    }

    @Test
    void should_refuse_stale_user_save_and_keep_new_password_when_reset_confirmed_in_between() throws Exception {
        User user = saveActiveUser("s11@test.com", "Password1!", UserRole.EMPLOYEE);
        saveResetToken(user, "ABC123");
        entityManager.flush();
        entityManager.clear();
        User stale = userRepository.findById(user.getId()).orElseThrow();
        entityManager.detach(stale);

        mockMvc.perform(post("/api/auth/password/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"s11@test.com\",\"code\":\"ABC123\","
                        + "\"password\":\"NewPassword1!\",\"confirmPassword\":\"NewPassword1!\"}"))
                .andExpect(status().is2xxSuccessful());
        entityManager.flush();

        stale.getRoles().add(UserRole.ADMIN);
        org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.orm.ObjectOptimisticLockingFailureException.class,
                () -> userRepository.saveAndFlush(stale));
        entityManager.clear();

        User reloaded = userRepository.findById(user.getId()).orElseThrow();
        org.junit.jupiter.api.Assertions.assertTrue(passwordEncoder.matches("NewPassword1!", reloaded.getPasswordHash()));
        org.junit.jupiter.api.Assertions.assertFalse(reloaded.getRoles().contains(UserRole.ADMIN));
    }

    @Test
    void should_return_401_when_token_has_valid_signature_but_no_session_version() throws Exception {
        saveActiveUser("s9@test.com", "Password1!", UserRole.EMPLOYEE);
        String token = JWT.create()
                .withSubject("s9@test.com")
                .withArrayClaim("roles", new String[] { "ROLE_EMPLOYEE" })
                .withExpiresAt(new Date(System.currentTimeMillis() + 60000))
                .sign(Algorithm.HMAC256(jwtSecret));

        get("/api/notifications", "Bearer " + token).andExpect(status().isUnauthorized());
    }

    private void saveResetToken(User user, String code) {
        ActivationToken token = new ActivationToken();
        token.setUser(user);
        token.setCode(passwordEncoder.encode(code));
        token.setType(TokenType.RESET);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        tokenRepository.saveAndFlush(token);
    }

    private User saveActiveUser(String email, String rawPassword, UserRole role) {
        User user = new User();
        user.setName("Test User");
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setIsActive(true);
        user.getRoles().add(role);
        return userRepository.save(user);
    }

    private void saveInactiveUser(String email, String rawPassword) {
        User user = new User();
        user.setName("Inactive User");
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setIsActive(false);
        user.getRoles().add(UserRole.EMPLOYEE);
        userRepository.save(user);
    }
}
