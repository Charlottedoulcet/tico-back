package com.femcoders.tico.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.femcoders.tico.dto.request.TicketFilterRequest;
import com.femcoders.tico.dto.response.TicketResponse;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.mapper.TicketMapperImpl;
import com.femcoders.tico.service.AuthService;
import com.femcoders.tico.service.NotificationService;
import com.femcoders.tico.service.TicketServiceImpl;

import jakarta.persistence.EntityManager;

/**
 * Query counts of the paged ticket lists, through the service. Every ticket has its own creator or assignee
 * (where the method allows it) and two labels of its own, so a query per row would show up in the count.
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
@Import({ TicketServiceImpl.class, TicketMapperImpl.class })
class TicketListQueryCountTest {

    private static final int MAX_PAGE = 100;
    private static final TicketFilterRequest NO_FILTER = new TicketFilterRequest(null, null, null, null, null, null);

    @MockitoBean private AuthService authService;
    @MockitoBean private NotificationService notificationService;

    @Autowired private TicketServiceImpl ticketService;
    @Autowired private TicketRepository ticketRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private LabelRepository labelRepository;
    @Autowired private EntityManager entityManager;

    private User owner;
    private User admin;

    @BeforeEach
    void setUp() {
        owner = newUser("owner@test.com");
        admin = newUser("admin@test.com");
        for (int i = 0; i < MAX_PAGE; i++) {
            // getAllTickets: everything differs. getTicketsByUser: same creator, own assignee.
            // getTicketsByAdmin: same assignee, own creator.
            newTicket("A-%03d".formatted(i), newUser("ac" + i + "@test.com"), newUser("aa" + i + "@test.com"));
            newTicket("U-%03d".formatted(i), owner, newUser("ua" + i + "@test.com"));
            newTicket("M-%03d".formatted(i), newUser("mc" + i + "@test.com"), admin);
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

    private void newTicket(String title, User createdBy, User assignedTo) {
        Ticket t = new Ticket();
        t.setTitle(title);
        t.setDescription("d");
        t.setCreatedBy(createdBy);
        t.setAssignedTo(assignedTo);
        t.getLabels().add(newLabel(title + "-a"));
        t.getLabels().add(newLabel(title + "-b"));
        ticketRepository.save(t);
    }

    private Label newLabel(String name) {
        Label l = new Label();
        l.setName(name);
        l.setColor("#000000");
        return labelRepository.save(l);
    }

    private long statementsFor(int size, Function<PageRequest, Page<TicketResponse>> call, int expectedItems) {
        entityManager.clear();
        Statistics stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        Page<TicketResponse> page = call.apply(PageRequest.of(0, size, Sort.by("title")));
        long count = stats.getPrepareStatementCount();
        assertEquals(expectedItems, page.getContent().size());
        page.getContent().forEach(r -> assertEquals(2, r.labels().size()));
        return count;
    }

    private void assertQueryCountIndependentOfPageSize(Function<PageRequest, Page<TicketResponse>> call) {
        long small = statementsFor(5, call, 5);
        long mid = statementsFor(20, call, 20);
        long big = statementsFor(MAX_PAGE, call, MAX_PAGE);

        assertEquals(small, mid);
        assertEquals(small, big);
    }

    @Test
    void should_run_same_number_of_queries_for_any_page_size_in_get_all_tickets() {
        assertQueryCountIndependentOfPageSize(p -> ticketService.getAllTickets(NO_FILTER, p));
    }

    @Test
    void should_run_same_number_of_queries_for_any_page_size_in_get_tickets_by_user() {
        when(authService.getAuthenticatedUser()).thenReturn(owner);
        assertQueryCountIndependentOfPageSize(p -> ticketService.getTicketsByUser(NO_FILTER, p));
    }

    @Test
    void should_run_same_number_of_queries_for_any_page_size_in_get_tickets_by_admin() {
        when(authService.getAuthenticatedUser()).thenReturn(admin);
        assertQueryCountIndependentOfPageSize(p -> ticketService.getTicketsByAdmin(NO_FILTER, p));
    }

    @Test
    void should_keep_total_order_and_all_labels_in_paged_list() {
        Page<TicketResponse> page = ticketService.getAllTickets(NO_FILTER, PageRequest.of(1, 5, Sort.by("title")));

        assertEquals(3 * MAX_PAGE, page.getTotalElements());
        assertEquals(5, page.getContent().size());
        assertEquals("A-005", page.getContent().get(0).title());
        assertEquals("A-009", page.getContent().get(4).title());
        page.getContent().forEach(r -> assertEquals(2, r.labels().size()));
    }
}
