package com.femcoders.tico.integration;

import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketMessageRepository;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Seeding on a database that already holds some data. The tests empty the shared in-memory
 * database before and after each run, and use their own context (distinct property).
 */
@SpringBootTest(properties = {
        "app.demo.enabled=true",
        "app.demo.test-case=partial-state"
})
@ActiveProfiles("test")
class DemoDataPartialStateIT {

    @Autowired
    private ApplicationContext context;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private LabelRepository labelRepository;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private TicketMessageRepository ticketMessageRepository;

    @BeforeEach
    @AfterEach
    void emptyDatabase() {
        ticketMessageRepository.deleteAll();
        ticketRepository.deleteAll();
        labelRepository.deleteAll();
        userRepository.deleteAll();
    }

    private void runInitializer() throws Exception {
        context.getBean("demoDataInitializer", ApplicationRunner.class).run(new DefaultApplicationArguments());
    }

    private User saveUser(String name, String email, String hash, UserRole role) {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPasswordHash(hash);
        user.getRoles().add(role);
        user.setIsActive(true);
        return userRepository.save(user);
    }

    @Test
    void should_add_demo_data_once_and_leave_the_existing_admin_unchanged() throws Exception {
        User admin = saveUser("Env Admin", "env-admin@tico.com", "env-admin-hash", UserRole.ADMIN);

        runInitializer();

        assertEquals(8, userRepository.count());
        assertEquals(3, userRepository.countByRolesContaining(UserRole.ADMIN));
        long labels = labelRepository.count();
        long tickets = ticketRepository.count();
        long messages = ticketMessageRepository.count();
        assertTrue(labels >= 3 && tickets >= 5 && messages >= 1);

        runInitializer();

        assertEquals(8, userRepository.count());
        assertEquals(labels, labelRepository.count());
        assertEquals(tickets, ticketRepository.count());
        assertEquals(messages, ticketMessageRepository.count());
        User after = userRepository.findByEmailIgnoreCase("env-admin@tico.com").orElseThrow();
        assertEquals(admin.getId(), after.getId());
        assertEquals("Env Admin", after.getName());
        assertEquals("env-admin-hash", after.getPasswordHash());
        assertEquals(java.util.Set.of(UserRole.ADMIN), after.getRoles());
    }

    @ParameterizedTest
    @ValueSource(strings = {"demo-admin@example.com", "ana@example.com", "luis@example.com",
            "javier@example.com", "marta@example.com", "sofia@example.com", "david@example.com"})
    void should_create_nothing_when_one_demo_email_already_exists(String email) throws Exception {
        User existing = saveUser("Cuenta previa", email, "previous-hash", UserRole.EMPLOYEE);

        runInitializer();

        assertEquals(1, userRepository.count());
        assertEquals(0, labelRepository.count());
        assertEquals(0, ticketRepository.count());
        assertEquals(0, ticketMessageRepository.count());
        User after = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertEquals(existing.getId(), after.getId());
        assertEquals("Cuenta previa", after.getName());
        assertEquals("previous-hash", after.getPasswordHash());
        assertEquals(java.util.Set.of(UserRole.EMPLOYEE), after.getRoles());
    }

    @Test
    void should_reuse_an_existing_label_without_changing_it() throws Exception {
        Label existing = new Label();
        existing.setName("Hardware");
        existing.setColor("#000000");
        existing = labelRepository.save(existing);

        runInitializer();

        assertEquals(7, userRepository.count());
        assertTrue(ticketRepository.count() >= 5);
        long hardwareLabels = labelRepository.findAll().stream()
                .filter(l -> l.getName().equalsIgnoreCase("Hardware")).count();
        assertEquals(1, hardwareLabels);
        Label after = labelRepository.findById(existing.getId()).orElseThrow();
        assertEquals("#000000", after.getColor());
        assertEquals("Hardware", after.getName());
    }
}
