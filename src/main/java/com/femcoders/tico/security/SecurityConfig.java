package com.femcoders.tico.security;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.filter.ForwardedHeaderFilter;

import com.femcoders.tico.exception.ExceptionResponseBuilder;
import com.femcoders.tico.security.filter.CsrfFilter;
import com.femcoders.tico.security.filter.JWTAuthenticationFilter;
import com.femcoders.tico.security.filter.JWTAuthorizationFilter;

import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.service.RateLimiterService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

        private final CustomAuthenticationManager customAuthenticationManager;
        private final CorsConfigurationSource corsConfigurationSource;
        private final JwtTokenService jwtTokenService;
        private final RateLimiterService rateLimiterService;
        private final UserRepository userRepository;
        private final ExceptionResponseBuilder exceptionResponseBuilder;

        public SecurityConfig(CustomAuthenticationManager customAuthenticationManager,
                        CorsConfigurationSource corsConfigurationSource,
                        JwtTokenService jwtTokenService,
                        RateLimiterService rateLimiterService,
                        UserRepository userRepository,
                        ExceptionResponseBuilder exceptionResponseBuilder) {
                this.customAuthenticationManager = customAuthenticationManager;
                this.corsConfigurationSource = corsConfigurationSource;
                this.userRepository = userRepository;
                this.jwtTokenService = jwtTokenService;
                this.rateLimiterService = rateLimiterService;
                this.exceptionResponseBuilder = exceptionResponseBuilder;
        }

        @Bean
        public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

                JWTAuthenticationFilter authenticationFilter = new JWTAuthenticationFilter(
                                customAuthenticationManager, jwtTokenService,
                                rateLimiterService, exceptionResponseBuilder);
                authenticationFilter.setFilterProcessesUrl("/login");

                http
                                // Spring CSRF stays off: CsrfFilter checks the proof, only for cookie sessions.
                                .csrf(csrf -> csrf.disable())
                                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                                .authorizeHttpRequests(auth -> auth
                                                .requestMatchers("/login").permitAll()
                                                .requestMatchers("/error").permitAll()
                                                .requestMatchers("/actuator/health").permitAll()
                                                .requestMatchers("/api/activation/**").permitAll()
                                                .requestMatchers("/api/auth/password/**").permitAll()
                                                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**",
                                                                "/swagger-ui.html")
                                                .permitAll()
                                                .anyRequest().authenticated())
                                .addFilter(authenticationFilter)
                                .addFilterAfter(
                                                new JWTAuthorizationFilter(customAuthenticationManager, jwtTokenService, userRepository),
                                                JWTAuthenticationFilter.class)
                                .addFilterAfter(new CsrfFilter(jwtTokenService, exceptionResponseBuilder),
                                                JWTAuthorizationFilter.class)
                                .sessionManagement(session -> session
                                                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                                .exceptionHandling(ex -> ex
                                                .authenticationEntryPoint((request, response, authException) -> response
                                                                .sendError(HttpServletResponse.SC_UNAUTHORIZED,
                                                                                request.getAttribute(JWTAuthorizationFilter.INVALID_TOKEN_ATTRIBUTE) != null
                                                                                                ? JWTAuthorizationFilter.INVALID_TOKEN_MESSAGE
                                                                                                : "No autorizado")));

                return http.build();
        }

        /**
         * Replaces Boot's forwarded-header filter (server.forward-headers-strategy=framework). It hides
         * X-Forwarded-For and Forwarded first, so only the proto and host headers are trusted and a client
         * cannot choose the address that the login rate limit sees.
         */
        @Bean
        public ForwardedHeaderFilter forwardedHeaderFilter() {
                return new ProtoOnlyForwardedHeaderFilter();
        }

        @Order(Ordered.HIGHEST_PRECEDENCE)
        static class ProtoOnlyForwardedHeaderFilter extends ForwardedHeaderFilter {

                private static final Set<String> HIDDEN = Set.of("x-forwarded-for", "forwarded");

                @Override
                protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                FilterChain filterChain) throws ServletException, IOException {
                        super.doFilterInternal(new HttpServletRequestWrapper(request) {
                                @Override
                                public String getHeader(String name) {
                                        return HIDDEN.contains(name.toLowerCase()) ? null : super.getHeader(name);
                                }

                                @Override
                                public Enumeration<String> getHeaders(String name) {
                                        return HIDDEN.contains(name.toLowerCase()) ? Collections.emptyEnumeration()
                                                        : super.getHeaders(name);
                                }

                                @Override
                                public Enumeration<String> getHeaderNames() {
                                        return Collections.enumeration(Collections.list(super.getHeaderNames()).stream()
                                                        .filter(n -> !HIDDEN.contains(n.toLowerCase())).toList());
                                }
                        }, response, filterChain);
                }
        }
}
