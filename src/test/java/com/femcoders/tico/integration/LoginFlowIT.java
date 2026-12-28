package com.femcoders.tico.integration;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.UserRepository;
import org.junit.jupiter.api.Test;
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

@SpringBootTest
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
