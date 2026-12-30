package com.femcoders.tico.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.HtmlUtils;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

import com.femcoders.tico.service.event.ActivationEmailEvent;
import com.femcoders.tico.service.event.PasswordResetEmailEvent;
import com.femcoders.tico.service.event.TicketCreatedEvent;
import com.femcoders.tico.service.event.TicketEmailEvent;
import com.femcoders.tico.utils.EmailMaskingUtils;
import com.femcoders.tico.utils.EmailTemplateBuilder;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;
    private final EmailTemplateBuilder tmpl;

    @Value("${app.mail.from}")
    private String mailFrom;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTicketCreated(TicketCreatedEvent event) {
        try {
            sendTicketCreatedEmail(
                    event.ticket().getCreatedBy().getEmail(),
                    event.ticket().getCreatedBy().getName(),
                    event.ticket().getEmailSubject());
        } catch (Exception ex) {
            log.error("Error enviando email de creación de ticket {}: {}", event.ticket().getId(),
                    EmailMaskingUtils.describeCause(ex, event.ticket().getCreatedBy().getEmail()));
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTicketEmail(TicketEmailEvent event) {
        try {
            switch (event.type()) {
                case "PRIORITY_CHANGED" -> sendPriorityChangedEmail(
                        event.toEmail(), event.userName(), event.emailSubject(), event.extraParam());
                case "STATUS_CHANGED" -> sendStatusChangedEmail(
                        event.toEmail(), event.userName(), event.emailSubject(), event.extraParam());
                case "CLOSED" -> sendTicketClosedEmail(
                        event.toEmail(), event.userName(), event.emailSubject(), event.extraParam());
                case "REOPENED" -> sendTicketReopenedEmail(
                        event.toEmail(), event.userName(), event.emailSubject());
                case "NEW_MESSAGE" -> sendNewMessageEmail(
                        event.toEmail(), event.userName(), event.emailSubject(), event.extraParam());
                default -> log.warn("Tipo de evento de email desconocido: {} (ticket {})", event.type(),
                        event.ticketId());
            }
        } catch (Exception ex) {
            log.error("Error enviando email tipo {} del ticket {}: {}", event.type(), event.ticketId(),
                    EmailMaskingUtils.describeCause(ex, event.toEmail()));
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onActivationEmail(ActivationEmailEvent event) {
        try {
            sendActivationEmail(event.toEmail(), event.userName(), event.code());
        } catch (Exception ex) {
            log.error("Error enviando email de activación al usuario {}: {}", event.userId(),
                    EmailMaskingUtils.describeCause(ex, event.toEmail()));
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPasswordResetEmail(PasswordResetEmailEvent event) {
        try {
            sendResetEmail(event.toEmail(), event.userName(), event.code());
        } catch (Exception ex) {
            log.error("Error enviando email de reseteo de contraseña al usuario {}: {}", event.userId(),
                    EmailMaskingUtils.describeCause(ex, event.toEmail()));
        }
    }

    public void sendActivationEmail(String toEmail, String userName, String code) {
        String safeUserName = HtmlUtils.htmlEscape(userName);
        String body = "<p>Hola <strong>" + safeUserName + "</strong>,</p>" +
                "<p>Has sido invitado a <strong>TICO</strong> — plataforma de soporte de CoHispania.</p>" +
                "<p style='margin-top:24px;'>Tu código de activación es:</p>" +
                tmpl.code(code) +
                tmpl.button(tmpl.activationLink(toEmail), "Activar cuenta", 16) +
                "<p style='margin-top:32px;color:#aaa;font-size:12px;'>Si no esperabas este email, ignóralo.</p>";
        send(toEmail, "[TICO] Activa tu cuenta", body);
    }

    public void sendResetEmail(String toEmail, String userName, String code) {
        String safeUserName = HtmlUtils.htmlEscape(userName);
        String body = "<p>Hola <strong>" + safeUserName + "</strong>,</p>" +
                "<p>Recibimos una solicitud para restablecer la contraseña de tu cuenta en TICO.</p>" +
                "<p style='margin-top:24px;'>Tu código de restablecimiento es:</p>" +
                tmpl.code(code) +
                tmpl.button(tmpl.resetLink(toEmail), "Restablecer contraseña", 16) +
                "<p style='margin-top:48px;color:#aaa;font-size:12px;'>" +
                "Si no solicitaste este cambio, ignora este email — tu contraseña no cambiará.</p>";
        send(toEmail, "[TICO] Restablece tu contraseña", body);
    }

    public void sendTicketCreatedEmail(String toEmail, String userName, String emailSubject) {
        String body = ticketBody(userName, "Tu ticket ha sido creado correctamente en TICO.", "Referencia",
                emailSubject,
                "<p>Recibirás notificaciones en este mismo hilo cuando haya actualizaciones.</p>");
        send(toEmail, emailSubject, body);
    }

    public void sendPriorityChangedEmail(String toEmail, String userName, String emailSubject, String newPriority) {
        String body = ticketBody(userName, "La prioridad de tu ticket ha sido actualizada.", "Ticket", emailSubject,
                "<p><strong>Nueva prioridad:</strong> " + HtmlUtils.htmlEscape(newPriority) + "</p>");
        send(toEmail, emailSubject, body);
    }

    public void sendStatusChangedEmail(String toEmail, String userName, String emailSubject, String newStatus) {
        String body = ticketBody(userName, "El estado de tu ticket ha sido actualizado.", "Ticket", emailSubject,
                "<p><strong>Nuevo estado:</strong> " + HtmlUtils.htmlEscape(newStatus) + "</p>");
        send(toEmail, emailSubject, body);
    }

    public void sendTicketClosedEmail(String toEmail, String userName, String emailSubject, String closingMessage) {
        String messageBlock = "";
        if (closingMessage != null && !closingMessage.isBlank()) {
            messageBlock = quoteBlock(closingMessage);
        }
        String body = ticketBody(userName, "Tu ticket ha sido cerrado.", "Ticket", emailSubject,
                messageBlock + "<p>Si necesitas reabrir el ticket puedes hacerlo desde la plataforma.</p>");
        send(toEmail, emailSubject, body);
    }

    public void sendNewMessageEmail(String toEmail, String userName, String emailSubject, String messageContent) {
        String body = ticketBody(userName, "El equipo de soporte ha respondido a tu ticket.", "Ticket", emailSubject,
                quoteBlock(messageContent));
        send(toEmail, emailSubject, body);
    }

    public void sendTicketReopenedEmail(String toEmail, String userName, String emailSubject) {
        String body = ticketBody(userName, "Tu ticket ha sido reactivado y está de nuevo en seguimiento.", "Ticket",
                emailSubject, "<p>El equipo de soporte revisará tu caso próximamente.</p>");
        send(toEmail, emailSubject, body);
    }

    // Greeting, intro, escaped ticket line, the specific part and the call-to-action, in that order.
    private String ticketBody(String userName, String intro, String ticketLabel, String emailSubject,
            String details) {
        return "<p>Hola <strong>" + HtmlUtils.htmlEscape(userName) + "</strong>,</p>" +
                "<p>" + intro + "</p>" +
                "<p><strong>" + ticketLabel + ":</strong> " + HtmlUtils.htmlEscape(emailSubject) + "</p>" +
                details +
                tmpl.cta("Ir a TICO");
    }

    private String quoteBlock(String text) {
        return "<p style='margin-top:16px;padding:12px 20px;background:#f9f9f9;border-left:3px solid #f28a2e;" +
                "border-radius:4px;font-style:italic;color:#555;text-align:center;'>" +
                "&ldquo;" + HtmlUtils.htmlEscape(text) + "&rdquo;</p>";
    }

    private void send(String toEmail, String subject, String bodyHtml) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(mailFrom);
            helper.setTo(toEmail);
            helper.setSubject(subject);
            helper.setText(tmpl.wrap(bodyHtml), true);
            helper.addInline("logo", new ClassPathResource("images/logoTico.png"));
            mailSender.send(message);
        } catch (MessagingException | RuntimeException e) {
            // The original exception is not kept as cause: its message can carry the recipient, and
            // whoever logs the stack trace later would write it out.
            throw new RuntimeException("Error al enviar email (destinatario enmascarado en logs): "
                    + EmailMaskingUtils.describeCause(e, toEmail));
        }
    }
}
