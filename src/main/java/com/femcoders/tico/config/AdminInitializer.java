package com.femcoders.tico.config;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class AdminInitializer implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(AdminInitializer.class);

  private final UserRepository userRepository;
  private final PasswordEncoder passwordEncoder;

  @Value("${app.admin.email:}")
  private String adminEmail;

  @Value("${app.admin.name:}")
  private String adminName;

  @Value("${app.admin.password:}")
  private String adminPassword;

  @Override
  public void run(ApplicationArguments args) {
    if (userRepository.countByRolesContaining(UserRole.ADMIN) > 0) {
      return;
    }

    List<String> missing = new ArrayList<>();
    if (isBlank(adminEmail)) {
      missing.add("ADMIN_EMAIL");
    }
    if (isBlank(adminName)) {
      missing.add("ADMIN_NAME");
    }
    if (isBlank(adminPassword)) {
      missing.add("ADMIN_PASSWORD");
    }
    if (!missing.isEmpty()) {
      log.warn("[AdminInitializer] No se crea el admin inicial: faltan las variables {}", missing);
      return;
    }

    String email = adminEmail.trim();
    if (userRepository.findByEmail(email).isPresent()) {
      log.warn("[AdminInitializer] No se crea el admin inicial: el email configurado ya pertenece a un usuario no admin");
      return;
    }

    User admin = new User();
    admin.setName(adminName.trim());
    admin.setEmail(email);
    admin.setPasswordHash(passwordEncoder.encode(adminPassword));
    admin.getRoles().add(UserRole.ADMIN);
    admin.setIsActive(true);
    try {
      userRepository.save(admin);
    } catch (DataIntegrityViolationException e) {
      // Another instance created the same account first (unique email): nothing left to do.
      log.warn("[AdminInitializer] No se crea el admin inicial: otra instancia lo creo antes");
      return;
    }
    log.info("[AdminInitializer] Admin inicial creado");
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
