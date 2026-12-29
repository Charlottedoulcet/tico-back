package com.femcoders.tico.repository;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.context.ActiveProfiles;

import com.femcoders.tico.dto.request.TicketFilterRequest;
import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;

import jakarta.persistence.EntityManager;

@DataJpaTest
@ActiveProfiles("test")
class TicketSpecificationTest {

    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private LabelRepository labelRepository;
    @Autowired
    private EntityManager entityManager;

    private User creator;
    private User adminA;
    private User adminB;
    private Label bug;
    private Label urgent;

    @BeforeEach
    void setUp() {
        creator = saveUser("Creator", "creator@test.com");
        adminA = saveUser("Admin A", "a@test.com");
        adminB = saveUser("Admin B", "b@test.com");
        bug = saveLabel("Bug");
        urgent = saveLabel("Urgent");
    }

    private User saveUser(String name, String email) {
        User u = new User();
        u.setName(name);
        u.setEmail(email);
        u.setPasswordHash("hash");
        return userRepository.save(u);
    }

    private Label saveLabel(String name) {
        Label l = new Label();
        l.setName(name);
        l.setColor("#FF0000");
        return labelRepository.save(l);
    }

    private Ticket ticket(String title, TicketStatus status, TicketPriority priority, User assignee,
            Label... labels) {
        Ticket t = new Ticket();
        t.setTitle(title);
        t.setDescription("Description for " + title);
        t.setStatus(status);
        t.setPriority(priority);
        t.setCreatedBy(creator);
        t.setAssignedTo(assignee);
        for (Label l : labels) {
            t.getLabels().add(l);
        }
        return ticketRepository.save(t);
    }

    private Page<Ticket> find(TicketFilterRequest filter, PageRequest page) {
        entityManager.flush();
        entityManager.clear();
        return ticketRepository.findAll(TicketSpecification.withFilters(filter), page);
    }

    private static TicketFilterRequest filter(TicketStatus status, TicketPriority priority, Long labelId,
            Long assigneeId, String search) {
        return new TicketFilterRequest(status == null ? null : List.of(status), priority, labelId, assigneeId,
                search, null);
    }

    private static TicketFilterRequest statuses(TicketStatus... statuses) {
        return new TicketFilterRequest(List.of(statuses), null, null, null, null, null);
    }

    private static TicketFilterRequest unassigned(Boolean unassigned) {
        return new TicketFilterRequest(null, null, null, null, null, unassigned);
    }

    private static List<String> titles(Page<Ticket> page) {
        return page.getContent().stream().map(Ticket::getTitle).toList();
    }

    @Test
    void should_return_only_matching_status_and_count_all_pages_when_filtering_by_status() {
        for (int i = 0; i < 5; i++) {
            ticket("open " + i, TicketStatus.OPEN, TicketPriority.LOW, null);
        }
        ticket("closed", TicketStatus.CLOSED, TicketPriority.LOW, null);

        Page<Ticket> page = find(filter(TicketStatus.OPEN, null, null, null, null), PageRequest.of(0, 2));

        assertEquals(2, page.getContent().size());
        assertEquals(5, page.getTotalElements());
        assertTrue(page.getContent().stream().allMatch(t -> t.getStatus() == TicketStatus.OPEN));
    }

    @Test
    void should_filter_by_priority() {
        ticket("high", TicketStatus.OPEN, TicketPriority.HIGH, null);
        ticket("low", TicketStatus.OPEN, TicketPriority.LOW, null);

        Page<Ticket> page = find(filter(null, TicketPriority.HIGH, null, null, null), PageRequest.of(0, 10));

        assertEquals(List.of("high"), titles(page));
    }

    @Test
    void should_filter_by_label() {
        ticket("with bug", TicketStatus.OPEN, TicketPriority.LOW, null, bug);
        ticket("with urgent", TicketStatus.OPEN, TicketPriority.LOW, null, urgent);
        ticket("none", TicketStatus.OPEN, TicketPriority.LOW, null);

        Page<Ticket> page = find(filter(null, null, bug.getId(), null, null), PageRequest.of(0, 10));

        assertEquals(List.of("with bug"), titles(page));
    }

    @Test
    void should_filter_by_assignee() {
        ticket("for A", TicketStatus.OPEN, TicketPriority.LOW, adminA);
        ticket("for B", TicketStatus.OPEN, TicketPriority.LOW, adminB);
        ticket("nobody", TicketStatus.OPEN, TicketPriority.LOW, null);

        Page<Ticket> page = find(filter(null, null, null, adminA.getId(), null), PageRequest.of(0, 10));

        assertEquals(List.of("for A"), titles(page));
    }

    @Test
    void should_match_title_ignoring_case_and_not_description_when_searching() {
        ticket("Login fails", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("The LOGIN page is slow", TicketStatus.OPEN, TicketPriority.LOW, null);
        Ticket other = ticket("Printer", TicketStatus.OPEN, TicketPriority.LOW, null);
        other.setDescription("cannot login either");
        ticketRepository.save(other);

        Page<Ticket> page = find(filter(null, null, null, null, "login"),
                PageRequest.of(0, 10, Sort.by("id")));

        assertEquals(List.of("Login fails", "The LOGIN page is slow"), titles(page));
    }

    @Test
    void should_search_the_exact_text_including_spaces_when_searching() {
        ticket("login failed", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("the login failed", TicketStatus.OPEN, TicketPriority.LOW, null);

        Page<Ticket> page = find(filter(null, null, null, null, " login "), PageRequest.of(0, 10));

        assertEquals(List.of("the login failed"), titles(page));
    }

    @Test
    void should_match_percent_literally_when_searching() {
        ticket("Discount 100% wrong", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("Discount 1000 wrong", TicketStatus.OPEN, TicketPriority.LOW, null);

        Page<Ticket> page = find(filter(null, null, null, null, "100%"), PageRequest.of(0, 10));

        assertEquals(List.of("Discount 100% wrong"), titles(page));
    }

    @Test
    void should_match_underscore_literally_when_searching() {
        ticket("snake_case bug", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("snakeXcase bug", TicketStatus.OPEN, TicketPriority.LOW, null);

        Page<Ticket> page = find(filter(null, null, null, null, "snake_case"), PageRequest.of(0, 10));

        assertEquals(List.of("snake_case bug"), titles(page));
    }

    @Test
    void should_match_backslash_literally_when_searching() {
        ticket("path a\\b broken", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("path ab broken", TicketStatus.OPEN, TicketPriority.LOW, null);

        Page<Ticket> page = find(filter(null, null, null, null, "a\\b"), PageRequest.of(0, 10));

        assertEquals(List.of("path a\\b broken"), titles(page));
    }

    @Test
    void should_return_only_tickets_matching_all_filters_when_combined() {
        ticket("match", TicketStatus.OPEN, TicketPriority.HIGH, adminA, bug);
        ticket("match but wrong status", TicketStatus.CLOSED, TicketPriority.HIGH, adminA, bug);
        ticket("match but wrong priority", TicketStatus.OPEN, TicketPriority.LOW, adminA, bug);
        ticket("match but wrong assignee", TicketStatus.OPEN, TicketPriority.HIGH, adminB, bug);
        ticket("match but wrong label", TicketStatus.OPEN, TicketPriority.HIGH, adminA, urgent);
        ticket("other title", TicketStatus.OPEN, TicketPriority.HIGH, adminA, bug);

        Page<Ticket> page = find(
                filter(TicketStatus.OPEN, TicketPriority.HIGH, bug.getId(), adminA.getId(), "match"),
                PageRequest.of(0, 10));

        assertEquals(List.of("match"), titles(page));
        assertEquals(1, page.getTotalElements());
    }

    @Test
    void should_return_ticket_once_when_it_has_two_labels_and_filtering_by_one() {
        ticket("two labels", TicketStatus.OPEN, TicketPriority.LOW, null, bug, urgent);

        Page<Ticket> page = find(filter(null, null, bug.getId(), null, null), PageRequest.of(0, 10));

        assertEquals(1, page.getContent().size());
        assertEquals(1, page.getTotalElements());
    }

    @Test
    void should_return_everything_when_filters_are_missing_or_blank() {
        ticket("one", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("two", TicketStatus.CLOSED, TicketPriority.HIGH, null);

        assertEquals(2, find(filter(null, null, null, null, null), PageRequest.of(0, 10)).getTotalElements());
        assertEquals(2, find(filter(null, null, null, null, "  "), PageRequest.of(0, 10)).getTotalElements());
        assertEquals(2, find(filter(null, null, null, null, ""), PageRequest.of(0, 10)).getTotalElements());
    }

    @Test
    void should_return_empty_page_when_nothing_matches_or_label_does_not_exist() {
        ticket("one", TicketStatus.OPEN, TicketPriority.LOW, null, bug);

        Page<Ticket> noMatch = find(filter(TicketStatus.CLOSED, null, null, null, null), PageRequest.of(0, 10));
        Page<Ticket> noLabel = find(filter(null, null, 999999L, null, null), PageRequest.of(0, 10));

        assertTrue(noMatch.getContent().isEmpty());
        assertEquals(0, noMatch.getTotalElements());
        assertTrue(noLabel.getContent().isEmpty());
        assertEquals(0, noLabel.getTotalElements());
    }

    @Test
    void should_return_second_page_of_filtered_set_when_paging_and_sorting() {
        ticket("p-high", TicketStatus.OPEN, TicketPriority.HIGH, null);
        ticket("p-low", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("p-medium", TicketStatus.OPEN, TicketPriority.MEDIUM, null);
        ticket("p-low-2", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("p-high-2", TicketStatus.OPEN, TicketPriority.HIGH, null);
        ticket("closed", TicketStatus.CLOSED, TicketPriority.LOW, null);

        Page<Ticket> page = find(filter(TicketStatus.OPEN, null, null, null, null),
                PageRequest.of(1, 2, Sort.by(Sort.Direction.ASC, "title")));

        assertEquals(5, page.getTotalElements());
        assertEquals(List.of("p-low", "p-low-2"), titles(page));
    }

    @Test
    void should_return_only_listed_statuses_and_count_them_when_filtering_by_several_statuses() {
        ticket("open", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("in progress", TicketStatus.IN_PROGRESS, TicketPriority.LOW, null);
        ticket("closed", TicketStatus.CLOSED, TicketPriority.LOW, null);

        Page<Ticket> page = find(statuses(TicketStatus.OPEN, TicketStatus.IN_PROGRESS),
                PageRequest.of(0, 10, Sort.by("id")));

        assertEquals(List.of("open", "in progress"), titles(page));
        assertEquals(2, page.getTotalElements());
    }

    @Test
    void should_add_no_status_condition_when_status_list_is_empty() {
        ticket("open", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("closed", TicketStatus.CLOSED, TicketPriority.LOW, null);

        assertEquals(2, find(new TicketFilterRequest(List.of(), null, null, null, null, null),
                PageRequest.of(0, 10)).getTotalElements());
    }

    @Test
    void should_return_only_tickets_without_assignee_when_unassigned_is_true() {
        ticket("nobody", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("nobody 2", TicketStatus.CLOSED, TicketPriority.LOW, null);
        ticket("for A", TicketStatus.OPEN, TicketPriority.LOW, adminA);

        Page<Ticket> page = find(unassigned(true), PageRequest.of(0, 1, Sort.by("id")));

        assertEquals(List.of("nobody"), titles(page));
        assertEquals(2, page.getTotalElements());
    }

    @Test
    void should_add_no_condition_when_unassigned_is_false_or_missing() {
        ticket("nobody", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("for A", TicketStatus.OPEN, TicketPriority.LOW, adminA);

        assertEquals(2, find(unassigned(false), PageRequest.of(0, 10)).getTotalElements());
        assertEquals(2, find(unassigned(null), PageRequest.of(0, 10)).getTotalElements());
    }

    @Test
    void should_combine_unassigned_with_status_when_both_are_given() {
        ticket("nobody open", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("nobody closed", TicketStatus.CLOSED, TicketPriority.LOW, null);
        ticket("A open", TicketStatus.OPEN, TicketPriority.LOW, adminA);

        Page<Ticket> page = find(new TicketFilterRequest(List.of(TicketStatus.OPEN), null, null, null, null, true),
                PageRequest.of(0, 10));

        assertEquals(List.of("nobody open"), titles(page));
    }

    @Test
    void should_page_each_ticket_once_when_sorting_by_priority_and_by_a_label_collection() {
        ticket("t1", TicketStatus.OPEN, TicketPriority.MEDIUM, null, bug, urgent);
        ticket("t2", TicketStatus.OPEN, TicketPriority.MEDIUM, null, bug, urgent);
        ticket("t3", TicketStatus.OPEN, TicketPriority.MEDIUM, null, bug);
        ticket("t4", TicketStatus.OPEN, TicketPriority.MEDIUM, null, urgent);
        Sort sort = Sort.by("priority", "labels.name", "id");
        Specification<Ticket> spec = TicketSpecification.withFilters(null).and(TicketSpecification.orderedBy(sort));
        entityManager.flush();
        entityManager.clear();

        Page<Ticket> first = ticketRepository.findAll(spec, PageRequest.of(0, 2));
        Page<Ticket> second = ticketRepository.findAll(spec, PageRequest.of(1, 2));

        assertEquals(4, first.getTotalElements());
        assertEquals(List.of("t1", "t2"), titles(first));
        assertEquals(List.of("t3", "t4"), titles(second));
    }

    @Test
    void should_find_ticket_by_id_when_searching_digits_with_or_without_prefix_and_spaces() {
        Ticket target = ticket("Unrelated", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("Other", TicketStatus.OPEN, TicketPriority.LOW, null);
        String id = String.valueOf(target.getId());

        for (String search : List.of(id, "TIC-" + id, "tic-" + id, " TIC-" + id + " ")) {
            Page<Ticket> page = find(filter(null, null, null, null, search), PageRequest.of(0, 10));
            assertEquals(List.of("Unrelated"), titles(page), "search: '" + search + "'");
        }
    }

    @Test
    void should_find_ticket_by_id_when_searching_with_tico_prefix_in_any_case() {
        Ticket target = ticket("Unrelated", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("Other", TicketStatus.OPEN, TicketPriority.LOW, null);
        String id = String.valueOf(target.getId());

        for (String search : List.of("TICO-" + id, "tico-" + id, "Tico-" + id, " TICO-" + id + " ")) {
            Page<Ticket> page = find(filter(null, null, null, null, search), PageRequest.of(0, 10));
            assertEquals(List.of("Unrelated"), titles(page), "search: '" + search + "'");
        }
    }

    @Test
    void should_find_ticket_by_id_and_title_when_both_match_the_digits() {
        Ticket target = ticket("Unrelated", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("Error " + target.getId(), TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("Other", TicketStatus.OPEN, TicketPriority.LOW, null);

        Page<Ticket> page = find(filter(null, null, null, null, String.valueOf(target.getId())),
                PageRequest.of(0, 10, Sort.by("id")));

        assertEquals(List.of("Unrelated", "Error " + target.getId()), titles(page));
        assertEquals(2, page.getTotalElements());
    }

    @Test
    void should_match_exact_id_only_when_other_ids_start_with_the_same_digits() {
        Ticket first = ticket("x", TicketStatus.OPEN, TicketPriority.LOW, null);
        for (int i = 0; i < 120; i++) {
            ticket("x", TicketStatus.OPEN, TicketPriority.LOW, null);
        }

        Page<Ticket> page = find(filter(null, null, null, null, "TIC-" + first.getId()), PageRequest.of(0, 50));

        assertEquals(1, page.getTotalElements());
        assertEquals(first.getId(), page.getContent().get(0).getId());
    }

    @Test
    void should_match_by_title_only_when_search_is_not_prefix_and_digits() {
        Ticket target = ticket("Unrelated", TicketStatus.OPEN, TicketPriority.LOW, null);
        ticket("see TIC-abc here", TicketStatus.OPEN, TicketPriority.LOW, null);

        Page<Ticket> letters = find(filter(null, null, null, null, "TIC-abc"), PageRequest.of(0, 10));
        Page<Ticket> wildcard = find(filter(null, null, null, null, "TIC-" + target.getId() + "%"),
                PageRequest.of(0, 10));
        Page<Ticket> spaced = find(filter(null, null, null, null, "TIC " + target.getId()),
                PageRequest.of(0, 10));

        assertEquals(List.of("see TIC-abc here"), titles(letters));
        assertEquals(0, wildcard.getTotalElements());
        assertEquals(0, spaced.getTotalElements());
    }

    @Test
    void should_return_empty_page_without_error_when_searching_a_number_larger_than_long() {
        ticket("one", TicketStatus.OPEN, TicketPriority.LOW, null);

        Page<Ticket> page = find(filter(null, null, null, null, "99999999999999999999"),
                PageRequest.of(0, 10));
        Page<Ticket> prefixed = find(filter(null, null, null, null, "TIC-9223372036854775808"),
                PageRequest.of(0, 10));

        assertEquals(0, page.getTotalElements());
        assertEquals(0, prefixed.getTotalElements());
    }

    @Test
    void should_find_ticket_by_id_only_when_it_also_passes_the_other_filters() {
        Ticket target = ticket("Unrelated", TicketStatus.OPEN, TicketPriority.HIGH, adminA, bug);
        String id = String.valueOf(target.getId());

        assertEquals(1, find(filter(TicketStatus.OPEN, TicketPriority.HIGH, bug.getId(), adminA.getId(), id),
                PageRequest.of(0, 10)).getTotalElements());
        assertEquals(0, find(filter(TicketStatus.CLOSED, null, null, null, id), PageRequest.of(0, 10))
                .getTotalElements());
        assertEquals(0, find(filter(null, TicketPriority.LOW, null, null, id), PageRequest.of(0, 10))
                .getTotalElements());
        assertEquals(0, find(filter(null, null, urgent.getId(), null, id), PageRequest.of(0, 10))
                .getTotalElements());
        assertEquals(0, find(filter(null, null, null, adminB.getId(), id), PageRequest.of(0, 10))
                .getTotalElements());
    }

    @Test
    void should_not_search_description_when_searching_digits() {
        Ticket other = ticket("Printer", TicketStatus.OPEN, TicketPriority.LOW, null);
        other.setDescription("see 4242 for details");
        ticketRepository.save(other);

        assertEquals(0, find(filter(null, null, null, null, "4242"), PageRequest.of(0, 10)).getTotalElements());
    }
}
