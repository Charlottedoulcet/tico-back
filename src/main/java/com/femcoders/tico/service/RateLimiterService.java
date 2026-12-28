package com.femcoders.tico.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;

@Service
public class RateLimiterService {

  private static final int MAX_LOGIN_FAILURES = 5;
  private static final int MAX_IP_LOGIN_FAILURES = 20;
  private static final int MAX_LOGIN_KEYS = 10_000;
  private static final String IP_KEY_PREFIX = "ip:";
  private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);

  /**
   * Login state of one key: failure times inside the rolling window, attempts admitted but not yet
   * resolved, and the end of the block (null when not blocked).
   */
  private record LoginState(List<Instant> failures, int inFlight, Instant blockedUntil) {
    boolean isEmpty() {
      return failures.isEmpty() && inFlight == 0 && blockedUntil == null;
    }
  }

  private static final LoginState EMPTY = new LoginState(List.of(), 0, null);

  private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, LoginState> loginStates = new ConcurrentHashMap<>();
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
    Instant now = clock.instant();
    LoginState state = loginStates.get(key);
    return state != null && state.blockedUntil() != null && now.isBefore(state.blockedUntil());
  }

  /**
   * Atomically admits a login attempt. Attempts already admitted and still running count as failures,
   * so simultaneous requests cannot exceed the limit. Every admitted attempt must end with
   * {@link #recordFailure}, {@link #reset} or {@link #release}.
   */
  public boolean tryAcquireLoginAttempt(String key) {
    return tryAcquire(key, MAX_LOGIN_FAILURES);
  }

  /** Same as {@link #tryAcquireLoginAttempt} but for all emails of one client IP (20 failures). */
  public boolean tryAcquireIpAttempt(String ip) {
    return tryAcquire(IP_KEY_PREFIX + ip, MAX_IP_LOGIN_FAILURES);
  }

  public void recordIpFailure(String ip) {
    recordFailure(IP_KEY_PREFIX + ip, MAX_IP_LOGIN_FAILURES);
  }

  /** Ends an IP attempt without touching its failures (a success on one account must not clear them). */
  public void releaseIpAttempt(String ip) {
    release(IP_KEY_PREFIX + ip);
  }

  private boolean tryAcquire(String key, int maxFailures) {
    Instant now = clock.instant();
    boolean[] admitted = { false };
    loginStates.compute(key, (k, state) -> {
      LoginState current = current(state, now);
      if (current.blockedUntil() != null || current.failures().size() + current.inFlight() >= maxFailures) {
        return nullIfEmpty(current);
      }
      admitted[0] = true;
      return new LoginState(current.failures(), current.inFlight() + 1, null);
    });
    if (loginStates.size() > MAX_LOGIN_KEYS) {
      evictLoginStates(now);
    }
    return admitted[0];
  }

  public void recordFailure(String key) {
    recordFailure(key, MAX_LOGIN_FAILURES);
  }

  private void recordFailure(String key, int maxFailures) {
    Instant now = clock.instant();
    loginStates.compute(key, (k, state) -> {
      LoginState current = current(state, now);
      int inFlight = Math.max(0, current.inFlight() - 1);
      if (current.blockedUntil() != null) {
        return new LoginState(current.failures(), inFlight, current.blockedUntil());
      }
      List<Instant> failures = new ArrayList<>(current.failures());
      failures.add(now);
      Instant blockedUntil = failures.size() >= maxFailures ? now.plus(LOGIN_WINDOW) : null;
      return new LoginState(List.copyOf(failures), inFlight, blockedUntil);
    });
  }

  /** A successful login clears the failures, but never a block that is already running. */
  public void reset(String key) {
    Instant now = clock.instant();
    loginStates.compute(key, (k, state) -> {
      LoginState current = current(state, now);
      int inFlight = Math.max(0, current.inFlight() - 1);
      if (current.blockedUntil() != null) {
        return new LoginState(current.failures(), inFlight, current.blockedUntil());
      }
      return nullIfEmpty(new LoginState(List.of(), inFlight, null));
    });
  }

  /** Ends an admitted attempt that neither succeeded nor failed (unexpected error). */
  public void release(String key) {
    Instant now = clock.instant();
    loginStates.computeIfPresent(key, (k, state) -> {
      LoginState current = current(state, now);
      return nullIfEmpty(new LoginState(current.failures(), Math.max(0, current.inFlight() - 1),
          current.blockedUntil()));
    });
  }

  /** The state without what has expired: old failures (rolling window) and a finished block. */
  private LoginState current(LoginState state, Instant now) {
    if (state == null) {
      return EMPTY;
    }
    if (state.blockedUntil() != null) {
      return now.isBefore(state.blockedUntil()) ? state : new LoginState(List.of(), state.inFlight(), null);
    }
    List<Instant> recent = state.failures().stream()
        .filter(failure -> !now.isAfter(failure.plus(LOGIN_WINDOW)))
        .toList();
    return new LoginState(recent, state.inFlight(), null);
  }

  private LoginState nullIfEmpty(LoginState state) {
    return state.isEmpty() ? null : state;
  }

  /**
   * Keeps the store bounded: drops expired entries first, then failure counters without a running
   * attempt. A block that has not expired is never dropped, so the store can exceed the bound only
   * with live blocks (each IP can create a limited number of them).
   */
  private void evictLoginStates(Instant now) {
    for (String key : loginStates.keySet()) {
      loginStates.computeIfPresent(key, (k, state) -> nullIfEmpty(current(state, now)));
    }
    for (String key : loginStates.keySet()) {
      if (loginStates.size() <= MAX_LOGIN_KEYS) {
        return;
      }
      loginStates.computeIfPresent(key, (k, state) -> state.inFlight() == 0 && state.blockedUntil() == null ? null : state);
    }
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
