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

    private boolean acquire(RateLimiterService service, String key) {
        return service.tryAcquireLoginAttempt(key.substring(key.indexOf('|') + 1), key);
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
            acquire(service, key);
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
    void eviction_ShouldNeverDropABlockThatHasNotExpired() throws Exception {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String blocked = "victim@test.com|9.9.9.9";
        for (int i = 0; i < 5; i++) {
            acquire(service, blocked);
            service.recordFailure(blocked);
        }
        for (int i = 0; i < 10_050; i++) {
            String key = "user" + i + "@test.com|1.1.1.1";
            acquire(service, key);
            service.recordFailure(key);
        }

        assertTrue(service.isBlocked(blocked));
        assertFalse(acquire(service, blocked));
    }

    @Test
    void tryAcquireLoginAttempt_ShouldNotCountAdmittedAttemptsAsFailures() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String key = "ana@test.com|1.1.1.1";

        for (int i = 0; i < 30; i++) {
            assertTrue(acquire(service, key));
        }
        assertTrue(service.tryAcquireIpAttempt("1.1.1.1"));
        assertFalse(service.isBlocked(key));
    }

    @Test
    void lockClient_ShouldMakeASecondAttemptOfTheSameClientWaitUntilTheFirstEnds() throws Exception {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        java.util.concurrent.atomic.AtomicBoolean entered = new java.util.concurrent.atomic.AtomicBoolean();
        service.lockClient("1.1.1.1");
        Thread other = new Thread(() -> {
            service.lockClient("1.1.1.1");
            entered.set(true);
            service.unlockClient("1.1.1.1");
        });
        other.start();
        while (other.getState() != Thread.State.WAITING) {
            Thread.onSpinWait();
        }

        assertFalse(entered.get());
        service.unlockClient("1.1.1.1");
        other.join();
        assertTrue(entered.get());
    }

    @Test
    void unlockClient_ShouldDoNothing_WhenTheLockIsNotHeld() {
        RateLimiterService service = new RateLimiterService(new MutableClock());

        service.unlockClient("1.1.1.1");
    }

    @Test
    void store_ShouldKeepUnexpiredCounters_AndRefuseNewKeys_WhenFull() throws Exception {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String target = "target@test.com|1.1.1.1";
        fail(service, target, 4);
        service.recordIpFailure("1.1.1.1");
        for (int i = 0; i < 10_000; i++) {
            String key = "user" + i + "@test.com|2.2.2.2";
            if (acquire(service, key)) {
                service.recordFailure(key);
            }
        }

        assertFalse(acquire(service, "new@test.com|3.3.3.3"));
        assertFalse(service.tryAcquireIpAttempt("3.3.3.3"));
        assertTrue(acquire(service, target));
        service.recordFailure(target);
        assertTrue(service.isBlocked(target));
    }

    @Test
    void store_ShouldAdmitNewKeysAgain_WhenExpiredEntriesAreFreed() {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        for (int i = 0; i < 10_000; i++) {
            String key = "user" + i + "@test.com|2.2.2.2";
            acquire(service, key);
            service.recordFailure(key);
        }
        assertFalse(acquire(service, "new@test.com|3.3.3.3"));

        clock.advance(Duration.ofMinutes(16));

        assertTrue(acquire(service, "new@test.com|3.3.3.3"));
    }

    @Test
    void tryAcquireLoginAttempt_ShouldReserveBothCounters_SoTheFailureOfAnAdmittedAttemptIsKept() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        for (int i = 0; i < 9_997; i++) {
            String other = "user" + i + "@test.com|2.2.2.2";
            acquire(service, other);
            service.recordFailure(other);
        }
        String key = "new@test.com|3.3.3.3";

        assertTrue(service.tryAcquireLoginAttempt("3.3.3.3", key));
        assertFalse(service.tryAcquireLoginAttempt("4.4.4.4", "other@test.com|4.4.4.4"));
        service.recordIpFailure("3.3.3.3");
        fail(service, key, 5);

        assertTrue(service.isBlocked(key));
    }

    @Test
    void tryAcquireLoginAttempt_ShouldRefuseAndReserveNothing_WhenOnlyOneSlotIsFree() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        for (int i = 0; i < 9_998; i++) {
            String other = "user" + i + "@test.com|2.2.2.2";
            acquire(service, other);
            service.recordFailure(other);
        }

        assertFalse(service.tryAcquireLoginAttempt("3.3.3.3", "new@test.com|3.3.3.3"));
        assertTrue(service.tryAcquireIpAttempt("3.3.3.3"));
    }

    // ── Buckets de email acotados ────────────────────────────────────────────

    @Test
    void tryConsume_ShouldRefill_WhenFifteenMinutesPass() {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        for (int i = 0; i < 3; i++) {
            assertTrue(service.tryConsume("ana@test.com"));
        }
        assertFalse(service.tryConsume("ana@test.com"));

        clock.advance(Duration.ofMinutes(15).plusSeconds(1));

        assertTrue(service.tryConsume("ana@test.com"));
    }

    @Test
    void tryConsume_ShouldRefuseNewKeys_WhenTooManyDistinctKeysAskInOneWindow() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        for (int i = 0; i < 1_000; i++) {
            assertTrue(service.tryConsume("user" + i + "@test.com"));
        }

        assertFalse(service.tryConsume("another@test.com"));
        assertTrue(service.tryConsume("user0@test.com"));
    }

    @Test
    void tryConsume_ShouldAllowNewKeysAgain_WhenTheWindowPasses() {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        for (int i = 0; i < 1_000; i++) {
            service.tryConsume("user" + i + "@test.com");
        }

        clock.advance(Duration.ofMinutes(15).plusSeconds(1));

        assertTrue(service.tryConsume("another@test.com"));
    }

    @Test
    void tryConsume_ShouldKeepBucketStoreBounded_AndDropOnlyRefilledBuckets() throws Exception {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        for (int round = 0; round < 12; round++) {
            for (int i = 0; i < 1_000; i++) {
                service.tryConsume("round" + round + "-user" + i + "@test.com");
            }
            clock.advance(Duration.ofMinutes(16));
        }

        java.lang.reflect.Field field = RateLimiterService.class.getDeclaredField("buckets");
        field.setAccessible(true);
        assertTrue(((java.util.Map<?, ?>) field.get(service)).size() <= 10_000);
        assertTrue(service.tryConsume("fresh@test.com"));
    }
}
