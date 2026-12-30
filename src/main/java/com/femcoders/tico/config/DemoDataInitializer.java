package com.femcoders.tico.config;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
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
 * Local demo only: the three documented accounts share the public password below; the other
 * fictional users only fill the lists and get a random password nobody knows.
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
  private static final String JAVIER_EMAIL = "javier@example.com";
  private static final String MARTA_EMAIL = "marta@example.com";
  private static final String SOFIA_EMAIL = "sofia@example.com";
  private static final String DAVID_EMAIL = "david@example.com";

  private final UserRepository userRepository;
  private final LabelRepository labelRepository;
  private final TicketRepository ticketRepository;
  private final TicketMessageRepository ticketMessageRepository;
  private final PasswordEncoder passwordEncoder;
  private final JdbcTemplate jdbc;

  public DemoDataInitializer(UserRepository userRepository, LabelRepository labelRepository,
      TicketRepository ticketRepository, TicketMessageRepository ticketMessageRepository,
      PasswordEncoder passwordEncoder, JdbcTemplate jdbc) {
    this.userRepository = userRepository;
    this.labelRepository = labelRepository;
    this.ticketRepository = ticketRepository;
    this.ticketMessageRepository = ticketMessageRepository;
    this.passwordEncoder = passwordEncoder;
    this.jdbc = jdbc;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    List<String> emails = List.of(ADMIN_EMAIL, ANA_EMAIL, LUIS_EMAIL, JAVIER_EMAIL, MARTA_EMAIL,
        SOFIA_EMAIL, DAVID_EMAIL);
    if (emails.stream().anyMatch(email -> userRepository.findByEmailIgnoreCase(email).isPresent())) {
      log.info("[DemoDataInitializer] Los datos de demostración ya existen: no se crea nada");
      return;
    }

    String hash = passwordEncoder.encode(DEMO_PASSWORD);
    String locked = passwordEncoder.encode(UUID.randomUUID().toString());
    User carmen = createUser("Carmen Vidal", ADMIN_EMAIL, UserRole.ADMIN, hash);
    User ana = createUser("Ana Torres", ANA_EMAIL, UserRole.EMPLOYEE, hash);
    User luis = createUser("Luis Romero", LUIS_EMAIL, UserRole.EMPLOYEE, hash);
    User david = createUser("David Serrano", DAVID_EMAIL, UserRole.ADMIN, locked);
    User javier = createUser("Javier Molina", JAVIER_EMAIL, UserRole.EMPLOYEE, locked);
    User marta = createUser("Marta Gil", MARTA_EMAIL, UserRole.EMPLOYEE, locked);
    User sofia = createUser("Sofía Navarro", SOFIA_EMAIL, UserRole.EMPLOYEE, locked);

    Map<String, Label> labels = new HashMap<>();
    for (Label existing : labelRepository.findAll()) {
      labels.put(existing.getName().toLowerCase(Locale.ROOT), existing);
    }
    Label hardware = label(labels, "Hardware", "#e67e22");
    Label software = label(labels, "Software", "#3498db");
    Label red = label(labels, "Red", "#2ecc71");
    Label accesos = label(labels, "Accesos", "#9b59b6");

    Label correo = label(labels, "Correo", "#f1c40f");
    Label impresoras = label(labels, "Impresoras", "#95a5a6");

    // Oldest first, so ticket numbers grow with the date.
    seed(34, TicketStatus.CLOSED, TicketPriority.LOW, javier, carmen, Set.of(accesos),
        "No recuerdo la contraseña del portal de nóminas",
        "He fallado varias veces y el portal ha bloqueado mi usuario.",
        "Usuario desbloqueado y contraseña restablecida.");
    seed(31, TicketStatus.CLOSED, TicketPriority.MEDIUM, marta, david, Set.of(correo),
        "No me llegan los correos de un proveedor",
        "Desde el lunes los mensajes del proveedor de embalajes no aparecen en mi bandeja.",
        "El dominio estaba marcado como spam. Ya está en la lista de remitentes seguros.",
        says(david, "¿Has mirado en la carpeta de correo no deseado?"),
        says(marta, "Sí, ahí había dos, pero faltan los de esta semana."),
        says(david, "El filtro los estaba reteniendo. Los he liberado, ¿los ves?"),
        says(marta, "Ya han llegado todos, gracias."));
    seed(29, TicketStatus.CLOSED, TicketPriority.HIGH, sofia, carmen, Set.of(hardware),
        "El monitor se queda en negro",
        "La pantalla se apaga sola y tengo que desconectar el cable para recuperarla.",
        "Cable de vídeo sustituido. Sin cortes desde entonces.");
    seed(27, TicketStatus.CLOSED, TicketPriority.MEDIUM, ana, carmen, Set.of(hardware, software),
        "Instalación de un portátil nuevo",
        "Hace falta preparar el portátil de la nueva incorporación con el software habitual.",
        "El portátil está instalado y entregado. Cerramos el ticket.",
        says(carmen, "El portátil está casi listo. ¿Necesita también acceso al programa de facturación?"),
        says(ana, "Sí, con el mismo perfil que yo."));
    seed(24, TicketStatus.CLOSED, TicketPriority.CRITICAL, luis, david, Set.of(red),
        "Sin conexión en toda la planta de Contabilidad",
        "Ningún equipo de la planta puede acceder a la red ni a Internet.",
        "Un switch se había bloqueado. Reiniciado y actualizado.",
        says(david, "Estoy de camino. ¿Las luces del armario de red están encendidas?"),
        says(luis, "Hay una que parpadea en rojo."));
    seed(22, TicketStatus.CLOSED, TicketPriority.LOW, marta, carmen, Set.of(software),
        "Actualizar el lector de PDF",
        "El lector me pide una actualización y no tengo permisos para instalarla.",
        "Actualizado a la última versión.");
    seed(20, TicketStatus.IN_PROGRESS, TicketPriority.LOW, javier, david, Set.of(hardware),
        "Pedido de un segundo monitor",
        "Para trabajar con las hojas de cálculo de logística me vendría bien una segunda pantalla.",
        null,
        says(david, "El pedido está hecho. Llegará la semana que viene."),
        says(javier, "Perfecto, sin prisa."));
    seed(18, TicketStatus.CLOSED, TicketPriority.HIGH, ana, david, Set.of(accesos),
        "La VPN rechaza mi usuario",
        "Desde casa la VPN dice que mis credenciales no son válidas.",
        "Se ha renovado el certificado caducado.",
        says(david, "¿Te aparece algún código de error?"),
        says(ana, "Sí, el 691."),
        says(david, "Tu certificado había caducado. Te acabo de enviar uno nuevo."));
    seed(16, TicketStatus.OPEN, TicketPriority.LOW, sofia, null, Set.of(software),
        "Solicitud de licencia de diseño",
        "Necesito la herramienta de diseño para preparar el catálogo de primavera.",
        null);
    seed(14, TicketStatus.CLOSED, TicketPriority.MEDIUM, luis, carmen, Set.of(impresoras),
        "La impresora imprime en blanco y negro",
        "El informe de dirección sale sin color aunque lo selecciono.",
        "El controlador tenía forzada la impresión en gris. Corregido.");
    seed(12, TicketStatus.IN_PROGRESS, TicketPriority.MEDIUM, marta, carmen, Set.of(correo),
        "El buzón está casi lleno",
        "Outlook avisa de que me queda menos del 5 % de espacio.",
        null,
        says(carmen, "He activado el archivo automático de los correos de más de un año."),
        says(marta, "Ahora estoy al 60 %. ¿Se puede archivar también la carpeta de enviados?"),
        says(carmen, "Sí, lo configuro esta semana."));
    seed(11, TicketStatus.CLOSED, TicketPriority.LOW, javier, david, Set.of(hardware),
        "Ratón inalámbrico sin respuesta",
        "El ratón dejó de funcionar incluso con pilas nuevas.",
        "Ratón sustituido por uno nuevo.");
    seed(9, TicketStatus.IN_PROGRESS, TicketPriority.HIGH, sofia, david, Set.of(software),
        "El CRM tarda mucho en abrir las fichas",
        "Cada ficha de cliente tarda casi un minuto en cargar.",
        null,
        says(david, "¿Os pasa a todo el equipo o solo en tu equipo?"),
        says(sofia, "A Javier también le pasa desde ayer."));
    seed(8, TicketStatus.OPEN, TicketPriority.MEDIUM, javier, null, Set.of(accesos),
        "Alta en la herramienta de turnos",
        "Todavía no tengo usuario para consultar los turnos del almacén.",
        null);
    seed(7, TicketStatus.CLOSED, TicketPriority.HIGH, ana, carmen, Set.of(correo),
        "He recibido un correo sospechoso",
        "Parece del banco y pide confirmar las claves. No he pulsado el enlace.",
        "Era un intento de phishing. Remitente bloqueado y aviso enviado al equipo.",
        says(carmen, "Has hecho bien en no abrirlo. No lo reenvíes, ya lo tengo."));
    seed(6, TicketStatus.IN_PROGRESS, TicketPriority.MEDIUM, luis, carmen, Set.of(software),
        "La hoja de cálculo de presupuestos da error",
        "Al abrir el archivo compartido sale un aviso de vínculos rotos.",
        null);
    Ticket wifi = seed(5, TicketStatus.IN_PROGRESS, TicketPriority.HIGH, ana, carmen, Set.of(red),
        "La red wifi se corta cada pocos minutos",
        "En la sala de reuniones la conexión se pierde varias veces durante las videollamadas.",
        null,
        says(carmen, "Hemos revisado el punto de acceso y vamos a actualizar su firmware."),
        says(ana, "Gracias. Mañana tenemos una videollamada con un cliente a las 10."),
        says(carmen, "Lo actualizo hoy a última hora y mañana lo probamos antes de las 10."),
        says(ana, "Genial, avisadme cuando esté listo."));
    seed(4, TicketStatus.OPEN, TicketPriority.HIGH, marta, null, Set.of(hardware),
        "El teclado del portátil no escribe algunas letras",
        "Las teclas E y R fallan desde que se derramó un poco de café.",
        null);
    Ticket crash = seed(3, TicketStatus.IN_PROGRESS, TicketPriority.CRITICAL, luis, carmen, Set.of(software),
        "El programa de facturación se cierra solo",
        "Al generar una factura con más de 20 líneas, la aplicación se cierra sin mostrar ningún error.",
        null,
        says(carmen, "¿Puedes indicarnos la versión del programa que usas?"),
        says(luis, "La 4.2. Me pasa con cualquier cliente."),
        says(carmen, "Es un fallo conocido de esa versión. El proveedor nos envía el parche."));
    seed(3, TicketStatus.IN_PROGRESS, TicketPriority.LOW, sofia, david, Set.of(impresoras),
        "Configurar el escáner para enviar al correo",
        "El escáner de recepción solo guarda en USB.",
        null);
    seed(2, TicketStatus.OPEN, TicketPriority.CRITICAL, javier, null, Set.of(red),
        "El lector de códigos del almacén no sincroniza",
        "Las lecturas no llegan al sistema y no podemos preparar los pedidos.",
        null,
        says(javier, "Hemos reiniciado el lector dos veces y sigue igual."));
    seed(2, TicketStatus.OPEN, TicketPriority.MEDIUM, ana, null, Set.of(impresoras),
        "La impresora de la planta 2 no imprime",
        "Desde esta mañana la impresora muestra un error de atasco, pero no hay papel atascado.",
        null,
        says(ana, "He probado con otro cable y sigue igual."));
    seed(1, TicketStatus.OPEN, TicketPriority.LOW, luis, null, Set.of(accesos),
        "Acceso a la carpeta compartida de Contabilidad",
        "Necesito acceso de lectura a la carpeta compartida para preparar el informe mensual.",
        null);
    seed(1, TicketStatus.IN_PROGRESS, TicketPriority.HIGH, marta, david, Set.of(accesos, correo),
        "No puedo entrar en el calendario del equipo",
        "Me aparece «sin permisos» al abrir el calendario compartido.",
        null,
        says(david, "Te he añadido al grupo. Cierra sesión y vuelve a entrar."));
    seed(0, TicketStatus.OPEN, TicketPriority.MEDIUM, sofia, null, Set.of(hardware),
        "El proyector de la sala grande no enciende",
        "Hay una presentación el viernes y el piloto se queda en rojo.",
        null);
    seed(0, TicketStatus.OPEN, TicketPriority.LOW, marta, null, Set.of(software),
        "Cambiar el idioma del programa de diseño",
        "Se instaló en inglés y me gustaría tenerlo en español.",
        null);

    notification(wifi, ana, carmen, "Nueva respuesta en el ticket: " + wifi.getEmailSubject());
    notification(crash, luis, carmen, "Nueva respuesta en el ticket: " + crash.getEmailSubject());
    notification(wifi, carmen, ana, "Nueva respuesta en tu ticket: " + wifi.getEmailSubject());

    log.info("[DemoDataInitializer] Datos de demostración creados: 7 usuarios, 6 etiquetas y 26 tickets");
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

  private record Says(User author, String content) {
  }

  private static Says says(User author, String content) {
    return new Says(author, content);
  }

  private Ticket seed(int daysAgo, TicketStatus status, TicketPriority priority, User createdBy,
      User assignedTo, Set<Label> labels, String title, String description, String closingMessage,
      Says... messages) {
    Ticket ticket = new Ticket();
    ticket.setTitle(title);
    ticket.setDescription(description);
    ticket.setStatus(status);
    ticket.setPriority(priority);
    ticket.setCreatedBy(createdBy);
    ticket.setAssignedTo(assignedTo);
    ticket.getLabels().addAll(labels);
    ticket.setClosingMessage(closingMessage);
    ticketRepository.saveAndFlush(ticket);

    // Hibernate stamps "now" on insert, so the past dates are written with SQL afterwards.
    // Messages are 30 minutes apart and there are at most 4, so nothing lands in the future.
    LocalDateTime createdAt = LocalDateTime.now().minusDays(daysAgo).minusHours(3);
    LocalDateTime last = createdAt;
    for (Says said : messages) {
      last = last.plusMinutes(30);
      TicketMessage message = save(ticket, said.author(), said.content(), null);
      ticketMessageRepository.flush();
      jdbc.update("UPDATE ticket_message SET created_at = ? WHERE id = ?", last, message.getId());
    }
    if (status == TicketStatus.CLOSED) {
      last = last.plusMinutes(30);
    }
    jdbc.update("UPDATE tickets SET created_at = ?, updated_at = ?, closed_at = ? WHERE id = ?",
        createdAt, last, status == TicketStatus.CLOSED ? last : null, ticket.getId());
    return ticket;
  }

  private void notification(Ticket ticket, User author, User recipient, String content) {
    save(ticket, author, content, recipient.getId());
  }

  private TicketMessage save(Ticket ticket, User author, String content, Long recipientId) {
    TicketMessage message = new TicketMessage();
    message.setTicketId(ticket.getId());
    message.setAuthor(author);
    message.setContent(content);
    message.setRecipientId(recipientId);
    return ticketMessageRepository.save(message);
  }
}
