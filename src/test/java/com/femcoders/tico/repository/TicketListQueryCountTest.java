package com.femcoders.tico.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

import com.femcoders.tico.dto.response.TicketResponse;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.mapper.TicketMapperImpl;

import jakarta.persistence.EntityManager;

@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
@Import(TicketMapperImpl.class)
class TicketListQueryCountTest {

    @Autowired private TicketRepository ticketRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private LabelRepository labelRepository;
    @Autowired private TicketMapperImpl ticketMapper;
    @Autowired private EntityManager entityManager;

    private User creator;
    private User assignee;

    @BeforeEach
    void setUp() {
        creator = newUser("creator@test.com");
        assignee = newUser("assignee@test.com");
        for (int i = 0; i < 20; i++) {
            Ticket t = new Ticket();
            t.setTitle(String.format("Ticket %02d", i));
            t.setDescription("d");
            t.setCreatedBy(creator);
            t.setAssignedTo(assignee);
            // Distinct labels per ticket so batching cannot hide per-row queries.
            t.getLabels().add(newLabel("L" + i + "a"));
            t.getLabels().add(newLabel("L" + i + "b"));
            ticketRepository.save(t);
        }
        entityManager.flush();
        entityManager.clear();
    }

    private User newUser(String email) {
        User u = new User();
        u.setName(email);
        u.setEmail(email);
        u.setPasswordHash("hash");
        return userRepository.save(u);
    }

    private Label newLabel(String name) {
        Label l = new Label();
        l.setName(name);
        l.setColor("#000000");
        return labelRepository.save(l);
    }

    private Statistics stats() {
        return entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
    }

    /** Runs the paged call plus the mapping the service does, and returns the SQL statement count. */
    private long statementsFor(int size, Function<PageRequest, Page<Ticket>> call, List<TicketResponse> out) {
        entityManager.clear();
        stats().clear();
        Page<Ticket> page = call.apply(PageRequest.of(0, size, Sort.by("title")));
        page.map(ticketMapper::toResponseDTO).forEach(out::add);
        return stats().getPrepareStatementCount();
    }

    private void assertQueryCountIndependentOfPageSize(Function<PageRequest, Page<Ticket>> call) {
        List<TicketResponse> small = new ArrayList<>();
        List<TicketResponse> big = new ArrayList<>();
        long smallCount = statementsFor(5, call, small);
        long bigCount = statementsFor(20, call, big);

        assertEquals(5, small.size());
        assertEquals(20, big.size());
        assertEquals(smallCount, bigCount);
    }

    @Test
    void should_run_same_number_of_queries_for_any_page_size_in_find_all() {
        assertQueryCountIndependentOfPageSize(p -> ticketRepository.findAll(p));
    }

    @Test
    void should_run_same_number_of_queries_for_any_page_size_by_creator() {
        assertQueryCountIndependentOfPageSize(p -> ticketRepository.findByCreatedById(creator.getId(), p));
    }

    @Test
    void should_run_same_number_of_queries_for_any_page_size_by_assignee() {
        assertQueryCountIndependentOfPageSize(p -> ticketRepository.findByAssignedToId(assignee.getId(), p));
    }

    @Test
    void should_keep_total_order_and_all_labels_in_paged_list() {
        List<TicketResponse> out = new ArrayList<>();
        entityManager.clear();
        Page<Ticket> page = ticketRepository.findAll(PageRequest.of(1, 5, Sort.by("title")));
        page.map(ticketMapper::toResponseDTO).forEach(out::add);

        assertEquals(20, page.getTotalElements());
        assertEquals(4, page.getTotalPages());
        assertEquals(5, out.size());
        assertEquals("Ticket 05", out.get(0).title());
        assertEquals("Ticket 09", out.get(4).title());
        out.forEach(r -> assertEquals(2, r.labels().size()));
        assertTrue(out.get(0).createdByName().contains("creator"));
        assertEquals(assignee.getId(), out.get(0).assignedToId());
    }
}
