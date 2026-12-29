package com.femcoders.tico.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.TicketSpecification;
import com.femcoders.tico.repository.UserRepository;

/** Sort queries that H2 accepts but PostgreSQL may not. Docker required. */
@Tag("docker")
@Testcontainers
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PostgresTicketSortIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void postgres(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
    }

    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private LabelRepository labelRepository;

    @Test
    void should_sort_by_priority_and_then_by_a_boolean_of_the_labels() {
        User creator = new User();
        creator.setName("Creator");
        creator.setEmail("creator@test.com");
        creator.setPasswordHash("hash");
        userRepository.save(creator);
        ticket(creator, "active", label("Active", true));
        ticket(creator, "inactive", label("Old", false));

        assertEquals(List.of("inactive", "active"), titles(creator, Sort.Direction.ASC));
        assertEquals(List.of("active", "inactive"), titles(creator, Sort.Direction.DESC));
    }

    private List<String> titles(User creator, Sort.Direction direction) {
        Sort sort = Sort.by("priority").and(Sort.by(direction, "labels.isActive"));
        return ticketRepository
                .findAll(TicketSpecification.createdBy(creator.getId()).and(TicketSpecification.orderedBy(sort)),
                        PageRequest.of(0, 10))
                .map(Ticket::getTitle)
                .getContent();
    }

    private Label label(String name, boolean active) {
        Label label = new Label();
        label.setName(name);
        label.setColor("#FF0000");
        label.setIsActive(active);
        return labelRepository.save(label);
    }

    private void ticket(User creator, String title, Label label) {
        Ticket ticket = new Ticket();
        ticket.setTitle(title);
        ticket.setDescription("Description for " + title);
        ticket.setCreatedBy(creator);
        ticket.getLabels().add(label);
        ticketRepository.save(ticket);
    }
}
