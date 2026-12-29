package com.femcoders.tico.integration;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.admin.email=first-admin@tico.com",
        "app.admin.name=First Admin",
        "app.admin.password=Str0ng-Admin-Pass!"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminInitializerIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void should_create_admin_at_startup_and_allow_login() throws Exception {
        User admin = userRepository.findByEmailIgnoreCase("first-admin@tico.com").orElseThrow();

        assertEquals("First Admin", admin.getName());
        assertTrue(admin.getRoles().contains(UserRole.ADMIN));
        assertTrue(admin.getIsActive());
        assertNotEquals("Str0ng-Admin-Pass!", admin.getPasswordHash());
        assertTrue(passwordEncoder.matches("Str0ng-Admin-Pass!", admin.getPasswordHash()));
        assertEquals(1, userRepository.countByRolesContaining(UserRole.ADMIN));

        mockMvc.perform(post("/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"first-admin@tico.com\",\"password\":\"Str0ng-Admin-Pass!\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Authorization", org.hamcrest.Matchers.startsWith("Bearer ")));
    }
}
