package com.femcoders.tico.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.enums.TokenType;

public interface ActivationTokenRepository extends JpaRepository<ActivationToken, Long> {

  @Query("select t from ActivationToken t where lower(t.user.email) = lower(:email) and t.type = :type "
      + "and t.used = false order by t.createdAt desc limit 1")
  Optional<ActivationToken> findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(
      @Param("email") String email, @Param("type") TokenType type);

  @Modifying
  @Transactional
  @Query("DELETE FROM ActivationToken t WHERE t.used = true OR t.expiresAt < :now")
  int deleteUsedOrExpired(@Param("now") LocalDateTime now);

  @Modifying
  @Transactional
  @Query("UPDATE ActivationToken t SET t.used = true " +
         "WHERE t.user.id = :userId AND t.type = :type AND t.used = false")
  int invalidatePendingTokens(@Param("userId") Long userId, @Param("type") TokenType type);

}
