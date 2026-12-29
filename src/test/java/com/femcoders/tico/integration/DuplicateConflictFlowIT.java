package com.femcoders.tico.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.femcoders.tico.dto.request.AdminCreateUserRequest;
import com.femcoders.tico.dto.request.LabelRequest;
import com.femcoders.tico.dto.request.UpdateUserRequest;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.ActivationTokenRepository;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.JwtTokenService;
import com.femcoders.tico.service.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class DuplicateConflictFlowIT {

    private static final String LABEL_MSG = "Ya existe una etiqueta con ese nombre.";
    private static final String USER_MSG = "Ya existe un usuario con ese email.";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private LabelRepository labelRepository;
    @Autowired
    private ActivationTokenRepository tokenRepository;
    @Autowired
    private JwtTokenService jwtTokenService;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private EmailService emailService;

    private String token;

    @BeforeEach
    void setUp() {
        User admin = saveUser("admin@test.com", UserRole.ADMIN);
        token = jwtTokenService.createToken(
                admin.getEmail(), admin.getId(), Set.of("ROLE_ADMIN"), admin.getSessionVersion());
    }

    @Test
    void createLabel_withNewName_returns201() throws Exception {
        saveLabel("Existente", "#000000");

        mockMvc.perform(post("/api/labels")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LabelRequest("Nueva", "#111111"))))
                .andExpect(status().isCreated());
    }

    @Test
    void createLabel_withExactDuplicateName_returns409() throws Exception {
        saveLabel("Existente", "#000000");

        mockMvc.perform(post("/api/labels")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LabelRequest("Existente", "#111111"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value(LABEL_MSG));
    }

    @Test
    void updateLabel_renamingToAnotherLabelsName_returns409AndLabelUnchanged() throws Exception {
        saveLabel("Existente", "#000000");
        Label other = saveLabel("Otra", "#222222");

        mockMvc.perform(put("/api/labels/{id}", other.getId())
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LabelRequest("EXISTENTE", "#333333"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value(LABEL_MSG));

        Label reloaded = labelRepository.findById(other.getId()).orElseThrow();
        assertEquals("Otra", reloaded.getName());
        assertEquals("#222222", reloaded.getColor());
    }

    @Test
    void updateLabel_keepingOwnNameAndChangingColor_returns200() throws Exception {
        Label label = saveLabel("Propia", "#000000");

        mockMvc.perform(put("/api/labels/{id}", label.getId())
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LabelRequest("Propia", "#999999"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.color").value("#999999"));
    }

    @Test
    void createUser_withEmailAlreadyUsed_returns409AndCreatesNothing() throws Exception {
        saveUser("ana@empresa.com", UserRole.EMPLOYEE);
        long usersBefore = userRepository.count();

        mockMvc.perform(post("/api/users")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new AdminCreateUserRequest("Otra Ana", "ana@empresa.com", Set.of(UserRole.EMPLOYEE)))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value(USER_MSG));

        assertEquals(usersBefore, userRepository.count());
        assertTrue(tokenRepository
                .findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@empresa.com", TokenType.ACTIVATION)
                .isEmpty());
        verify(emailService, never()).sendActivationEmail(any(), any(), any());
    }

    @Test
    void updateUser_toEmailOfAnotherUser_returns409AndUserUnchanged() throws Exception {
        saveUser("ana@empresa.com", UserRole.EMPLOYEE);
        User other = saveUser("luis@empresa.com", UserRole.EMPLOYEE);

        mockMvc.perform(put("/api/users/{id}", other.getId())
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new UpdateUserRequest("Luis Pérez", "ana@empresa.com", Set.of(UserRole.EMPLOYEE)))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value(USER_MSG));

        assertEquals("luis@empresa.com", userRepository.findById(other.getId()).orElseThrow().getEmail());
    }

    @Test
    void updateUser_keepingOwnEmail_returns200() throws Exception {
        User other = saveUser("luis@empresa.com", UserRole.EMPLOYEE);

        mockMvc.perform(put("/api/users/{id}", other.getId())
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new UpdateUserRequest("Luis Nuevo", "luis@empresa.com", Set.of(UserRole.EMPLOYEE)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Luis Nuevo"));
    }

    @Test
    void updateUser_whenUserDoesNotExist_returns404() throws Exception {
        saveUser("ana@empresa.com", UserRole.EMPLOYEE);

        mockMvc.perform(put("/api/users/{id}", 999999L)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        new UpdateUserRequest("Nadie", "ana@empresa.com", Set.of(UserRole.EMPLOYEE)))))
                .andExpect(status().isNotFound());
    }

    private Label saveLabel(String name, String color) {
        Label label = new Label();
        label.setName(name);
        label.setColor(color);
        return labelRepository.save(label);
    }

    private User saveUser(String email, UserRole role) {
        User user = new User();
        user.setName("Test User");
        user.setEmail(email);
        user.setPasswordHash("hashed_temp");
        user.setIsActive(true);
        user.getRoles().add(role);
        return userRepository.save(user);
    }
}
