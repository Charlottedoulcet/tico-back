package com.femcoders.tico.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.AfterEach;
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

import com.femcoders.tico.entity.User;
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
    private static final String ADDRESS = "\"user name\"@test.com";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private ActivationTokenRepository tokenRepository;

    @MockitoBean private JavaMailSenderImpl mailSender;

    private Logger root;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void attachAppender() {
        root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        appender = new ListAppender<>();
        appender.start();
        root.addAppender(appender);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        doThrow(new MailSendException("Mail server failure",
                new MessagingException("550 rejected " + ADDRESS + ": unknown"))).when(mailSender)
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
        user.setEmail(ADDRESS);
        user.setPasswordHash("hashed_temp");
        user.setIsActive(active);
        userRepository.save(user);
    }

    private void postEmailRequest(String url) throws Exception {
        mockMvc.perform(post(url)
                .with(csrf())
                .with(request -> {
                    request.setRemoteAddr("10.9.0." + NEXT_ADDRESS.incrementAndGet());
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"\\\"user name\\\"@test.com\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void should_not_log_address_in_any_log_when_activation_resend_email_fails() throws Exception {
        saveUser(false);

        postEmailRequest("/api/activation/resend");
        awaitErrorLog();

        assertThat(appender.list.stream().filter(e -> e.getLevel() == Level.ERROR)).hasSize(1);
        assertThat(appender.list).anyMatch(e -> e.getLevel() == Level.ERROR);
        assertThat(allLogsWithStackTraces()).anyMatch(l -> l.contains("550 rejected"));
        assertThat(allLogsWithStackTraces()).noneMatch(l -> l.contains("user name"));
    }

    @Test
    void should_not_log_address_in_any_log_when_password_reset_email_fails() throws Exception {
        saveUser(true);

        postEmailRequest("/api/auth/password/request");
        awaitErrorLog();

        assertThat(appender.list.stream().filter(e -> e.getLevel() == Level.ERROR)).hasSize(1);
        assertThat(appender.list).anyMatch(e -> e.getLevel() == Level.ERROR);
        assertThat(allLogsWithStackTraces()).anyMatch(l -> l.contains("550 rejected"));
        assertThat(allLogsWithStackTraces()).noneMatch(l -> l.contains("user name"));
    }

    @Test
    void should_not_log_address_when_sending_fails_with_an_unexpected_runtime_error() throws Exception {
        saveUser(true);
        when(mailSender.createMimeMessage()).thenThrow(new IllegalStateException("no session for " + ADDRESS));

        postEmailRequest("/api/auth/password/request");
        awaitErrorLog();

        assertThat(allLogsWithStackTraces()).anyMatch(l -> l.contains("IllegalStateException"));
        assertThat(allLogsWithStackTraces()).noneMatch(l -> l.contains("user name"));
    }
}
