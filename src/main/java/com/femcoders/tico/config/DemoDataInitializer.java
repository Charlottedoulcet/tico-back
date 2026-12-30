package com.femcoders.tico.config;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.femcoders.tico.entity.Label;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.TicketMessage;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketMessageRepository;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;

/**
 * Seeds fictional users, labels, tickets and messages when {@code app.demo.enabled=true}.
 * Local demo only: every demo account shares the public password below.
 */
@Component
@Order(20) // after AdminInitializer (10), so the demo admin does not block the ADMIN_* admin
@ConditionalOnProperty(name = "app.demo.enabled", havingValue = "true")
public class DemoDataInitializer implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

  private static final String DEMO_PASSWORD = "demo1234";
  private static final String ADMIN_EMAIL = "demo-admin@example.com";
  private static final String ANA_EMAIL = "ana@example.com";
  private static final String LUIS_EMAIL = "luis@example.com";

  private final UserRepository userRepository;
  private final LabelRepository labelRepository;
  private final TicketRepository ticketRepository;
  private final TicketMessageRepository ticketMessageRepository;
  private final PasswordEncoder passwordEncoder;

  public DemoDataInitializer(UserRepository userRepository, LabelRepository labelRepository,
      TicketRepository ticketRepository, TicketMessageRepository ticketMessageRepository,
      PasswordEncoder passwordEncoder) {
    this.userRepository = userRepository;
    this.labelRepository = labelRepository;
    this.ticketRepository = ticketRepository;
    this.ticketMessageRepository = ticketMessageRepository;
    this.passwordEncoder = passwordEncoder;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (userRepository.findByEmailIgnoreCase(ADMIN_EMAIL).isPresent()
        || userRepository.findByEmailIgnoreCase(ANA_EMAIL).isPresent()
        || userRepository.findByEmailIgnoreCase(LUIS_EMAIL).isPresent()) {
      log.info("[DemoDataInitializer] Los datos de demostración ya existen: no se crea nada");
      return;
    }

    String hash = passwordEncoder.encode(DEMO_PASSWORD);
    User admin = createUser("Carmen Ejemplo", ADMIN_EMAIL, UserRole.ADMIN, hash);
    User ana = createUser("Ana Ficticia", ANA_EMAIL, UserRole.EMPLOYEE, hash);
    User luis = createUser("Luis Imaginario", LUIS_EMAIL, UserRole.EMPLOYEE, hash);

    Map<String, Label> labels = new HashMap<>();
    for (Label existing : labelRepository.findAll()) {
      labels.put(existing.getName().toLowerCase(Locale.ROOT), existing);
    }
    Label hardware = label(labels, "Hardware", "#e67e22");
    Label software = label(labels, "Software", "#3498db");
    Label red = label(labels, "Red", "#2ecc71");
    Label accesos = label(labels, "Accesos", "#9b59b6");

    Ticket printer = ticket("La impresora de la planta 2 no imprime",
        "Desde esta mañana la impresora muestra un error de atasco, pero no hay papel atascado.",
        TicketStatus.OPEN, TicketPriority.MEDIUM, ana, null, hardware);
    ticket("Solicitud de acceso a la carpeta compartida de Contabilidad",
        "Necesito acceso de lectura a la carpeta compartida para preparar el informe mensual.",
        TicketStatus.OPEN, TicketPriority.LOW, luis, null, accesos);
    Ticket wifi = ticket("La red wifi se corta cada pocos minutos",
        "En la sala de reuniones la conexión se pierde varias veces durante las videollamadas.",
        TicketStatus.IN_PROGRESS, TicketPriority.HIGH, ana, admin, red);
    Ticket crash = ticket("El programa de facturación se cierra solo",
        "Al generar una factura con más de 20 líneas, la aplicación se cierra sin mostrar ningún error.",
        TicketStatus.IN_PROGRESS, TicketPriority.CRITICAL, luis, admin, software);
    Ticket laptop = ticket("Instalación de un portátil nuevo",
        "Hace falta preparar el portátil de la nueva incorporación con el software habitual.",
        TicketStatus.CLOSED, TicketPriority.MEDIUM, ana, admin, hardware, software);
    laptop.setClosedAt(LocalDateTime.now());
    laptop.setClosingMessage("El portátil está instalado y entregado. Cerramos el ticket.");
    ticketRepository.save(laptop);

    message(wifi, admin, "Hemos revisado el punto de acceso y vamos a actualizar su firmware.");
    message(wifi, ana, "Gracias, avisadme cuando esté listo para probarlo de nuevo.");
    message(crash, admin, "¿Puedes indicarnos la versión del programa que usas?");
    message(printer, ana, "He probado con otro cable y sigue igual.");
    notification(wifi, ana, admin, "Nueva respuesta en el ticket: " + wifi.getEmailSubject());

    log.info("[DemoDataInitializer] Datos de demostración creados: 3 usuarios, 4 etiquetas y 5 tickets");
  }

  private User createUser(String name, String email, UserRole role, String passwordHash) {
    User user = new User();
    user.setName(name);
    user.setEmail(email);
    user.setPasswordHash(passwordHash);
    user.getRoles().add(role);
    user.setIsActive(true);
    return userRepository.save(user);
  }

  private Label label(Map<String, Label> existing, String name, String color) {
    return existing.computeIfAbsent(name.toLowerCase(Locale.ROOT), key -> {
      Label label = new Label();
      label.setName(name);
      label.setColor(color);
      return labelRepository.save(label);
    });
  }

  private Ticket ticket(String title, String description, TicketStatus status, TicketPriority priority,
      User createdBy, User assignedTo, Label... labels) {
    Ticket ticket = new Ticket();
    ticket.setTitle(title);
    ticket.setDescription(description);
    ticket.setStatus(status);
    ticket.setPriority(priority);
    ticket.setCreatedBy(createdBy);
    ticket.setAssignedTo(assignedTo);
    ticket.getLabels().addAll(Set.of(labels));
    return ticketRepository.save(ticket);
  }

  private void message(Ticket ticket, User author, String content) {
    save(ticket, author, content, null);
  }

  private void notification(Ticket ticket, User author, User recipient, String content) {
    save(ticket, author, content, recipient.getId());
  }

  private void save(Ticket ticket, User author, String content, Long recipientId) {
    TicketMessage message = new TicketMessage();
    message.setTicketId(ticket.getId());
    message.setAuthor(author);
    message.setContent(content);
    message.setRecipientId(recipientId);
    ticketMessageRepository.save(message);
  }
}
