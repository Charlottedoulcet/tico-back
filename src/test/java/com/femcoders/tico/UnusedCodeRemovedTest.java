package com.femcoders.tico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.security.SecureRandom;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Pageable;

import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.LabelRepository;
import com.femcoders.tico.repository.TicketMessageRepository;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.service.ActivationServiceImpl;
import com.femcoders.tico.service.AuthService;
import com.femcoders.tico.service.AuthServiceImpl;

class UnusedCodeRemovedTest {

    @ParameterizedTest
    @ValueSource(strings = { "InternalServerException", "InvalidIdException", "MissingParameterException",
            "MethodNotAllowedException" })
    void should_not_have_unused_exception_class(String name) {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.femcoders.tico.exception." + name));
    }

    @Test
    void should_keep_invalid_value_exception_used_by_notifications() throws Exception {
        Class.forName("com.femcoders.tico.exception.InvalidValueException");
    }

    @Test
    void should_not_have_getOptionalAuthenticatedUser() {
        assertTrue(noMethod(AuthService.class, "getOptionalAuthenticatedUser"));
        assertTrue(noMethod(AuthServiceImpl.class, "getOptionalAuthenticatedUser"));
    }

    @Test
    void should_not_have_unused_ticket_repository_methods() {
        assertTrue(noMethod(TicketRepository.class, "findByStatus"));
        assertTrue(noMethod(TicketRepository.class, "findByLabelsId"));
        assertTrue(noMethod(TicketRepository.class, "findByAssignedToIdAndStatus"));
        assertTrue(noMethod(TicketRepository.class, "findByAssignedToId", Long.class));
        assertTrue(noMethod(TicketRepository.class, "unassignOpenTicketsByAdmin"));
        assertTrue(noMethod(TicketRepository.class, "findByAssignedToIdAndStatusNot", Long.class,
                TicketStatus.class, Pageable.class));
    }

    @Test
    void should_keep_used_ticket_repository_methods() throws Exception {
        TicketRepository.class.getMethod("findByAssignedToIdAndStatusNot", Long.class, TicketStatus.class);
        TicketRepository.class.getMethod("findByCreatedById", Long.class);
    }

    @Test
    void should_not_have_unused_label_repository_methods() {
        assertTrue(noMethod(LabelRepository.class, "findByNameContainingIgnoreCase", String.class));
        assertTrue(noMethod(LabelRepository.class, "existsByName"));
        assertTrue(noMethod(LabelRepository.class, "existsByTicketsId"));
    }

    @Test
    void should_not_have_unused_user_and_message_repository_methods() {
        assertTrue(noMethod(UserRepository.class, "findByRolesContaining", UserRole.class));
        assertTrue(noMethod(UserRepository.class, "findByRolesContaining", UserRole.class, Pageable.class));
        assertTrue(noMethod(TicketMessageRepository.class, "findByRecipientIdOrderByCreatedAtDesc", Long.class,
                Pageable.class));
    }

    @Test
    void should_generate_codes_only_in_one_place() {
        assertTrue(Arrays.stream(AuthServiceImpl.class.getDeclaredMethods())
                .noneMatch(m -> m.getName().equals("generateCode")), "AuthServiceImpl has its own generateCode");
        assertTrue(Arrays.stream(AuthServiceImpl.class.getDeclaredFields())
                .noneMatch(f -> f.getType() == SecureRandom.class || isAlphabet(f)),
                "AuthServiceImpl keeps its own random code logic");
        assertEquals(1, Arrays.stream(ActivationServiceImpl.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("generateCodeAndSaveToken")).count());
    }

    private static boolean isAlphabet(Field f) {
        if (!Modifier.isStatic(f.getModifiers()) || f.getType() != String.class) {
            return false;
        }
        try {
            f.setAccessible(true);
            return "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".equals(f.get(null));
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static boolean noMethod(Class<?> type, String name, Class<?>... params) {
        if (params.length == 0) {
            return Arrays.stream(type.getMethods()).noneMatch(m -> m.getName().equals(name));
        }
        try {
            type.getMethod(name, params);
            return false;
        } catch (NoSuchMethodException e) {
            return true;
        }
    }
}
