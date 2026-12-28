package com.femcoders.tico.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.LockModeType;

import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.enums.TokenType;

public interface ActivationTokenRepository extends JpaRepository<ActivationToken, Long> {

  Optional<ActivationToken> findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(String email, TokenType type);

  /**
   * Latest token of the user, used or not, locked for update so concurrent code attempts are counted one
   * after another. Must run inside a transaction. The explicit inner join keeps {@code FOR UPDATE} in
   * the same select: with the outer join of a derived query Hibernate locks in a second select and the
   * already loaded (possibly stale) counter is never refreshed.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT t FROM ActivationToken t JOIN t.user u " +
         "WHERE u.email = :email AND t.type = :type ORDER BY t.createdAt DESC LIMIT 1")
  Optional<ActivationToken> findFirstByUserEmailAndTypeOrderByCreatedAtDesc(
      @Param("email") String email, @Param("type") TokenType type);

  List<ActivationToken> findAllByUsedTrueOrExpiresAtBefore(LocalDateTime now);

  @Modifying
  @Transactional
  @Query("UPDATE ActivationToken t SET t.used = true " +
         "WHERE t.user.id = :userId AND t.type = :type AND t.used = false")
  int invalidatePendingTokens(@Param("userId") Long userId, @Param("type") TokenType type);

}
