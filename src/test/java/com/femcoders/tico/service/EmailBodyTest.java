package com.femcoders.tico.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import com.femcoders.tico.utils.EmailTemplateBuilder;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

/** Pins the exact HTML body of every email, built with the real template builder. */
class EmailBodyTest {

    private static final String FRONT = "http://front";
    private static final String BUTTON_STYLE = "padding:12px 28px;background:#f28a2e;color:#ffffff;"
            + "text-decoration:none;border-radius:6px;font-weight:600;font-size:15px;'>";
    private static final String CTA = "<a href='" + FRONT + "' style='display:inline-block;margin-top:24px;"
            + BUTTON_STYLE + "Ir a TICO</a>";
    private static final String CODE = "<p style='font-size:32px;font-weight:700;letter-spacing:6px;"
            + "color:#202B45;background:#f4f4f4;padding:12px 24px;border-radius:6px;display:inline-block;'>"
            + "ABC234</p><p style='color:#888;font-size:13px;'>Válido durante 30 minutos.</p>";
    private static final String QUOTE_OPEN = "<p style='margin-top:16px;padding:12px 20px;background:#f9f9f9;"
            + "border-left:3px solid #f28a2e;border-radius:4px;font-style:italic;color:#555;"
            + "text-align:center;'>&ldquo;";

    // HTML-sensitive user text, escaped in every body.
    private static final String NAME = "Ana <b>&";
    private static final String SAFE_NAME = "Ana &lt;b&gt;&amp;";
    private static final String SUBJECT = "[TICO-1] A&B <i>";
    private static final String SAFE_SUBJECT = "[TICO-1] A&amp;B &lt;i&gt;";
    private static final String GREETING = "<p>Hola <strong>" + SAFE_NAME + "</strong>,</p>";
    private static final String TICKET_LINE = "<p><strong>Ticket:</strong> " + SAFE_SUBJECT + "</p>";

    private JavaMailSender mailSender;
    private EmailTemplateBuilder tmpl;
    private EmailService emailService;

    @BeforeEach
    void setUp() {
        mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        EmailTemplateBuilder builder = new EmailTemplateBuilder();
        ReflectionTestUtils.setField(builder, "frontendUrl", FRONT);
        tmpl = spy(builder);
        emailService = new EmailService(mailSender, tmpl);
        ReflectionTestUtils.setField(emailService, "mailFrom", "noreply@tico.com");
    }

    private String sentBody() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(tmpl).wrap(captor.capture());
        return captor.getValue();
    }

    @Test
    void should_build_activation_body() {
        emailService.sendActivationEmail("ana@test.com", NAME, "ABC234");

        assertThat(sentBody()).isEqualTo(GREETING
                + "<p>Has sido invitado a <strong>TICO</strong> — plataforma de soporte de CoHispania.</p>"
                + "<p style='margin-top:24px;'>Tu código de activación es:</p>"
                + CODE
                + "<a href='" + FRONT + "/activation?email=ana%40test.com' "
                + "style='display:inline-block;margin-top:16px;" + BUTTON_STYLE + "Activar cuenta</a>"
                + "<p style='margin-top:32px;color:#aaa;font-size:12px;'>Si no esperabas este email, ignóralo.</p>");
    }

    @Test
    void should_build_reset_body() {
        emailService.sendResetEmail("ana@test.com", NAME, "ABC234");

        assertThat(sentBody()).isEqualTo(GREETING
                + "<p>Recibimos una solicitud para restablecer la contraseña de tu cuenta en TICO.</p>"
                + "<p style='margin-top:24px;'>Tu código de restablecimiento es:</p>"
                + CODE
                + "<a href='" + FRONT + "/reset-password?email=ana%40test.com' "
                + "style='display:inline-block;margin-top:16px;" + BUTTON_STYLE + "Restablecer contraseña</a>"
                + "<p style='margin-top:48px;color:#aaa;font-size:12px;'>"
                + "Si no solicitaste este cambio, ignora este email — tu contraseña no cambiará.</p>");
    }

    @Test
    void should_build_ticket_created_body() {
        emailService.sendTicketCreatedEmail("ana@test.com", NAME, SUBJECT);

        assertThat(sentBody()).isEqualTo(GREETING
                + "<p>Tu ticket ha sido creado correctamente en TICO.</p>"
                + "<p><strong>Referencia:</strong> " + SAFE_SUBJECT + "</p>"
                + "<p>Recibirás notificaciones en este mismo hilo cuando haya actualizaciones.</p>"
                + CTA);
    }

    @Test
    void should_build_priority_changed_body() {
        emailService.sendPriorityChangedEmail("ana@test.com", NAME, SUBJECT, "Alta <1>");

        assertThat(sentBody()).isEqualTo(GREETING
                + "<p>La prioridad de tu ticket ha sido actualizada.</p>"
                + TICKET_LINE
                + "<p><strong>Nueva prioridad:</strong> Alta &lt;1&gt;</p>"
                + CTA);
    }

    @Test
    void should_build_status_changed_body() {
        emailService.sendStatusChangedEmail("ana@test.com", NAME, SUBJECT, "En curso & más");

        assertThat(sentBody()).isEqualTo(GREETING
                + "<p>El estado de tu ticket ha sido actualizado.</p>"
                + TICKET_LINE
                + "<p><strong>Nuevo estado:</strong> En curso &amp; m&aacute;s</p>"
                + CTA);
    }

    @Test
    void should_build_closed_body_with_escaped_quote_when_message_given() {
        emailService.sendTicketClosedEmail("ana@test.com", NAME, SUBJECT, "Hecho <ok> & listo");

        assertThat(sentBody()).isEqualTo(GREETING
                + "<p>Tu ticket ha sido cerrado.</p>"
                + TICKET_LINE
                + QUOTE_OPEN + "Hecho &lt;ok&gt; &amp; listo&rdquo;</p>"
                + "<p>Si necesitas reabrir el ticket puedes hacerlo desde la plataforma.</p>"
                + CTA);
    }

    @Test
    void should_build_closed_body_without_quote_when_message_is_null_or_blank() {
        String expected = GREETING
                + "<p>Tu ticket ha sido cerrado.</p>"
                + TICKET_LINE
                + "<p>Si necesitas reabrir el ticket puedes hacerlo desde la plataforma.</p>"
                + CTA;

        emailService.sendTicketClosedEmail("ana@test.com", NAME, SUBJECT, null);
        assertThat(sentBody()).isEqualTo(expected);

        // Second send with a blank message gives the same body.
        MimeMessage second = new MimeMessage((Session) null);
        when(mailSender.createMimeMessage()).thenReturn(second);
        emailService.sendTicketClosedEmail("ana@test.com", NAME, SUBJECT, "   ");
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(tmpl, org.mockito.Mockito.times(2)).wrap(captor.capture());
        assertThat(captor.getAllValues().get(1)).isEqualTo(expected);
    }

    @Test
    void should_build_new_message_body() {
        emailService.sendNewMessageEmail("ana@test.com", NAME, SUBJECT, "Hola <script>");

        assertThat(sentBody()).isEqualTo(GREETING
                + "<p>El equipo de soporte ha respondido a tu ticket.</p>"
                + TICKET_LINE
                + QUOTE_OPEN + "Hola &lt;script&gt;&rdquo;</p>"
                + CTA);
    }

    @Test
    void should_build_reopened_body() {
        emailService.sendTicketReopenedEmail("ana@test.com", NAME, SUBJECT);

        assertThat(sentBody()).isEqualTo(GREETING
                + "<p>Tu ticket ha sido reactivado y está de nuevo en seguimiento.</p>"
                + TICKET_LINE
                + "<p>El equipo de soporte revisará tu caso próximamente.</p>"
                + CTA);
    }
}
