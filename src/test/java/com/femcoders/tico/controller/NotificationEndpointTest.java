package com.femcoders.tico.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.exception.ExceptionResponseBuilder;
import com.femcoders.tico.repository.TicketMessageRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.CustomAuthenticationManager;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.security.SecurityConfig;
import com.femcoders.tico.service.AuthService;
import com.femcoders.tico.service.NotificationServiceImpl;
import com.femcoders.tico.service.RateLimiterService;

@WebMvcTest(NotificationController.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
@Import({ SecurityConfig.class, NotificationServiceImpl.class })
class NotificationEndpointTest {

    @TestConfiguration
    static class Config {
        @Bean
        ExceptionResponseBuilder exceptionResponseBuilder() {
            return new ExceptionResponseBuilder();
        }
    }

    @MockitoBean private TicketMessageRepository ticketMessageRepository;
    @MockitoBean private AuthService authService;
    @MockitoBean private CustomAuthenticationManager customAuthenticationManager;
    @MockitoBean private JwtTokenService jwtTokenService;
    @MockitoBean private RateLimiterService rateLimiterService;
    @MockitoBean private UserRepository userRepository;
    @MockitoBean private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Autowired private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        User user = new User();
        user.setId(1L);
        when(authService.getAuthenticatedUser()).thenReturn(user);
        when(ticketMessageRepository.findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(eq(1L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
    }

    @ParameterizedTest
    @CsvSource({ "size,0", "size,-5", "page,-1" })
    @WithMockUser
    void should_return_400_when_page_or_size_is_invalid(String param, String value) throws Exception {
        mockMvc.perform(get("/api/notifications").param(param, value))
                .andExpect(status().isBadRequest());

        verify(ticketMessageRepository, never())
                .findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(eq(1L), any(Pageable.class));
    }

    @ParameterizedTest
    @CsvSource({ "500,100", "100,100", "1,1" })
    @WithMockUser
    void should_return_200_and_request_capped_page_size(String size, int expected) throws Exception {
        mockMvc.perform(get("/api/notifications").param("size", size))
                .andExpect(status().isOk());

        assertEquals(expected, requestedPageable().getPageSize());
    }

    @Test
    @WithMockUser
    void should_request_page_size_20_when_size_is_omitted() throws Exception {
        mockMvc.perform(get("/api/notifications")).andExpect(status().isOk());

        assertEquals(20, requestedPageable().getPageSize());
    }

    @ParameterizedTest
    @CsvSource({ "size,0", "size,-5", "page,-1" })
    @WithMockUser
    void should_return_400_when_unread_page_or_size_is_invalid(String param, String value) throws Exception {
        mockMvc.perform(get("/api/notifications/unread").param(param, value))
                .andExpect(status().isBadRequest());

        verify(ticketMessageRepository, never())
                .findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(eq(1L), any(Pageable.class));
    }

    @ParameterizedTest
    @CsvSource({ "1000,100", "100,100", "1,1" })
    @WithMockUser
    void should_cap_unread_page_size(String size, int expected) throws Exception {
        mockMvc.perform(get("/api/notifications/unread").param("size", size))
                .andExpect(status().isOk());

        assertEquals(expected, requestedPageable().getPageSize());
    }

    @Test
    @WithMockUser
    void should_return_empty_unread_page_with_default_size_20_when_no_params() throws Exception {
        mockMvc.perform(get("/api/notifications/unread"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        Pageable pageable = requestedPageable();
        assertEquals(20, pageable.getPageSize());
        assertEquals(0, pageable.getPageNumber());
    }

    private Pageable requestedPageable() {
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(ticketMessageRepository)
                .findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(eq(1L), captor.capture());
        return captor.getValue();
    }
}
