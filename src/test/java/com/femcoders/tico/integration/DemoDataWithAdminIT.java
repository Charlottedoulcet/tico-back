package com.femcoders.tico.integration;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.demo.enabled=true",
        "app.admin.email=env-admin@tico.com",
        "app.admin.name=Env Admin",
        "app.admin.password=Str0ng-Admin-Pass!"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DemoDataWithAdminIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ApplicationContext context;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TicketRepository ticketRepository;

    @Test
    void should_keep_the_env_admin_next_to_the_demo_admin_and_not_touch_it_on_restart() throws Exception {
        User envAdmin = userRepository.findByEmailIgnoreCase("env-admin@tico.com").orElseThrow();
        String hash = envAdmin.getPasswordHash();
        assertEquals(2, userRepository.countByRolesContaining(UserRole.ADMIN));
        assertEquals(3, userRepository.findAll().stream()
                .filter(u -> u.getEmail().endsWith("@example.com")).count());

        login("env-admin@tico.com", "Str0ng-Admin-Pass!");
        User demoAdmin = userRepository.findAll().stream()
                .filter(u -> u.getEmail().endsWith("@example.com") && u.getRoles().contains(UserRole.ADMIN))
                .findFirst().orElseThrow();
        login(demoAdmin.getEmail(), "demo1234");

        long users = userRepository.count();
        long tickets = ticketRepository.count();
        context.getBean("demoDataInitializer", ApplicationRunner.class).run(new DefaultApplicationArguments());

        assertEquals(users, userRepository.count());
        assertEquals(tickets, ticketRepository.count());
        assertEquals(hash, userRepository.findByEmailIgnoreCase("env-admin@tico.com").orElseThrow().getPasswordHash());
    }

    private void login(String email, String password) throws Exception {
        mockMvc.perform(post("/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk());
    }
}
