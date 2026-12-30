package com.femcoders.tico.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.service.EmailService;

/** Invalid bodies answer 400 with Spanish field messages through the central exception handler. */
// application.properties fixes the PostgreSQL dialect, whose row lock syntax H2 does not know.
@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class ValidationMessagesFlowIT {

    private static final String NAME_MESSAGE = "El nombre debe tener entre 2 y 30 caracteres";
    private static final AtomicInteger NEXT_ADDRESS = new AtomicInteger();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JwtTokenService jwtTokenService;

    @MockitoBean
    private EmailService emailService;

    private User admin;
    private String adminToken;

    @BeforeEach
    void setUp() {
        admin = new User();
        admin.setName("Test Admin");
        admin.setEmail("validation-admin@test.com");
        admin.setPasswordHash("hashed_temp");
        admin.setIsActive(true);
        admin.getRoles().add(UserRole.ADMIN);
        admin = userRepository.save(admin);
        adminToken = jwtTokenService.createToken(
                admin.getEmail(), admin.getId(), Set.of("ROLE_ADMIN"), admin.getSessionVersion());
    }

    // The limiter caps new counters per remote address, so each public request comes from its own address.
    private static RequestPostProcessor freshAddress() {
        return request -> {
            int n = NEXT_ADDRESS.incrementAndGet();
            request.setRemoteAddr("10.1." + (n >> 8 & 255) + "." + (n & 255));
            return request;
        };
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "A" })
    void should_return_400_with_spanish_name_message_when_creating_user_with_invalid_name(String name)
            throws Exception {
        mockMvc.perform(post("/api/users")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"email\":\"new@test.com\",\"roles\":[\"EMPLOYEE\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.name").value(NAME_MESSAGE));
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "A" })
    void should_return_400_with_spanish_name_message_when_updating_user_with_invalid_name(String name)
            throws Exception {
        mockMvc.perform(put("/api/users/{id}", admin.getId())
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"email\":\"new@test.com\",\"roles\":[\"ADMIN\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.name").value(NAME_MESSAGE));
    }

    @Test
    void should_return_400_with_spanish_messages_when_activation_request_is_invalid() throws Exception {
        mockMvc.perform(post("/api/activation/activate").with(freshAddress())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"\",\"code\":\"123\",\"password\":\"\",\"confirmPassword\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.email").value("Se requiere correo electrónico"))
                .andExpect(jsonPath("$.errores.code").value("El código debe tener 6 caracteres"))
                .andExpect(jsonPath("$.errores.password").exists())
                .andExpect(jsonPath("$.errores.confirmPassword").value("Se requiere confirmar la contraseña"));
    }

    @Test
    void should_return_400_with_spanish_messages_when_reset_password_confirm_is_invalid() throws Exception {
        mockMvc.perform(post("/api/auth/password/confirm").with(freshAddress())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"\",\"code\":\"123\",\"password\":\"\",\"confirmPassword\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.email").value("Se requiere correo electrónico"))
                .andExpect(jsonPath("$.errores.code").value("El código debe tener 6 caracteres"))
                .andExpect(jsonPath("$.errores.password").exists())
                .andExpect(jsonPath("$.errores.confirmPassword").value("Se requiere confirmar la contraseña"));
    }

    @Test
    void should_return_400_with_spanish_messages_when_ticket_message_has_no_ticket_id_and_blank_content()
            throws Exception {
        mockMvc.perform(post("/api/tickets/{id}/messages", 1L)
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores.ticketId").value("Se requiere el ticket"))
                .andExpect(jsonPath("$.errores.content").value("Se requiere el mensaje"));
    }
}
