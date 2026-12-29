package com.femcoders.tico.scheduler;

import java.time.LocalDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

import com.femcoders.tico.repository.ActivationTokenRepository;

@Component
@RequiredArgsConstructor
public class TokenCleanupScheduler {

  private static final Logger log = LoggerFactory.getLogger(TokenCleanupScheduler.class);

  private final ActivationTokenRepository activationTokenRepository;

  @Scheduled(cron = "0 0 3 * * *")
  public void cleanExpiredTokens() {
    int deleted = activationTokenRepository.deleteUsedOrExpired(LocalDateTime.now());

    if (deleted > 0) {
      log.info("[TokenCleanup] Eliminados {} tokens usados/expirados", deleted);
    } else {
      log.info("[TokenCleanup] No hay tokens que limpiar");
    }
  }
}
