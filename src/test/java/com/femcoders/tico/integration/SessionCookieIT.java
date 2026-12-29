package com.femcoders.tico.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.UserRepository;

import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class SessionCookieIT {

    private static final String COOKIE = "__Host-tico_session";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private EntityManager entityManager;
    @Value("${JWT_SECRET}")
    private String jwtSecret;
    @Value("${JWT_EXPIRATION}")
    private long jwtExpiration;

    @Test
    void should_set_session_cookie_with_same_jwt_as_header_when_login_succeeds() throws Exception {
        saveUser("c1@test.com");

        MockHttpServletResponse res = login("c1@test.com", "Password1!", "10.2.0.1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("c1@test.com"))
                .andExpect(jsonPath("$.name").value("Test User"))
                .andReturn().getResponse();

        String setCookie = sessionSetCookie(res);
        assertThat(setCookie).isNotNull();
        String jwt = setCookie.substring((COOKIE + "=").length(), setCookie.indexOf(';'));
        assertThat(res.getHeader("Authorization")).isEqualTo("Bearer " + jwt);
        assertThat(setCookie).contains("HttpOnly").contains("Path=/").contains("SameSite=Lax")
                .contains("Max-Age=" + jwtExpiration / 1000).contains("Secure");
    }

    @Test
    void should_not_set_cookie_when_login_fails_or_is_rate_limited() throws Exception {
        saveUser("c2@test.com");

        MockHttpServletResponse wrong = login("c2@test.com", "bad-pass", "10.2.0.2")
                .andExpect(status().isUnauthorized()).andReturn().getResponse();
        assertThat(sessionSetCookie(wrong)).isNull();

        for (int i = 0; i < 4; i++) {
            login("c2@test.com", "bad-pass", "10.2.0.2");
        }
        MockHttpServletResponse limited = login("c2@test.com", "Password1!", "10.2.0.2")
                .andExpect(status().isTooManyRequests()).andReturn().getResponse();
        assertThat(sessionSetCookie(limited)).isNull();
    }

    @Test
    void should_authenticate_with_cookie_only() throws Exception {
        saveUser("c3@test.com");
        String jwt = loginJwt("c3@test.com", "10.2.0.3");

        mockMvc.perform(get("/api/notifications").cookie(new Cookie(COOKIE, jwt)))
                .andExpect(status().isOk());
    }

    @Test
    void should_ignore_the_cookie_without_host_prefix_when_secure() throws Exception {
        saveUser("c3@test.com");
        String jwt = loginJwt("c3@test.com", "10.2.0.3");

        mockMvc.perform(get("/api/notifications").cookie(new Cookie("tico_session", jwt)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void should_return_401_when_no_header_and_no_cookie() throws Exception {
        mockMvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
    }

    @Test
    void should_use_only_header_when_both_are_present() throws Exception {
        saveUser("c4@test.com");
        String jwt = loginJwt("c4@test.com", "10.2.0.4");

        mockMvc.perform(get("/api/notifications").cookie(new Cookie(COOKIE, jwt))
                .header("Authorization", "Bearer garbage"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications").cookie(new Cookie(COOKIE, "garbage"))
                .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
    }

    @Test
    void should_return_401_when_cookie_has_bad_signature_expired_or_wrong_version() throws Exception {
        User user = saveUser("c5@test.com");
        entityManager.flush();

        String badSig = token(user, 0, 60000, "another-secret-another-secret-123456");
        String expired = token(user, 0, -60000, jwtSecret);
        String wrongSv = token(user, 5, 60000, jwtSecret);

        for (String t : List.of(badSig, expired, wrongSv)) {
            mockMvc.perform(get("/api/notifications").cookie(new Cookie(COOKIE, t)))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void should_return_401_when_cookie_user_is_deactivated() throws Exception {
        User user = saveUser("c6@test.com");
        String jwt = loginJwt("c6@test.com", "10.2.0.6");
        user.setDeactivated(true);
        userRepository.saveAndFlush(user);

        mockMvc.perform(get("/api/notifications").cookie(new Cookie(COOKIE, jwt)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void should_end_every_session_and_clear_cookie_when_logout() throws Exception {
        User user = saveUser("c7@test.com");
        String jwtA = loginJwt("c7@test.com", "10.2.0.7");
        String jwtB = loginJwt("c7@test.com", "10.2.0.8");
        entityManager.flush();
        entityManager.clear();
        int before = userRepository.findById(user.getId()).orElseThrow().getSessionVersion();

        String proof = mockMvc.perform(get("/api/auth/csrf").cookie(new Cookie(COOKIE, jwtA)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()
                .replaceAll(".*\"token\":\"([^\"]+)\".*", "$1");
        MockHttpServletResponse res = mockMvc.perform(post("/api/auth/logout").cookie(new Cookie(COOKIE, jwtA))
                .header("X-CSRF-TOKEN", proof))
                .andExpect(status().isNoContent()).andReturn().getResponse();

        String cleared = sessionSetCookie(res);
        assertThat(cleared).isNotNull().contains("Max-Age=0").contains("HttpOnly").contains("Path=/")
                .contains("SameSite=Lax");
        entityManager.clear();
        assertThat(userRepository.findById(user.getId()).orElseThrow().getSessionVersion()).isEqualTo(before + 1);

        for (String t : List.of(jwtA, jwtB)) {
            mockMvc.perform(get("/api/notifications").cookie(new Cookie(COOKIE, t)))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(get("/api/notifications").header("Authorization", "Bearer " + t))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void should_return_401_and_keep_version_when_logout_without_valid_token() throws Exception {
        User user = saveUser("c8@test.com");
        entityManager.flush();
        entityManager.clear();
        int before = userRepository.findById(user.getId()).orElseThrow().getSessionVersion();

        MockHttpServletResponse none = mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isUnauthorized()).andReturn().getResponse();
        assertThat(sessionSetCookie(none)).isNull();
        mockMvc.perform(post("/api/auth/logout").cookie(new Cookie(COOKIE, "garbage")))
                .andExpect(status().isUnauthorized());

        entityManager.clear();
        assertThat(userRepository.findById(user.getId()).orElseThrow().getSessionVersion()).isEqualTo(before);
    }

    @Test
    void should_return_current_user_on_me_with_cookie_or_header_and_401_without_token() throws Exception {
        User user = saveUser("c9@test.com");
        String jwt = loginJwt("c9@test.com", "10.2.0.9");

        for (var req : List.of(get("/api/auth/me").cookie(new Cookie(COOKIE, jwt)),
                get("/api/auth/me").header("Authorization", "Bearer " + jwt))) {
            mockMvc.perform(req)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.userId").value(user.getId()))
                    .andExpect(jsonPath("$.name").value("Test User"))
                    .andExpect(jsonPath("$.email").value("c9@test.com"))
                    .andExpect(jsonPath("$.roles.length()").value(1))
                    .andExpect(jsonPath("$.roles[0]").value("ROLE_EMPLOYEE"))
                    .andExpect(jsonPath("$.password").doesNotExist())
                    .andExpect(jsonPath("$.passwordHash").doesNotExist())
                    .andExpect(jsonPath("$.token").doesNotExist());
        }
        mockMvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me").cookie(new Cookie(COOKIE, "garbage")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void should_let_public_endpoint_work_when_session_cookie_is_revoked_and_still_refuse_protected_ones()
            throws Exception {
        saveUser("c10@test.com");
        String jwt = loginJwt("c10@test.com", "10.2.0.10");
        userRepository.incrementSessionVersion(userRepository.findByEmailIgnoreCase("c10@test.com").orElseThrow().getId());
        entityManager.clear();

        mockMvc.perform(post("/api/auth/password/request").cookie(new Cookie(COOKIE, jwt))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"nobody@test.com\"}"))
                .andExpect(status().isOk());
        MockHttpServletResponse refused = mockMvc.perform(get("/api/notifications").cookie(new Cookie(COOKIE, jwt)))
                .andExpect(status().isUnauthorized()).andReturn().getResponse();
        assertThat(refused.getErrorMessage()).isEqualTo("Token no válido o expirado");
    }

    @Test
    void should_return_401_when_request_has_two_session_cookies() throws Exception {
        saveUser("c11@test.com");
        String jwt = loginJwt("c11@test.com", "10.2.0.11");

        mockMvc.perform(get("/api/notifications").cookie(new Cookie(COOKIE, jwt), new Cookie(COOKIE, jwt)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void should_allow_credentials_in_preflight_only_for_allowed_origin() throws Exception {
        mockMvc.perform(options("/api/auth/me")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));

        mockMvc.perform(options("/api/auth/me")
                .header("Origin", "http://evil.example.com")
                .header("Access-Control-Request-Method", "GET"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
    }

    private ResultActions login(String email, String password, String ip) throws Exception {
        return mockMvc.perform(post("/login")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    private String loginJwt(String email, String ip) throws Exception {
        return login(email, "Password1!", ip).andExpect(status().isOk())
                .andReturn().getResponse().getHeader("Authorization").substring("Bearer ".length());
    }

    private String sessionSetCookie(MockHttpServletResponse res) {
        return res.getHeaders("Set-Cookie").stream().filter(h -> h.startsWith(COOKIE + "=")).findFirst().orElse(null);
    }

    private String token(User user, int sv, long ttlMs, String secret) {
        return JWT.create().withSubject(user.getEmail()).withClaim("userId", user.getId())
                .withArrayClaim("roles", new String[] { "ROLE_EMPLOYEE" })
                .withClaim("sv", sv)
                .withExpiresAt(new Date(System.currentTimeMillis() + ttlMs))
                .sign(Algorithm.HMAC256(secret));
    }

    private User saveUser(String email) {
        User user = new User();
        user.setName("Test User");
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password1!"));
        user.setIsActive(true);
        user.getRoles().add(UserRole.EMPLOYEE);
        return userRepository.save(user);
    }
}
