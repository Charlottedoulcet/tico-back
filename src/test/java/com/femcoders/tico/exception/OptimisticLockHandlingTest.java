package com.femcoders.tico.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.femcoders.tico.entity.Ticket;

class OptimisticLockHandlingTest {

    @RestController
    static class ThrowingController {
        @GetMapping("/lock")
        String lock() {
            throw new ObjectOptimisticLockingFailureException(Ticket.class, 1L);
        }

        @GetMapping("/conflict")
        String conflict() {
            throw new ConflictException("Conflicto de prueba");
        }
    }

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
                .setControllerAdvice(new GlobalExceptionHandler(new ExceptionResponseBuilder()))
                .build();
    }

    @Test
    void should_return_409_when_an_optimistic_lock_failure_reaches_the_api() throws Exception {
        mockMvc.perform(get("/lock"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.mensaje").isNotEmpty());
    }

    @Test
    void should_use_the_same_body_shape_as_other_conflict_errors() throws Exception {
        mockMvc.perform(get("/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.mensaje").value("Conflicto de prueba"))
                .andExpect(jsonPath("$.length()").value(2));
        mockMvc.perform(get("/lock"))
                .andExpect(jsonPath("$.length()").value(2));
    }
}
