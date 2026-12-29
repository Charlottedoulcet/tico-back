package com.femcoders.tico.service;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Component;

import com.femcoders.tico.exception.RateLimitException;

/**
 * Bounds how many code confirmations (activation and password reset) run at once. A confirmation
 * holds a database connection and a row lock while BCrypt checks the code, so the gate is taken
 * before the service opens its transaction. A request that finds no free place within a short wait
 * is refused without touching the database. Attempt counting is not changed.
 */
@Component
public class VerificationGate {

  private static final int MAX_CONCURRENT = 4;
  private static final Duration MAX_WAIT = Duration.ofSeconds(2);

  private final Semaphore places;
  private final Duration maxWait;

  public VerificationGate() {
    this(MAX_CONCURRENT, MAX_WAIT);
  }

  VerificationGate(int maxConcurrent, Duration maxWait) {
    this.places = new Semaphore(maxConcurrent, true);
    this.maxWait = maxWait;
  }

  public void run(Runnable confirmation) {
    if (!acquire()) {
      throw new RateLimitException("Demasiadas solicitudes de confirmación. Inténtalo de nuevo en unos segundos");
    }
    try {
      confirmation.run();
    } finally {
      places.release();
    }
  }

  private boolean acquire() {
    try {
      return places.tryAcquire(maxWait.toMillis(), TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }
}
