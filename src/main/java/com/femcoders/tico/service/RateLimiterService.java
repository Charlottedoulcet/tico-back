package com.femcoders.tico.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * In-memory counters, one per key. Every check-and-count is a single atomic {@code compute} call and
 * no lock is held while the caller works. A counter lives in a window of 15 minutes; when it reaches
 * its maximum the window restarts, so the block lasts 15 minutes from the last allowed try.
 */
@Service
public class RateLimiterService {

  private static final Duration WINDOW = Duration.ofMinutes(15);
  private static final int MAX_EMAILS = 3;
  private static final int MAX_LOGIN_FAILURES = 5;
  private static final int MAX_IP_LOGIN_FAILURES = 20;
  private static final int MAX_NEW_EMAIL_COUNTERS_PER_ADDRESS = 20;
  private static final String LOGIN_PREFIX = "login:";
  private static final String LOGIN_IP_PREFIX = "login-ip:";
  private static final String EMAIL_ADDRESS_PREFIX = "email-address:";
  private static final String EMAIL_USAGE_PREFIX = "email-usage:";
  // The only prefixes callers add to an email. They end with a space, which an unquoted email cannot
  // contain, so a prefixed key never equals a real address.
  private static final String REQUEST_PREFIX = "^(reset|resend)-request ";
  private static final int NO_LIMIT = Integer.MAX_VALUE - 1;

  private record Counter(int count, Instant windowEnd) {
  }

  private final ConcurrentHashMap<String, Counter> counters = new ConcurrentHashMap<>();
  private final Clock clock;

  public RateLimiterService() {
    this(Clock.systemUTC());
  }

  public RateLimiterService(Clock clock) {
    this.clock = clock;
  }

  /**
   * Allows 3 tries per key every 15 minutes (emails). The first time an address uses an email (the key
   * without its request prefix) it needs room in the allowance of that address (20 new emails per 15
   * minutes), so one machine cannot create counters without limit. The cost is one slot per address and
   * email, whatever keys of that email already exist, so it does not reveal which counters are in use.
   */
  public synchronized boolean tryConsume(String key) {
    String address = currentAddress();
    if (address != null) {
      String usage = EMAIL_USAGE_PREFIX + address + "|" + key.replaceFirst(REQUEST_PREFIX, "");
      if (!counters.containsKey(usage)
          && !hit(EMAIL_ADDRESS_PREFIX + address, MAX_NEW_EMAIL_COUNTERS_PER_ADDRESS)) {
        return false;
      }
      hit(usage, NO_LIMIT);
    }
    return hit(key, MAX_EMAILS);
  }

  /**
   * Counts a login attempt before the password is checked: 20 per IP and 5 per email+IP, every 15
   * minutes. The IP is counted first and the email+IP counter is created only when the IP may still
   * try, so a blocked IP cannot create counters. The key is null when the email is unusable; then only
   * the IP is counted. Returns false when the attempt must be refused.
   */
  public boolean tryLoginAttempt(String ip, String key) {
    return countLoginAttempt(ip, key) >= 0;
  }

  /**
   * Same as {@link #tryLoginAttempt}, but returns the position of this attempt in the email+IP counter
   * (0 when there is no key), or -1 when the attempt must be refused. A login that succeeds passes this
   * position to {@link #loginSucceeded} to tell its own attempt apart from the ones that came meanwhile.
   */
  public int countLoginAttempt(String ip, String key) {
    if (!hit(LOGIN_IP_PREFIX + ip, MAX_IP_LOGIN_FAILURES)) {
      return -1;
    }
    if (key == null) {
      return 0;
    }
    int count = hitCount(LOGIN_PREFIX + key, MAX_LOGIN_FAILURES);
    return count <= MAX_LOGIN_FAILURES ? count : -1;
  }

  /**
   * A successful login clears the email+IP counter and gives its attempt back to the IP counter. Both
   * updates are atomic. {@code attempt} is the position returned by {@link #countLoginAttempt}. If other
   * attempts came while this login was authenticating and brought the counter to the limit, the counter
   * is kept, so a block is never lifted. If this login was itself the last attempt counted, it is cleared.
   */
  public void loginSucceeded(String ip, String key, int attempt) {
    if (key != null) {
      counters.computeIfPresent(LOGIN_PREFIX + key,
          (k, counter) -> counter.count() > attempt && counter.count() >= MAX_LOGIN_FAILURES ? counter : null);
    }
    counters.computeIfPresent(LOGIN_IP_PREFIX + ip, (k, counter) -> {
      if (counter.count() >= MAX_IP_LOGIN_FAILURES) {
        return counter; // limit reached: never lift a block
      }
      return counter.count() <= 1 ? null : new Counter(counter.count() - 1, counter.windowEnd());
    });
  }

  @Scheduled(fixedDelay = 15 * 60 * 1000)
  public void removeExpired() {
    Instant now = clock.instant();
    for (String key : counters.keySet()) {
      counters.computeIfPresent(key, (k, counter) -> now.isBefore(counter.windowEnd()) ? counter : null);
    }
  }

  private boolean hit(String key, int max) {
    return hitCount(key, max) <= max;
  }

  private int hitCount(String key, int max) {
    Instant now = clock.instant();
    Counter counter = counters.compute(key, (k, old) -> {
      if (old == null || !now.isBefore(old.windowEnd())) {
        return new Counter(1, now.plus(WINDOW));
      }
      int count = Math.min(old.count() + 1, max + 1);
      return new Counter(count, count == max ? now.plus(WINDOW) : old.windowEnd());
    });
    return counter.count();
  }

  private String currentAddress() {
    return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
        ? attributes.getRequest().getRemoteAddr()
        : null;
  }
}
