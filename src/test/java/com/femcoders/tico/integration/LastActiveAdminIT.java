package com.femcoders.tico.integration;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.exception.ConflictException;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@ActiveProfiles("test")
class LastActiveAdminIT {

    @Autowired
    private UserService userService;
    @Autowired
    private UserRepository userRepository;

    private final List<Long> createdIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        userRepository.deleteAllById(createdIds);
    }

    @Test
    void should_keep_one_active_admin_when_two_admins_deactivate_each_other_concurrently() throws Exception {
        User a = saveAdmin("race-a@test.com");
        User b = saveAdmin("race-b@test.com");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            Future<Boolean> aDeactivatesB = pool.submit(deactivate(a, b, ready, start));
            Future<Boolean> bDeactivatesA = pool.submit(deactivate(b, a, ready, start));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();

            int succeeded = 0;
            int conflicts = 0;
            for (Future<Boolean> f : List.of(aDeactivatesB, bDeactivatesA)) {
                try {
                    assertTrue(f.get(20, TimeUnit.SECONDS));
                    succeeded++;
                } catch (ExecutionException e) {
                    assertInstanceOf(ConflictException.class, e.getCause());
                    conflicts++;
                }
            }

            assertEquals(1, succeeded);
            assertEquals(1, conflicts);
            long active = userRepository.findAllById(createdIds).stream()
                    .filter(u -> !u.getDeactivated()).count();
            assertEquals(1, active);
        } finally {
            pool.shutdownNow();
        }
    }

    private Callable<Boolean> deactivate(User caller, User target, CountDownLatch ready, CountDownLatch start) {
        return () -> {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(caller.getEmail(), null, List.of()));
            ready.countDown();
            start.await();
            userService.toggleUserActive(target.getId(), null);
            return true;
        };
    }

    private User saveAdmin(String email) {
        User u = new User();
        u.setName("Admin");
        u.setEmail(email);
        u.setPasswordHash("hash");
        u.setIsActive(true);
        u.getRoles().add(UserRole.ADMIN);
        User saved = userRepository.save(u);
        createdIds.add(saved.getId());
        return saved;
    }
}
