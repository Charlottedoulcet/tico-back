package com.femcoders.tico.controller;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.femcoders.tico.dto.request.LabelRequest;
import com.femcoders.tico.dto.response.LabelResponse;
import com.femcoders.tico.service.LabelService;

@ExtendWith(MockitoExtension.class)
public class LabelControllerTest {

    @Mock
    private LabelService labelService;

    @InjectMocks
    private LabelController labelController;

    private LabelRequest mockRequest;
    private LabelResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockRequest = new LabelRequest("Software", "#ff0000");
        mockResponse = new LabelResponse(1L, "Software", "#ff0000", null, true, 0L, 0L);
    }

    @Test
    void createLabel_ShouldReturn201_WhenCreatedSuccessfully() {

        when(labelService.createLabel(mockRequest)).thenReturn(mockResponse);

        ResponseEntity<LabelResponse> response = labelController.createLabel(mockRequest);

        assertEquals(201, response.getStatusCode().value());
        assertEquals("Software", response.getBody().name());
    }

    @Test
    void getActiveLabels_ShouldReturn200_WithList() {

        when(labelService.getActiveLabels()).thenReturn(List.of(mockResponse));

        ResponseEntity<List<LabelResponse>> response = labelController.getActiveLabels();

        assertEquals(200, response.getStatusCode().value());
        assertEquals(1, response.getBody().size());
    }

    @Test
    void deactivateLabel_ShouldReturn204_WhenDeactivated() {

        doNothing().when(labelService).deactivateLabel(1L);

        ResponseEntity<Void> response = labelController.deactivateLabel(1L);

        assertEquals(204, response.getStatusCode().value());
        verify(labelService, times(1)).deactivateLabel(1L);
    }

    @Test
    void activateLabel_ShouldReturn200_WhenActivated() {

        when(labelService.activateLabel(1L)).thenReturn(mockResponse);

        ResponseEntity<LabelResponse> response = labelController.activateLabel(1L);


        assertEquals(200, response.getStatusCode().value());
        assertEquals("Software", response.getBody().name());
    }

    private MockMvc standaloneMockMvc() {
        return MockMvcBuilders.standaloneSetup(labelController)
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .build();
    }

    @Test
    void searchLabels_ShouldReturn200WithEmptyContent_WhenNoLabelMatches() throws Exception {
        when(labelService.filterLabelsByName(eq("xyz"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        standaloneMockMvc().perform(get("/api/labels/filter").param("name", "xyz"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void searchLabels_ShouldReturn200WithLabelsAndCounts_WhenNameMatches() throws Exception {
        LabelResponse withCounts = new LabelResponse(1L, "Software", "#ff0000", null, true, 2L, 3L);
        when(labelService.filterLabelsByName(eq("soft"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(withCounts), PageRequest.of(0, 20), 1));

        standaloneMockMvc().perform(get("/api/labels/filter").param("name", "soft"))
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
