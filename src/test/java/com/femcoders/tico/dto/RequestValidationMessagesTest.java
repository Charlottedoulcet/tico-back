package com.femcoders.tico.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.femcoders.tico.dto.request.ActivationRequest;
import com.femcoders.tico.dto.request.AdminCreateUserRequest;
import com.femcoders.tico.dto.request.ResetPasswordConfirmRequest;
import com.femcoders.tico.dto.request.TicketMessageRequest;
import com.femcoders.tico.dto.request.UpdateUserRequest;
import com.femcoders.tico.enums.UserRole;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

/**
 * The messages reach the client through GlobalExceptionHandler.handleValidationErrors. A constraint
 * without its own message keeps the template "{jakarta.validation.constraints...}", which renders in English.
 */
class RequestValidationMessagesTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private static final Set<UserRole> ROLES = Set.of(UserRole.EMPLOYEE);

    @ParameterizedTest
    @ValueSource(strings = { "", "A" })
    void should_return_spanish_name_message_when_admin_creates_user_with_invalid_name(String name) {
        Set<ConstraintViolation<AdminCreateUserRequest>> violations = validator
                .validate(new AdminCreateUserRequest(name, "a@test.com", ROLES));

        assertTrue(messagesOf(violations, "name").contains("El nombre debe tener entre 2 y 30 caracteres"));
        assertNoDefaultMessages(violations);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "A" })
    void should_return_spanish_name_message_when_updating_user_with_invalid_name(String name) {
        Set<ConstraintViolation<UpdateUserRequest>> violations = validator
                .validate(new UpdateUserRequest(name, "a@test.com", ROLES));

        assertTrue(messagesOf(violations, "name").contains("El nombre debe tener entre 2 y 30 caracteres"));
        assertNoDefaultMessages(violations);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "123", "1234567" })
    void should_return_spanish_messages_when_activation_request_is_invalid(String code) {
        Set<ConstraintViolation<ActivationRequest>> violations = validator
                .validate(new ActivationRequest("", code, "", ""));

        assertEquals(Set.of("email", "code", "password", "confirmPassword"), properties(violations));
        assertNoDefaultMessages(violations);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "123", "1234567" })
    void should_return_spanish_messages_when_reset_password_confirm_is_invalid(String code) {
        Set<ConstraintViolation<ResetPasswordConfirmRequest>> violations = validator
                .validate(new ResetPasswordConfirmRequest("", code, "", ""));

        assertEquals(Set.of("email", "code", "password", "confirmPassword"), properties(violations));
        assertNoDefaultMessages(violations);
    }

    @Test
    void should_return_spanish_messages_when_ticket_message_has_no_ticket_id_and_blank_content() {
        Set<ConstraintViolation<TicketMessageRequest>> violations = validator
                .validate(new TicketMessageRequest(null, " "));

        assertEquals(Set.of("ticketId", "content"), properties(violations));
        assertNoDefaultMessages(violations);
    }

    private static <T> Set<String> properties(Set<ConstraintViolation<T>> violations) {
        return violations.stream().map(v -> v.getPropertyPath().toString()).collect(Collectors.toSet());
    }

    private static <T> Set<String> messagesOf(Set<ConstraintViolation<T>> violations, String property) {
        return violations.stream()
                .filter(v -> v.getPropertyPath().toString().equals(property))
                .map(ConstraintViolation::getMessage)
                .collect(Collectors.toSet());
    }

    private static <T> void assertNoDefaultMessages(Set<ConstraintViolation<T>> violations) {
        for (ConstraintViolation<T> v : violations) {
            Object template = v.getConstraintDescriptor().getAttributes().get("message");
            assertFalse(String.valueOf(template).startsWith("{jakarta.validation"),
                    v.getPropertyPath() + " still uses the English default: " + v.getMessage());
        }
    }
}
