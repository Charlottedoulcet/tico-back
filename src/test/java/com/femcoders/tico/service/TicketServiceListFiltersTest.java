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
import org.springframework.data.domain.Sort;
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
        return new TicketFilterRequest(status == null ? null : List.of(status), null, null, assigneeId, search,
                null);
    }

    private static TicketFilterRequest noFilter() {
        return new TicketFilterRequest(null, null, null, null, null, null);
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

    private Ticket ticket(String title, TicketStatus status, TicketPriority priority, User createdBy, User assignee) {
        Ticket t = ticket(title, status, createdBy, assignee);
        t.setPriority(priority);
        return ticketRepository.save(t);
    }

    private static List<String> orderedTitles(Page<TicketResponse> page) {
        return page.getContent().stream().map(TicketResponse::title).toList();
    }

    private Page<TicketResponse> sortedAll(String property, Sort.Direction direction, int page, int size) {
        entityManager.flush();
        entityManager.clear();
        return ticketService.getAllTickets(noFilter(), PageRequest.of(page, size, Sort.by(direction, property)));
    }

    @Test
    void should_return_only_listed_statuses_when_listing_with_several_statuses_on_every_list() {
        ticket("mine open", TicketStatus.OPEN, employee, adminA);
        ticket("mine progress", TicketStatus.IN_PROGRESS, employee, adminA);
        ticket("mine closed", TicketStatus.CLOSED, employee, adminA);
        ticket("theirs open", TicketStatus.OPEN, otherEmployee, adminA);
        ticket("other admin open", TicketStatus.OPEN, employee, adminB);
        entityManager.flush();
        entityManager.clear();
        TicketFilterRequest openOrClosed = new TicketFilterRequest(List.of(TicketStatus.OPEN, TicketStatus.CLOSED),
                null, null, null, null, null);

        when(authService.getAuthenticatedUser()).thenReturn(employee);
        assertEquals(List.of("mine closed", "mine open", "other admin open"),
                titles(ticketService.getTicketsByUser(openOrClosed, PAGE)));
        when(authService.getAuthenticatedUser()).thenReturn(adminA);
        assertEquals(List.of("mine closed", "mine open", "theirs open"),
                titles(ticketService.getTicketsByAdmin(openOrClosed, PAGE)));
        assertEquals(4, ticketService.getAllTickets(openOrClosed, PAGE).getTotalElements());
    }

    @Test
    void should_return_only_tickets_without_assignee_when_unassigned_is_true_on_every_list() {
        ticket("mine nobody open", TicketStatus.OPEN, employee, null);
        ticket("mine nobody closed", TicketStatus.CLOSED, employee, null);
        ticket("mine assigned", TicketStatus.OPEN, employee, adminA);
        ticket("theirs nobody", TicketStatus.OPEN, otherEmployee, null);
        entityManager.flush();
        entityManager.clear();
        TicketFilterRequest unassigned = new TicketFilterRequest(null, null, null, null, null, true);
        TicketFilterRequest unassignedOpen = new TicketFilterRequest(List.of(TicketStatus.OPEN), null, null, null,
                null, true);

        Page<TicketResponse> all = ticketService.getAllTickets(unassigned, PAGE);
        assertEquals(List.of("mine nobody closed", "mine nobody open", "theirs nobody"), titles(all));
        assertEquals(3, all.getTotalElements());

        when(authService.getAuthenticatedUser()).thenReturn(employee);
        assertEquals(List.of("mine nobody closed", "mine nobody open"),
                titles(ticketService.getTicketsByUser(unassigned, PAGE)));
        assertEquals(List.of("mine nobody open"), titles(ticketService.getTicketsByUser(unassignedOpen, PAGE)));

        when(authService.getAuthenticatedUser()).thenReturn(adminA);
        Page<TicketResponse> assigned = ticketService.getTicketsByAdmin(unassigned, PAGE);
        assertTrue(assigned.getContent().isEmpty());
        assertEquals(0, assigned.getTotalElements());
    }

    @Test
    void should_not_filter_by_assignee_when_unassigned_is_false() {
        ticket("nobody", TicketStatus.OPEN, employee, null);
        ticket("for A", TicketStatus.OPEN, employee, adminA);
        entityManager.flush();
        entityManager.clear();

        Page<TicketResponse> page = ticketService.getAllTickets(
                new TicketFilterRequest(null, null, null, null, null, false), PAGE);

        assertEquals(List.of("for A", "nobody"), titles(page));
    }

    @Test
    void should_sort_by_business_priority_order_when_sorting_by_priority() {
        ticket("critical", TicketStatus.OPEN, TicketPriority.CRITICAL, employee, adminA);
        ticket("low", TicketStatus.OPEN, TicketPriority.LOW, employee, adminA);
        ticket("high", TicketStatus.OPEN, TicketPriority.HIGH, employee, adminA);
        ticket("medium", TicketStatus.OPEN, TicketPriority.MEDIUM, employee, adminA);

        assertEquals(List.of("low", "medium", "high", "critical"),
                orderedTitles(sortedAll("priority", Sort.Direction.ASC, 0, 10)));
        assertEquals(List.of("critical", "high", "medium", "low"),
                orderedTitles(sortedAll("priority", Sort.Direction.DESC, 0, 10)));
    }

    @Test
    void should_sort_by_business_status_order_when_sorting_by_status() {
        ticket("closed", TicketStatus.CLOSED, employee, adminA);
        ticket("open", TicketStatus.OPEN, employee, adminA);
        ticket("progress", TicketStatus.IN_PROGRESS, employee, adminA);

        assertEquals(List.of("open", "progress", "closed"),
                orderedTitles(sortedAll("status", Sort.Direction.ASC, 0, 10)));
        assertEquals(List.of("closed", "progress", "open"),
                orderedTitles(sortedAll("status", Sort.Direction.DESC, 0, 10)));
    }

    @Test
    void should_sort_by_business_order_on_my_and_assigned_lists() {
        ticket("mine high", TicketStatus.OPEN, TicketPriority.HIGH, employee, adminA);
        ticket("mine low", TicketStatus.OPEN, TicketPriority.LOW, employee, adminA);
        ticket("mine critical", TicketStatus.OPEN, TicketPriority.CRITICAL, employee, adminA);
        ticket("theirs", TicketStatus.OPEN, TicketPriority.MEDIUM, otherEmployee, adminB);
        entityManager.flush();
        entityManager.clear();
        PageRequest asc = PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "priority"));

        when(authService.getAuthenticatedUser()).thenReturn(employee);
        assertEquals(List.of("mine low", "mine high", "mine critical"),
                orderedTitles(ticketService.getTicketsByUser(noFilter(), asc)));
        when(authService.getAuthenticatedUser()).thenReturn(adminA);
        assertEquals(List.of("mine low", "mine high", "mine critical"),
                orderedTitles(ticketService.getTicketsByAdmin(noFilter(), asc)));
    }

    @Test
    void should_not_repeat_or_miss_tickets_across_pages_when_sorting_by_priority_with_ties() {
        for (int i = 0; i < 5; i++) {
            ticket("high " + i, TicketStatus.OPEN, TicketPriority.HIGH, employee, adminA);
        }
        ticket("low", TicketStatus.OPEN, TicketPriority.LOW, employee, adminA);
        ticket("critical", TicketStatus.OPEN, TicketPriority.CRITICAL, employee, adminA);

        List<String> seen = new java.util.ArrayList<>();
        for (int p = 0; p < 4; p++) {
            Page<TicketResponse> page = sortedAll("priority", Sort.Direction.ASC, p, 2);
            assertEquals(7, page.getTotalElements());
            seen.addAll(orderedTitles(page));
        }

        assertEquals(7, seen.size());
        assertEquals(7, new java.util.HashSet<>(seen).size());
        assertEquals("low", seen.get(0));
        assertEquals("critical", seen.get(6));
    }

    @Test
    void should_keep_sorting_by_other_fields_as_before_when_sorting_by_title() {
        ticket("b", TicketStatus.OPEN, employee, adminA);
        ticket("c", TicketStatus.OPEN, employee, adminA);
        ticket("a", TicketStatus.OPEN, employee, adminA);

        assertEquals(List.of("c", "b", "a"), orderedTitles(sortedAll("title", Sort.Direction.DESC, 0, 10)));
    }

    @Test
    void should_keep_unassigned_tickets_and_report_the_sort_when_sorting_by_priority_and_assignee_name() {
        ticket("assigned low", TicketStatus.OPEN, TicketPriority.LOW, employee, adminA);
        ticket("unassigned low", TicketStatus.OPEN, TicketPriority.LOW, employee, null);
        ticket("assigned high", TicketStatus.OPEN, TicketPriority.HIGH, employee, adminB);
        ticket("unassigned high", TicketStatus.OPEN, TicketPriority.HIGH, employee, null);
        entityManager.flush();
        entityManager.clear();
        Sort sort = Sort.by(Sort.Order.asc("priority"), Sort.Order.asc("assignedTo.name"));

        List<String> seen = new java.util.ArrayList<>();
        for (int p = 0; p < 2; p++) {
            Page<TicketResponse> page = ticketService.getAllTickets(noFilter(), PageRequest.of(p, 2, sort));
            assertEquals(4, page.getTotalElements());
            assertNotNull(page.getSort().getOrderFor("priority"));
            seen.addAll(orderedTitles(page));
        }

        assertEquals(4, new java.util.HashSet<>(seen).size());
        assertEquals(List.of("assigned low", "assigned high"),
                seen.stream().filter(t -> t.startsWith("assigned")).toList());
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

    @Test
    void should_find_ticket_by_id_only_inside_the_scope_of_my_tickets_and_assigned() {
        Ticket mine = ticket("mine", TicketStatus.OPEN, employee, adminA);
        Ticket theirs = ticket("theirs", TicketStatus.OPEN, otherEmployee, adminB);
        entityManager.flush();
        entityManager.clear();

        when(authService.getAuthenticatedUser()).thenReturn(employee);
        assertEquals(List.of("mine"),
                titles(ticketService.getTicketsByUser(filter(null, null, String.valueOf(mine.getId())), PAGE)));
        assertEquals(0, ticketService.getTicketsByUser(filter(null, null, "TIC-" + theirs.getId()), PAGE)
                .getTotalElements());

        when(authService.getAuthenticatedUser()).thenReturn(adminA);
        assertEquals(List.of("mine"),
                titles(ticketService.getTicketsByAdmin(filter(null, null, "TIC-" + mine.getId()), PAGE)));
        assertEquals(0, ticketService.getTicketsByAdmin(filter(null, null, String.valueOf(theirs.getId())), PAGE)
                .getTotalElements());
    }

    @Test
    void should_return_empty_page_when_searching_a_number_larger_than_long_on_every_list() {
        ticket("mine", TicketStatus.OPEN, employee, adminA);
        entityManager.flush();
        entityManager.clear();
        String huge = "99999999999999999999";

        when(authService.getAuthenticatedUser()).thenReturn(adminA);
        assertEquals(0, ticketService.getAllTickets(filter(null, null, huge), PAGE).getTotalElements());
        assertEquals(0, ticketService.getTicketsByAdmin(filter(null, null, huge), PAGE).getTotalElements());
        when(authService.getAuthenticatedUser()).thenReturn(employee);
        assertEquals(0, ticketService.getTicketsByUser(filter(null, null, huge), PAGE).getTotalElements());
    }
}
