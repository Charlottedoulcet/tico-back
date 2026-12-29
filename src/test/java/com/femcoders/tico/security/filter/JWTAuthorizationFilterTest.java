package com.femcoders.tico.security.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.JwtTokenService;

@ExtendWith(MockitoExtension.class)
class JWTAuthorizationFilterTest {

    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private JwtTokenService jwtTokenService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private FilterChain chain;

    private JWTAuthorizationFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        filter = new JWTAuthorizationFilter(authenticationManager, jwtTokenService, userRepository);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Nested
    class DoFilterInternal {

        @Test
        void happyPath_noAuthorizationHeader_chainContinuesWithoutAuth() throws Exception {
            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(jwtTokenService, never()).verify(any());
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        }

        @Test
        void happyPath_headerWithoutBearerPrefix_chainContinues() throws Exception {
            request.addHeader("Authorization", "Basic somebase64token");

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            verify(jwtTokenService, never()).verify(any());
        }

        @Test
        void should_authenticate_with_roles_from_db_when_token_valid() throws Exception {
            User user = buildUser(true, false, 3, UserRole.ADMIN);
            stubToken("validtoken", tokenWith(3, "ROLE_EMPLOYEE"));
            when(userRepository.findByEmailIgnoreCase("user@test.com")).thenReturn(Optional.of(user));

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            assertThat(auth).isNotNull();
            assertThat(auth.getName()).isEqualTo("user@test.com");
            assertThat(auth.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_ADMIN");
        }

        @Test
        void should_return_401_when_user_not_found() throws Exception {
            stubToken("validtoken", tokenWith(0, "ROLE_EMPLOYEE"));
            when(userRepository.findByEmailIgnoreCase("user@test.com")).thenReturn(Optional.empty());

            filter.doFilter(request, response, chain);

            assertRefused();
        }

        @Test
        void should_return_401_when_user_not_active() throws Exception {
            stubToken("validtoken", tokenWith(0, "ROLE_EMPLOYEE"));
            when(userRepository.findByEmailIgnoreCase("user@test.com"))
                    .thenReturn(Optional.of(buildUser(false, false, 0, UserRole.EMPLOYEE)));

            filter.doFilter(request, response, chain);

            assertRefused();
        }

        @Test
        void should_return_401_when_user_deactivated() throws Exception {
            stubToken("validtoken", tokenWith(0, "ROLE_EMPLOYEE"));
            when(userRepository.findByEmailIgnoreCase("user@test.com"))
                    .thenReturn(Optional.of(buildUser(true, true, 0, UserRole.EMPLOYEE)));

            filter.doFilter(request, response, chain);

            assertRefused();
        }

        @Test
        void should_return_401_when_token_has_no_session_version() throws Exception {
            stubToken("validtoken", JWT.decode(JWT.create().withSubject("user@test.com")
                    .withClaim("userId", 1L)
                    .withArrayClaim("roles", new String[] { "ROLE_EMPLOYEE" })
                    .sign(Algorithm.HMAC256("s"))));
            when(userRepository.findByEmailIgnoreCase("user@test.com"))
                    .thenReturn(Optional.of(buildUser(true, false, 0, UserRole.EMPLOYEE)));

            filter.doFilter(request, response, chain);

            assertRefused();
        }

        @Test
        void should_return_401_when_token_user_id_differs_from_user_in_db() throws Exception {
            stubToken("validtoken", tokenWith(0, "ROLE_EMPLOYEE"));
            User other = buildUser(true, false, 0, UserRole.ADMIN);
            other.setId(2L);
            when(userRepository.findByEmailIgnoreCase("user@test.com")).thenReturn(Optional.of(other));

            filter.doFilter(request, response, chain);

            assertRefused();
        }

        @Test
        void should_return_401_when_session_version_differs() throws Exception {
            stubToken("validtoken", tokenWith(1, "ROLE_EMPLOYEE"));
            when(userRepository.findByEmailIgnoreCase("user@test.com"))
                    .thenReturn(Optional.of(buildUser(true, false, 2, UserRole.EMPLOYEE)));

            filter.doFilter(request, response, chain);

            assertRefused();
        }

        @Test
        void should_authenticate_when_subject_email_has_other_capitals_but_user_id_and_version_match() throws Exception {
            User user = buildUser(true, false, 3, UserRole.EMPLOYEE);
            user.setEmail("ana@x.com");
            stubToken("validtoken", JWT.decode(JWT.create().withSubject("Ana@X.com")
                    .withArrayClaim("roles", new String[] { "ROLE_EMPLOYEE" })
                    .withClaim("userId", 1L)
                    .withClaim("sv", 3)
                    .sign(Algorithm.HMAC256("s"))));
            when(userRepository.findByEmailIgnoreCase("Ana@X.com")).thenReturn(Optional.of(user));

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        }

        @Test
        void sadPath_invalidToken_returns401AndChainDoesNotContinue() throws Exception {
            request.addHeader("Authorization", "Bearer badtoken");
            when(jwtTokenService.verify("badtoken")).thenThrow(new JWTVerificationException("invalid token"));

            filter.doFilter(request, response, chain);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
            verify(chain, never()).doFilter(any(), any());
        }
    }

    private void assertRefused() throws Exception {
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(response.getErrorMessage()).isEqualTo("Token no válido o expirado");
        verify(chain, never()).doFilter(any(), any());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    private DecodedJWT tokenWith(int sessionVersion, String... roles) {
        return JWT.decode(JWT.create().withSubject("user@test.com")
                .withArrayClaim("roles", roles)
                .withClaim("userId", 1L)
                .withClaim("sv", sessionVersion)
                .sign(Algorithm.HMAC256("s")));
    }

    private void stubToken(String raw, DecodedJWT decoded) {
        request.addHeader("Authorization", "Bearer " + raw);
        when(jwtTokenService.verify(raw)).thenReturn(decoded);
    }

    private User buildUser(boolean active, boolean deactivated, int sessionVersion, UserRole role) {
        User user = new User();
        user.setId(1L);
        user.setEmail("user@test.com");
        user.setIsActive(active);
        user.setDeactivated(deactivated);
        user.setSessionVersion(sessionVersion);
        user.setRoles(Set.of(role));
        return user;
    }
}
