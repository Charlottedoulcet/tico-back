package com.femcoders.tico.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.ObjectMapper;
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
class LabelControllerValidationTest {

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

    private String body(String name, String color) {
        return "{\"name\":\"" + name + "\",\"color\":\"" + color + "\"}";
    }

    private ResultActions putLabel(String json) throws Exception {
        return mockMvc.perform(put("/api/labels/1").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_400_when_name_is_empty() throws Exception {
        putLabel(body("", "#ff0000")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.name").exists());
        verify(labelService, never()).updateLabel(anyLong(), any());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_400_when_name_is_one_character() throws Exception {
        putLabel(body("a", "#ff0000")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.name").exists());
        verify(labelService, never()).updateLabel(anyLong(), any());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_400_when_name_is_101_characters() throws Exception {
        putLabel(body("a".repeat(101), "#ff0000")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.name").exists());
        verify(labelService, never()).updateLabel(anyLong(), any());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_400_when_name_is_blank() throws Exception {
        putLabel(body("   ", "#ff0000")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.name").exists());
        verify(labelService, never()).updateLabel(anyLong(), any());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_400_when_name_is_missing() throws Exception {
        putLabel("{\"color\":\"#ff0000\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.name").exists());
        verify(labelService, never()).updateLabel(anyLong(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = { "red", "#FFF", "#GGGGGG" })
    @WithMockUser(roles = "ADMIN")
    void should_return_400_when_color_is_invalid(String color) throws Exception {
        putLabel(body("Software", color)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.color").exists());
        verify(labelService, never()).updateLabel(anyLong(), any());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_400_when_color_is_blank() throws Exception {
        putLabel(body("Software", "  ")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.color").exists());
        verify(labelService, never()).updateLabel(anyLong(), any());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_400_when_color_is_missing() throws Exception {
        putLabel("{\"name\":\"Software\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.color").exists());
        verify(labelService, never()).updateLabel(anyLong(), any());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_200_when_update_body_is_valid() throws Exception {
        LabelResponse response = new LabelResponse(1L, "Software", "#ff0000", null, true, 0L, 0L);
        when(labelService.updateLabel(anyLong(), any())).thenReturn(response);

        putLabel(body("Software", "#ff0000")).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Software"))
                .andExpect(jsonPath("$.color").value("#ff0000"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void should_return_same_400_body_on_update_as_on_create() throws Exception {
        String json = body("a", "red");
        String created = mockMvc.perform(post("/api/labels").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();
        String updated = putLabel(json).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("Revisa los campos del formulario"))
                .andReturn().getResponse().getContentAsString();

        ObjectMapper mapper = new ObjectMapper();
        assertEquals(mapper.readTree(created), mapper.readTree(updated));
    }
}
