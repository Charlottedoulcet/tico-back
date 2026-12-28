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

    @Test
    void isBlocked_ShouldUseRollingWindow_WhenFailuresAreSpreadOverFifteenMinutes() {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        String key = "ana@test.com|1.1.1.1";

        service.recordFailure(key);
        clock.advance(Duration.ofMinutes(14));
        fail(service, key, 3);
        clock.advance(Duration.ofMinutes(1));
        service.recordFailure(key);

        assertTrue(service.isBlocked(key));
    }

    @Test
    void isBlocked_ShouldReturnFalse_WhenOldFailuresLeftTheRollingWindow() {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        String key = "ana@test.com|1.1.1.1";

        fail(service, key, 4);
        clock.advance(Duration.ofMinutes(16));
        service.recordFailure(key);

        assertFalse(service.isBlocked(key));
    }

    @Test
    void tryAcquireLoginAttempt_ShouldRefuseSixthAttempt_WhenFiveAreStillRunning() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String key = "ana@test.com|1.1.1.1";

        for (int i = 0; i < 5; i++) {
            assertTrue(service.tryAcquireLoginAttempt(key));
        }

        assertFalse(service.tryAcquireLoginAttempt(key));
    }

    @Test
    void tryAcquireLoginAttempt_ShouldAdmitAgain_WhenRunningAttemptIsReleased() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String key = "ana@test.com|1.1.1.1";
        for (int i = 0; i < 5; i++) {
            service.tryAcquireLoginAttempt(key);
        }

        service.release(key);

        assertTrue(service.tryAcquireLoginAttempt(key));
    }

    @Test
    void tryAcquireLoginAttempt_ShouldAdmitAtMostFive_WhenCalledConcurrently() throws Exception {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        int threads = 40;
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.List<java.util.concurrent.Future<Boolean>> results = new java.util.ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                start.await();
                return service.tryAcquireLoginAttempt("ana@test.com|1.1.1.1");
            }));
        }
        start.countDown();
        int admitted = 0;
        for (java.util.concurrent.Future<Boolean> result : results) {
            if (result.get()) {
                admitted++;
            }
        }
        pool.shutdown();

        org.junit.jupiter.api.Assertions.assertEquals(5, admitted);
    }

    @Test
    void reset_ShouldNotClearBlock_WhenKeyIsAlreadyBlocked() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String key = "ana@test.com|1.1.1.1";
        fail(service, key, 5);

        service.reset(key);

        assertTrue(service.isBlocked(key));
    }

    @Test
    void tryAcquireLoginAttempt_ShouldKeepStoreBounded_WhenManyDistinctKeysFail() throws Exception {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        for (int i = 0; i < 10_050; i++) {
            String key = "user" + i + "@test.com|1.1.1.1";
            service.tryAcquireLoginAttempt(key);
            service.recordFailure(key);
        }

        java.lang.reflect.Field field = RateLimiterService.class.getDeclaredField("loginStates");
        field.setAccessible(true);
        org.junit.jupiter.api.Assertions.assertTrue(((java.util.Map<?, ?>) field.get(service)).size() <= 10_000);
    }

    @Test
    void tryAcquireIpAttempt_ShouldBlockIpAfterTwentyFailuresAcrossEmails() {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        for (int i = 0; i < 20; i++) {
            assertTrue(service.tryAcquireIpAttempt("1.1.1.1"));
            service.recordIpFailure("1.1.1.1");
        }

        assertFalse(service.tryAcquireIpAttempt("1.1.1.1"));
        assertTrue(service.tryAcquireIpAttempt("2.2.2.2"));

        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        assertTrue(service.tryAcquireIpAttempt("1.1.1.1"));
    }

    @Test
    void releaseIpAttempt_ShouldNotClearIpFailures() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        for (int i = 0; i < 19; i++) {
            service.tryAcquireIpAttempt("1.1.1.1");
            service.recordIpFailure("1.1.1.1");
        }
        service.tryAcquireIpAttempt("1.1.1.1");
        service.releaseIpAttempt("1.1.1.1");
        service.tryAcquireIpAttempt("1.1.1.1");
        service.recordIpFailure("1.1.1.1");

        assertFalse(service.tryAcquireIpAttempt("1.1.1.1"));
    }

    @Test
    void eviction_ShouldNeverDropABlockThatHasNotExpired() throws Exception {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String blocked = "victim@test.com|9.9.9.9";
        for (int i = 0; i < 5; i++) {
            service.tryAcquireLoginAttempt(blocked);
            service.recordFailure(blocked);
        }
        for (int i = 0; i < 10_050; i++) {
            String key = "user" + i + "@test.com|1.1.1.1";
            service.tryAcquireLoginAttempt(key);
            service.recordFailure(key);
        }

        assertTrue(service.isBlocked(blocked));
        assertFalse(service.tryAcquireLoginAttempt(blocked));
    }
}
