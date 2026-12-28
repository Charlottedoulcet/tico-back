package com.femcoders.tico.security.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.exception.ExceptionResponseBuilder;
import com.femcoders.tico.security.CustomAuthenticationManager;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.security.UserDetail;
import com.femcoders.tico.service.RateLimiterService;

@ExtendWith(MockitoExtension.class)
class JWTAuthenticationFilterTest {

    @Mock
    private CustomAuthenticationManager authenticationManager;
    @Mock
    private JwtTokenService jwtTokenService;
    @Mock
    private FilterChain chain;

    private JWTAuthenticationFilter filter;
    private MutableClock clock;

    private static class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T10:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        filter = new JWTAuthenticationFilter(authenticationManager, jwtTokenService,
                new RateLimiterService(clock), new ExceptionResponseBuilder());
    }

    private User buildUser() {
        User user = new User();
        user.setId(1L);
        user.setName("Ana");
        user.setEmail("ana@test.com");
        user.setRoles(Set.of(UserRole.EMPLOYEE));
        user.setPasswordHash("hash");
        user.setIsActive(true);
        return user;
    }

    @Nested
    class AttemptAuthentication {

        @Test
        void happyPath_validJson_callsAuthManagerWithEmailAndPassword() {
            MockHttpServletRequest request = new MockHttpServletRequest();
            MockHttpServletResponse response = new MockHttpServletResponse();
            request.setContent("{\"email\":\"ana@test.com\",\"password\":\"secret\"}".getBytes());

            Authentication expected = mock(Authentication.class);
            when(authenticationManager.authenticate(any())).thenReturn(expected);

            Authentication result = filter.attemptAuthentication(request, response);

            ArgumentCaptor<Authentication> captor = ArgumentCaptor.forClass(Authentication.class);
            verify(authenticationManager).authenticate(captor.capture());
            assertThat(captor.getValue().getPrincipal()).isEqualTo("ana@test.com");
            assertThat(captor.getValue().getCredentials()).isEqualTo("secret");
            assertThat(result).isEqualTo(expected);
        }

        @Test
        void sadPath_malformedJson_throwsAuthenticationServiceException() {
            MockHttpServletRequest request = new MockHttpServletRequest();
            MockHttpServletResponse response = new MockHttpServletResponse();
            request.setContent("not-valid-json".getBytes());

            assertThatThrownBy(() -> filter.attemptAuthentication(request, response))
                    .isInstanceOf(AuthenticationServiceException.class)
                    .hasMessageContaining("Error de lectura al identificar");
        }
    }

    @Nested
    class UnsuccessfulAuthentication {

        @Test
        void sadPath_sends401WithErrorMessage() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest();
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.unsuccessfulAuthentication(request, response,
                    new BadCredentialsException("La contraseña es incorrecta"));

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
            assertThat(response.getErrorMessage()).isEqualTo("La contraseña es incorrecta");
        }
    }

    @Nested
    class SuccessfulAuthentication {

        @Test
        void happyPath_addsTokenToHeaderAndWritesAuthResponseBody() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest();
            MockHttpServletResponse response = new MockHttpServletResponse();

            UserDetail userDetail = new UserDetail(buildUser());
            Authentication authentication = new UsernamePasswordAuthenticationToken(
                    userDetail, "hash", userDetail.getAuthorities());

            when(jwtTokenService.createToken(anyString(), anyLong(), anySet()))
                    .thenReturn("generated.jwt.token");

            filter.successfulAuthentication(request, response, chain, authentication);

            assertThat(response.getHeader("Authorization")).isEqualTo("Bearer generated.jwt.token");
            assertThat(response.getContentType()).startsWith("application/json");
            String body = response.getContentAsString();
            assertThat(body).contains("ana@test.com");
            assertThat(body).contains("Ana");
        }
    }

    @Nested
    class LoginRateLimit {

        private MockHttpServletRequest loginRequest(String email, String ip) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
            request.setRemoteAddr(ip);
            request.setContent(("{\"email\":\"" + email + "\",\"password\":\"secret\"}").getBytes());
            return request;
        }

        private MockHttpServletResponse login(String email, String ip) throws Exception {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(loginRequest(email, ip), response, chain);
            return response;
        }

        private void stubWrongPassword() {
            org.mockito.Mockito.lenient().doThrow(new BadCredentialsException("La contraseña es incorrecta"))
                    .when(authenticationManager).authenticate(any());
        }

        private void stubCorrectPassword() {
            UserDetail userDetail = new UserDetail(buildUser());
            org.mockito.Mockito.lenient().doReturn(
                    new UsernamePasswordAuthenticationToken(userDetail, "hash", userDetail.getAuthorities()))
                    .when(authenticationManager).authenticate(any());
            org.mockito.Mockito.lenient().when(jwtTokenService.createToken(anyString(), anyLong(), anySet()))
                    .thenReturn("jwt");
        }

        private void failFiveTimes(String email, String ip) throws Exception {
            stubWrongPassword();
            for (int i = 0; i < 5; i++) {
                assertThat(login(email, ip).getStatus()).isEqualTo(401);
            }
        }

        @Test
        void sixthAttempt_returns429JsonWithSpanishWaitMessage() throws Exception {
            failFiveTimes("ana@test.com", "1.1.1.1");

            MockHttpServletResponse response = login("ana@test.com", "1.1.1.1");

            assertThat(response.getStatus()).isEqualTo(429);
            assertThat(response.getContentType()).startsWith("application/json");
            var body = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
            assertThat(body.get("status").asInt()).isEqualTo(429);
            assertThat(body.get("mensaje").asText()).contains("Espera 15 minutos");
        }

        @Test
        void whileBlocked_correctPasswordIsAlsoRefused() throws Exception {
            failFiveTimes("ana@test.com", "1.1.1.1");
            stubCorrectPassword();

            MockHttpServletResponse response = login("ana@test.com", "1.1.1.1");

            assertThat(response.getStatus()).isEqualTo(429);
            assertThat(response.getHeader("Authorization")).isNull();
        }

        @Test
        void emailIsCaseInsensitive_whenCountingFailures() throws Exception {
            failFiveTimes("ana@test.com", "1.1.1.1");

            assertThat(login("ANA@Test.com", "1.1.1.1").getStatus()).isEqualTo(429);
        }

        @Test
        void otherEmailOrOtherIp_isNotBlocked() throws Exception {
            failFiveTimes("ana@test.com", "1.1.1.1");

            assertThat(login("otra@test.com", "1.1.1.1").getStatus()).isEqualTo(401);
            assertThat(login("ana@test.com", "2.2.2.2").getStatus()).isEqualTo(401);
        }

        @Test
        void afterFifteenMinutes_correctPasswordSucceeds() throws Exception {
            failFiveTimes("ana@test.com", "1.1.1.1");
            clock.advance(Duration.ofMinutes(15).plusSeconds(1));
            stubCorrectPassword();

            MockHttpServletResponse response = login("ana@test.com", "1.1.1.1");

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Authorization")).isEqualTo("Bearer jwt");
        }

        @Test
        void emailLongerThanAnyValidAddress_returns401WithoutAuthenticatingOrStoringFailures() throws Exception {
            String longEmail = "a".repeat(300) + "@test.com";

            MockHttpServletResponse response = login(longEmail, "1.1.1.1");

            assertThat(response.getStatus()).isEqualTo(401);
            org.mockito.Mockito.verifyNoInteractions(authenticationManager);
        }

        @Test
        void unexpectedErrorWhileAuthenticating_doesNotKeepTheAttemptRunning() throws Exception {
            org.mockito.Mockito.doThrow(new IllegalStateException("db down"))
                    .when(authenticationManager).authenticate(any());
            for (int i = 0; i < 6; i++) {
                assertThatThrownBy(() -> login("ana@test.com", "1.1.1.1"))
                        .isInstanceOf(IllegalStateException.class);
            }

            stubWrongPassword();
            assertThat(login("ana@test.com", "1.1.1.1").getStatus()).isEqualTo(401);
        }

        @Test
        void successfulLoginBeforeFifthFailure_resetsTheCount() throws Exception {
            stubWrongPassword();
            for (int i = 0; i < 4; i++) {
                login("ana@test.com", "1.1.1.1");
            }
            stubCorrectPassword();
            assertThat(login("ana@test.com", "1.1.1.1").getStatus()).isEqualTo(200);

            stubWrongPassword();
            for (int i = 0; i < 5; i++) {
                assertThat(login("ana@test.com", "1.1.1.1").getStatus()).isEqualTo(401);
            }
            assertThat(login("ana@test.com", "1.1.1.1").getStatus()).isEqualTo(429);
        }

        @Test
        void twentyFailuresFromOneIpAcrossEmails_blockThatIpOnly() throws Exception {
            stubWrongPassword();
            for (int i = 0; i < 20; i++) {
                assertThat(login("user" + i + "@test.com", "1.1.1.1").getStatus()).isEqualTo(401);
            }

            assertThat(login("fresh@test.com", "1.1.1.1").getStatus()).isEqualTo(429);
            assertThat(login("fresh@test.com", "2.2.2.2").getStatus()).isEqualTo(401);
        }

        @Test
        void oversizedEmailsAndMalformedBodies_countAgainstTheIpLimit() throws Exception {
            String longEmail = "a".repeat(300) + "@test.com";
            for (int i = 0; i < 10; i++) {
                assertThat(login(longEmail, "1.1.1.1").getStatus()).isEqualTo(401);
            }
            for (int i = 0; i < 10; i++) {
                MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
                request.setRemoteAddr("1.1.1.1");
                request.setContent("not-json".getBytes());
                MockHttpServletResponse response = new MockHttpServletResponse();
                filter.doFilter(request, response, chain);
                assertThat(response.getStatus()).isEqualTo(401);
            }

            assertThat(login("ana@test.com", "1.1.1.1").getStatus()).isEqualTo(429);
            assertThat(login("ana@test.com", "2.2.2.2").getStatus()).isNotEqualTo(429);
        }

        @Test
        void requestBody_isReadBeforeTheClientLockIsTaken() throws Exception {
            RateLimiterService limiter = new RateLimiterService(clock);
            JWTAuthenticationFilter lockingFilter = new JWTAuthenticationFilter(authenticationManager,
                    jwtTokenService, limiter, new ExceptionResponseBuilder());
            stubWrongPassword();
            boolean[] otherClientGotTheLockWhileReading = new boolean[1];
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login") {
                @Override
                public jakarta.servlet.ServletInputStream getInputStream() {
                    Thread other = new Thread(() -> {
                        limiter.lockClient("1.1.1.1");
                        limiter.unlockClient("1.1.1.1");
                    });
                    other.start();
                    try {
                        other.join(5_000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    otherClientGotTheLockWhileReading[0] = !other.isAlive();
                    return super.getInputStream();
                }
            };
            request.setRemoteAddr("1.1.1.1");
            request.setContent("{\"email\":\"ana@test.com\",\"password\":\"secret\"}".getBytes());

            lockingFilter.doFilter(request, new MockHttpServletResponse(), chain);

            assertThat(otherClientGotTheLockWhileReading[0]).isTrue();
        }

        @Test
        void bodyLargerThanTheLimit_returns401WithoutAuthenticating() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
            request.setRemoteAddr("1.1.1.1");
            request.setContent(("{\"email\":\"ana@test.com\",\"password\":\"" + "a".repeat(9_000) + "\"}").getBytes());
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(401);
            org.mockito.Mockito.verifyNoInteractions(authenticationManager);
        }

        @Test
        void emptyJsonBody_returns401() throws Exception {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
            request.setRemoteAddr("1.1.1.1");
            request.setContent("null".getBytes());
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(401);
            org.mockito.Mockito.verifyNoInteractions(authenticationManager);
        }

        @Test
        void simultaneousCorrectLogins_areNeverRefusedAsIfTheyHadFailed() throws Exception {
            stubCorrectPassword();
            int threads = 12;
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads);
            try {
                java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
                java.util.List<java.util.concurrent.Future<Integer>> results = new java.util.ArrayList<>();
                for (int i = 0; i < threads; i++) {
                    results.add(pool.submit(() -> {
                        start.await();
                        return login("ana@test.com", "1.1.1.1").getStatus();
                    }));
                }
                start.countDown();
                for (java.util.concurrent.Future<Integer> result : results) {
                    assertThat(result.get()).isEqualTo(200);
                }
            } finally {
                pool.shutdown();
            }
        }

        @Test
        void simultaneousWrongLogins_areRefusedOnlyAfterFiveRealFailures() throws Exception {
            stubWrongPassword();
            int threads = 12;
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads);
            try {
                java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
                java.util.List<java.util.concurrent.Future<Integer>> results = new java.util.ArrayList<>();
                for (int i = 0; i < threads; i++) {
                    results.add(pool.submit(() -> {
                        start.await();
                        return login("ana@test.com", "1.1.1.1").getStatus();
                    }));
                }
                start.countDown();
                int unauthorized = 0;
                for (java.util.concurrent.Future<Integer> result : results) {
                    if (result.get() == 401) {
                        unauthorized++;
                    }
                }
                assertThat(unauthorized).isEqualTo(5);
            } finally {
                pool.shutdown();
            }
        }
    }
}
