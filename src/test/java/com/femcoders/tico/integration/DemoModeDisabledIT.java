package com.femcoders.tico.integration;

import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class DemoModeDisabledIT {

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private LabelRepository labelRepository;
    @Autowired
    private TicketRepository ticketRepository;

    @Test
    void should_not_create_demo_data_when_demo_mode_is_not_enabled() {
        assertTrue(userRepository.findAll().stream().noneMatch(u -> u.getEmail().endsWith("@example.com")));
        assertEquals(0, labelRepository.count());
        assertEquals(0, ticketRepository.count());
    }

    @Test
    void should_default_demo_mode_to_false_in_the_application_and_true_in_compose() throws Exception {
        String props = Files.readString(Path.of("src/main/resources/application.properties"));
        String compose = Files.readString(Path.of("compose.yaml"));

        assertTrue(props.contains("app.demo.enabled=${DEMO_MODE:false}"));
        assertTrue(compose.contains("DEMO_MODE: ${DEMO_MODE:-true}"));
    }
}
