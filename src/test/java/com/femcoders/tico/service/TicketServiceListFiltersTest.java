package com.femcoders.tico.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

import java.util.List;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.ApplicationEventPublisher;

import com.femcoders.tico.dto.request.TicketFilterRequest;
import com.femcoders.tico.dto.response.TicketResponse;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.mapper.TicketMapperImpl;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;

import jakarta.persistence.EntityManager;

/**
 * The service runs against a real repository so that the base condition of each list
 * ("mine", "assigned") is checked on real rows, not on a mocked query.
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
@Import({ TicketServiceImpl.class, TicketMapperImpl.class })
class TicketServiceListFiltersTest {

    @MockitoBean
    private AuthService authService;
    @MockitoBean
    private NotificationService notificationService;
    @MockitoBean
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private TicketService ticketService;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private LabelRepository labelRepository;
    @Autowired
    private EntityManager entityManager;

    private User employee;
    private User otherEmployee;
    private User adminA;
    private User adminB;
    private Label label;

    private static final PageRequest PAGE = PageRequest.of(0, 20);

    @BeforeEach
    void setUp() {
        employee = saveUser("Employee", "e@test.com");
        otherEmployee = saveUser("Other employee", "o@test.com");
        adminA = saveUser("Admin A", "a@test.com");
        adminB = saveUser("Admin B", "b@test.com");
        label = new Label();
        label.setName("Bug");
        label.setColor("#FF0000");
        labelRepository.save(label);
    }

    private User saveUser(String name, String email) {
        User u = new User();
        u.setName(name);
        u.setEmail(email);
        u.setPasswordHash("hash");
        return userRepository.save(u);
    }

    private Ticket ticket(String title, TicketStatus status, User createdBy, User assignee) {
        Ticket t = new Ticket();
        t.setTitle(title);
        t.setDescription("Description");
        t.setStatus(status);
        t.setCreatedBy(createdBy);
        t.setAssignedTo(assignee);
        t.getLabels().add(label);
        return ticketRepository.save(t);
    }

    private static TicketFilterRequest filter(TicketStatus status, Long assigneeId, String search) {
        return new TicketFilterRequest(status, null, null, assigneeId, search);
    }

    private static TicketFilterRequest noFilter() {
        return new TicketFilterRequest(null, null, null, null, null);
    }

    private static List<String> titles(Page<TicketResponse> page) {
        return page.getContent().stream().map(TicketResponse::title).sorted().toList();
    }

    @Test
    void should_return_only_own_tickets_when_listing_my_tickets_with_or_without_filters() {
        ticket("mine open", TicketStatus.OPEN, employee, adminA);
        ticket("mine closed", TicketStatus.CLOSED, employee, adminB);
        ticket("theirs open", TicketStatus.OPEN, otherEmployee, adminA);
        entityManager.flush();
        entityManager.clear();
        when(authService.getAuthenticatedUser()).thenReturn(employee);

        assertEquals(List.of("mine closed", "mine open"),
                titles(ticketService.getTicketsByUser(noFilter(), PAGE)));
        assertEquals(List.of("mine open"),
                titles(ticketService.getTicketsByUser(filter(TicketStatus.OPEN, null, null), PAGE)));
        assertEquals(List.of("mine open"),
                titles(ticketService.getTicketsByUser(filter(null, adminA.getId(), null), PAGE)));
        Page<TicketResponse> search = ticketService.getTicketsByUser(filter(null, null, "theirs"), PAGE);
        assertEquals(0, search.getTotalElements());
    }

    @Test
    void should_return_empty_page_when_my_tickets_are_filtered_by_assignee_of_nobody_of_mine() {
        ticket("mine", TicketStatus.OPEN, employee, adminA);
        ticket("theirs", TicketStatus.OPEN, otherEmployee, adminB);
        entityManager.flush();
        entityManager.clear();
        when(authService.getAuthenticatedUser()).thenReturn(employee);

        Page<TicketResponse> page = ticketService.getTicketsByUser(filter(null, adminB.getId(), null), PAGE);

        assertTrue(page.getContent().isEmpty());
        assertEquals(0, page.getTotalElements());
    }

    @Test
    void should_return_only_tickets_assigned_to_caller_when_listing_assigned_tickets() {
        ticket("for A open", TicketStatus.OPEN, employee, adminA);
        ticket("for A closed", TicketStatus.CLOSED, otherEmployee, adminA);
        ticket("for B", TicketStatus.OPEN, employee, adminB);
        entityManager.flush();
        entityManager.clear();
        when(authService.getAuthenticatedUser()).thenReturn(adminA);

        assertEquals(List.of("for A closed", "for A open"),
                titles(ticketService.getTicketsByAdmin(noFilter(), PAGE)));
        assertEquals(List.of("for A open"),
                titles(ticketService.getTicketsByAdmin(filter(TicketStatus.OPEN, null, null), PAGE)));
        assertEquals(List.of("for A open"),
                titles(ticketService.getTicketsByAdmin(filter(null, adminA.getId(), "open"), PAGE)));
    }

    @Test
    void should_return_empty_page_when_assigned_tickets_are_filtered_by_another_admin() {
        ticket("for A", TicketStatus.OPEN, employee, adminA);
        ticket("for B", TicketStatus.OPEN, employee, adminB);
        entityManager.flush();
        entityManager.clear();
        when(authService.getAuthenticatedUser()).thenReturn(adminA);

        Page<TicketResponse> page = ticketService.getTicketsByAdmin(filter(null, adminB.getId(), null), PAGE);

        assertTrue(page.getContent().isEmpty());
        assertEquals(0, page.getTotalElements());
    }

    @Test
    void should_return_all_matching_tickets_when_listing_all_with_filters() {
        ticket("a open", TicketStatus.OPEN, employee, adminA);
        ticket("b open", TicketStatus.OPEN, otherEmployee, adminB);
        ticket("c closed", TicketStatus.CLOSED, otherEmployee, adminB);
        entityManager.flush();
        entityManager.clear();

        Page<TicketResponse> page = ticketService.getAllTickets(filter(TicketStatus.OPEN, null, null), PAGE);

        assertEquals(List.of("a open", "b open"), titles(page));
        assertEquals(2, page.getTotalElements());
    }

    @Test
    void should_not_run_one_query_per_ticket_when_listing_a_page() {
        for (int i = 0; i < 8; i++) {
            ticket("t" + i, TicketStatus.OPEN, i % 2 == 0 ? employee : otherEmployee,
                    i % 2 == 0 ? adminA : adminB);
        }
        entityManager.flush();
        entityManager.clear();
        Statistics stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        Page<TicketResponse> page = ticketService.getAllTickets(noFilter(), PageRequest.of(0, 8));

        assertEquals(8, page.getContent().size());
        assertTrue(stats.getPrepareStatementCount() <= 4,
                "too many statements: " + stats.getPrepareStatementCount());
    }
}
