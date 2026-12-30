package com.femcoders.tico.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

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

    // ── Bloqueo de login (5 intentos -> 15 min) ──────────────────────────────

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

    private void attempts(RateLimiterService service, String ip, String key, int times) {
        for (int i = 0; i < times; i++) {
            assertTrue(service.tryLoginAttempt(ip, key));
        }
    }

    @Test
    void tryLoginAttempt_ShouldAllowFiveAttemptsAndRefuseTheSixth() {
        RateLimiterService service = new RateLimiterService(new MutableClock());

        attempts(service, "1.1.1.1", "ana@test.com|1.1.1.1", 5);

        assertFalse(service.tryLoginAttempt("1.1.1.1", "ana@test.com|1.1.1.1"));
    }

    @Test
    void tryLoginAttempt_ShouldNotAffectOtherKeys_WhenOneKeyIsBlocked() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        attempts(service, "1.1.1.1", "ana@test.com|1.1.1.1", 5);

        assertTrue(service.tryLoginAttempt("1.1.1.1", "otra@test.com|1.1.1.1"));
        assertTrue(service.tryLoginAttempt("2.2.2.2", "ana@test.com|2.2.2.2"));
    }

    @Test
    void tryLoginAttempt_ShouldStayRefusedUntilFifteenMinutesPass() {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        String key = "ana@test.com|1.1.1.1";
        attempts(service, "1.1.1.1", key, 5);

        clock.advance(Duration.ofMinutes(14).plusSeconds(59));
        assertFalse(service.tryLoginAttempt("1.1.1.1", key));

        clock.advance(Duration.ofSeconds(2));
        assertTrue(service.tryLoginAttempt("1.1.1.1", key));
    }

    @Test
    void tryLoginAttempt_ShouldBlockFifteenMinutesFromTheFifthAttempt() {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        String key = "ana@test.com|1.1.1.1";
        attempts(service, "1.1.1.1", key, 4);
        clock.advance(Duration.ofMinutes(10));
        attempts(service, "1.1.1.1", key, 1);

        clock.advance(Duration.ofMinutes(14));

        assertFalse(service.tryLoginAttempt("1.1.1.1", key));
    }

    @Test
    void loginSucceeded_ShouldClearTheCount() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String key = "ana@test.com|1.1.1.1";
        attempts(service, "1.1.1.1", key, 4);
        int attempt = service.countLoginAttempt("1.1.1.1", key);

        service.loginSucceeded("1.1.1.1", key, attempt);

        attempts(service, "1.1.1.1", key, 5);
        assertFalse(service.tryLoginAttempt("1.1.1.1", key));
    }

    @Test
    void tryLoginAttempt_ShouldBlockAnIpAfterTwentyAttemptsAcrossEmails() {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        for (int i = 0; i < 20; i++) {
            assertTrue(service.tryLoginAttempt("1.1.1.1", "user" + i + "@test.com|1.1.1.1"));
        }

        assertFalse(service.tryLoginAttempt("1.1.1.1", "fresh@test.com|1.1.1.1"));
        assertTrue(service.tryLoginAttempt("2.2.2.2", "fresh@test.com|2.2.2.2"));

        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        assertTrue(service.tryLoginAttempt("1.1.1.1", "fresh@test.com|1.1.1.1"));
    }

    @Test
    void tryLoginAttempt_ShouldCountOnlyTheIp_WhenThereIsNoKey() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        for (int i = 0; i < 20; i++) {
            assertTrue(service.tryLoginAttempt("1.1.1.1", null));
        }

        assertFalse(service.tryLoginAttempt("1.1.1.1", null));
    }

    @Test
    void loginSucceeded_ShouldGiveTheAttemptBackToTheIp_WhileTheLimitIsNotReached() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        for (int i = 0; i < 18; i++) {
            assertTrue(service.tryLoginAttempt("1.1.1.1", null));
        }
        int attempt = service.countLoginAttempt("1.1.1.1", "ana@test.com|1.1.1.1");

        service.loginSucceeded("1.1.1.1", "ana@test.com|1.1.1.1", attempt);

        assertTrue(service.tryLoginAttempt("1.1.1.1", null));
        assertTrue(service.tryLoginAttempt("1.1.1.1", null));
        assertFalse(service.tryLoginAttempt("1.1.1.1", null));
    }

    @Test
    void loginSucceeded_ShouldNotLiftAnIpBlock_WhenItCompletesAfterTheTwentiethAttempt() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        int attempt = service.countLoginAttempt("1.1.1.1", "ana@test.com|1.1.1.1");
        for (int i = 0; i < 19; i++) {
            assertTrue(service.tryLoginAttempt("1.1.1.1", null));
        }

        service.loginSucceeded("1.1.1.1", "ana@test.com|1.1.1.1", attempt);

        assertFalse(service.tryLoginAttempt("1.1.1.1", null));
    }

    @Test
    void loginSucceeded_ShouldNotLiftABlock_WhenOtherAttemptsBlockedTheKeyMeanwhile() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String key = "ana@test.com|1.1.1.1";
        int attempt = service.countLoginAttempt("1.1.1.1", key); // the login that is still authenticating
        attempts(service, "1.1.1.1", key, 4);
        assertFalse(service.tryLoginAttempt("1.1.1.1", key));

        service.loginSucceeded("1.1.1.1", key, attempt);

        assertFalse(service.tryLoginAttempt("1.1.1.1", key));
    }

    @Test
    void loginSucceeded_ShouldNotLiftABlock_WhenOtherAttemptsReachedTheLimitMeanwhile() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String key = "ana@test.com|1.1.1.1";
        int attempt = service.countLoginAttempt("1.1.1.1", key); // the login that is still authenticating
        attempts(service, "1.1.1.1", key, 4); // the counter is at 5, no refused attempt yet

        service.loginSucceeded("1.1.1.1", key, attempt);

        assertFalse(service.tryLoginAttempt("1.1.1.1", key));
    }

    @Test
    void loginSucceeded_ShouldClearTheCount_WhenTheSuccessfulLoginWasTheFifthAttempt() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        String key = "ana@test.com|1.1.1.1";
        attempts(service, "1.1.1.1", key, 4);
        int attempt = service.countLoginAttempt("1.1.1.1", key);

        service.loginSucceeded("1.1.1.1", key, attempt);

        attempts(service, "1.1.1.1", key, 5);
        assertFalse(service.tryLoginAttempt("1.1.1.1", key));
    }

    @Test
    void tryLoginAttempt_ShouldCreateNoCounters_WhenTheIpIsBlocked() throws Exception {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        for (int i = 0; i < 20; i++) {
            service.tryLoginAttempt("1.1.1.1", null);
        }
        java.lang.reflect.Field field = RateLimiterService.class.getDeclaredField("counters");
        field.setAccessible(true);
        int before = ((java.util.Map<?, ?>) field.get(service)).size();

        for (int i = 0; i < 100; i++) {
            assertFalse(service.tryLoginAttempt("1.1.1.1", "user" + i + "@test.com|1.1.1.1"));
        }

        org.junit.jupiter.api.Assertions.assertEquals(before, ((java.util.Map<?, ?>) field.get(service)).size());
    }

    @Test
    void tryLoginAttempt_ShouldRefuseExactlyAfterFive_WhenAttemptsRunAtTheSameTime() throws Exception {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        AtomicInteger allowed = new AtomicInteger();
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(16);
        try {
            java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
            java.util.List<java.util.concurrent.Future<?>> results = new java.util.ArrayList<>();
            for (int i = 0; i < 40; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    if (service.tryLoginAttempt("1.1.1.1", "ana@test.com|1.1.1.1")) {
                        allowed.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (java.util.concurrent.Future<?> result : results) {
                result.get();
            }
        } finally {
            pool.shutdown();
        }

        org.junit.jupiter.api.Assertions.assertEquals(5, allowed.get());
    }

    // ── Emails: reinicio, límite por dirección y limpieza ────────────────────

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
    void tryConsume_ShouldRefuseNewCounters_AfterTwentyFromTheSameAddress() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        org.springframework.mock.web.MockHttpServletRequest request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setRemoteAddr("1.1.1.1");
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(request));
        try {
            for (int i = 0; i < 20; i++) {
                assertTrue(service.tryConsume("user" + i + "@test.com"));
            }

            assertFalse(service.tryConsume("another@test.com"));
            assertTrue(service.tryConsume("user0@test.com"));

            request.setRemoteAddr("2.2.2.2");
            assertTrue(service.tryConsume("another@test.com"));
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void tryConsume_ShouldChargeOneAddressSlotPerEmail_WhateverKeysAlreadyExist() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        service.tryConsume("reset-request ana@test.com"); // no address yet: creates no slot
        org.springframework.mock.web.MockHttpServletRequest request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setRemoteAddr("1.1.1.1");
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(request));
        try {
            for (int i = 0; i < 19; i++) {
                assertTrue(service.tryConsume("user" + i + "@test.com"));
            }
            // Three keys of the same email, one of them already existing, use one slot together.
            assertTrue(service.tryConsume("reset-request ana@test.com"));
            assertTrue(service.tryConsume("resend-request ana@test.com"));
            assertTrue(service.tryConsume("ana@test.com"));

            assertFalse(service.tryConsume("another@test.com"));
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void tryConsume_ShouldCountEmailsContainingAPipeAsDifferentEmails() {
        RateLimiterService service = new RateLimiterService(new MutableClock());
        org.springframework.mock.web.MockHttpServletRequest request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setRemoteAddr("9.9.9.9");
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(request));
        try {
            for (int i = 0; i < 20; i++) {
                assertTrue(service.tryConsume("reset-request a" + i + "|x@test.com"));
            }

            assertFalse(service.tryConsume("reset-request b|x@test.com"));
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void tryConsume_ShouldChargeOneSlot_WhenTheSameEmailArrivesAtTheSameTime() throws Exception {
        org.springframework.mock.web.MockHttpServletRequest request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setRemoteAddr("9.9.9.9");
        var attributes = new org.springframework.web.context.request.ServletRequestAttributes(request);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(32);
        try {
            for (int round = 0; round < 200; round++) {
                RateLimiterService service = new RateLimiterService(new MutableClock());
                var start = new java.util.concurrent.CountDownLatch(1);
                java.util.List<java.util.concurrent.Future<?>> calls = new java.util.ArrayList<>();
                for (int i = 0; i < 32; i++) {
                    calls.add(pool.submit(() -> {
                        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(attributes);
                        start.await();
                        return service.tryConsume("same@test.com");
                    }));
                }
                start.countDown();
                for (var call : calls) {
                    call.get();
                }
                org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(attributes);
                for (int i = 0; i < 19; i++) {
                    assertTrue(service.tryConsume("other" + i + "@test.com"), "round " + round);
                }
                org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
            }
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
            pool.shutdownNow();
        }
    }

    @Test
    void removeExpired_ShouldDropOnlyExpiredCounters() {
        MutableClock clock = new MutableClock();
        RateLimiterService service = new RateLimiterService(clock);
        String blocked = "ana@test.com|1.1.1.1";
        attempts(service, "1.1.1.1", blocked, 5);
        clock.advance(Duration.ofMinutes(10));
        attempts(service, "2.2.2.2", "otra@test.com|2.2.2.2", 5);
        clock.advance(Duration.ofMinutes(6));

        service.removeExpired();

        assertTrue(service.tryLoginAttempt("1.1.1.1", blocked));
        assertFalse(service.tryLoginAttempt("2.2.2.2", "otra@test.com|2.2.2.2"));
    }
}
