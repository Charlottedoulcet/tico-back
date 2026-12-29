package com.femcoders.tico.integration;

import com.femcoders.tico.dto.request.UpdateUserRequest;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketPriority;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.TicketMessageRepository;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.service.TicketService;
import com.femcoders.tico.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@ActiveProfiles("test")
@Import(AssignVsDemotionIT.BarrierConfig.class)
class AssignVsDemotionIT {

    private static volatile CyclicBarrier checked;
    private static final ThreadLocal<Boolean> ASSIGNING = ThreadLocal.withInitial(() -> false);

    /**
     * Each request waits right after the check it relies on: the assignment after reading the target
     * user, the demotion after looking for open tickets.
     */
    @TestConfiguration
    static class BarrierConfig {
        @Bean
        static BeanPostProcessor barrierPostProcessor() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    Class<?> type = bean instanceof UserRepository ? UserRepository.class
                            : bean instanceof TicketRepository ? TicketRepository.class : null;
                    if (type == null) {
                        return bean;
                    }
                    return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type },
                            (proxy, method, args) -> {
                                Object result;
                                try {
                                    result = method.invoke(bean, args);
                                } catch (InvocationTargetException e) {
                                    throw e.getCause();
                                }
                                boolean assignRead = ASSIGNING.get() && type == UserRepository.class
                                        && method.getName().equals("findById");
                                boolean demotionRead = method.getName().equals("findByAssignedToIdAndStatusNot");
                                if (checked != null && (assignRead || demotionRead)) {
                                    try {
                                        checked.await(500, TimeUnit.MILLISECONDS);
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
    private TicketService ticketService;
    @Autowired
    private UserService userService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TicketRepository ticketRepository;

    @Autowired
    private TicketMessageRepository ticketMessageRepository;

    private final List<Long> userIds = new ArrayList<>();
    private Long ticketId;

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        checked = null;
        ticketMessageRepository.deleteAll();
        ticketRepository.deleteById(ticketId);
        userRepository.deleteAllById(userIds);
    }

    @Test
    void should_never_leave_an_open_ticket_on_a_non_admin_when_assign_and_demotion_run_together() throws Exception {
        User caller = saveAdmin("assign-race-caller@test.com");
        User target = saveAdmin("assign-race-target@test.com");
        Ticket ticket = new Ticket();
        ticket.setTitle("Race ticket");
        ticket.setDescription("A description long enough.");
        ticket.setPriority(TicketPriority.LOW);
        ticket.setCreatedBy(caller);
        ticketId = ticketRepository.save(ticket).getId();

        checked = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> demotion = pool.submit(as(caller, false, () -> userService.updateUser(target.getId(),
                    new UpdateUserRequest("Target", target.getEmail(), Set.of(UserRole.EMPLOYEE)))));
            Future<?> assignment = pool.submit(as(caller, true,
                    () -> ticketService.assignAdmin(ticketId, target.getId(), null)));

            int succeeded = 0;
            for (Future<?> f : List.of(demotion, assignment)) {
                try {
                    f.get(20, TimeUnit.SECONDS);
                    succeeded++;
                } catch (ExecutionException e) {
                    // one of the two requests must be refused
                }
            }
            checked = null;

            assertEquals(1, succeeded);
            boolean stillAdmin = userRepository.findById(target.getId()).orElseThrow()
                    .getRoles().contains(UserRole.ADMIN);
            boolean hasTicket = !ticketRepository
                    .findByAssignedToIdAndStatusNot(target.getId(), com.femcoders.tico.enums.TicketStatus.CLOSED)
                    .isEmpty();
            assertTrue(stillAdmin || !hasTicket, "an open ticket is assigned to a non-admin");
        } finally {
            pool.shutdownNow();
        }
    }

    private Callable<Object> as(User caller, boolean assigning, Callable<Object> action) {
        return () -> {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(caller.getEmail(), null, List.of()));
            ASSIGNING.set(assigning);
            return action.call();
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
        userIds.add(saved.getId());
        return saved;
    }
}
