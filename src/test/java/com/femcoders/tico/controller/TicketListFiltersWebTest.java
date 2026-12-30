package com.femcoders.tico.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.femcoders.tico.dto.request.TicketFilterRequest;
import com.femcoders.tico.dto.response.TicketResponse;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.exception.ExceptionResponseBuilder;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.CustomAuthenticationManager;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.security.SecurityConfig;
import com.femcoders.tico.service.RateLimiterService;
import com.femcoders.tico.service.TicketService;

@WebMvcTest(TicketController.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
@Import(SecurityConfig.class)
class TicketListFiltersWebTest {

    @TestConfiguration
    static class Config {
        @Bean
        ExceptionResponseBuilder exceptionResponseBuilder() {
            return new ExceptionResponseBuilder();
        }
    }

    @MockitoBean private TicketService ticketService;
    @MockitoBean private CustomAuthenticationManager customAuthenticationManager;
    @MockitoBean private JwtTokenService jwtTokenService;
    @MockitoBean private RateLimiterService rateLimiterService;
    @MockitoBean private UserRepository userRepository;
    @MockitoBean private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Autowired private MockMvc mockMvc;

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_pass_all_filters_and_paging_to_service_when_listing_all_tickets() throws Exception {
        when(ticketService.getAllTickets(any(), any())).thenReturn(new PageImpl<TicketResponse>(List.of()));

        mockMvc.perform(get("/api/tickets")
                .param("status", "OPEN").param("priority", "HIGH")
                .param("labelId", "3").param("assigneeId", "4").param("search", "login")
                .param("page", "1").param("size", "2").param("sort", "priority,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        ArgumentCaptor<TicketFilterRequest> filter = ArgumentCaptor.forClass(TicketFilterRequest.class);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(ticketService).getAllTickets(filter.capture(), pageable.capture());
        assertEquals(new TicketFilterRequest(TicketStatus.OPEN, TicketPriority.HIGH, 3L, 4L, "login"),
                filter.getValue());
        assertEquals(1, pageable.getValue().getPageNumber());
        assertEquals(2, pageable.getValue().getPageSize());
        assertEquals(Sort.Order.asc("priority"), pageable.getValue().getSort().getOrderFor("priority"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_keep_default_size_and_sort_when_no_parameters_are_sent() throws Exception {
        when(ticketService.getAllTickets(any(), any())).thenReturn(new PageImpl<TicketResponse>(List.of()));

        mockMvc.perform(get("/api/tickets")).andExpect(status().isOk());

        ArgumentCaptor<TicketFilterRequest> filter = ArgumentCaptor.forClass(TicketFilterRequest.class);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(ticketService).getAllTickets(filter.capture(), pageable.capture());
        assertEquals(new TicketFilterRequest(null, null, null, null, null), filter.getValue());
        assertEquals(20, pageable.getValue().getPageSize());
        assertEquals(Sort.Order.desc("createdAt"), pageable.getValue().getSort().getOrderFor("createdAt"));
    }

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void should_pass_filters_to_service_when_listing_my_tickets() throws Exception {
        when(ticketService.getTicketsByUser(any(), any())).thenReturn(new PageImpl<TicketResponse>(List.of()));

        mockMvc.perform(get("/api/tickets/my-tickets").param("status", "CLOSED").param("search", "a"))
                .andExpect(status().isOk());

        ArgumentCaptor<TicketFilterRequest> filter = ArgumentCaptor.forClass(TicketFilterRequest.class);
        verify(ticketService).getTicketsByUser(filter.capture(), any());
        assertEquals(new TicketFilterRequest(TicketStatus.CLOSED, null, null, null, "a"), filter.getValue());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_pass_filters_to_service_when_listing_assigned_tickets() throws Exception {
        when(ticketService.getTicketsByAdmin(any(), any())).thenReturn(new PageImpl<TicketResponse>(List.of()));

        mockMvc.perform(get("/api/tickets/assigned").param("priority", "LOW").param("labelId", "9"))
                .andExpect(status().isOk());

        ArgumentCaptor<TicketFilterRequest> filter = ArgumentCaptor.forClass(TicketFilterRequest.class);
        verify(ticketService).getTicketsByAdmin(filter.capture(), any());
        assertEquals(new TicketFilterRequest(null, TicketPriority.LOW, 9L, null, null), filter.getValue());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_treat_blank_parameters_as_missing_when_listing_all_tickets() throws Exception {
        when(ticketService.getAllTickets(any(), any())).thenReturn(new PageImpl<TicketResponse>(List.of()));

        mockMvc.perform(get("/api/tickets").param("status", "  ").param("priority", " ")
                .param("labelId", "  ").param("assigneeId", "").param("search", "  "))
                .andExpect(status().isOk());

        ArgumentCaptor<TicketFilterRequest> filter = ArgumentCaptor.forClass(TicketFilterRequest.class);
        verify(ticketService).getAllTickets(filter.capture(), any());
        assertEquals(new TicketFilterRequest(null, null, null, null, "  "), filter.getValue());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_treat_blank_parameters_as_missing_when_listing_my_and_assigned_tickets() throws Exception {
        when(ticketService.getTicketsByUser(any(), any())).thenReturn(new PageImpl<TicketResponse>(List.of()));
        when(ticketService.getTicketsByAdmin(any(), any())).thenReturn(new PageImpl<TicketResponse>(List.of()));

        for (String url : List.of("/api/tickets/my-tickets", "/api/tickets/assigned")) {
            mockMvc.perform(get(url).param("status", "  ").param("priority", " ")
                    .param("labelId", "  ").param("assigneeId", "  "))
                    .andExpect(status().isOk());
        }

        TicketFilterRequest none = new TicketFilterRequest(null, null, null, null, null);
        verify(ticketService).getTicketsByUser(eq(none), any());
        verify(ticketService).getTicketsByAdmin(eq(none), any());
    }

    @ParameterizedTest
    @ValueSource(strings = { "/api/tickets", "/api/tickets/my-tickets", "/api/tickets/assigned" })
    @WithMockUser(roles = "ADMIN")
    void should_return_400_when_status_is_unknown(String url) throws Exception {
        mockMvc.perform(get(url).param("status", "NOPE")).andExpect(status().isBadRequest());
        verifyNoInteractions(ticketService);
    }

    @ParameterizedTest
    @ValueSource(strings = { "priority=NOPE", "labelId=abc", "assigneeId=abc" })
    @WithMockUser(roles = "ADMIN")
    void should_return_400_when_priority_or_ids_are_invalid(String query) throws Exception {
        String[] kv = query.split("=");

        mockMvc.perform(get("/api/tickets").param(kv[0], kv[1])).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        verify(ticketService, never()).getAllTickets(any(), any());
    }

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void should_return_403_when_non_admin_lists_all_tickets_with_filters() throws Exception {
        mockMvc.perform(get("/api/tickets").param("status", "OPEN")).andExpect(status().isForbidden());
        verifyNoInteractions(ticketService);
    }

    @ParameterizedTest
    @ValueSource(strings = { "/api/tickets", "/api/tickets/my-tickets", "/api/tickets/assigned" })
    @WithMockUser(roles = "ADMIN")
    void should_pass_ticket_key_search_unchanged_to_service_when_searching_by_id(String url) throws Exception {
        when(ticketService.getAllTickets(any(), any())).thenReturn(new PageImpl<TicketResponse>(List.of()));
        when(ticketService.getTicketsByUser(any(), any())).thenReturn(new PageImpl<TicketResponse>(List.of()));
        when(ticketService.getTicketsByAdmin(any(), any())).thenReturn(new PageImpl<TicketResponse>(List.of()));

        mockMvc.perform(get(url).param("search", "TIC-12")).andExpect(status().isOk());

        TicketFilterRequest expected = new TicketFilterRequest(null, null, null, null, "TIC-12");
        if (url.endsWith("/my-tickets")) {
            verify(ticketService).getTicketsByUser(eq(expected), any());
        } else if (url.endsWith("/assigned")) {
            verify(ticketService).getTicketsByAdmin(eq(expected), any());
        } else {
            verify(ticketService).getAllTickets(eq(expected), any());
        }
    }
}
