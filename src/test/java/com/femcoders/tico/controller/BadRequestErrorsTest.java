package com.femcoders.tico.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.data.util.TypeInformation;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.femcoders.tico.dto.response.LabelResponse;
import com.femcoders.tico.exception.ExceptionResponseBuilder;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.CustomAuthenticationManager;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.security.SecurityConfig;
import com.femcoders.tico.service.LabelService;
import com.femcoders.tico.service.RateLimiterService;

@WebMvcTest(LabelController.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
@Import(SecurityConfig.class)
class BadRequestErrorsTest {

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

    private static final String NEUTRAL_MESSAGE = "El cuerpo de la petición no se puede leer";

    @Autowired private MockMvc mockMvc;

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_404_when_url_does_not_exist() throws Exception {
        mockMvc.perform(get("/api/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.mensaje").exists());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_415_when_content_type_is_not_supported() throws Exception {
        mockMvc.perform(post("/api/labels").with(csrf())
                .contentType(MediaType.TEXT_PLAIN).content("hola"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_400_naming_the_field_when_sort_field_is_unknown() throws Exception {
        when(labelService.getAllLabels(any())).thenThrow(new PropertyReferenceException(
                "doesNotExist", TypeInformation.of(LabelResponse.class), List.of()));

        mockMvc.perform(get("/api/labels").param("sort", "doesNotExist"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value(Matchers.containsString("doesNotExist")));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_200_when_sort_field_is_valid() throws Exception {
        when(labelService.getAllLabels(any())).thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/labels").param("sort", "name"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_400_with_neutral_message_when_json_is_malformed() throws Exception {
        mockMvc.perform(post("/api/labels").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value(NEUTRAL_MESSAGE));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_400_with_neutral_message_when_body_is_empty() throws Exception {
        mockMvc.perform(post("/api/labels").with(csrf())
                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value(NEUTRAL_MESSAGE));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_404_with_existing_message_when_resource_not_found() throws Exception {
        when(labelService.getAllLabels(any())).thenThrow(new ResourceNotFoundException("Label", "id", 7L));

        mockMvc.perform(get("/api/labels"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.mensaje").value("Label no encontrado/a con id: '7'"));
    }
}
