package com.femcoders.tico.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import com.femcoders.tico.dto.request.LabelRequest;
import com.femcoders.tico.dto.response.LabelResponse;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.exception.BadRequestException;
import com.femcoders.tico.service.LabelServiceImpl;

import jakarta.persistence.EntityManager;

@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
@Import({ LabelServiceImpl.class, LabelListQueryCountTest.Config.class })
class LabelListQueryCountTest {

    private static final String TICKETS_ROLE = "com.femcoders.tico.entity.Label.tickets";

    @TestConfiguration
    @ComponentScan(basePackages = "com.femcoders.tico.mapper")
    @ComponentScan(basePackages = "com.femcoders.tico.utils", useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*LabelMappingUtils"))
    static class Config {
    }

    @Autowired private LabelServiceImpl labelService;
    @Autowired private LabelRepository labelRepository;
    @Autowired private TicketRepository ticketRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private EntityManager entityManager;

    private User creator;

    @BeforeEach
    void setUp() {
        creator = new User();
        creator.setName("c");
        creator.setEmail("c@test.com");
        creator.setPasswordHash("hash");
        userRepository.save(creator);
    }

    private Label newLabel(String name) {
        Label l = new Label();
        l.setName(name);
        l.setColor("#000000");
        return labelRepository.save(l);
    }

    private void newTicket(Label label, TicketStatus status) {
        Ticket t = new Ticket();
        t.setTitle("t");
        t.setDescription("d");
        t.setStatus(status);
        t.setCreatedBy(creator);
        t.getLabels().add(label);
        ticketRepository.save(t);
    }

    private Statistics resetStats() {
        entityManager.flush();
        entityManager.clear();
        Statistics s = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        s.clear();
        return s;
    }

    @Test
    void should_run_same_number_of_queries_and_show_correct_counts_in_active_labels() {
        Label first = newLabel("first");
        newTicket(first, TicketStatus.OPEN);
        newTicket(first, TicketStatus.CLOSED);
        newTicket(first, TicketStatus.CLOSED);

        Statistics s = resetStats();
        List<LabelResponse> one = labelService.getActiveLabels();
        long oneCount = s.getPrepareStatementCount();

        for (int i = 0; i < 9; i++) {
            newTicket(newLabel("extra" + i), TicketStatus.IN_PROGRESS);
        }
        s = resetStats();
        List<LabelResponse> ten = labelService.getActiveLabels();
        long tenCount = s.getPrepareStatementCount();

        assertEquals(1, one.size());
        assertEquals(10, ten.size());
        assertEquals(oneCount, tenCount);
        assertEquals(0, s.getCollectionStatistics(TICKETS_ROLE).getFetchCount());
        LabelResponse firstResp = ten.stream().filter(r -> r.name().equals("first")).findFirst().orElseThrow();
        assertEquals(1L, firstResp.activeTickets());
        assertEquals(2L, firstResp.closedTickets());
        LabelResponse extra = ten.stream().filter(r -> r.name().equals("extra0")).findFirst().orElseThrow();
        assertEquals(1L, extra.activeTickets());
        assertEquals(0L, extra.closedTickets());
    }

    @Test
    void should_show_zero_and_zero_for_label_without_tickets() {
        newLabel("empty");
        resetStats();

        List<LabelResponse> result = labelService.getActiveLabels();

        assertEquals(0L, result.get(0).activeTickets());
        assertEquals(0L, result.get(0).closedTickets());
    }

    @Test
    void should_show_correct_counts_without_loading_tickets_when_activating_and_updating_a_label() {
        Label label = newLabel("single");
        label.setIsActive(false);
        newTicket(label, TicketStatus.OPEN);
        newTicket(label, TicketStatus.CLOSED);
        newTicket(label, TicketStatus.CLOSED);
        Statistics s = resetStats();

        LabelResponse activated = labelService.activateLabel(label.getId());
        LabelResponse updated = labelService.updateLabel(label.getId(), new LabelRequest("renamed", "#ffffff"));

        assertTrue(activated.active());
        assertEquals(1L, activated.activeTickets());
        assertEquals(2L, activated.closedTickets());
        assertEquals(1L, updated.activeTickets());
        assertEquals(2L, updated.closedTickets());
        assertEquals(0, s.getCollectionStatistics(TICKETS_ROLE).getFetchCount());
    }

    @Test
    void should_reject_deactivation_with_open_ticket_without_loading_tickets() {
        Label label = newLabel("busy");
        newTicket(label, TicketStatus.OPEN);
        newTicket(label, TicketStatus.CLOSED);
        Statistics s = resetStats();

        assertThrows(BadRequestException.class, () -> labelService.deactivateLabel(label.getId()));

        entityManager.flush();
        entityManager.clear();
        assertTrue(labelRepository.findById(label.getId()).orElseThrow().getIsActive());
        assertEquals(0, s.getCollectionStatistics(TICKETS_ROLE).getFetchCount());
    }

    @Test
    void should_deactivate_label_with_only_closed_tickets_or_none_without_loading_tickets() {
        Label closedOnly = newLabel("closedOnly");
        newTicket(closedOnly, TicketStatus.CLOSED);
        Label none = newLabel("none");
        Statistics s = resetStats();

        labelService.deactivateLabel(closedOnly.getId());
        labelService.deactivateLabel(none.getId());

        entityManager.flush();
        entityManager.clear();
        assertFalse(labelRepository.findById(closedOnly.getId()).orElseThrow().getIsActive());
        assertFalse(labelRepository.findById(none.getId()).orElseThrow().getIsActive());
        assertEquals(0, s.getCollectionStatistics(TICKETS_ROLE).getFetchCount());
    }
}
