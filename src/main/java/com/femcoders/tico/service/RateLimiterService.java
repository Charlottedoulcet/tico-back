package com.femcoders.tico.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

import org.springframework.stereotype.Service;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;

@Service
public class RateLimiterService {

  private static final int MAX_LOGIN_FAILURES = 5;
  private static final int MAX_IP_LOGIN_FAILURES = 20;
  private static final int MAX_LOGIN_KEYS = 10_000;
  private static final int CLIENT_LOCK_STRIPES = 64;
  private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
  private static final String IP_KEY_PREFIX = "ip:";

  /** Login state of one key: failure times inside the rolling window and the end of the block (or null). */
  private record LoginState(List<Instant> failures, Instant blockedUntil) {
    boolean isEmpty() {
      return failures.isEmpty() && blockedUntil == null;
    }
  }

  private static final LoginState EMPTY = new LoginState(List.of(), null);

  private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, LoginState> loginStates = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<Integer, ReentrantLock> clientLocks = new ConcurrentHashMap<>();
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
   * Serializes the login attempts of one client address (and so of all its email+address keys): the
   * check, the authentication and the recording of the result happen one attempt after another, so a
   * refusal always follows real failures and never attempts that are still running. Must be paired with
   * {@link #unlockClient}.
   */
  public void lockClient(String ip) {
    clientLocks.computeIfAbsent(Math.floorMod(ip.hashCode(), CLIENT_LOCK_STRIPES), k -> new ReentrantLock(true))
        .lock();
  }

  /** Releases {@link #lockClient}; does nothing when the current thread does not hold it. */
  public void unlockClient(String ip) {
    ReentrantLock lock = clientLocks.get(Math.floorMod(ip.hashCode(), CLIENT_LOCK_STRIPES));
    if (lock != null && lock.isHeldByCurrentThread()) {
      lock.unlock();
    }
  }

  /**
   * Whether a login attempt may run: not blocked and, for a key that is not stored yet, the store has
   * room. Unexpired counters are never dropped to make room; when the store is full new keys are refused.
   */
  public boolean tryAcquireLoginAttempt(String key) {
    return admit(key);
  }

  /** Same as {@link #tryAcquireLoginAttempt} but for all emails of one client IP (20 failures). */
  public boolean tryAcquireIpAttempt(String ip) {
    return admit(IP_KEY_PREFIX + ip);
  }

  public void recordFailure(String key) {
    recordFailure(key, MAX_LOGIN_FAILURES);
  }

  public void recordIpFailure(String ip) {
    recordFailure(IP_KEY_PREFIX + ip, MAX_IP_LOGIN_FAILURES);
  }

  /** A successful login clears the failures, but never a block that is already running. */
  public void reset(String key) {
    Instant now = clock.instant();
    loginStates.computeIfPresent(key, (k, state) -> {
      LoginState current = current(state, now);
      return current.blockedUntil() != null ? current : null;
    });
  }

  private boolean admit(String key) {
    Instant now = clock.instant();
    LoginState state = loginStates.get(key);
    if (state != null) {
      return !(state.blockedUntil() != null && now.isBefore(state.blockedUntil()));
    }
    if (loginStates.size() >= MAX_LOGIN_KEYS) {
      purgeExpired(now);
    }
    return loginStates.size() < MAX_LOGIN_KEYS;
  }

  private void recordFailure(String key, int maxFailures) {
    Instant now = clock.instant();
    loginStates.compute(key, (k, state) -> {
      if (state == null && loginStates.size() >= MAX_LOGIN_KEYS) {
        return null; // only reachable when concurrent clients filled the last slots after admission
      }
      LoginState current = current(state, now);
      if (current.blockedUntil() != null) {
        return current;
      }
      List<Instant> failures = new ArrayList<>(current.failures());
      failures.add(now);
      Instant blockedUntil = failures.size() >= maxFailures ? now.plus(LOGIN_WINDOW) : null;
      return new LoginState(List.copyOf(failures), blockedUntil);
    });
  }

  /** The state without what has expired: old failures (rolling window) and a finished block. */
  private LoginState current(LoginState state, Instant now) {
    if (state == null) {
      return EMPTY;
    }
    if (state.blockedUntil() != null) {
      return now.isBefore(state.blockedUntil()) ? state : EMPTY;
    }
    List<Instant> recent = state.failures().stream()
        .filter(failure -> !now.isAfter(failure.plus(LOGIN_WINDOW)))
        .toList();
    return new LoginState(recent, null);
  }

  /** Drops only what has expired (old failures, finished blocks). */
  private void purgeExpired(Instant now) {
    for (String key : loginStates.keySet()) {
      loginStates.computeIfPresent(key, (k, state) -> {
        LoginState current = current(state, now);
        return current.isEmpty() ? null : current;
      });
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
