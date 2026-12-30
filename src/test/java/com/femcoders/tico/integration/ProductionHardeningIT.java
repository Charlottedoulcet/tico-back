package com.femcoders.tico.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.UserRepository;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class ProductionHardeningIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private Environment env;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void should_send_hsts_when_proxy_forwards_https() throws Exception {
        MockHttpServletResponse res = mockMvc.perform(get("/actuator/health")
                .header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Host", "tico.example.com"))
                .andReturn().getResponse();

        assertThat(res.getHeader("Strict-Transport-Security")).isNotNull().containsPattern("max-age=[1-9][0-9]*");
    }

    @Test
    void should_work_without_forwarded_header() throws Exception {
        MockHttpServletResponse res = mockMvc.perform(get("/actuator/health")).andReturn().getResponse();

        // Health is 503 in tests (no mail server); any status other than 200 or 503 means the request failed.
        assertThat(res.getStatus()).isIn(200, 503);
        assertThat(res.getHeader("Strict-Transport-Security")).isNull();
    }

    @Test
    void should_limit_login_per_client_address_forwarded_by_the_proxy() throws Exception {
        User user = new User();
        user.setName("Test User");
        user.setEmail("fwd@test.com");
        user.setPasswordHash(passwordEncoder.encode("Password1!"));
        user.setIsActive(true);
        user.getRoles().add(UserRole.EMPLOYEE);
        userRepository.save(user);

        for (int i = 0; i < 25; i++) {
            mockMvc.perform(post("/login").with(r -> {
                r.setRemoteAddr("10.9.0.1");
                return r;
            }).header("X-Forwarded-For", "203.0.113.5")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"fwd@test.com\",\"password\":\"bad-pass\"}"));
        }

        mockMvc.perform(post("/login").with(r -> {
            r.setRemoteAddr("10.9.0.1");
            return r;
        }).header("X-Forwarded-For", "203.0.113.5").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"fwd@test.com\",\"password\":\"Password1!\"}"))
                .andExpect(status().isTooManyRequests());

        mockMvc.perform(post("/login").with(r -> {
            r.setRemoteAddr("10.9.0.1");
            return r;
        }).header("X-Forwarded-For", "198.51.100.77").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"fwd@test.com\",\"password\":\"Password1!\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void should_require_starttls_for_mail_in_base_config() {
        assertThat(env.getProperty("spring.mail.properties.mail.smtp.starttls.required")).isEqualTo("true");
    }

    @Test
    void should_not_serve_api_docs_to_anonymous_users() throws Exception {
        for (String path : new String[] { "/v3/api-docs", "/swagger-ui.html" }) {
            MockHttpServletResponse res = mockMvc.perform(get(path)).andReturn().getResponse();
            assertThat(res.getStatus()).as(path).isNotEqualTo(200);
            assertThat(res.getContentAsString()).as(path).doesNotContain("openapi");
        }
    }

    @Test
    void should_not_serve_api_docs_to_authenticated_users() throws Exception {
        User user = new User();
        user.setName("Test User");
        user.setEmail("hard@test.com");
        user.setPasswordHash(passwordEncoder.encode("Password1!"));
        user.setIsActive(true);
        user.getRoles().add(UserRole.EMPLOYEE);
        userRepository.save(user);
        String jwt = mockMvc.perform(post("/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"hard@test.com\",\"password\":\"Password1!\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getHeader("Authorization");

        for (String path : new String[] { "/v3/api-docs", "/swagger-ui.html" }) {
            MockHttpServletResponse res = mockMvc.perform(get(path).header("Authorization", jwt))
                    .andReturn().getResponse();
            assertThat(res.getStatus()).as(path).isNotEqualTo(200);
            assertThat(res.getContentAsString()).as(path).doesNotContain("openapi");
        }
    }
}
