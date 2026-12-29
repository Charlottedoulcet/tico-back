package com.femcoders.tico.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.femcoders.tico.dto.request.LabelRequest;
import com.femcoders.tico.dto.response.LabelResponse;
import com.femcoders.tico.exception.ExceptionResponseBuilder;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.CustomAuthenticationManager;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.security.SecurityConfig;
import com.femcoders.tico.service.LabelService;
import com.femcoders.tico.service.RateLimiterService;

@WebMvcTest(LabelController.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
@Import(SecurityConfig.class)
public class LabelControllerTest {

    @TestConfiguration
    static class Config {
        @Bean
        ExceptionResponseBuilder exceptionResponseBuilder() {
            return new ExceptionResponseBuilder();
        }
    }

    @MockitoBean private LabelService labelService;
    @MockitoBean private CustomAuthenticationManager customAuthenticationManager;
    @MockitoBean private JwtTokenService jwtTokenService;
    @MockitoBean private RateLimiterService rateLimiterService;
    @MockitoBean private UserRepository userRepository;
    @MockitoBean private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Autowired private MockMvc mockMvc;

    private LabelRequest mockRequest;
    private LabelResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockRequest = new LabelRequest("Software", "#ff0000");
        mockResponse = new LabelResponse(1L, "Software", "#ff0000", null, true, 0L, 0L);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void createLabel_ShouldReturn201_WhenCreatedSuccessfully() throws Exception {

        when(labelService.createLabel(mockRequest)).thenReturn(mockResponse);

        mockMvc.perform(post("/api/labels").with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Software\",\"color\":\"#ff0000\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Software"));
    }

    @Test
    @WithMockUser
    void getActiveLabels_ShouldReturn200_WithList() throws Exception {

        when(labelService.getActiveLabels()).thenReturn(List.of(mockResponse));

        mockMvc.perform(get("/api/labels/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void deactivateLabel_ShouldReturn204_WhenDeactivated() throws Exception {

        doNothing().when(labelService).deactivateLabel(1L);

        mockMvc.perform(patch("/api/labels/1/deactivate").with(csrf()))
                .andExpect(status().isNoContent());
        verify(labelService, times(1)).deactivateLabel(1L);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void activateLabel_ShouldReturn200_WhenActivated() throws Exception {

        when(labelService.activateLabel(1L)).thenReturn(mockResponse);

        mockMvc.perform(patch("/api/labels/1/activate").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Software"));
    }

    @Test
    @WithMockUser
    void searchLabels_ShouldReturn200WithEmptyContent_WhenNoLabelMatches() throws Exception {
        when(labelService.filterLabelsByName(eq("xyz"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        mockMvc.perform(get("/api/labels/filter").param("name", "xyz"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    @WithMockUser
    void searchLabels_ShouldReturn200WithLabelsAndCounts_WhenNameMatches() throws Exception {
        LabelResponse withCounts = new LabelResponse(1L, "Software", "#ff0000", null, true, 2L, 3L);
        when(labelService.filterLabelsByName(eq("soft"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(withCounts), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/labels/filter").param("name", "soft"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Software"))
                .andExpect(jsonPath("$.content[0].color").value("#ff0000"))
                .andExpect(jsonPath("$.content[0].activeTickets").value(2))
                .andExpect(jsonPath("$.content[0].closedTickets").value(3));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(labelService).filterLabelsByName(eq("soft"), pageable.capture());
        assertEquals(20, pageable.getValue().getPageSize());
        assertEquals("name", pageable.getValue().getSort().iterator().next().getProperty());
    }
}
