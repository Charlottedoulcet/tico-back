package com.femcoders.tico.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.service.event.ActivationEmailEvent;
import com.femcoders.tico.service.event.PasswordResetEmailEvent;
import com.femcoders.tico.service.event.TicketCreatedEvent;
import com.femcoders.tico.service.event.TicketEmailEvent;
import com.femcoders.tico.utils.EmailTemplateBuilder;

import java.util.List;

@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    @Mock
    private JavaMailSender mailSender;

    @Mock
    private EmailTemplateBuilder tmpl;

    @InjectMocks
    private EmailService emailService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(emailService, "mailFrom", "noreply@tico.com");
    }

    @Nested
    class SendActivationEmail {

        @Test
        void happyPath_sendsEmailWithActivationSubject() throws MessagingException {
            when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
            when(tmpl.wrap(anyString())).thenAnswer(inv -> inv.getArgument(0));
            when(tmpl.code(anyString())).thenReturn("<p>CODE</p>");
            when(tmpl.activationLink(anyString())).thenReturn("http://localhost/activation");

            emailService.sendActivationEmail("user@test.com", "Ana", "123456");

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo("[TICO] Activa tu cuenta");
        }

        @Test
        void sadPath_messagingExceptionIsWrappedInRuntimeException() throws MessagingException {
            MimeMessage mockMsg = mock(MimeMessage.class);
            when(mailSender.createMimeMessage()).thenReturn(mockMsg);
            doThrow(new MessagingException("forced error")).when(mockMsg).setContent(any(Multipart.class));

            assertThatThrownBy(() -> emailService.sendActivationEmail("user@test.com", "Ana", "123456"))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Error al enviar email");
        }
    }

    @Nested
    class SendResetEmail {

        @Test
        void happyPath_sendsEmailWithResetSubject() throws MessagingException {
            when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
            when(tmpl.wrap(anyString())).thenAnswer(inv -> inv.getArgument(0));
            when(tmpl.code(anyString())).thenReturn("<p>CODE</p>");
            when(tmpl.resetLink(anyString())).thenReturn("http://localhost/reset");

            emailService.sendResetEmail("user@test.com", "Ana", "654321");

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo("[TICO] Restablece tu contraseña");
        }

        @Test
        void sadPath_messagingExceptionIsWrappedInRuntimeException() throws MessagingException {
            MimeMessage mockMsg = mock(MimeMessage.class);
            when(mailSender.createMimeMessage()).thenReturn(mockMsg);
            doThrow(new MessagingException("forced error")).when(mockMsg).setContent(any(Multipart.class));

            assertThatThrownBy(() -> emailService.sendResetEmail("user@test.com", "Ana", "654321"))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Error al enviar email");
        }
    }

    @Nested
    class SendTicketCreatedEmail {

        @Test
        void happyPath_sendsEmailWithTicketSubject() throws MessagingException {
            when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
            when(tmpl.wrap(anyString())).thenAnswer(inv -> inv.getArgument(0));
            when(tmpl.cta(anyString())).thenReturn("<a>Ir a TICO</a>");

            emailService.sendTicketCreatedEmail("user@test.com", "Ana", "[TICO-5] Problema VPN");

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo("[TICO-5] Problema VPN");
        }

        @Test
        void sadPath_messagingExceptionIsWrappedInRuntimeException() throws MessagingException {
            MimeMessage mockMsg = mock(MimeMessage.class);
            when(mailSender.createMimeMessage()).thenReturn(mockMsg);
            doThrow(new MessagingException("forced error")).when(mockMsg).setContent(any(Multipart.class));

            assertThatThrownBy(
                    () -> emailService.sendTicketCreatedEmail("user@test.com", "Ana", "[TICO-5] Problema VPN"))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Error al enviar email");
        }
    }

    @Nested
    class SendPriorityChangedEmail {

        @Test
        void happyPath_sendsEmailWithTicketSubject() throws MessagingException {
            when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
            when(tmpl.wrap(anyString())).thenAnswer(inv -> inv.getArgument(0));
            when(tmpl.cta(anyString())).thenReturn("<a>Ir a TICO</a>");

            emailService.sendPriorityChangedEmail("user@test.com", "Ana", "[TICO-5] Problema VPN", "HIGH");

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo("[TICO-5] Problema VPN");
        }
    }

    @Nested
    class SendStatusChangedEmail {

        @Test
        void happyPath_sendsEmailWithTicketSubject() throws MessagingException {
            when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
            when(tmpl.wrap(anyString())).thenAnswer(inv -> inv.getArgument(0));
            when(tmpl.cta(anyString())).thenReturn("<a>Ir a TICO</a>");

            emailService.sendStatusChangedEmail("user@test.com", "Ana", "[TICO-5] Problema VPN", "IN_PROGRESS");

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo("[TICO-5] Problema VPN");
        }
    }

    @Nested
    class SendTicketClosedEmail {

        @Test
        void happyPath_sendsEmailWithTicketSubject() throws MessagingException {
            when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
            when(tmpl.wrap(anyString())).thenAnswer(inv -> inv.getArgument(0));
            when(tmpl.cta(anyString())).thenReturn("<a>Ir a TICO</a>");

            emailService.sendTicketClosedEmail("user@test.com", "Ana", "[TICO-5] Problema VPN", null);

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo("[TICO-5] Problema VPN");
        }
    }

    @Nested
    class SendNewMessageEmail {

        @Test
        void happyPath_sendsEmailWithTicketSubject() throws MessagingException {
            when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
            when(tmpl.wrap(anyString())).thenAnswer(inv -> inv.getArgument(0));
            when(tmpl.cta(anyString())).thenReturn("<a>Ir a TICO</a>");

            emailService.sendNewMessageEmail("user@test.com", "Ana", "[TICO-5] Problema VPN",
                    "Por favor reinicia el equipo.");

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo("[TICO-5] Problema VPN");
        }
    }

    @Nested
    class SendTicketReopenedEmail {

        @Test
        void happyPath_sendsEmailWithTicketSubject() throws MessagingException {
            when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
            when(tmpl.wrap(anyString())).thenAnswer(inv -> inv.getArgument(0));
            when(tmpl.cta(anyString())).thenReturn("<a>Ir a TICO</a>");

            emailService.sendTicketReopenedEmail("user@test.com", "Ana", "[TICO-5] Problema VPN");

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo("[TICO-5] Problema VPN");
        }
    }

    @Nested
    class OnTicketCreated {

        private User creator;
        private Ticket ticket;

        @BeforeEach
        void setUp() {
            creator = new User();
            creator.setEmail("creator@test.com");
            creator.setName("Creator");

            ticket = new Ticket();
            ticket.setId(5L);
            ticket.setCreatedBy(creator);
            ticket.setEmailSubject("[TICO-5] Problema VPN");
        }

        @Test
        void happyPath_sendsEmailToTicketCreator() throws MessagingException {
            when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
            when(tmpl.wrap(anyString())).thenAnswer(inv -> inv.getArgument(0));
            when(tmpl.cta(anyString())).thenReturn("<a>Ir a TICO</a>");

            emailService.onTicketCreated(new TicketCreatedEvent(ticket));

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo("[TICO-5] Problema VPN");
        }

        @Test
        void sadPath_exceptionIsSwallowedAndDoesNotPropagate() {
            assertThatNoException().isThrownBy(
                    () -> emailService.onTicketCreated(new TicketCreatedEvent(ticket)));
        }
    }

    @Nested
    class OnTicketEmail {

        private static final String TO_EMAIL = "user@test.com";
        private static final String USER_NAME = "Ana";
        private static final String EMAIL_SUBJECT = "[TICO-5] Problema VPN";

        private void stubForSend() {
            when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
            when(tmpl.wrap(anyString())).thenAnswer(inv -> inv.getArgument(0));
            when(tmpl.cta(anyString())).thenReturn("<a>Ir a TICO</a>");
        }

        @Test
        void priorityChanged_sendsEmail() throws MessagingException {
            stubForSend();
            emailService.onTicketEmail(
                    new TicketEmailEvent("PRIORITY_CHANGED", TO_EMAIL, USER_NAME, EMAIL_SUBJECT, "HIGH", 7L));

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo(EMAIL_SUBJECT);
        }

        @Test
        void statusChanged_sendsEmail() throws MessagingException {
            stubForSend();
            emailService.onTicketEmail(
                    new TicketEmailEvent("STATUS_CHANGED", TO_EMAIL, USER_NAME, EMAIL_SUBJECT, "IN_PROGRESS", 7L));

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo(EMAIL_SUBJECT);
        }

        @Test
        void closed_sendsEmail() throws MessagingException {
            stubForSend();
            emailService.onTicketEmail(new TicketEmailEvent("CLOSED", TO_EMAIL, USER_NAME, EMAIL_SUBJECT, null, 7L));

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo(EMAIL_SUBJECT);
        }

        @Test
        void reopened_sendsEmail() throws MessagingException {
            stubForSend();
            emailService.onTicketEmail(new TicketEmailEvent("REOPENED", TO_EMAIL, USER_NAME, EMAIL_SUBJECT, null, 7L));

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo(EMAIL_SUBJECT);
        }

        @Test
        void newMessage_sendsEmail() throws MessagingException {
            stubForSend();
            emailService.onTicketEmail(
                    new TicketEmailEvent("NEW_MESSAGE", TO_EMAIL, USER_NAME, EMAIL_SUBJECT, "Por favor reinicia.", 7L));

            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo(EMAIL_SUBJECT);
        }

        private List<String> sendClosedAndCaptureBodies(String... messages) {
            stubForSend();
            when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage((Session) null));
            for (String m : messages) {
                emailService.onTicketEmail(new TicketEmailEvent("CLOSED", TO_EMAIL, USER_NAME, EMAIL_SUBJECT, m, 1L));
            }
            ArgumentCaptor<String> bodies = ArgumentCaptor.forClass(String.class);
            verify(tmpl, times(messages.length)).wrap(bodies.capture());
            return bodies.getAllValues();
        }

        @Test
        void should_include_closing_message_in_closed_email() {
            String body = sendClosedAndCaptureBodies("Ticket resuelto").get(0);

            assertThat(body).contains("Ticket resuelto");
            assertThat(body).contains("Ticket:");
        }

        @Test
        void should_escape_html_in_closing_message_of_closed_email() {
            String body = sendClosedAndCaptureBodies("<b>hola</b> & <script>x</script>").get(0);

            assertThat(body).contains("&lt;b&gt;hola&lt;/b&gt; &amp; &lt;script&gt;x&lt;/script&gt;");
            assertThat(body).doesNotContain("<script>");
            assertThat(body).doesNotContain("<b>hola</b>");
        }

        @Test
        void should_escape_quotes_and_accept_newline_in_closing_message() {
            String body = sendClosedAndCaptureBodies("Linea 1\nDijo \"ok\"").get(0);

            assertThat(body).contains("&quot;ok&quot;");
            assertThat(body).doesNotContain("\"ok\"");
        }

        @Test
        void should_not_add_message_block_when_closing_message_is_null_empty_or_blank() {
            List<String> bodies = sendClosedAndCaptureBodies(null, "", "   ");

            assertThat(bodies).allSatisfy(b -> {
                assertThat(b).doesNotContain("&ldquo;");
                assertThat(b).contains("Hola <strong>Ana</strong>");
                assertThat(b).contains("Tu ticket ha sido cerrado.");
                assertThat(b).contains("Si necesitas reabrir el ticket");
                assertThat(b).contains("<a>Ir a TICO</a>");
            });
            assertThat(bodies.get(1)).isEqualTo(bodies.get(0));
            assertThat(bodies.get(2)).isEqualTo(bodies.get(0));
        }

        @Test
        void unknownType_doesNotThrowAndDoesNotSendEmail() {
            assertThatNoException().isThrownBy(
                    () -> emailService.onTicketEmail(
                            new TicketEmailEvent("UNKNOWN_TYPE", TO_EMAIL, USER_NAME, EMAIL_SUBJECT, null, 7L)));

            verify(mailSender, never()).send(any(MimeMessage.class));
        }

        @Test
        void sadPath_exceptionIsSwallowedAndDoesNotPropagate() {
            assertThatNoException().isThrownBy(
                    () -> emailService
                            .onTicketEmail(new TicketEmailEvent("CLOSED", TO_EMAIL, USER_NAME, EMAIL_SUBJECT, null, 7L)));
        }

        @Test
        void should_log_error_and_not_throw_when_sending_closed_email_fails() {
            stubForSend();
            doThrow(new RuntimeException("smtp down")).when(mailSender).send(any(MimeMessage.class));
            Logger logger = (Logger) LoggerFactory.getLogger(EmailService.class);
            ListAppender<ILoggingEvent> appender = new ListAppender<>();
            appender.start();
            logger.addAppender(appender);
            try {
                assertThatNoException().isThrownBy(() -> emailService.onTicketEmail(
                        new TicketEmailEvent("CLOSED", TO_EMAIL, USER_NAME, EMAIL_SUBJECT, "Resuelto", 1L)));
            } finally {
                logger.detachAppender(appender);
            }

            assertThat(appender.list).anySatisfy(e -> {
                assertThat(e.getLevel()).isEqualTo(Level.ERROR);
                assertThat(e.getFormattedMessage()).contains("CLOSED").contains("smtp down");
            });
        }
    }

    @Nested
    class FailureLogging {

        private ListAppender<ILoggingEvent> appender;
        private Logger logger;

        @BeforeEach
        void attachAppender() {
            logger = (Logger) LoggerFactory.getLogger(EmailService.class);
            logger.setLevel(Level.ALL);
            appender = new ListAppender<>();
            appender.start();
            logger.addAppender(appender);
        }

        @AfterEach
        void detachAppender() {
            logger.detachAppender(appender);
        }

        private String render(ILoggingEvent e) {
            String text = e.getFormattedMessage();
            if (e.getThrowableProxy() != null) {
                text += " " + e.getThrowableProxy().getClassName() + " " + e.getThrowableProxy().getMessage();
            }
            return text;
        }

        private List<String> allLogs() {
            return appender.list.stream().map(this::render).toList();
        }

        @Test
        void should_log_type_ticket_id_and_cause_without_address_when_ticket_event_email_fails()
                throws MessagingException {
            MimeMessage mockMsg = mock(MimeMessage.class);
            when(mailSender.createMimeMessage()).thenReturn(mockMsg);
            doThrow(new MessagingException("forced error")).when(mockMsg).setContent(any(Multipart.class));

            emailService.onTicketEmail(
                    new TicketEmailEvent("PRIORITY_CHANGED", "user@test.com", "Ana", "[TICO-5] Problema VPN", "HIGH",
                            7L));

            List<ILoggingEvent> errors = appender.list.stream().filter(e -> e.getLevel() == Level.ERROR).toList();
            assertThat(errors).hasSize(1);
            assertThat(render(errors.get(0))).contains("PRIORITY_CHANGED", "7", "RuntimeException",
                    "Error al enviar email");
            assertThat(allLogs()).noneMatch(l -> l.contains("user@test.com"));
        }

        @Test
        void should_log_underlying_cause_class_and_masked_message_when_send_wraps_a_messaging_exception()
                throws MessagingException {
            MimeMessage mockMsg = mock(MimeMessage.class);
            when(mailSender.createMimeMessage()).thenReturn(mockMsg);
            doThrow(new MessagingException("rejected user@test.com: quota-exceeded")).when(mockMsg)
                    .setContent(any(Multipart.class));

            emailService.onTicketEmail(
                    new TicketEmailEvent("CLOSED", "user@test.com", "Ana", "[TICO-5] Problema VPN", null, 7L));

            assertThat(allLogs()).anyMatch(l -> l.contains("MessagingException") && l.contains("quota-exceeded"));
            assertThat(allLogs()).noneMatch(l -> l.contains("user@test.com"));
        }

        @Test
        void should_not_log_quoted_address_found_in_nested_exception_when_ticket_event_email_fails()
                throws MessagingException {
            MimeMessage mockMsg = mock(MimeMessage.class);
            when(mailSender.createMimeMessage()).thenReturn(mockMsg);
            doThrow(new MessagingException("send failed",
                    new MessagingException("550 rejected \"user name\"@test.com: unknown"))).when(mockMsg)
                    .setContent(any(Multipart.class));

            emailService.onTicketEmail(
                    new TicketEmailEvent("CLOSED", "\"user name\"@test.com", "Ana", "[TICO-5] Problema VPN", null,
                            7L));

            assertThat(allLogs()).anyMatch(l -> l.contains("550 rejected"));
            assertThat(allLogs()).noneMatch(l -> l.contains("user name"));
        }

        @Test
        void should_not_log_address_found_in_exception_message_when_ticket_created_email_fails() {
            User creator = new User();
            creator.setEmail("user@test.com");
            creator.setName("Ana");
            Ticket ticket = new Ticket();
            ticket.setId(5L);
            ticket.setCreatedBy(creator);
            ticket.setEmailSubject("[TICO-5] Problema VPN");
            when(mailSender.createMimeMessage())
                    .thenThrow(new IllegalStateException("550 rejected user@test.com"));

            emailService.onTicketCreated(new TicketCreatedEvent(ticket));

            assertThat(allLogs()).anyMatch(l -> l.contains("IllegalStateException") && l.contains("550 rejected"));
            assertThat(allLogs()).noneMatch(l -> l.contains("user@test.com"));
        }

        @Test
        void should_log_exception_class_when_ticket_event_failure_has_null_message() {
            when(mailSender.createMimeMessage()).thenThrow(new IllegalStateException());

            emailService.onTicketEmail(
                    new TicketEmailEvent("CLOSED", "user@test.com", "Ana", "[TICO-5] Problema VPN", null, 7L));

            assertThat(allLogs()).anyMatch(l -> l.contains("IllegalStateException") && l.contains("7"));
            assertThat(allLogs()).noneMatch(l -> l.contains("user@test.com"));
        }

        @Test
        void should_log_ticket_id_and_exception_class_without_address_when_ticket_created_email_fails() {
            User creator = new User();
            creator.setEmail("user@test.com");
            creator.setName("Ana");
            Ticket ticket = new Ticket();
            ticket.setId(5L);
            ticket.setCreatedBy(creator);
            ticket.setEmailSubject("[TICO-5] Problema VPN");
            when(mailSender.createMimeMessage()).thenThrow(new IllegalStateException());

            emailService.onTicketCreated(new TicketCreatedEvent(ticket));

            assertThat(allLogs()).anyMatch(l -> l.contains("5") && l.contains("IllegalStateException"));
            assertThat(allLogs()).noneMatch(l -> l.contains("user@test.com"));
        }

        @Test
        void should_log_warning_with_type_and_ticket_id_without_address_when_event_type_is_unknown() {
            emailService.onTicketEmail(
                    new TicketEmailEvent("UNKNOWN_TYPE", "user@test.com", "Ana", "[TICO-5] Problema VPN", null, 7L));

            List<ILoggingEvent> warns = appender.list.stream().filter(e -> e.getLevel() == Level.WARN).toList();
            assertThat(warns).hasSize(1);
            assertThat(render(warns.get(0))).contains("UNKNOWN_TYPE", "7");
            assertThat(allLogs()).noneMatch(l -> l.contains("user@test.com"));
        }
    }

    @Nested
    class OnActivationAndResetEmail {

        private ListAppender<ILoggingEvent> appender;
        private Logger logger;

        @BeforeEach
        void attachAppender() {
            logger = (Logger) LoggerFactory.getLogger(EmailService.class);
            logger.setLevel(Level.ALL);
            appender = new ListAppender<>();
            appender.start();
            logger.addAppender(appender);
        }

        @AfterEach
        void detachAppender() {
            logger.detachAppender(appender);
        }

        private void stubForSend() {
            when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
            when(tmpl.wrap(anyString())).thenAnswer(inv -> inv.getArgument(0));
            // Strict stub: the template must get the code of the event, not any other string.
            when(tmpl.code("ABC234")).thenReturn("<p>CODE</p>");
            lenient().when(tmpl.activationLink(anyString())).thenReturn("http://localhost/activation");
            lenient().when(tmpl.resetLink(anyString())).thenReturn("http://localhost/reset");
            lenient().when(tmpl.button(anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt()))
                    .thenReturn("<a>b</a>");
        }

        private List<String> allLogs() {
            return appender.list.stream().map(e -> e.getFormattedMessage()
                    + (e.getThrowableProxy() == null ? "" : " " + e.getThrowableProxy().getClassName() + " "
                            + e.getThrowableProxy().getMessage()))
                    .toList();
        }

        @Test
        void should_send_activation_email_to_the_recipient_when_activation_event_arrives() throws Exception {
            stubForSend();

            emailService.onActivationEmail(new ActivationEmailEvent(7L, "user@test.com", "Ana", "ABC234"));

            verify(tmpl).code("ABC234");
            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo("[TICO] Activa tu cuenta");
            assertThat(captor.getValue().getAllRecipients()[0].toString()).isEqualTo("user@test.com");
        }

        @Test
        void should_send_reset_email_to_the_recipient_when_reset_event_arrives() throws Exception {
            stubForSend();

            emailService.onPasswordResetEmail(new PasswordResetEmailEvent(7L, "user@test.com", "Ana", "ABC234"));

            verify(tmpl).code("ABC234");
            ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(captor.capture());
            assertThat(captor.getValue().getSubject()).isEqualTo("[TICO] Restablece tu contraseña");
            assertThat(captor.getValue().getAllRecipients()[0].toString()).isEqualTo("user@test.com");
        }

        @Test
        void should_log_once_with_user_id_and_not_throw_when_activation_email_fails() {
            when(mailSender.createMimeMessage()).thenThrow(new IllegalStateException("no session for user@test.com"));

            assertThatNoException().isThrownBy(() -> emailService
                    .onActivationEmail(new ActivationEmailEvent(7L, "user@test.com", "Ana", "ABC234")));

            List<ILoggingEvent> errors = appender.list.stream().filter(e -> e.getLevel() == Level.ERROR).toList();
            assertThat(errors).hasSize(1);
            assertThat(allLogs()).anyMatch(l -> l.contains("7") && l.contains("IllegalStateException"));
            assertThat(allLogs()).noneMatch(l -> l.contains("user@test.com") || l.contains("ABC234"));
        }

        @Test
        void should_log_once_with_user_id_and_not_throw_when_reset_email_fails() {
            when(mailSender.createMimeMessage()).thenThrow(new IllegalStateException("no session for user@test.com"));

            assertThatNoException().isThrownBy(() -> emailService
                    .onPasswordResetEmail(new PasswordResetEmailEvent(7L, "user@test.com", "Ana", "ABC234")));

            List<ILoggingEvent> errors = appender.list.stream().filter(e -> e.getLevel() == Level.ERROR).toList();
            assertThat(errors).hasSize(1);
            assertThat(allLogs()).anyMatch(l -> l.contains("7") && l.contains("IllegalStateException"));
            assertThat(allLogs()).noneMatch(l -> l.contains("user@test.com") || l.contains("ABC234"));
        }
    }
}
