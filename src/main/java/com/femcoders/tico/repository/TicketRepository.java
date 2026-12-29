package com.femcoders.tico.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.enums.TicketStatus;

@Repository
public interface TicketRepository extends JpaRepository<Ticket, Long>, JpaSpecificationExecutor<Ticket> {

        @EntityGraph(attributePaths = { "labels" })
        List<Ticket> findByIdIn(Collection<Long> ids);

        @Override
        @EntityGraph(attributePaths = { "createdBy", "assignedTo" })
        Page<Ticket> findAll(Specification<Ticket> spec, Pageable pageable);

        @EntityGraph(attributePaths = { "labels", "createdBy", "assignedTo" })
        public List<Ticket> findAll();

        @EntityGraph(attributePaths = { "labels", "createdBy", "assignedTo" })
        public List<Ticket> findByCreatedById(Long userId);

        public Page<Ticket> findByCreatedById(Long userId, Pageable pageable);

        @EntityGraph(attributePaths = { "labels", "createdBy", "assignedTo" })
        public List<Ticket> findByAssignedToIdAndStatusNot(Long adminId, TicketStatus status);

        @EntityGraph(attributePaths = { "labels", "createdBy", "assignedTo" })
        public List<Ticket> findByCreatedByIdAndStatusNot(Long userId, TicketStatus status);

        public Page<Ticket> findByAssignedToId(Long adminId, Pageable pageable);

        @Query("SELECT t.createdBy.id, COUNT(t) FROM Ticket t " +
                        "WHERE t.status <> com.femcoders.tico.enums.TicketStatus.CLOSED " +
                        "GROUP BY t.createdBy.id")
        public List<Object[]> countOpenTicketsPerUser();

        @Query("SELECT l.id, t.status, COUNT(t) FROM Ticket t JOIN t.labels l GROUP BY l.id, t.status")
        public List<Object[]> countTicketsGroupedByLabelAndStatus();

        @Query("SELECT l.id, t.status, COUNT(t) FROM Ticket t JOIN t.labels l WHERE l.id = :labelId GROUP BY l.id, t.status")
        public List<Object[]> countTicketsByStatusForLabel(@Param("labelId") Long labelId);

        @Query("SELECT COUNT(t) > 0 FROM Ticket t JOIN t.labels l WHERE l.id = :labelId " +
                        "AND t.status <> com.femcoders.tico.enums.TicketStatus.CLOSED")
        public boolean existsNonClosedByLabelId(@Param("labelId") Long labelId);

        @Query("SELECT t.assignedTo.id, COUNT(t) FROM Ticket t " +
                        "WHERE t.assignedTo IS NOT NULL " +
                        "AND t.status <> com.femcoders.tico.enums.TicketStatus.CLOSED " +
                        "GROUP BY t.assignedTo.id")
        public List<Object[]> countOpenTicketsPerAdmin();

}