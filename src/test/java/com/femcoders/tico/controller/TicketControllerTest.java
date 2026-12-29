package com.femcoders.tico.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.femcoders.tico.dto.request.AssignAdminRequest;
import com.femcoders.tico.dto.request.ChangePriorityRequest;
import com.femcoders.tico.dto.request.ChangeStatusRequest;
import com.femcoders.tico.dto.request.CloseTicketRequest;
import com.femcoders.tico.dto.request.TicketCreateRequest;
import com.femcoders.tico.dto.request.TicketFilterRequest;
import com.femcoders.tico.dto.response.LabelSummary;
import com.femcoders.tico.dto.response.TicketResponse;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.exception.ConflictException;
import com.femcoders.tico.exception.ExceptionResponseBuilder;
import com.femcoders.tico.exception.GlobalExceptionHandler;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.CustomAuthenticationManager;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.security.SecurityConfig;
import com.femcoders.tico.service.RateLimiterService;
import com.femcoders.tico.service.TicketService;

@ExtendWith(MockitoExtension.class)
class TicketControllerTest {

    @Mock
    private TicketService ticketService;

    @InjectMocks
    private TicketController ticketController;

    private static final TicketFilterRequest NO_FILTER = new TicketFilterRequest(null, null, null, null, null, null);

    private TicketResponse ticketResponse;

    @BeforeEach
    void setUp() {
        ticketResponse = new TicketResponse(
                1L, "Titulo test", "Descripcion test larga",
                TicketStatus.OPEN, TicketPriority.MEDIUM,
                1L, "Employee Test", null, null,
                Set.of(), null, null, null, null, null, 0L);
    }


    @Test
    void whenCreateTicket_thenReturns201() {
        TicketCreateRequest request = new TicketCreateRequest(
                "Titulo test", "Descripcion test larga", TicketPriority.MEDIUM, List.of());
        when(ticketService.createTicket(request)).thenReturn(ticketResponse);

        ResponseEntity<TicketResponse> result = ticketController.createTicket(request);

        assertEquals(HttpStatus.CREATED, result.getStatusCode());
        assertEquals("Titulo test", result.getBody().title());
        verify(ticketService, times(1)).createTicket(request);
    }


    @Test
    void whenGetAllTickets_thenReturns200() {
        PageRequest pageable = PageRequest.of(0, 20);
        Page<TicketResponse> page = new PageImpl<>(List.of(ticketResponse));
        when(ticketService.getAllTickets(NO_FILTER, pageable)).thenReturn(page);

        ResponseEntity<Page<TicketResponse>> result = ticketController.getAllTickets(null, null, null, null, null, null, pageable);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(1, result.getBody().getContent().size());
    }


    @Test
    void whenGetMyTickets_thenReturns200() {
        PageRequest pageable = PageRequest.of(0, 20);
        Page<TicketResponse> page = new PageImpl<>(List.of(ticketResponse));
        when(ticketService.getTicketsByUser(NO_FILTER, pageable)).thenReturn(page);

        ResponseEntity<Page<TicketResponse>> result = ticketController.getMyTickets(null, null, null, null, null, null, pageable);

        assertEquals(HttpStatus.OK, result.getStatusCode());
    }


    @Test
    void whenAssignAdmin_thenReturns200() {
        AssignAdminRequest request = new AssignAdminRequest(2L, null);
        when(ticketService.assignAdmin(1L, 2L, null)).thenReturn(ticketResponse);

        ResponseEntity<TicketResponse> result = ticketController.assignAdmin(1L, request);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        verify(ticketService, times(1)).assignAdmin(1L, 2L, null);
    }

    @Test
    void whenAssignAdmin_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        AssignAdminRequest request = new AssignAdminRequest(2L, null);
        when(ticketService.assignAdmin(99L, 2L, null))
                .thenThrow(new ResourceNotFoundException("Ticket", "id", 99L));

        assertThrows(ResourceNotFoundException.class,
                () -> ticketController.assignAdmin(99L, request));
    }


    @Test
    void whenChangePriority_thenReturns200() {
        ChangePriorityRequest request = new ChangePriorityRequest(TicketPriority.HIGH, null);
        when(ticketService.changePriority(1L, TicketPriority.HIGH, null)).thenReturn(ticketResponse);

        ResponseEntity<TicketResponse> result = ticketController.changePriority(1L, request);

        assertEquals(HttpStatus.OK, result.getStatusCode());
    }


    @Test
    void whenChangeStatus_thenReturns200() {
        ChangeStatusRequest request = new ChangeStatusRequest(TicketStatus.IN_PROGRESS, null);
        when(ticketService.changeStatus(1L, TicketStatus.IN_PROGRESS, null)).thenReturn(ticketResponse);

        ResponseEntity<TicketResponse> result = ticketController.changeStatus(1L, request);

        assertEquals(HttpStatus.OK, result.getStatusCode());
    }


    @Test
    void whenCloseTicket_thenReturns200() {
        CloseTicketRequest request = new CloseTicketRequest("Ticket resuelto", null);
        when(ticketService.closeTicket(1L, "Ticket resuelto", null)).thenReturn(ticketResponse);

        ResponseEntity<TicketResponse> result = ticketController.closeTicket(1L, request);

        assertEquals(HttpStatus.OK, result.getStatusCode());
    }


    @Test
    void whenReopenTicket_thenReturns200() {
        when(ticketService.reopenTicket(1L, null)).thenReturn(ticketResponse);

        ResponseEntity<TicketResponse> result = ticketController.reopenTicket(1L, null);

        assertEquals(HttpStatus.OK, result.getStatusCode());
    }

    @Test
    void whenReopenTicket_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketService.reopenTicket(99L, null))
                .thenThrow(new ResourceNotFoundException("Ticket", "id", 99L));

        assertThrows(ResourceNotFoundException.class,
                () -> ticketController.reopenTicket(99L, null));
    }


    @Test
    void whenGetTicketById_thenReturns200() {
        when(ticketService.getTicketById(1L)).thenReturn(ticketResponse);

        ResponseEntity<TicketResponse> result = ticketController.getTicketById(1L);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(1L, result.getBody().id());
    }

    @Test
    void whenGetTicketById_withNonExistentTicket_thenThrowsResourceNotFoundException() {
        when(ticketService.getTicketById(99L))
                .thenThrow(new ResourceNotFoundException("Ticket", "id", 99L));

        assertThrows(ResourceNotFoundException.class,
                () -> ticketController.getTicketById(99L));
    }

    @Test
    void should_pass_the_body_version_to_the_service_on_assign_admin() {
        when(ticketService.assignAdmin(1L, 2L, 7L)).thenReturn(ticketResponse);

        ticketController.assignAdmin(1L, new AssignAdminRequest(2L, 7L));

        verify(ticketService).assignAdmin(1L, 2L, 7L);
    }

    @Test
    void should_pass_the_body_version_to_the_service_on_priority_status_and_close() {
        when(ticketService.changePriority(1L, TicketPriority.HIGH, 7L)).thenReturn(ticketResponse);
        when(ticketService.changeStatus(1L, TicketStatus.IN_PROGRESS, 7L)).thenReturn(ticketResponse);
        when(ticketService.closeTicket(1L, "Resuelto", 7L)).thenReturn(ticketResponse);

        ticketController.changePriority(1L, new ChangePriorityRequest(TicketPriority.HIGH, 7L));
        ticketController.changeStatus(1L, new ChangeStatusRequest(TicketStatus.IN_PROGRESS, 7L));
        ticketController.closeTicket(1L, new CloseTicketRequest("Resuelto", 7L));

        verify(ticketService).changePriority(1L, TicketPriority.HIGH, 7L);
        verify(ticketService).changeStatus(1L, TicketStatus.IN_PROGRESS, 7L);
        verify(ticketService).closeTicket(1L, "Resuelto", 7L);
    }

    @Test
    void should_pass_the_query_version_to_the_service_on_reopen_and_labels() {
        when(ticketService.reopenTicket(1L, 7L)).thenReturn(ticketResponse);
        when(ticketService.assignLabel(1L, 3L, 7L)).thenReturn(ticketResponse);
        when(ticketService.removeLabel(1L, 3L, 7L)).thenReturn(ticketResponse);

        ticketController.reopenTicket(1L, 7L);
        ticketController.assignLabel(1L, 3L, 7L);
        ticketController.removeLabel(1L, 3L, 7L);

        verify(ticketService).reopenTicket(1L, 7L);
        verify(ticketService).assignLabel(1L, 3L, 7L);
        verify(ticketService).removeLabel(1L, 3L, 7L);
    }

    @Test
    void whenClosedTicketIsChanged_thenEndpointsReturn409() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(ticketController)
                .setControllerAdvice(new GlobalExceptionHandler(new ExceptionResponseBuilder()))
                .build();
        when(ticketService.changeStatus(1L, TicketStatus.OPEN, null))
                .thenThrow(new ConflictException("El ticket está cerrado"));
        when(ticketService.changePriority(1L, TicketPriority.HIGH, null))
                .thenThrow(new ConflictException("El ticket está cerrado"));
        when(ticketService.closeTicket(1L, "Otra vez", null))
                .thenThrow(new ConflictException("El ticket está cerrado"));

        mockMvc.perform(patch("/api/tickets/1/status").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"OPEN\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(patch("/api/tickets/1/priority").contentType(MediaType.APPLICATION_JSON)
                .content("{\"priority\":\"HIGH\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(patch("/api/tickets/1/close").contentType(MediaType.APPLICATION_JSON)
                .content("{\"closingMessage\":\"Otra vez\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void whenTicketsAreReturned_thenJsonHasCreatedByIdAndLabelId() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(ticketController)
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .build();
        TicketResponse withLabel = new TicketResponse(
                1L, "Titulo test", "Descripcion test larga",
                TicketStatus.OPEN, TicketPriority.MEDIUM,
                5L, "Employee Test", null, null,
                Set.of(new LabelSummary(9L, "Bug", "#FF0000", true)),
                null, null, null, null, null, 0L);
        when(ticketService.getTicketById(1L)).thenReturn(withLabel);
        when(ticketService.getAllTickets(any(), any())).thenReturn(new PageImpl<>(List.of(withLabel), PageRequest.of(0, 20), 1));
        when(ticketService.createTicket(any())).thenReturn(withLabel);
        when(ticketService.changeStatus(1L, TicketStatus.IN_PROGRESS, null)).thenReturn(withLabel);

        mockMvc.perform(get("/api/tickets/1/detail"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdById").value(5))
                .andExpect(jsonPath("$.createdByName").value("Employee Test"))
                .andExpect(jsonPath("$.labels[0].id").value(9))
                .andExpect(jsonPath("$.labels[0].name").value("Bug"));
        mockMvc.perform(get("/api/tickets"))
                .andExpect(jsonPath("$.content[0].createdById").value(5))
                .andExpect(jsonPath("$.content[0].labels[0].id").value(9));
        mockMvc.perform(post("/api/tickets").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Titulo test\",\"description\":\"Descripcion test larga\",\"priority\":\"HIGH\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdById").value(5))
                .andExpect(jsonPath("$.labels[0].id").value(9));
        mockMvc.perform(patch("/api/tickets/1/status").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdById").value(5))
                .andExpect(jsonPath("$.labels[0].id").value(9));
    }

    @Nested
    @WebMvcTest(TicketController.class)
    @TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:5173")
    @Import({ SecurityConfig.class, ExceptionResponseBuilder.class })
    @WithMockUser(roles = "ADMIN")
    class ListFilters {

        @MockitoBean private TicketService listTicketService;
        @MockitoBean private CustomAuthenticationManager customAuthenticationManager;
        @MockitoBean private JwtTokenService jwtTokenService;
        @MockitoBean private RateLimiterService rateLimiterService;
        @MockitoBean private UserRepository userRepository;
        @MockitoBean private JpaMetamodelMappingContext jpaMetamodelMappingContext;

        @Autowired private MockMvc mockMvc;

        private TicketFilterRequest sentFilter(String url) {
            ArgumentCaptor<TicketFilterRequest> filter = ArgumentCaptor.forClass(TicketFilterRequest.class);
            if (url.endsWith("/my-tickets")) {
                verify(listTicketService).getTicketsByUser(filter.capture(), any());
            } else if (url.endsWith("/assigned")) {
                verify(listTicketService).getTicketsByAdmin(filter.capture(), any());
            } else {
                verify(listTicketService).getAllTickets(filter.capture(), any());
            }
            return filter.getValue();
        }

        private void stubList(String url) {
            Page<TicketResponse> empty = new PageImpl<TicketResponse>(List.of(), PageRequest.of(0, 20), 0);
            if (url.endsWith("/my-tickets")) {
                when(listTicketService.getTicketsByUser(any(), any())).thenReturn(empty);
            } else if (url.endsWith("/assigned")) {
                when(listTicketService.getTicketsByAdmin(any(), any())).thenReturn(empty);
            } else {
                when(listTicketService.getAllTickets(any(), any())).thenReturn(empty);
            }
        }

        @ParameterizedTest
        @ValueSource(strings = { "/api/tickets", "/api/tickets/my-tickets", "/api/tickets/assigned" })
        void should_pass_every_status_to_service_when_status_has_several_values(String url) throws Exception {
            stubList(url);

            mockMvc.perform(get(url).param("status", "OPEN,CLOSED")).andExpect(status().isOk());

            assertEquals(List.of(TicketStatus.OPEN, TicketStatus.CLOSED), sentFilter(url).status());
        }

        @ParameterizedTest
        @ValueSource(strings = { "/api/tickets", "/api/tickets/my-tickets", "/api/tickets/assigned" })
        void should_return_400_when_one_status_of_the_list_is_unknown(String url) throws Exception {
            mockMvc.perform(get(url).param("status", "OPEN,FOO")).andExpect(status().isBadRequest());

            verifyNoInteractions(listTicketService);
        }

        @ParameterizedTest
        @ValueSource(strings = { "/api/tickets", "/api/tickets/my-tickets", "/api/tickets/assigned" })
        void should_pass_unassigned_true_to_service_when_it_is_sent(String url) throws Exception {
            stubList(url);

            mockMvc.perform(get(url).param("unassigned", "true")).andExpect(status().isOk());

            assertEquals(Boolean.TRUE, sentFilter(url).unassigned());
        }

        @Test
        void should_not_apply_unassigned_when_it_is_false_or_missing() throws Exception {
            stubList("/api/tickets");
            stubList("/api/tickets/assigned");

            mockMvc.perform(get("/api/tickets").param("unassigned", "false")).andExpect(status().isOk());
            mockMvc.perform(get("/api/tickets/assigned")).andExpect(status().isOk());

            assertNotEquals(Boolean.TRUE, sentFilter("/api/tickets").unassigned());
            assertNotEquals(Boolean.TRUE, sentFilter("/api/tickets/assigned").unassigned());
        }

        @Test
        void should_return_400_when_unassigned_is_not_a_boolean() throws Exception {
            mockMvc.perform(get("/api/tickets").param("unassigned", "maybe")).andExpect(status().isBadRequest());

            verifyNoInteractions(listTicketService);
        }
    }
}
