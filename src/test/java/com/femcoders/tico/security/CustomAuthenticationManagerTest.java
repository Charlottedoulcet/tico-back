package com.femcoders.tico.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.service.UserService;

@ExtendWith(MockitoExtension.class)
class CustomAuthenticationManagerTest {

    @Mock private UserService userService;
    @Mock private PasswordEncoder passwordEncoder;

    private UsernamePasswordAuthenticationToken attempt(String email, String password) {
        return new UsernamePasswordAuthenticationToken(email, password);
    }

    @Test
    void should_check_password_against_dummy_hash_when_email_is_unknown() {
        org.mockito.Mockito.lenient().when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$dummyHashDummyHashDummyHashDummyHashDummyHashDummyHashDu");
        when(userService.loadUserByUsername("ghost@test.com"))
                .thenThrow(new UsernameNotFoundException("Usuario no encontrado: ghost@test.com"));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(false);
        CustomAuthenticationManager manager = new CustomAuthenticationManager(userService, passwordEncoder);

        AuthenticationException ex = assertThrows(AuthenticationException.class,
                () -> manager.authenticate(attempt("ghost@test.com", "Password1!")));

        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(passwordEncoder, times(1)).matches(eq("Password1!"), hash.capture());
        org.junit.jupiter.api.Assertions.assertFalse(hash.getValue() == null || hash.getValue().isBlank());
        org.junit.jupiter.api.Assertions.assertFalse(String.valueOf(ex.getMessage()).contains("ghost@test.com"));
    }

    @Test
    void should_give_same_message_and_check_hash_when_account_is_disabled_or_password_wrong() {
        User disabled = new User();
        disabled.setEmail("off@test.com");
        disabled.setPasswordHash("realHash");
        disabled.setIsActive(true);
        disabled.setDeactivated(true);
        User enabled = new User();
        enabled.setEmail("on@test.com");
        enabled.setPasswordHash("realHash");
        enabled.setIsActive(true);
        org.mockito.Mockito.lenient().when(passwordEncoder.encode(anyString())).thenReturn("dummyHash");
        when(userService.loadUserByUsername("off@test.com")).thenReturn(new UserDetail(disabled));
        when(userService.loadUserByUsername("on@test.com")).thenReturn(new UserDetail(enabled));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(false);
        CustomAuthenticationManager manager = new CustomAuthenticationManager(userService, passwordEncoder);

        AuthenticationException off = assertThrows(AuthenticationException.class,
                () -> manager.authenticate(attempt("off@test.com", "Password1!")));
        AuthenticationException wrong = assertThrows(AuthenticationException.class,
                () -> manager.authenticate(attempt("on@test.com", "bad")));

        verify(passwordEncoder, times(1)).matches(eq("Password1!"), any());
        assertEquals(wrong.getMessage(), off.getMessage());
        org.junit.jupiter.api.Assertions.assertTrue(wrong instanceof BadCredentialsException);
    }
}
