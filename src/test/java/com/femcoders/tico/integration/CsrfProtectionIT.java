package com.femcoders.tico.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.Date;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.ActivationTokenRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.JwtTokenService;

import jakarta.servlet.http.Cookie;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class CsrfProtectionIT {

    private static final String COOKIE = "__Host-tico_session";
    private static final String HEADER = "X-CSRF-TOKEN";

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
    @Value("${JWT_SECRET}")
    private String jwtSecret;
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void should_return_403_json_when_unsafe_cookie_request_has_no_or_wrong_proof() throws Exception {
        saveUser("f1@test.com");
        String jwt = loginJwt("f1@test.com", "10.3.0.1");

        mockMvc.perform(post("/api/auth/logout").cookie(new Cookie(COOKIE, jwt)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        mockMvc.perform(put("/api/notifications/read-all").cookie(new Cookie(COOKIE, jwt)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/notifications/read-all").cookie(new Cookie(COOKIE, jwt)).header(HEADER, "wrong"))
                .andExpect(status().isForbidden())
                .andExpect(header().string("Content-Type", containsString("json")));
    }

    @Test
    void should_require_proof_on_patch_and_delete_with_cookie() throws Exception {
        saveUser("f8@test.com", UserRole.ADMIN);
        String jwt = loginJwt("f8@test.com", "10.3.0.9");
        String proof = proof(jwt);

        mockMvc.perform(patch("/api/labels/999999/activate").cookie(new Cookie(COOKIE, jwt)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/tickets/999999/labels/1").cookie(new Cookie(COOKIE, jwt)))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/labels/999999/activate").cookie(new Cookie(COOKIE, jwt)).header(HEADER, "wrong"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/tickets/999999/labels/1").cookie(new Cookie(COOKIE, jwt)).header(HEADER, "wrong"))
                .andExpect(status().isForbidden());

        // With the proof the request reaches the controller (the ids do not exist, so the answer is 404).
        mockMvc.perform(patch("/api/labels/999999/activate").cookie(new Cookie(COOKIE, jwt)).header(HEADER, proof))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/tickets/999999/labels/1").cookie(new Cookie(COOKIE, jwt)).header(HEADER, proof))
                .andExpect(status().isNotFound());
    }

    @Test
    void should_not_require_proof_on_public_posts_when_a_valid_session_cookie_is_sent() throws Exception {
        saveUser("f9@test.com");
        String jwt = loginJwt("f9@test.com", "10.3.0.10");
        User pending = saveUser("f9-pending@test.com");
        pending.setIsActive(false);
        ActivationToken token = new ActivationToken();
        token.setUser(pending);
        token.setCode(passwordEncoder.encode("ABC123"));
        token.setType(TokenType.ACTIVATION);
        token.setUsed(false);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(30));
        tokenRepository.save(token);

        mockMvc.perform(post("/api/auth/password/request").cookie(new Cookie(COOKIE, jwt))
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"nobody@test.com\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/password/confirm").cookie(new Cookie(COOKIE, jwt))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/activation/resend").cookie(new Cookie(COOKIE, jwt))
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"nobody@test.com\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/activation/activate").cookie(new Cookie(COOKIE, jwt))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"f9-pending@test.com\",\"code\":\"ABC123\","
                        + "\"password\":\"newPassword1\",\"confirmPassword\":\"newPassword1\"}"))
                .andExpect(status().isOk());
        assertThat(userRepository.findByEmailIgnoreCase("f9-pending@test.com").orElseThrow().getIsActive()).isTrue();
    }

    @Test
    void should_give_no_access_with_old_proof_when_cookie_is_expired() throws Exception {
        User user = saveUser("f10@test.com");
        String expired = JWT.create().withSubject(user.getEmail()).withClaim("userId", user.getId())
                .withArrayClaim("roles", new String[] { "ROLE_EMPLOYEE" })
                .withClaim("sv", user.getSessionVersion())
                .withExpiresAt(new Date(System.currentTimeMillis() - 60000))
                .sign(Algorithm.HMAC256(jwtSecret));
        // The proof that matches the expired cookie itself, so only the expiry can be the reason for the refusal.
        String proof = jwtTokenService.csrfToken(expired);
        assertThat(jwtTokenService.isValidCsrfToken(expired, proof)).isTrue();

        int code = mockMvc.perform(put("/api/notifications/read-all").cookie(new Cookie(COOKIE, expired))
                .header(HEADER, proof)).andReturn().getResponse().getStatus();
        assertThat(code).isIn(401, 403);
    }

    @Test
    void should_accept_unsafe_cookie_request_when_proof_from_csrf_endpoint_is_sent() throws Exception {
        saveUser("f2@test.com");
        String jwt = loginJwt("f2@test.com", "10.3.0.2");
        String proof = proof(jwt);

        mockMvc.perform(put("/api/notifications/read-all").cookie(new Cookie(COOKIE, jwt)).header(HEADER, proof))
                .andExpect(status().is2xxSuccessful());
        mockMvc.perform(post("/api/auth/logout").cookie(new Cookie(COOKIE, jwt)).header(HEADER, proof))
                .andExpect(status().isNoContent());
    }

    @Test
    void should_refuse_proof_of_another_session() throws Exception {
        saveUser("f3a@test.com");
        saveUser("f3b@test.com");
        String jwtA = loginJwt("f3a@test.com", "10.3.0.3");
        String jwtB = loginJwt("f3b@test.com", "10.3.0.4");

        mockMvc.perform(post("/api/auth/logout").cookie(new Cookie(COOKIE, jwtB)).header(HEADER, proof(jwtA)))
                .andExpect(status().isForbidden());
    }

    @Test
    void should_give_no_access_with_old_proof_after_logout() throws Exception {
        saveUser("f4@test.com");
        String jwt = loginJwt("f4@test.com", "10.3.0.5");
        String proof = proof(jwt);
        mockMvc.perform(post("/api/auth/logout").cookie(new Cookie(COOKIE, jwt)).header(HEADER, proof))
                .andExpect(status().isNoContent());

        int code = mockMvc.perform(put("/api/notifications/read-all").cookie(new Cookie(COOKIE, jwt))
                .header(HEADER, proof)).andReturn().getResponse().getStatus();
        assertThat(code).isIn(401, 403);
        mockMvc.perform(put("/api/notifications/read-all").cookie(new Cookie(COOKIE, "garbage"))
                .header(HEADER, proof)).andExpect(status().is4xxClientError());
    }

    @Test
    void should_allow_safe_cookie_request_and_bearer_requests_without_proof() throws Exception {
        saveUser("f5@test.com");
        String jwt = loginJwt("f5@test.com", "10.3.0.6");

        mockMvc.perform(get("/api/auth/me").cookie(new Cookie(COOKIE, jwt))).andExpect(status().isOk());
        mockMvc.perform(put("/api/notifications/read-all").header("Authorization", "Bearer " + jwt))
                .andExpect(status().is2xxSuccessful());
        mockMvc.perform(put("/api/notifications/read-all").header("Authorization", "Bearer " + jwt)
                .cookie(new Cookie(COOKIE, "garbage"))).andExpect(status().is2xxSuccessful());
    }

    @Test
    void should_not_require_proof_on_login_and_public_posts() throws Exception {
        saveUser("f6@test.com");
        login("f6@test.com", "10.3.0.7").andExpect(status().isOk())
                .andExpect(header().exists("Authorization"))
                .andExpect(header().exists("Set-Cookie"));
        mockMvc.perform(post("/api/auth/password/request").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"nobody@test.com\"}")).andExpect(status().isOk());
    }

    @Test
    void should_return_stable_proof_on_csrf_endpoint_only_when_authenticated() throws Exception {
        saveUser("f7@test.com");
        String jwt = loginJwt("f7@test.com", "10.3.0.8");

        mockMvc.perform(get("/api/auth/csrf")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/csrf").cookie(new Cookie(COOKIE, jwt)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.headerName").value(HEADER))
                .andExpect(jsonPath("$.token").isNotEmpty());
        String first = proof(jwt);
        assertThat(first).isNotBlank().isEqualTo(proof(jwt));
        mockMvc.perform(get("/api/auth/csrf").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").value(first));
    }

    @Test
    void should_accept_preflight_with_csrf_header() throws Exception {
        mockMvc.perform(options("/api/auth/logout")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "x-csrf-token"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
                .andExpect(header().string("Access-Control-Allow-Headers", containsStringIgnoringCase("x-csrf-token")));
    }

    private String proof(String jwt) throws Exception {
        String body = mockMvc.perform(get("/api/auth/csrf").cookie(new Cookie(COOKIE, jwt)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).get("token").asText();
    }

    private ResultActions login(String email, String ip) throws Exception {
        return mockMvc.perform(post("/login")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"Password1!\"}"));
    }

    private String loginJwt(String email, String ip) throws Exception {
        return login(email, ip).andExpect(status().isOk())
                .andReturn().getResponse().getHeader("Authorization").substring("Bearer ".length());
    }

    private User saveUser(String email) {
        return saveUser(email, UserRole.EMPLOYEE);
    }

    private User saveUser(String email, UserRole role) {
        User user = new User();
        user.setName("Test User");
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password1!"));
        user.setIsActive(true);
        user.getRoles().add(role);
        return userRepository.save(user);
    }
}
