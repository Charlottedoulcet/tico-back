package com.femcoders.tico.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import com.femcoders.tico.dto.request.TicketFilterRequest;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaBuilder.SimpleCase;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.ManagedType;
import jakarta.persistence.metamodel.SingularAttribute;

public final class TicketSpecification {

    private static final char ESCAPE = '\\';

    /** A ticket key: digits with an optional case-insensitive "TIC-" or "TICO-" prefix (new tickets use "TIC-"). */
    private static final Pattern TICKET_KEY = Pattern.compile("^(?i:TICO?-)?(\\d+)$");

    private TicketSpecification() {
    }

    public static Specification<Ticket> createdBy(Long userId) {
        return (root, query, cb) -> cb.equal(root.get("createdBy").get("id"), userId);
    }

    public static Specification<Ticket> assignedTo(Long adminId) {
        return (root, query, cb) -> cb.equal(root.get("assignedTo").get("id"), adminId);
    }

    /** Filters are combined with AND; a null or blank filter adds no condition. */
    public static Specification<Ticket> withFilters(TicketFilterRequest filter) {
        return (root, query, cb) -> {
            if (filter == null) {
                return cb.conjunction();
            }
            List<Predicate> predicates = new ArrayList<>();
            if (filter.status() != null && !filter.status().isEmpty()) {
                predicates.add(root.get("status").in(filter.status()));
            }
            if (Boolean.TRUE.equals(filter.unassigned())) {
                predicates.add(cb.isNull(root.get("assignedTo")));
            }
            if (filter.priority() != null) {
                predicates.add(cb.equal(root.get("priority"), filter.priority()));
            }
            if (filter.assigneeId() != null) {
                predicates.add(cb.equal(root.get("assignedTo").get("id"), filter.assigneeId()));
            }
            if (filter.labelId() != null) {
                // EXISTS keeps one row per ticket, so paging and totalElements stay correct.
                Subquery<Long> sub = query.subquery(Long.class);
                Root<Ticket> inner = sub.correlate(root);
                Join<Object, Object> label = inner.join("labels");
                sub.select(label.<Long>get("id")).where(cb.equal(label.get("id"), filter.labelId()));
                predicates.add(cb.exists(sub));
            }
            if (filter.search() != null && !filter.search().isBlank()) {
                String pattern = "%" + escape(filter.search().toLowerCase(Locale.ROOT)) + "%";
                Predicate title = cb.like(cb.lower(root.get("title")), pattern, ESCAPE);
                Matcher key = TICKET_KEY.matcher(filter.search().trim());
                Long id = key.matches() ? parseId(key.group(1)) : null;
                predicates.add(id == null ? title : cb.or(title, cb.equal(root.get("id"), id)));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    /** Returns null when the digits do not fit in a Long, so no ID condition is added. */
    private static Long parseId(String digits) {
        try {
            return Long.valueOf(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Priority and status are stored as text, so their sort must follow the enum order instead. */
    public static boolean hasBusinessOrder(Sort sort) {
        return sort.getOrderFor("priority") != null || sort.getOrderFor("status") != null;
    }

    /** Applies the whole sort to the content query only, so the count query is left alone. */
    public static Specification<Ticket> orderedBy(Sort sort) {
        return (root, query, cb) -> {
            if (query.getResultType() != Long.class) {
                List<Order> orders = new ArrayList<>();
                for (Sort.Order o : sort) {
                    Expression<?> expression = switch (o.getProperty()) {
                        case "priority" -> enumRank(root.get("priority"), TicketPriority.values(), cb);
                        case "status" -> enumRank(root.get("status"), TicketStatus.values(), cb);
                        default -> sortExpression(root, query, cb, o);
                    };
                    orders.add(o.isAscending() ? cb.asc(expression) : cb.desc(expression));
                }
                query.orderBy(orders);
            }
            return cb.conjunction();
        };
    }

    private static Expression<Integer> enumRank(Path<?> column, Enum<?>[] values, CriteriaBuilder cb) {
        SimpleCase<Object, Integer> rank = cb.selectCase((Expression<Object>) column);
        for (Enum<?> value : values) {
            rank = rank.when(value, value.ordinal());
        }
        return rank.otherwise(values.length);
    }

    private static Expression<?> sortExpression(Root<Ticket> root, CriteriaQuery<?> query, CriteriaBuilder cb,
            Sort.Order order) {
        String[] parts = order.getProperty().split("\\.");
        if (crossesCollection(root, parts)) {
            return collectionSortValue(root, query, cb, parts, order.isAscending());
        }
        // Left joins keep the tickets whose optional association is empty, like the count query does.
        From<?, ?> from = root;
        for (int i = 0; i < parts.length - 1; i++) {
            from = from.join(parts[i], JoinType.LEFT);
        }
        return from.get(parts[parts.length - 1]);
    }

    private static boolean crossesCollection(Root<Ticket> root, String[] parts) {
        ManagedType<?> type = root.getModel();
        for (int i = 0; i < parts.length - 1; i++) {
            Attribute<?, ?> attribute = type.getAttribute(parts[i]);
            if (attribute.isCollection()) {
                return true;
            }
            type = (ManagedType<?>) ((SingularAttribute<?, ?>) attribute).getType();
        }
        return false;
    }

    /** A join on a collection would repeat the ticket, so each ticket sorts by its smallest (asc) or largest (desc) value. */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static Expression<?> collectionSortValue(Root<Ticket> root, CriteriaQuery<?> query, CriteriaBuilder cb,
            String[] parts, boolean ascending) {
        Subquery<Comparable> sub = query.subquery(Comparable.class);
        From<?, ?> from = sub.correlate(root);
        for (int i = 0; i < parts.length - 1; i++) {
            from = from.join(parts[i]);
        }
        Path<Comparable> column = from.get(parts[parts.length - 1]);
        Expression<Comparable> value = column;
        // PostgreSQL has no MIN or MAX of a boolean, so it is ranked as a number.
        if (Boolean.class.equals(column.getJavaType())) {
            value = (Expression) cb.selectCase().when(cb.equal(column, true), 1).otherwise(0);
        }
        return sub.select(ascending ? cb.least(value) : cb.greatest(value));
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
