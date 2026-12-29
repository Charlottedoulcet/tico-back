package com.femcoders.tico.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.Properties;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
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
import com.femcoders.tico.service.ActivationService;
import com.femcoders.tico.repository.ActivationTokenRepository;
import com.femcoders.tico.repository.UserRepository;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

// application.properties fixes the PostgreSQL dialect, whose row lock syntax H2 does not know.
@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EmailFailureLoggingIT {

    private static final java.util.concurrent.atomic.AtomicInteger NEXT_ADDRESS =
            new java.util.concurrent.atomic.AtomicInteger();
    // One address per test: the shared limit of emails per account lasts for the whole application context.
    private String address;

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private ActivationTokenRepository tokenRepository;
    @Autowired private ActivationService activationService;
    @Autowired private TransactionTemplate transactionTemplate;

    @MockitoBean private JavaMailSenderImpl mailSender;

    private Logger root;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void attachAppender() {
        address = "\"user name\"@test" + NEXT_ADDRESS.incrementAndGet() + ".com";
        root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        appender = new ListAppender<>();
        appender.start();
        root.addAppender(appender);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        doThrow(new MailSendException("Mail server failure",
                new MessagingException("550 rejected " + address + ": unknown"))).when(mailSender)
                .send(any(MimeMessage.class));
    }

    @AfterEach
    void detachAppender() {
        root.detachAppender(appender);
        // These tests commit (the mail goes out after commit), so they clean up after themselves.
        tokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    // The mail is sent after commit on another thread: wait for the failure to be logged.
    private void awaitErrorLog() {
        await().atMost(java.time.Duration.ofSeconds(5))
                .until(() -> appender.list.stream().anyMatch(e -> e.getLevel() == Level.ERROR));
    }

    private List<String> allLogsWithStackTraces() {
        return appender.list.stream()
                .map(e -> e.getFormattedMessage()
                        + (e.getThrowableProxy() == null ? "" : " " + ThrowableProxyUtil.asString(e.getThrowableProxy())))
                .toList();
    }

    private void saveUser(boolean active) {
        User user = new User();
        user.setName("Test User");
        user.setEmail(address);
        user.setPasswordHash("hashed_temp");
        user.setIsActive(active);
        userRepository.save(user);
    }

    private ActivationToken savePending(TokenType type) {
        ActivationToken token = new ActivationToken();
        token.setUser(userRepository.findByEmailIgnoreCase(address).orElseThrow());
        token.setCode("old-hash");
        token.setType(type);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(30));
        return tokenRepository.save(token);
    }

    private void postEmailRequest(String url) throws Exception {
        mockMvc.perform(post(url)
                .with(csrf())
                .with(request -> {
                    request.setRemoteAddr("10.9.0." + NEXT_ADDRESS.incrementAndGet());
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + address.replace("\"", "\\\"") + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void should_not_log_address_in_any_log_when_activation_resend_email_fails() throws Exception {
        saveUser(false);

        postEmailRequest("/api/activation/resend");
        awaitErrorLog();

        assertThat(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(
                address, TokenType.ACTIVATION)).isPresent();

        assertThat(appender.list.stream().filter(e -> e.getLevel() == Level.ERROR)).hasSize(1);
        assertThat(appender.list).anyMatch(e -> e.getLevel() == Level.ERROR);
        assertThat(allLogsWithStackTraces()).anyMatch(l -> l.contains("550 rejected"));
        assertThat(allLogsWithStackTraces()).noneMatch(l -> l.contains("user name"));
    }

    @Test
    void should_not_log_address_in_any_log_when_password_reset_email_fails() throws Exception {
        saveUser(true);
        ActivationToken old = savePending(TokenType.RESET);

        postEmailRequest("/api/auth/password/request");
        awaitErrorLog();

        assertThat(tokenRepository.findById(old.getId()).orElseThrow().isUsed()).isTrue();
        assertThat(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(
                address, TokenType.RESET).orElseThrow().getId()).isNotEqualTo(old.getId());

        assertThat(appender.list.stream().filter(e -> e.getLevel() == Level.ERROR)).hasSize(1);
        assertThat(appender.list).anyMatch(e -> e.getLevel() == Level.ERROR);
        assertThat(allLogsWithStackTraces()).anyMatch(l -> l.contains("550 rejected"));
        assertThat(allLogsWithStackTraces()).noneMatch(l -> l.contains("user name"));
    }

    @Test
    void should_not_log_address_when_sending_fails_with_an_unexpected_runtime_error() throws Exception {
        saveUser(true);
        when(mailSender.createMimeMessage()).thenThrow(new IllegalStateException("no session for " + address));

        postEmailRequest("/api/auth/password/request");
        awaitErrorLog();

        assertThat(allLogsWithStackTraces()).anyMatch(l -> l.contains("IllegalStateException"));
        assertThat(allLogsWithStackTraces()).noneMatch(l -> l.contains("user name"));
    }

    @Test
    void should_send_the_email_after_commit_when_the_request_succeeds() throws Exception {
        saveUser(false);
        doNothing().when(mailSender).send(any(MimeMessage.class));

        postEmailRequest("/api/activation/resend");

        verify(mailSender, timeout(5000)).send(any(MimeMessage.class));
    }

    @Test
    void should_answer_resend_without_waiting_for_a_blocked_mail_sender() throws Exception {
        saveUser(false);
        assertAnswersWhileSendIsBlocked("/api/activation/resend", TokenType.ACTIVATION);
    }

    @Test
    void should_answer_reset_without_waiting_for_a_blocked_mail_sender() throws Exception {
        saveUser(true);
        assertAnswersWhileSendIsBlocked("/api/auth/password/request", TokenType.RESET);
    }

    private void assertAnswersWhileSendIsBlocked(String url, TokenType type) throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(i -> {
            entered.countDown();
            release.await();
            return null;
        }).when(mailSender).send(any(MimeMessage.class));
        try {
            Assertions.assertTimeoutPreemptively(Duration.ofSeconds(5), () -> postEmailRequest(url));

            // The send did start, and it is still blocked while the answer is already back.
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(release.getCount()).isEqualTo(1);
            assertThat(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(
                    address, type)).isPresent();
        } finally {
            release.countDown();
        }
    }

    @Test
    void should_send_no_email_when_the_transaction_rolls_back() {
        saveUser(false);

        transactionTemplate.executeWithoutResult(status -> {
            activationService.resendCode(address);
            status.setRollbackOnly();
        });

        verify(mailSender, after(500).never()).send(any(MimeMessage.class));
        assertThat(tokenRepository.findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc(
                address, TokenType.ACTIVATION)).isEmpty();
    }
}
