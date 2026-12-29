package com.femcoders.tico.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.femcoders.tico.exception.RateLimitException;

class VerificationGateTest {

    @Test
    void should_run_the_confirmation_when_a_place_is_free() {
        VerificationGate gate = new VerificationGate(1, Duration.ZERO);
        AtomicInteger runs = new AtomicInteger();

        gate.run(runs::incrementAndGet);

        assertEquals(1, runs.get());
    }

    @Test
    void should_refuse_without_running_when_every_place_is_taken() {
        VerificationGate gate = new VerificationGate(1, Duration.ZERO);
        AtomicInteger refusedRuns = new AtomicInteger();

        gate.run(() -> assertThrows(RateLimitException.class, () -> gate.run(refusedRuns::incrementAndGet)));

        assertEquals(0, refusedRuns.get());
    }

    @Test
    void should_free_the_place_when_the_confirmation_fails() {
        VerificationGate gate = new VerificationGate(1, Duration.ZERO);

        assertThrows(IllegalStateException.class, () -> gate.run(() -> {
            throw new IllegalStateException("boom");
        }));

        AtomicInteger runs = new AtomicInteger();
        gate.run(runs::incrementAndGet);
        assertEquals(1, runs.get());
    }

    @Test
    void should_refuse_and_keep_the_interrupt_flag_when_the_wait_is_interrupted() {
        VerificationGate gate = new VerificationGate(1, Duration.ofSeconds(5));
        AtomicInteger runs = new AtomicInteger();

        gate.run(() -> {
            Thread.currentThread().interrupt();
            assertThrows(RateLimitException.class, () -> gate.run(runs::incrementAndGet));
            assertEquals(true, Thread.interrupted());
        });

        assertEquals(0, runs.get());
    }
}
