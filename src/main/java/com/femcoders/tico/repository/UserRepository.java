package com.femcoders.tico.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;

public interface UserRepository extends JpaRepository<User, Long> {

    // lower() on both sides so the lookup uses the unique index on lower(email) (V8).
    @Query("select u from User u where lower(u.email) = lower(:email)")
    public Optional<User> findByEmailIgnoreCase(@Param("email") String email);

    public boolean existsByEmailIgnoreCase(String email);

    public List<User> findByRolesContaining(UserRole role);

    public Page<User> findByRolesContaining(UserRole role, Pageable pageable);

    public Page<User> findByRolesContainingAndIsActiveTrueAndDeactivatedFalse(UserRole role, Pageable pageable);

    public long countByRolesContaining(UserRole role);

    @Query("select count(u) from User u where :role member of u.roles and u.deactivated = false")
    public long countActiveAdmins(@Param("role") UserRole role);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where :role member of u.roles and u.deactivated = false order by u.id")
    public List<User> lockActiveAdmins(@Param("role") UserRole role);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.sessionVersion = u.sessionVersion + 1 where u.id = :id")
    public int incrementSessionVersion(@Param("id") Long id);
}
