package com.femcoders.tico.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import com.femcoders.tico.utils.EmailTemplateBuilder;

import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

/** Pins the exact HTML sent in the MIME message of every email, built with the real template builder. */
class EmailBodyTest {

    private static final String FRONT = "http://front";

    // Fixed wrapper around every body, written out here so a change in the real wrapper fails the tests.
    private static final String WRAP_OPEN = "<!DOCTYPE html><html lang='es'><body style='margin:0;padding:0;"
            + "background:#f4f4f4;font-family:Arial,Helvetica,sans-serif;'>"
            + "<table width='600' cellpadding='0' cellspacing='0' border='0' "
            + "style='margin:32px auto;background:#ffffff;border-radius:8px;"
            + "overflow:hidden;box-shadow:0 2px 8px rgba(0,0,0,0.08);'>"
            + "<tr><td style='background:#202B45;padding:24px 32px;'>"
            + "<img src='cid:logo' alt='TICO' height='70' style='display:block;'>"
            + "</td></tr>"
            + "<tr><td style='padding:32px;font-size:15px;color:#333333;line-height:1.7;text-align:center;'>";
    private static final String WRAP_CLOSE = "</td></tr>"
            + "<tr><td style='background:#f9f9f9;padding:16px 32px;font-size:12px;"
            + "color:#aaaaaa;text-align:center;border-top:1px solid #eeeeee;'>"
            + "TICO &mdash; Sistema de soporte de CoHispania"
            + "</td></tr>"
            + "</table></body></html>";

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
    private EmailService emailService;

    @BeforeEach
    void setUp() {
        mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        EmailTemplateBuilder builder = new EmailTemplateBuilder();
        ReflectionTestUtils.setField(builder, "frontendUrl", FRONT);
        emailService = new EmailService(mailSender, builder);
        ReflectionTestUtils.setField(emailService, "mailFrom", "noreply@tico.com");
    }

    private static String page(String body) {
        return WRAP_OPEN + body + WRAP_CLOSE;
    }

    /** The complete HTML part of the n-th message (1-based) handed to the mail sender, out of {@code sends}. */
    private String sentHtml(int sends, int n) throws Exception {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, times(sends)).send(captor.capture());
        MimeMessage sent = captor.getAllValues().get(n - 1);
        // A real sender does this while sending; it fills in the content-type headers.
        sent.saveChanges();
        String html = findHtml(sent);
        assertThat(html).as("html part of the sent message").isNotNull();
        return html;
    }

    private String sentHtml() throws Exception {
        return sentHtml(1, 1);
    }

    private static String findHtml(Part part) throws Exception {
        if (part.isMimeType("text/html")) {
            return (String) part.getContent();
        }
        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart child = multipart.getBodyPart(i);
                String html = findHtml(child);
                if (html != null) {
                    return html;
                }
            }
        }
        return null;
    }

    @Test
    void should_build_activation_body() throws Exception {
        emailService.sendActivationEmail("ana@test.com", NAME, "ABC234");

        assertThat(sentHtml()).isEqualTo(page(GREETING
                + "<p>Has sido invitado a <strong>TICO</strong> — plataforma de soporte de CoHispania.</p>"
                + "<p style='margin-top:24px;'>Tu código de activación es:</p>"
                + CODE
                + "<a href='" + FRONT + "/activation?email=ana%40test.com' "
                + "style='display:inline-block;margin-top:16px;" + BUTTON_STYLE + "Activar cuenta</a>"
                + "<p style='margin-top:32px;color:#aaa;font-size:12px;'>Si no esperabas este email, ignóralo.</p>"));
    }

    @Test
    void should_build_reset_body() throws Exception {
        emailService.sendResetEmail("ana@test.com", NAME, "ABC234");

        assertThat(sentHtml()).isEqualTo(page(GREETING
                + "<p>Recibimos una solicitud para restablecer la contraseña de tu cuenta en TICO.</p>"
                + "<p style='margin-top:24px;'>Tu código de restablecimiento es:</p>"
                + CODE
                + "<a href='" + FRONT + "/reset-password?email=ana%40test.com' "
                + "style='display:inline-block;margin-top:16px;" + BUTTON_STYLE + "Restablecer contraseña</a>"
                + "<p style='margin-top:48px;color:#aaa;font-size:12px;'>"
                + "Si no solicitaste este cambio, ignora este email — tu contraseña no cambiará.</p>"));
    }

    @Test
    void should_build_ticket_created_body() throws Exception {
        emailService.sendTicketCreatedEmail("ana@test.com", NAME, SUBJECT);

        assertThat(sentHtml()).isEqualTo(page(GREETING
                + "<p>Tu ticket ha sido creado correctamente en TICO.</p>"
                + "<p><strong>Referencia:</strong> " + SAFE_SUBJECT + "</p>"
                + "<p>Recibirás notificaciones en este mismo hilo cuando haya actualizaciones.</p>"
                + CTA));
    }

    @Test
    void should_build_priority_changed_body() throws Exception {
        emailService.sendPriorityChangedEmail("ana@test.com", NAME, SUBJECT, "Alta <1>");

        assertThat(sentHtml()).isEqualTo(page(GREETING
                + "<p>La prioridad de tu ticket ha sido actualizada.</p>"
                + TICKET_LINE
                + "<p><strong>Nueva prioridad:</strong> Alta &lt;1&gt;</p>"
                + CTA));
    }

    @Test
    void should_build_status_changed_body() throws Exception {
        emailService.sendStatusChangedEmail("ana@test.com", NAME, SUBJECT, "En curso & más");

        assertThat(sentHtml()).isEqualTo(page(GREETING
                + "<p>El estado de tu ticket ha sido actualizado.</p>"
                + TICKET_LINE
                + "<p><strong>Nuevo estado:</strong> En curso &amp; m&aacute;s</p>"
                + CTA));
    }

    @Test
    void should_build_closed_body_with_escaped_quote_when_message_given() throws Exception {
        emailService.sendTicketClosedEmail("ana@test.com", NAME, SUBJECT, "Hecho <ok> & listo");

        assertThat(sentHtml()).isEqualTo(page(GREETING
                + "<p>Tu ticket ha sido cerrado.</p>"
                + TICKET_LINE
                + QUOTE_OPEN + "Hecho &lt;ok&gt; &amp; listo&rdquo;</p>"
                + "<p>Si necesitas reabrir el ticket puedes hacerlo desde la plataforma.</p>"
                + CTA));
    }

    @Test
    void should_build_closed_body_without_quote_when_message_is_null_or_blank() throws Exception {
        String expected = page(GREETING
                + "<p>Tu ticket ha sido cerrado.</p>"
                + TICKET_LINE
                + "<p>Si necesitas reabrir el ticket puedes hacerlo desde la plataforma.</p>"
                + CTA);

        emailService.sendTicketClosedEmail("ana@test.com", NAME, SUBJECT, null);
        assertThat(sentHtml()).isEqualTo(expected);

        // Second send with a blank message gives the same body.
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        emailService.sendTicketClosedEmail("ana@test.com", NAME, SUBJECT, "   ");
        assertThat(sentHtml(2, 2)).isEqualTo(expected);
    }

    @Test
    void should_build_new_message_body() throws Exception {
        emailService.sendNewMessageEmail("ana@test.com", NAME, SUBJECT, "Hola <script>");

        assertThat(sentHtml()).isEqualTo(page(GREETING
                + "<p>El equipo de soporte ha respondido a tu ticket.</p>"
                + TICKET_LINE
                + QUOTE_OPEN + "Hola &lt;script&gt;&rdquo;</p>"
                + CTA));
    }

    @Test
    void should_build_reopened_body() throws Exception {
        emailService.sendTicketReopenedEmail("ana@test.com", NAME, SUBJECT);

        assertThat(sentHtml()).isEqualTo(page(GREETING
                + "<p>Tu ticket ha sido reactivado y está de nuevo en seguimiento.</p>"
                + TICKET_LINE
                + "<p>El equipo de soporte revisará tu caso próximamente.</p>"
                + CTA));
    }
}
