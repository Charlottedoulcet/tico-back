package com.femcoders.tico.config;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminInitializerTest {

    private static final String EMAIL = "owner@tico.com";
    private static final String NAME = "Owner";
    private static final String PASSWORD = "S3cret-Passw0rd!";

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    private AdminInitializer initializer;
    private ListAppender<ILoggingEvent> appender;
    private Logger logger;

    @BeforeEach
    void setUp() {
        initializer = new AdminInitializer(userRepository, passwordEncoder);
        logger = (Logger) LoggerFactory.getLogger(AdminInitializer.class);
        logger.setLevel(Level.ALL);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
    }

    private void configure(String email, String name, String password) {
        ReflectionTestUtils.setField(initializer, "adminEmail", email);
        ReflectionTestUtils.setField(initializer, "adminName", name);
        ReflectionTestUtils.setField(initializer, "adminPassword", password);
    }

    private void run() throws Exception {
        initializer.run(new DefaultApplicationArguments());
    }

    private List<ILoggingEvent> warns() {
        return appender.list.stream().filter(e -> e.getLevel() == Level.WARN).toList();
    }

    private void assertNoPasswordInLogs(String password) {
        for (ILoggingEvent e : appender.list) {
            assertFalse(e.getFormattedMessage().contains(password), "password leaked in log");
        }
    }

    @Test
    void should_create_active_admin_with_encoded_password_when_none_exists() throws Exception {
        configure(EMAIL, NAME, PASSWORD);
        when(userRepository.countByRolesContaining(UserRole.ADMIN)).thenReturn(0L);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("hashed");

        run();

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(1)).save(captor.capture());
        User saved = captor.getValue();
        assertEquals(EMAIL, saved.getEmail());
        assertEquals(NAME, saved.getName());
        assertEquals("hashed", saved.getPasswordHash());
        assertEquals(Set.of(UserRole.ADMIN), saved.getRoles());
        assertTrue(saved.getIsActive());
        assertNoPasswordInLogs(PASSWORD);
    }

    @Test
    void should_not_save_or_log_settings_when_admin_already_exists() throws Exception {
        configure("other@tico.com", "Other", PASSWORD);
        when(userRepository.countByRolesContaining(UserRole.ADMIN)).thenReturn(1L);

        run();

        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
        assertTrue(warns().isEmpty());
        for (ILoggingEvent e : appender.list) {
            assertFalse(e.getFormattedMessage().contains("other@tico.com"));
        }
        assertNoPasswordInLogs(PASSWORD);
    }

    @Test
    void should_create_only_one_admin_when_run_twice() throws Exception {
        configure(EMAIL, NAME, PASSWORD);
        when(userRepository.countByRolesContaining(UserRole.ADMIN)).thenReturn(0L, 1L);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("hashed");

        run();
        run();

        verify(userRepository, times(1)).save(any(User.class));
    }

    @Test
    void should_warn_and_not_save_when_email_belongs_to_non_admin() throws Exception {
        configure(EMAIL, NAME, PASSWORD);
        User employee = new User();
        employee.setEmail(EMAIL);
        employee.getRoles().add(UserRole.EMPLOYEE);
        lenient().when(userRepository.countByRolesContaining(UserRole.ADMIN)).thenReturn(0L);
        lenient().when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(employee));
        lenient().when(passwordEncoder.encode(PASSWORD)).thenReturn("hashed");

        assertDoesNotThrow(this::run);

        verify(userRepository, never()).save(any());
        assertEquals(1, warns().size());
        assertEquals(Set.of(UserRole.EMPLOYEE), employee.getRoles());
        assertNoPasswordInLogs(PASSWORD);
    }

    @Test
    void should_not_log_password_when_it_equals_email_on_creation() throws Exception {
        configure(EMAIL, NAME, EMAIL);
        when(userRepository.countByRolesContaining(UserRole.ADMIN)).thenReturn(0L);
        when(passwordEncoder.encode(EMAIL)).thenReturn("hashed");

        run();

        verify(userRepository, times(1)).save(any(User.class));
        assertNoPasswordInLogs(EMAIL);
    }

    @Test
    void should_not_log_password_when_it_equals_email_and_email_belongs_to_non_admin() throws Exception {
        configure(EMAIL, NAME, EMAIL);
        when(userRepository.countByRolesContaining(UserRole.ADMIN)).thenReturn(0L);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(new User()));

        run();

        verify(userRepository, never()).save(any());
        assertEquals(1, warns().size());
        assertNoPasswordInLogs(EMAIL);
    }

    @Test
    void should_propagate_integrity_failure_without_claiming_another_instance_created_admin() throws Exception {
        configure(EMAIL, NAME, PASSWORD);
        when(userRepository.countByRolesContaining(UserRole.ADMIN)).thenReturn(0L);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenThrow(new DataIntegrityViolationException("too long"));

        assertThrows(DataIntegrityViolationException.class, this::run);

        assertTrue(appender.list.isEmpty());
    }

    @Test
    void should_not_log_password_when_it_is_a_word_of_the_creation_message() throws Exception {
        configure(EMAIL, NAME, "creado");
        when(userRepository.countByRolesContaining(UserRole.ADMIN)).thenReturn(0L);
        when(passwordEncoder.encode("creado")).thenReturn("hashed");

        run();

        verify(userRepository, times(1)).save(any(User.class));
        assertFalse(appender.list.isEmpty());
        assertNoPasswordInLogs("creado");
    }

    @Test
    void should_not_log_password_when_it_is_a_word_of_the_missing_variables_warning() throws Exception {
        configure("", NAME, "variables");
        when(userRepository.countByRolesContaining(UserRole.ADMIN)).thenReturn(0L);

        run();

        assertEquals(1, warns().size());
        assertTrue(warns().get(0).getFormattedMessage().contains("ADMIN_EMAIL"));
        assertNoPasswordInLogs("variables");
    }

    @Test
    void should_not_log_password_when_it_is_a_word_of_the_non_admin_email_warning() throws Exception {
        configure(EMAIL, NAME, "usuario");
        when(userRepository.countByRolesContaining(UserRole.ADMIN)).thenReturn(0L);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(new User()));

        run();

        assertEquals(1, warns().size());
        assertNoPasswordInLogs("usuario");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "NULL, Owner, pw-value-1, ADMIN_EMAIL",
            "'   ', Owner, pw-value-1, ADMIN_EMAIL",
            "owner@tico.com, '', pw-value-1, ADMIN_NAME",
            "owner@tico.com, Owner, NULL, ADMIN_PASSWORD",
            "owner@tico.com, Owner, '  ', ADMIN_PASSWORD"
    })
    void should_warn_once_naming_missing_variable_when_setting_is_blank(
            String email, String name, String password, String expectedVar) throws Exception {
        configure(email, name, password);
        lenient().when(userRepository.countByRolesContaining(UserRole.ADMIN)).thenReturn(0L);

        assertDoesNotThrow(this::run);

        verify(userRepository, never()).save(any());
        assertEquals(1, warns().size());
        assertTrue(warns().get(0).getFormattedMessage().contains(expectedVar));
        if (password != null && !password.isBlank()) {
            assertNoPasswordInLogs(password);
        }
    }

    @Test
    void should_list_all_three_variables_in_docs() throws Exception {
        List<String> vars = List.of("ADMIN_EMAIL", "ADMIN_NAME", "ADMIN_PASSWORD");
        for (String file : List.of(".env.example", "render.yaml", "README.md")) {
            String content = Files.readString(Path.of(file));
            for (String var : vars) {
                assertTrue(content.contains(var), file + " must mention " + var);
            }
        }
        String render = Files.readString(Path.of("render.yaml"));
        for (String var : vars) {
            int i = render.indexOf("key: " + var);
            assertTrue(i >= 0, "render.yaml needs key: " + var);
            int end = Math.min(render.length(), i + 80);
            assertTrue(render.substring(i, end).contains("sync: false"), var + " needs sync: false");
        }
        assertTrue(Files.readString(Path.of("README.md")).contains("AdminInitializer.java"));
    }
}
