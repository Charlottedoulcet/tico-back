package com.femcoders.tico.scheduler;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.femcoders.tico.repository.ActivationTokenRepository;

@ExtendWith(MockitoExtension.class)
class TokenCleanupSchedulerTest {

    @Mock
    private ActivationTokenRepository activationTokenRepository;

    @InjectMocks
    private TokenCleanupScheduler tokenCleanupScheduler;

    @Nested
    class CleanExpiredTokens {

        @Test
        void happyPath_tokensFound_deletesThemInOneCall() {
            when(activationTokenRepository.deleteUsedOrExpired(any(LocalDateTime.class))).thenReturn(7);

            tokenCleanupScheduler.cleanExpiredTokens();

            verify(activationTokenRepository).deleteUsedOrExpired(any(LocalDateTime.class));
            verify(activationTokenRepository, never()).deleteAll(any());
            verify(activationTokenRepository, never()).deleteAll();
        }

        @Test
        void happyPath_noTokensFound_stillCallsTheDeleteOnce() {
            when(activationTokenRepository.deleteUsedOrExpired(any(LocalDateTime.class))).thenReturn(0);

            tokenCleanupScheduler.cleanExpiredTokens();

            verify(activationTokenRepository).deleteUsedOrExpired(any(LocalDateTime.class));
            verify(activationTokenRepository, never()).deleteAll(any());
        }
    }
}
