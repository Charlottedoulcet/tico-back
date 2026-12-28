package com.femcoders.tico.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;

@Service
public class RateLimiterService {

  private static final int MAX_LOGIN_FAILURES = 5;
  private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);

  private record LoginFailures(int count, Instant windowStart, Instant blockedUntil) {
  }

  private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, LoginFailures> loginFailures = new ConcurrentHashMap<>();
  private final Clock clock;

  public RateLimiterService() {
    this(Clock.systemUTC());
  }

  public RateLimiterService(Clock clock) {
    this.clock = clock;
  }

  public boolean tryConsume(String key) {
    return buckets.computeIfAbsent(key, this::newBucket).tryConsume(1);
  }

  public boolean isBlocked(String key) {
    LoginFailures state = loginFailures.get(key);
    return state != null && state.blockedUntil() != null && clock.instant().isBefore(state.blockedUntil());
  }

  public void recordFailure(String key) {
    Instant now = clock.instant();
    loginFailures.compute(key, (k, state) -> {
      boolean expired = state == null
          || !now.isBefore(state.windowStart().plus(LOGIN_WINDOW))
          || (state.blockedUntil() != null && !now.isBefore(state.blockedUntil()));
      int count = expired ? 1 : state.count() + 1;
      Instant windowStart = expired ? now : state.windowStart();
      Instant blockedUntil = count >= MAX_LOGIN_FAILURES ? now.plus(LOGIN_WINDOW) : null;
      return new LoginFailures(count, windowStart, blockedUntil);
    });
  }

  public void reset(String key) {
    loginFailures.remove(key);
  }

  private Bucket newBucket(String key) {
    return Bucket.builder()
        .addLimit(Bandwidth.builder()
            .capacity(3)
            .refillIntervally(3, Duration.ofMinutes(15))
            .build())
        .build();
  }
}
