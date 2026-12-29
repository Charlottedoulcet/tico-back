package com.femcoders.tico.service;

import org.springframework.context.ApplicationEventPublisher;

import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.service.event.TicketEmailEvent;

/** Rules shared by the ticket and user services, written once. */
final class ServiceRules {

    private ServiceRules() {
    }

    /**
     * Email to the ticket creator (only if the type is given and the creator is not an admin), then the
     * in-app notification to the recipient (only if there is one and it is not the actor).
     */
    static void notifyTicket(ApplicationEventPublisher eventPublisher, NotificationService notificationService,
            Ticket ticket, User actor, String emailType, String extraParam, User recipient, String content) {
        User creator = ticket.getCreatedBy();
        if (emailType != null && !creator.getRoles().contains(UserRole.ADMIN)) {
            eventPublisher.publishEvent(new TicketEmailEvent(
                    emailType,
                    creator.getEmail(),
                    creator.getName(),
                    ticket.getEmailSubject(),
                    extraParam,
                    ticket.getId()));
        }
        if (recipient != null && !recipient.getId().equals(actor.getId())) {
            notificationService.create(ticket.getId(), actor, recipient.getId(), content);
        }
    }

    static boolean isAdminOrCreator(User user, Ticket ticket) {
        return user.getRoles().contains(UserRole.ADMIN)
                || ticket.getCreatedBy().getId().equals(user.getId());
    }

    static boolean isActiveUser(User user) {
        return Boolean.TRUE.equals(user.getIsActive()) && !Boolean.TRUE.equals(user.getDeactivated());
    }
}
