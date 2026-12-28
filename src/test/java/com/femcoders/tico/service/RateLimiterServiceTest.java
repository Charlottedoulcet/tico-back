package com.femcoders.tico.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RateLimiterServiceTest {

    private RateLimiterService rateLimiterService;

    @BeforeEach
    void setUp() {
        rateLimiterService = new RateLimiterService();
    }

    @Test
    void tryConsume_ShouldReturnTrue_WhenFirstRequest() {
        assertTrue(rateLimiterService.tryConsume("user@test.com"));
    }

    @Test
    void tryConsume_ShouldReturnTrue_WhenWithinCapacityLimit() {
        String key = "user@test.com";

        assertTrue(rateLimiterService.tryConsume(key));
        assertTrue(rateLimiterService.tryConsume(key));
        assertTrue(rateLimiterService.tryConsume(key));
    }

    @Test
    void tryConsume_ShouldReturnFalse_WhenCapacityExceeded() {
        String key = "user@test.com";

        rateLimiterService.tryConsume(key);
        rateLimiterService.tryConsume(key);
        rateLimiterService.tryConsume(key);

        assertFalse(rateLimiterService.tryConsume(key));
    }

    @Test
    void tryConsume_ShouldReturnTrue_WhenDifferentKeysAreIndependent() {
        String key1 = "user1@test.com";
        String key2 = "user2@test.com";

        rateLimiterService.tryConsume(key1);
        rateLimiterService.tryConsume(key1);
        rateLimiterService.tryConsume(key1);

        assertTrue(rateLimiterService.tryConsume(key2));
    }

    @Test
    void tryConsume_ShouldReturnFalse_WhenDifferentKeysExceedTheirOwnLimit() {
        String key1 = "user1@test.com";
        String key2 = "user2@test.com";

        rateLimiterService.tryConsume(key1);
        rateLimiterService.tryConsume(key1);
        rateLimiterService.tryConsume(key1);
        assertFalse(rateLimiterService.tryConsume(key1));

        rateLimiterService.tryConsume(key2);
        rateLimiterService.tryConsume(key2);
        rateLimiterService.tryConsume(key2);
        assertFalse(rateLimiterService.tryConsume(key2));
    }

    @Test
    void tryConsume_ShouldReuseSameBucket_WhenSameKeyCalledMultipleTimes() {
        String key = "user@test.com";

        rateLimiterService.tryConsume(key);
        rateLimiterService.tryConsume(key);

        assertTrue(rateLimiterService.tryConsume(key));
        assertFalse(rateLimiterService.tryConsume(key));
    }

    // ── Bloqueo de login (5 fallos -> 15 min) ────────────────────────────────

    private static class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T10:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private void fail(RateLimiterService service, String key, int times) {
        for (int i = 0; i < times; i++) {
            service.recordFailure(key);
        }
    }

    @Test
    void isBlocked_ShouldReturnFalse_WhenFourFailures() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String key = "ana@test.com|1.1.1.1";

        fail(service, key, 4);

        assertFalse(service.isBlocked(key));
    }

    @Test
    void isBlocked_ShouldReturnTrue_WhenFiveFailures() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String key = "ana@test.com|1.1.1.1";

        fail(service, key, 5);

        assertTrue(service.isBlocked(key));
    }

    @Test
    void isBlocked_ShouldNotAffectOtherKeys_WhenOneKeyIsBlocked() {
        RateLimiterService service = new RateLimiterService(new MutableClock());

        fail(service, "ana@test.com|1.1.1.1", 5);

        assertFalse(service.isBlocked("otra@test.com|1.1.1.1"));
        assertFalse(service.isBlocked("ana@test.com|2.2.2.2"));
    }

    @Test
    void isBlocked_ShouldStayTrueUntilFifteenMinutesPass_ThenReturnFalse() {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        String key = "ana@test.com|1.1.1.1";
        fail(service, key, 5);

        clock.advance(Duration.ofMinutes(14).plusSeconds(59));
        assertTrue(service.isBlocked(key));

        clock.advance(Duration.ofSeconds(2));
        assertFalse(service.isBlocked(key));
    }

    @Test
    void isBlocked_ShouldStartFromZeroFailures_AfterBlockExpires() {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        String key = "ana@test.com|1.1.1.1";
        fail(service, key, 5);
        clock.advance(Duration.ofMinutes(16));

        fail(service, key, 4);

        assertFalse(service.isBlocked(key));
    }

    @Test
    void reset_ShouldClearFailureCount() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String key = "ana@test.com|1.1.1.1";
        fail(service, key, 4);

        service.reset(key);
        fail(service, key, 4);

        assertFalse(service.isBlocked(key));
    }
}
