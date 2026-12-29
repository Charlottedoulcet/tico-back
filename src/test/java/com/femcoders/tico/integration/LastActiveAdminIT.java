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
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import com.femcoders.tico.dto.request.UpdateUserRequest;
import java.util.Set;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeoutException;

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
@Import(LastActiveAdminIT.CountBarrierConfig.class)
class LastActiveAdminIT {

    private static volatile CyclicBarrier afterCount;

    /** Wraps the repository so that every active-admin count waits at the barrier after it has returned, when one is set. */
    @TestConfiguration
    static class CountBarrierConfig {
        @Bean
        static BeanPostProcessor countBarrierPostProcessor() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (!(bean instanceof UserRepository)) {
                        return bean;
                    }
                    return Proxy.newProxyInstance(UserRepository.class.getClassLoader(),
                            new Class<?>[] { UserRepository.class }, (proxy, method, args) -> {
                                Object result;
                                try {
                                    result = method.invoke(bean, args);
                                } catch (InvocationTargetException e) {
                                    throw e.getCause();
                                }
                                CyclicBarrier barrier = afterCount;
                                if (barrier != null && method.getName().equals("countActiveAdmins")) {
                                    try {
                                        barrier.await(500, TimeUnit.MILLISECONDS);
                                    } catch (TimeoutException | BrokenBarrierException e) {
                                        // the other request waits for the lock: expected when the lock works
                                    }
                                }
                                return result;
                            });
                }
            };
        }
    }

    @Autowired
    private UserService userService;
    @Autowired
    private UserRepository userRepository;

    private final List<Long> createdIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        afterCount = null;
        userRepository.deleteAllById(createdIds);
    }

    @Test
    void should_keep_one_active_admin_when_two_admins_deactivate_each_other_concurrently() throws Exception {
        User a = saveAdmin("race-a@test.com");
        User b = saveAdmin("race-b@test.com");

        // Both transactions meet right after counting, before either can update. Without the row lock both
        // have counted 2 admins and both proceed; with it the second one is blocked on the lock, so the
        // first gives up waiting at the barrier and carries on.
        afterCount = new CyclicBarrier(2);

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


    @Test
    void should_demote_deactivated_admin_but_refuse_last_active_admin_and_keep_role() {
        User active = saveAdmin("keep-active@test.com");
        User deactivated = saveAdmin("keep-off@test.com");
        deactivated.setDeactivated(true);
        userRepository.save(deactivated);
        User caller = new User();
        caller.setName("Caller");
        caller.setEmail("keep-caller@test.com");
        caller.setPasswordHash("hash");
        caller.getRoles().add(UserRole.EMPLOYEE);
        createdIds.add(userRepository.save(caller).getId());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(caller.getEmail(), null, List.of()));

        assertThrows(ConflictException.class,
                () -> userService.updateUser(active.getId(), new UpdateUserRequest("Admin", active.getEmail(), Set.of(UserRole.EMPLOYEE))));
        assertTrue(userRepository.findById(active.getId()).orElseThrow().getRoles().contains(UserRole.ADMIN));

        userService.updateUser(deactivated.getId(), new UpdateUserRequest("Admin", deactivated.getEmail(), Set.of(UserRole.EMPLOYEE)));
        assertEquals(Set.of(UserRole.EMPLOYEE), userRepository.findById(deactivated.getId()).orElseThrow().getRoles());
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
