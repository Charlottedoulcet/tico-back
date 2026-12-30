package com.femcoders.tico.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.UserRepository;

// A real server: forwarded headers are handled by Tomcat, which MockMvc never runs. The test client is on
// localhost, so it plays the part of the trusted proxy.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@ActiveProfiles("test")
class ProductionHardeningProxyIT {

    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private User user;

    @BeforeEach
    void createUser() {
        User newUser = new User();
        newUser.setName("Test User");
        newUser.setEmail(UUID.randomUUID() + "@test.com");
        newUser.setPasswordHash(passwordEncoder.encode("Password1!"));
        newUser.setIsActive(true);
        newUser.getRoles().add(UserRole.EMPLOYEE);
        user = userRepository.save(newUser);
    }

    @AfterEach
    void deleteUser() {
        userRepository.delete(user);
    }

    @Test
    void should_send_hsts_when_proxy_forwards_https() throws Exception {
        HttpResponse<Void> res = client.send(
                HttpRequest.newBuilder(uri("/actuator/health")).header("X-Forwarded-Proto", "https").build(),
                HttpResponse.BodyHandlers.discarding());

        assertThat(res.headers().firstValue("Strict-Transport-Security"))
                .hasValueSatisfying(value -> assertThat(value).containsPattern("max-age=[1-9][0-9]*"));
    }

    @Test
    void should_limit_login_per_client_address_forwarded_by_the_proxy() throws Exception {
        for (int i = 0; i < 25; i++) {
            login("bad-pass", "203.0.113.5", null);
        }

        assertThat(login("Password1!", "203.0.113.5", null)).isEqualTo(429);
        assertThat(login("Password1!", "198.51.100.77", null)).isEqualTo(200);
    }

    @Test
    void should_ignore_a_forged_forwarded_header() throws Exception {
        for (int i = 0; i < 25; i++) {
            login("bad-pass", "203.0.113.9", "for=192.0.2." + i);
        }

        assertThat(login("Password1!", "203.0.113.9", "for=192.0.2.200")).isEqualTo(429);
    }

    private int login(String password, String forwardedFor, String forwarded) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri("/login"))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", forwardedFor)
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"email\":\"" + user.getEmail() + "\",\"password\":\"" + password + "\"}"));
        if (forwarded != null) {
            request.header("Forwarded", forwarded);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
