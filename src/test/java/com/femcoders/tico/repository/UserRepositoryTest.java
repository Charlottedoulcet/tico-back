package com.femcoders.tico.repository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.ActiveProfiles;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@ActiveProfiles("test")
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    private User adminUser;
    private User employeeUser;

    @BeforeEach
    void setUp() {
        adminUser = new User();
        adminUser.setName("Admin Test");
        adminUser.setEmail("admin@test.com");
        adminUser.setPasswordHash("hash");
        adminUser.setIsActive(true);
        adminUser.setRoles(Set.of(UserRole.ADMIN));
        userRepository.save(adminUser);

        employeeUser = new User();
        employeeUser.setName("Employee Test");
        employeeUser.setEmail("employee@test.com");
        employeeUser.setPasswordHash("hash");
        employeeUser.setIsActive(false);
        employeeUser.setRoles(Set.of(UserRole.EMPLOYEE));
        userRepository.save(employeeUser);
    }

    @Test
    void findByEmail_whenExists_returnsUser() {
        Optional<User> result = userRepository.findByEmailIgnoreCase("admin@test.com");

        assertTrue(result.isPresent());
        assertEquals("admin@test.com", result.get().getEmail());
    }

    @Test
    void should_find_and_detect_user_when_email_is_typed_with_other_capitals() {
        assertEquals(adminUser.getId(), userRepository.findByEmailIgnoreCase("ADMIN@Test.COM").orElseThrow().getId());
        assertTrue(userRepository.existsByEmailIgnoreCase("Admin@TEST.com"));
        assertFalse(userRepository.existsByEmailIgnoreCase("noexiste@test.com"));
    }

    @Test
    void findByEmail_whenNotExists_returnsEmpty() {
        Optional<User> result = userRepository.findByEmailIgnoreCase("noexiste@test.com");

        assertTrue(result.isEmpty());
    }

    @Test
    void findByRolesContaining_whenAdminExists_returnsAdminList() {
        List<User> result = userRepository.findByRolesContaining(UserRole.ADMIN);

        assertFalse(result.isEmpty());
        assertTrue(result.stream().allMatch(u -> u.getRoles().contains(UserRole.ADMIN)));
    }

    @Test
    void findByRolesContainingAndIsActiveTrueAndDeactivatedFalse_returnsOnlyActiveNotDeactivatedAdmins() {
        User deactivatedAdmin = saveAdmin("deactivated@test.com", true, true);
        User neverActivatedAdmin = saveAdmin("never@test.com", false, false);

        Page<User> result = userRepository.findByRolesContainingAndIsActiveTrueAndDeactivatedFalse(
                UserRole.ADMIN, Pageable.unpaged());

        assertTrue(result.getContent().contains(adminUser));
        assertFalse(result.getContent().contains(deactivatedAdmin));
        assertFalse(result.getContent().contains(neverActivatedAdmin));
        assertFalse(result.getContent().contains(employeeUser));
    }

    @Test
    void save_whenDeactivatedNotSet_defaultsToFalse() {
        assertFalse(userRepository.findByEmailIgnoreCase("admin@test.com").orElseThrow().getDeactivated());
    }

    private User saveAdmin(String email, boolean active, boolean deactivated) {
        User u = new User();
        u.setName("Admin " + email);
        u.setEmail(email);
        u.setPasswordHash("hash");
        u.setIsActive(active);
        u.setDeactivated(deactivated);
        u.setRoles(Set.of(UserRole.ADMIN));
        return userRepository.save(u);
    }

    @Test
    void countByRolesContaining_returnsCorrectCount() {
        long count = userRepository.countByRolesContaining(UserRole.ADMIN);

        assertEquals(1L, count);
    }

    @Test
    void existsByEmail_returnsTrueOnlyForExistingEmail() {
        assertTrue(userRepository.existsByEmailIgnoreCase("admin@test.com"));
        assertFalse(userRepository.existsByEmailIgnoreCase("nadie@test.com"));
    }

    @Test
    void countActiveAdmins_countsOnlyNonDeactivatedAdmins() {
        saveAdmin("neverActivated@test.com", false, false);
        saveAdmin("deactivated@test.com", true, true);

        // setUp adds one active admin and one employee
        assertEquals(2L, userRepository.countActiveAdmins(UserRole.ADMIN));
    }

    @Test
    void lockActiveAdmins_returnsOnlyActiveAdminsOrderedById() {
        User second = saveAdmin("second@test.com", true, false);
        saveAdmin("deactivated@test.com", true, true);

        List<User> locked = userRepository.lockActiveAdmins(UserRole.ADMIN);

        assertEquals(List.of(adminUser.getId(), second.getId()),
                locked.stream().map(User::getId).toList());
    }
}
