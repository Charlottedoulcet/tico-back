package com.femcoders.tico.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.repository.ActivationTokenRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.service.ActivationService;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

/**
 * Not @Transactional on purpose: the mail goes out AFTER_COMMIT, so the requests must really commit.
 * The mail sender is a mock that fails or blocks.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MailAfterCommitIT {

    private static final AtomicInteger NEXT = new AtomicInteger();

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private ActivationTokenRepository tokenRepository;
    @Autowired private ActivationService activationService;
    @Autowired private TransactionTemplate transactionTemplate;

    @MockitoBean private JavaMailSenderImpl mailSender;

    private CountDownLatch release;

    @BeforeEach
    void stubMail() {
        release = new CountDownLatch(1);
        when(mailSender.createMimeMessage())
                .thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
    }

    @AfterEach
    void cleanUp() {
        release.countDown();
        tokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    private User saveUser(String email, boolean active) {
        User user = new User();
        user.setName("Test User");
        user.setEmail(email);
        user.setPasswordHash("hashed_temp");
        user.setIsActive(active);
        return userRepository.save(user);
    }

    private ActivationToken savePending(User owner, TokenType type) {
        ActivationToken token = new ActivationToken();
        token.setUser(owner);
        token.setCode("old-hash");
        token.setType(type);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(30));
        return tokenRepository.save(token);
    }

    private void post200(String url, String email) throws Exception {
        int n = NEXT.incrementAndGet();
        mockMvc.perform(post(url)
                .with(csrf())
                .with(request -> {
                    request.setRemoteAddr("10.8." + (n >> 8 & 255) + "." + (n & 255));
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string(""));
    }

    @Test
    void should_return_200_and_keep_the_new_activation_token_when_the_mail_sender_throws() throws Exception {
        saveUser("resend-fail@test.com", false);
        doThrow(new MailSendException("down")).when(mailSender).send(any(MimeMessage.class));

        post200("/api/activation/resend", "resend-fail@test.com");

        verify(mailSender, timeout(5000)).send(any(MimeMessage.class));
        assertThat(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(
                "resend-fail@test.com", TokenType.ACTIVATION)).isPresent();
    }

    @Test
    void should_return_200_keep_the_new_reset_token_and_invalidate_old_ones_when_the_mail_sender_throws()
            throws Exception {
        User user = saveUser("reset-fail@test.com", true);
        ActivationToken old = savePending(user, TokenType.RESET);
        doThrow(new MailSendException("down")).when(mailSender).send(any(MimeMessage.class));

        post200("/api/auth/password/request", "reset-fail@test.com");

        verify(mailSender, timeout(5000)).send(any(MimeMessage.class));
        assertThat(tokenRepository.findById(old.getId()).orElseThrow().isUsed()).isTrue();
        ActivationToken fresh = tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(
                "reset-fail@test.com", TokenType.RESET).orElseThrow();
        assertThat(fresh.getId()).isNotEqualTo(old.getId());
    }

    @Test
    void should_answer_resend_and_reset_without_waiting_for_a_blocked_mail_sender() {
        saveUser("slow-a@test.com", false);
        saveUser("slow-b@test.com", true);
        doAnswer(i -> {
            release.await();
            return null;
        }).when(mailSender).send(any(MimeMessage.class));

        Assertions.assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            post200("/api/activation/resend", "slow-a@test.com");
            post200("/api/auth/password/request", "slow-b@test.com");
        });

        assertThat(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(
                "slow-a@test.com", TokenType.ACTIVATION)).isPresent();
        assertThat(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(
                "slow-b@test.com", TokenType.RESET)).isPresent();
    }

    @Test
    void should_send_the_email_after_commit_when_the_request_succeeds() throws Exception {
        saveUser("ok@test.com", false);

        post200("/api/activation/resend", "ok@test.com");

        verify(mailSender, timeout(5000)).send(any(MimeMessage.class));
    }

    @Test
    void should_send_no_email_when_the_transaction_rolls_back() {
        User user = saveUser("rollback@test.com", false);

        transactionTemplate.executeWithoutResult(status -> {
            activationService.resendCode("rollback@test.com");
            status.setRollbackOnly();
        });

        verify(mailSender, after(500).never()).send(any(MimeMessage.class));
        assertThat(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(
                user.getEmail(), TokenType.ACTIVATION)).isEmpty();
    }
}
