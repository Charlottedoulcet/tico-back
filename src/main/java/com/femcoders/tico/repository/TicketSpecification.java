package com.femcoders.tico.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.data.jpa.domain.Specification;

import com.femcoders.tico.dto.request.TicketFilterRequest;
import com.femcoders.tico.entity.Ticket;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

public final class TicketSpecification {

    private static final char ESCAPE = '\\';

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
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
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
                String pattern = "%" + escape(filter.search().trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.like(cb.lower(root.get("title")), pattern, ESCAPE));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
