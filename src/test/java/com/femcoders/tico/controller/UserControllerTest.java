package com.femcoders.tico.controller;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.dto.request.AdminCreateUserRequest;
import com.femcoders.tico.dto.request.UpdateUserRequest;
import com.femcoders.tico.dto.response.CreateUserResponse;
import com.femcoders.tico.dto.response.UserResponse;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.exception.ExceptionResponseBuilder;
import com.femcoders.tico.security.CustomAuthenticationManager;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.security.SecurityConfig;
import com.femcoders.tico.service.RateLimiterService;
import com.femcoders.tico.service.UserService;


@WebMvcTest(UserController.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
@Import(SecurityConfig.class)
class UserControllerTest {

    @TestConfiguration
    static class Config {
        @Bean
        ExceptionResponseBuilder exceptionResponseBuilder() {
            return new ExceptionResponseBuilder();
        }
    }

    @MockitoBean private UserService userService;
    @MockitoBean private CustomAuthenticationManager customAuthenticationManager;
    @MockitoBean private JwtTokenService jwtTokenService;
    @MockitoBean private RateLimiterService rateLimiterService;
    @MockitoBean private UserRepository userRepository;
    @MockitoBean private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private UserResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockResponse = new UserResponse(1L, "Ana García", "ana@tico.com",
                Set.of("EMPLOYEE"), false, 0L, LocalDateTime.now(), false);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void createUser_whenValidRequest_returns201() throws Exception {
        AdminCreateUserRequest dto = new AdminCreateUserRequest(
                "Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));

        when(userService.createUser(any())).thenReturn(new CreateUserResponse(1L, "Ana García", "ana@tico.com",
                Set.of("EMPLOYEE"), false, 3L, LocalDateTime.of(2024, 1, 2, 3, 4, 5), false, true, null));

        mockMvc.perform(post("/api/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Ana García"))
                .andExpect(jsonPath("$.email").value("ana@tico.com"))
                .andExpect(jsonPath("$.roles[0]").value("EMPLOYEE"))
                .andExpect(jsonPath("$.isActive").value(false))
                .andExpect(jsonPath("$.openTickets").value(3))
                .andExpect(jsonPath("$.createdAt").value("2024-01-02T03:04:05"))
                .andExpect(jsonPath("$.deactivated").value(false))
                .andExpect(jsonPath("$.activationEmailSent").value(true))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_201_with_activation_email_sent_false_and_message_when_email_fails() throws Exception {
        AdminCreateUserRequest dto = new AdminCreateUserRequest(
                "Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));

        when(userService.createUser(any())).thenReturn(new CreateUserResponse(1L, "Ana García", "ana@tico.com",
                Set.of("EMPLOYEE"), false, 0L, LocalDateTime.now(), false, false,
                "Usuario creado, pero no se ha podido enviar el email de activación."));

        mockMvc.perform(post("/api/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.activationEmailSent").value(false))
                .andExpect(jsonPath("$.message").value("Usuario creado, pero no se ha podido enviar el email de activación."));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void createUser_whenInvalidRequest_returns400() throws Exception {
        String invalidJson = """
                {"name":"","email":"not-an-email","roles":["EMPLOYEE"]}
                """;

        mockMvc.perform(post("/api/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createUser_whenNotAuthenticated_returns401() throws Exception {
        AdminCreateUserRequest dto = new AdminCreateUserRequest(
                "Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));

        mockMvc.perform(post("/api/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void getUserById_whenExists_returns200() throws Exception {
        when(userService.getUserById(1L)).thenReturn(mockResponse);

        mockMvc.perform(get("/api/users/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activationEmailSent").doesNotExist())
                .andExpect(jsonPath("$.message").doesNotExist());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void updateUser_whenValidRequest_returns200() throws Exception {
        UpdateUserRequest dto = new UpdateUserRequest(
                "Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));

        when(userService.updateUser(any(), any())).thenReturn(mockResponse);

        mockMvc.perform(put("/api/users/1")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void toggleUserActive_whenValidRequest_returns200() throws Exception {
        UserResponse deactivated = new UserResponse(1L, "Ana García", "ana@tico.com",
                Set.of("EMPLOYEE"), true, 0L, LocalDateTime.now(), true);
        when(userService.toggleUserActive(any(), any())).thenReturn(deactivated);

        mockMvc.perform(patch("/api/users/1/active")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deactivated").value(true))
                .andExpect(jsonPath("$.isActive").value(true));
    }
}
