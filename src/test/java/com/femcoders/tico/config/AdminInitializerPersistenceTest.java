package com.femcoders.tico.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.UserRepository;

@DataJpaTest
@ActiveProfiles("test")
class AdminInitializerPersistenceTest {

    @Autowired
    private UserRepository userRepository;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    private AdminInitializer initializer(String email, String name, String password) {
        AdminInitializer initializer = new AdminInitializer(userRepository, passwordEncoder);
        ReflectionTestUtils.setField(initializer, "adminEmail", email);
        ReflectionTestUtils.setField(initializer, "adminName", name);
        ReflectionTestUtils.setField(initializer, "adminPassword", password);
        return initializer;
    }

    @Test
    void should_create_only_one_admin_when_run_twice() throws Exception {
        AdminInitializer initializer = initializer("owner@tico.com", "Owner", "S3cret-Passw0rd!");

        initializer.run(new DefaultApplicationArguments());
        initializer.run(new DefaultApplicationArguments());

        assertEquals(1, userRepository.countByRolesContaining(UserRole.ADMIN));
    }

    @Test
    void should_not_change_existing_admin_when_settings_differ() throws Exception {
        User existing = new User();
        existing.setName("Existing");
        existing.setEmail("existing@tico.com");
        existing.setPasswordHash(passwordEncoder.encode("old-password"));
        existing.getRoles().add(UserRole.ADMIN);
        existing.setIsActive(true);
        userRepository.saveAndFlush(existing);
        String hash = existing.getPasswordHash();

        initializer("other@tico.com", "Other", "new-password").run(new DefaultApplicationArguments());

        assertEquals(1, userRepository.count());
        User stored = userRepository.findByEmailIgnoreCase("existing@tico.com").orElseThrow();
        assertEquals("Existing", stored.getName());
        assertEquals(hash, stored.getPasswordHash());
        assertTrue(userRepository.findByEmailIgnoreCase("other@tico.com").isEmpty());
    }
}
