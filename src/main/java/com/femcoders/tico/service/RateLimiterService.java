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
import io.github.bucket4j.TimeMeter;

@Service
public class RateLimiterService {

  private static final int MAX_LOGIN_FAILURES = 5;
  private static final int MAX_IP_LOGIN_FAILURES = 20;
  private static final int MAX_LOGIN_KEYS = 10_000;
  private static final int MAX_BUCKETS = 10_000;
  private static final int BUCKET_CAPACITY = 3;
  private static final int MAX_NEW_BUCKETS_PER_WINDOW = 1_000;
  private static final int CLIENT_LOCK_STRIPES = 64;
  private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
  private static final String IP_KEY_PREFIX = "ip:";

  /**
   * Login state of one key: failure times inside the rolling window, the end of the block (or null) and,
   * for a slot kept for an attempt that is still running, the end of that reservation (or null).
   */
  private record LoginState(List<Instant> failures, Instant blockedUntil, Instant reservedUntil) {
    boolean isEmpty() {
      return failures.isEmpty() && blockedUntil == null && reservedUntil == null;
    }
  }

  private static final LoginState EMPTY = new LoginState(List.of(), null, null);

  private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, LoginState> loginStates = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<Integer, ReentrantLock> clientLocks = new ConcurrentHashMap<>();
  private final Clock clock;
  private final TimeMeter timeMeter;
  /** Aggregate allowance for creating per-key buckets, so many distinct keys cannot fill the heap. */
  private final Bucket newBucketAllowance;

  public RateLimiterService() {
    this(Clock.systemUTC());
  }

  public RateLimiterService(Clock clock) {
    this.clock = clock;
    this.timeMeter = new TimeMeter() {
      @Override
      public long currentTimeNanos() {
        Instant now = clock.instant();
        return now.getEpochSecond() * 1_000_000_000L + now.getNano();
      }

      @Override
      public boolean isWallClockBased() {
        return true;
      }
    };
    this.newBucketAllowance = newBucket(MAX_NEW_BUCKETS_PER_WINDOW);
  }

  /**
   * One bucket per key (3 per 15 min). A key without bucket first needs the aggregate allowance and room
   * in the store; buckets that have refilled completely are dropped to make room, as they are the same as
   * a new one. When nothing can be freed the request is refused.
   */
  public boolean tryConsume(String key) {
    Bucket bucket = buckets.get(key);
    if (bucket == null) {
      if (buckets.size() >= MAX_BUCKETS) {
        buckets.values().removeIf(idle -> idle.getAvailableTokens() >= BUCKET_CAPACITY);
      }
      if (buckets.size() >= MAX_BUCKETS || !newBucketAllowance.tryConsume(1)) {
        return false;
      }
      bucket = buckets.computeIfAbsent(key, k -> newBucket(BUCKET_CAPACITY));
    }
    return bucket.tryConsume(1);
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
   * Whether a login attempt may run: neither the client IP (20 failures) nor the email+IP key (5
   * failures) is blocked and the store has room for both counters. The room is reserved here, so the
   * failure of an admitted attempt can always be stored. Unexpired counters are never dropped to make
   * room; when the store is full the attempt is refused.
   */
  public synchronized boolean tryAcquireLoginAttempt(String ip, String key) {
    return reserve(IP_KEY_PREFIX + ip, key);
  }

  /** Same as {@link #tryAcquireLoginAttempt} for an attempt without a usable email: only the IP counts. */
  public synchronized boolean tryAcquireIpAttempt(String ip) {
    return reserve(IP_KEY_PREFIX + ip);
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

  /**
   * All-or-nothing: refuses when one key is blocked or the missing keys do not fit; otherwise stores an
   * empty reserved state for each missing key. A reservation that is never used expires after the window.
   * Runs one at a time, so two clients cannot take the same free slot.
   */
  private boolean reserve(String... keys) {
    Instant now = clock.instant();
    for (String key : keys) {
      LoginState state = loginStates.get(key);
      if (state != null && state.blockedUntil() != null && now.isBefore(state.blockedUntil())) {
        return false;
      }
    }
    if (loginStates.size() + missing(keys) > MAX_LOGIN_KEYS) {
      purgeExpired(now);
      if (loginStates.size() + missing(keys) > MAX_LOGIN_KEYS) {
        return false;
      }
    }
    for (String key : keys) {
      loginStates.putIfAbsent(key, new LoginState(List.of(), null, now.plus(LOGIN_WINDOW)));
    }
    return true;
  }

  private int missing(String... keys) {
    int missing = 0;
    for (String key : keys) {
      if (!loginStates.containsKey(key)) {
        missing++;
      }
    }
    return missing;
  }

  private void recordFailure(String key, int maxFailures) {
    Instant now = clock.instant();
    loginStates.compute(key, (k, state) -> {
      if (state == null && loginStates.size() >= MAX_LOGIN_KEYS) {
        return null; // not admitted: there is no reserved slot and the store is full
      }
      LoginState current = current(state, now);
      if (current.blockedUntil() != null) {
        return current;
      }
      List<Instant> failures = new ArrayList<>(current.failures());
      failures.add(now);
      Instant blockedUntil = failures.size() >= maxFailures ? now.plus(LOGIN_WINDOW) : null;
      return new LoginState(List.copyOf(failures), blockedUntil, null);
    });
  }

  /** The state without what has expired: old failures (rolling window), a finished block or reservation. */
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
    Instant reservedUntil = state.reservedUntil() != null && now.isBefore(state.reservedUntil())
        ? state.reservedUntil()
        : null;
    return new LoginState(recent, null, reservedUntil);
  }

  /** Drops only what has expired (old failures, finished blocks and reservations). */
  private void purgeExpired(Instant now) {
    for (String key : loginStates.keySet()) {
      loginStates.computeIfPresent(key, (k, state) -> {
        LoginState current = current(state, now);
        return current.isEmpty() ? null : current;
      });
    }
  }

  private Bucket newBucket(int capacity) {
    return Bucket.builder()
        .withCustomTimePrecision(timeMeter)
        .addLimit(Bandwidth.builder()
            .capacity(capacity)
            .refillIntervally(capacity, Duration.ofMinutes(15))
            .build())
        .build();
  }
}
