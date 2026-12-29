package com.femcoders.tico.service;

import com.femcoders.tico.dto.request.AdminCreateUserRequest;
import com.femcoders.tico.dto.request.UpdateUserRequest;
import com.femcoders.tico.dto.response.CreateUserResponse;
import com.femcoders.tico.dto.response.UserResponse;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.exception.BadRequestException;
import com.femcoders.tico.exception.ConflictException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.mapper.UserMapper;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserMapper userMapper;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private ActivationService activationService;

    @Mock
    private EmailService emailService;

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private AuthService authService;

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private UserServiceImpl userService;

    private User user;
    private UserResponse mockResponse;
    private AdminCreateUserRequest createRequest;


    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setName("Ana García");
        user.setEmail("ana@tico.com");
        user.setIsActive(false);

        mockResponse = new UserResponse(1L, "Ana García", "ana@tico.com", Set.of("EMPLOYEE"), false, 0L, LocalDateTime.now(), false);
        createRequest = new AdminCreateUserRequest("Ana García", "ana@tico.com", Set.of(com.femcoders.tico.enums.UserRole.EMPLOYEE));
    }

    private static void assertCopiedFrom(UserResponse expected, CreateUserResponse actual) {
        assertEquals(expected.id(), actual.id());
        assertEquals(expected.name(), actual.name());
        assertEquals(expected.email(), actual.email());
        assertEquals(expected.roles(), actual.roles());
        assertEquals(expected.isActive(), actual.isActive());
        assertEquals(expected.openTickets(), actual.openTickets());
        assertEquals(expected.createdAt(), actual.createdAt());
        assertEquals(expected.deactivated(), actual.deactivated());
    }

    @Test
    void createUser_whenAllIsOk_generatesTokenAndSendsEmail() {
        when(userMapper.toEntity(createRequest)).thenReturn(user);
        when(passwordEncoder.encode(anyString())).thenReturn("hashed_temp_password");
        when(userRepository.save(user)).thenReturn(user);
        when(activationService.generateCodeAndSaveToken(user, TokenType.ACTIVATION)).thenReturn("ABC123");
        when(userMapper.toResponseDTO(user)).thenReturn(mockResponse);

        CreateUserResponse result = userService.createUser(createRequest);

        assertNotNull(result);
        assertTrue(result.activationEmailSent());
        assertNull(result.message());
        assertCopiedFrom(mockResponse, result);

        verify(activationService).generateCodeAndSaveToken(user, TokenType.ACTIVATION);
        verify(emailService).sendActivationEmail("ana@tico.com", "Ana García", "ABC123");
    }

    @Test
    void createUser_whenEmailFails_stillCreatesUser() {
        when(userMapper.toEntity(createRequest)).thenReturn(user);
        when(passwordEncoder.encode(anyString())).thenReturn("hashed_temp_password");
        when(userRepository.save(user)).thenReturn(user);
        when(activationService.generateCodeAndSaveToken(user, TokenType.ACTIVATION)).thenReturn("ABC123");

        doThrow(new RuntimeException("SMTP caído")).when(emailService)
                .sendActivationEmail(anyString(), anyString(), anyString());

        when(userMapper.toResponseDTO(user)).thenReturn(mockResponse);

        CreateUserResponse result = assertDoesNotThrow(() -> userService.createUser(createRequest));

        assertNotNull(result);

        verify(userRepository).save(user);
    }

    @Test
    void should_return_activation_email_sent_false_with_message_when_email_fails() {
        when(userMapper.toEntity(createRequest)).thenReturn(user);
        when(passwordEncoder.encode(anyString())).thenReturn("hashed_temp_password");
        when(userRepository.save(user)).thenReturn(user);
        when(activationService.generateCodeAndSaveToken(user, TokenType.ACTIVATION)).thenReturn("ABC123");
        doThrow(new RuntimeException("SMTP caído")).when(emailService)
                .sendActivationEmail(anyString(), anyString(), anyString());
        when(userMapper.toResponseDTO(user)).thenReturn(mockResponse);

        CreateUserResponse result = assertDoesNotThrow(() -> userService.createUser(createRequest));

        assertFalse(result.activationEmailSent());
        assertEquals("Usuario creado, pero no se ha podido enviar el email de activación.", result.message());
        assertCopiedFrom(mockResponse, result);
        verify(userRepository, times(1)).save(user);
        verify(activationService).generateCodeAndSaveToken(user, TokenType.ACTIVATION);
    }

    @Test
    void getUserById_whenUserExists_returnsUserResponse() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userMapper.toResponseDTO(user)).thenReturn(mockResponse);

        UserResponse result = userService.getUserById(1L);

        assertNotNull(result);
        assertEquals("Ana García", result.name());
        assertEquals("ana@tico.com", result.email());
}

    @Test
    void getUserById_whenUserNotFound_throwsResourceNotFoundException() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> userService.getUserById(99L));
    }

    @Test
    void updateUser_whenAdminRemovesOwnAdminRole_throwsBadRequestException() {
        User adminUser = new User();
        adminUser.setId(1L);
        adminUser.setRoles(Set.of(UserRole.ADMIN));

        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));
        when(authService.getAuthenticatedUser()).thenReturn(adminUser);

        assertThrows(BadRequestException.class, () -> userService.updateUser(1L, dto));
    }

    @Test
    void should_throw_bad_request_and_not_save_when_create_user_has_empty_roles() {
        AdminCreateUserRequest noRoles = new AdminCreateUserRequest("Ana García", "ana@tico.com", Set.of());

        BadRequestException ex = assertThrows(BadRequestException.class, () -> userService.createUser(noRoles));

        assertTrue(ex.getMessage().contains("Se requiere al menos un rol"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void should_throw_bad_request_and_not_save_when_update_user_has_empty_roles() {
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com", Set.of());

        BadRequestException ex = assertThrows(BadRequestException.class, () -> userService.updateUser(1L, dto));

        assertTrue(ex.getMessage().contains("Se requiere al menos un rol"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void should_throw_bad_request_and_not_save_when_update_user_has_null_roles() {
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com", null);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> userService.updateUser(1L, dto));

        assertTrue(ex.getMessage().contains("Se requiere al menos un rol"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void updateUser_whenDegradingLastAdmin_throwsConflictException() {
        User currentAdmin = new User();
        currentAdmin.setId(2L);
        currentAdmin.setRoles(Set.of(UserRole.ADMIN));

        User targetAdmin = new User();
        targetAdmin.setId(1L);
        targetAdmin.setRoles(Set.of(UserRole.ADMIN));

        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));

        when(authService.getAuthenticatedUser()).thenReturn(currentAdmin);
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(1L);

        assertThrows(ConflictException.class, () -> userService.updateUser(1L, dto));
    }

    private User adminTarget() {
        User target = new User();
        target.setId(1L);
        target.setRoles(Set.of(UserRole.ADMIN));
        return target;
    }

    private User callerAdmin() {
        User caller = new User();
        caller.setId(2L);
        caller.setRoles(Set.of(UserRole.ADMIN));
        return caller;
    }

    @Test
    void should_throw_conflict_and_not_save_when_removing_admin_role_with_open_tickets() {
        User target = adminTarget();
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));
        when(authService.getAuthenticatedUser()).thenReturn(callerAdmin());
        when(userRepository.findById(1L)).thenReturn(Optional.of(target));
        lenient().when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(2L);
        lenient().when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED))
                .thenReturn(List.of(new Ticket()));

        ConflictException ex = assertThrows(ConflictException.class, () -> userService.updateUser(1L, dto));

        assertTrue(ex.getMessage().toLowerCase().contains("reasign"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void should_save_when_removing_admin_role_and_no_open_tickets() {
        User target = adminTarget();
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));
        when(authService.getAuthenticatedUser()).thenReturn(callerAdmin());
        when(userRepository.findById(1L)).thenReturn(Optional.of(target));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(2L);
        lenient().when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED))
                .thenReturn(List.of());
        when(userRepository.save(target)).thenReturn(target);
        when(userMapper.toResponseDTO(target)).thenReturn(mockResponse);

        assertNotNull(userService.updateUser(1L, dto));

        verify(userRepository).save(target);
    }

    @Test
    void should_save_when_removing_admin_role_after_open_tickets_are_reassigned() {
        User target = adminTarget();
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));
        when(authService.getAuthenticatedUser()).thenReturn(callerAdmin());
        when(userRepository.findById(1L)).thenReturn(Optional.of(target));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(2L);
        when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED))
                .thenReturn(List.of(new Ticket()))
                .thenReturn(List.of());
        when(userRepository.save(target)).thenReturn(target);
        when(userMapper.toResponseDTO(target)).thenReturn(mockResponse);

        assertThrows(ConflictException.class, () -> userService.updateUser(1L, dto));
        verify(userRepository, never()).save(any());

        assertNotNull(userService.updateUser(1L, dto));
        verify(userRepository).save(target);
    }

    @Test
    void should_save_when_user_keeps_admin_role_even_with_open_tickets() {
        User target = adminTarget();
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com",
                Set.of(UserRole.ADMIN, UserRole.EMPLOYEE));
        when(authService.getAuthenticatedUser()).thenReturn(callerAdmin());
        when(userRepository.findById(1L)).thenReturn(Optional.of(target));
        lenient().when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED))
                .thenReturn(List.of(new Ticket()));
        when(userRepository.save(target)).thenReturn(target);
        when(userMapper.toResponseDTO(target)).thenReturn(mockResponse);

        assertNotNull(userService.updateUser(1L, dto));

        verify(userRepository).save(target);
    }

    @Test
    void should_not_block_role_change_when_target_was_not_admin_even_if_tickets_exist() {
        User target = new User();
        target.setId(1L);
        target.setRoles(Set.of(UserRole.EMPLOYEE));
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));
        when(authService.getAuthenticatedUser()).thenReturn(callerAdmin());
        when(userRepository.findById(1L)).thenReturn(Optional.of(target));
        lenient().when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED))
                .thenReturn(List.of(new Ticket()));
        when(userRepository.save(target)).thenReturn(target);
        when(userMapper.toResponseDTO(target)).thenReturn(mockResponse);

        assertNotNull(userService.updateUser(1L, dto));

        verify(userRepository).save(target);
    }

    @Test
    void updateUser_whenAllIsOk_returnsUpdatedUser() {
        User currentAdmin = new User();
        currentAdmin.setId(2L);
        currentAdmin.setRoles(Set.of(UserRole.ADMIN));

        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));

        when(authService.getAuthenticatedUser()).thenReturn(currentAdmin);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        when(userMapper.toResponseDTO(user)).thenReturn(mockResponse);

        UserResponse result = userService.updateUser(1L, dto);

        assertNotNull(result);
        verify(userMapper).updateEntity(dto, user);
        verify(userRepository).save(user);
    }

    @Test
    void should_throw_conflict_and_save_nothing_when_new_email_belongs_to_another_user_in_other_capitals() {
        User currentAdmin = new User();
        currentAdmin.setId(2L);
        currentAdmin.setRoles(Set.of(UserRole.ADMIN));
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "  Taken@TICO.com ", Set.of(UserRole.EMPLOYEE));

        when(authService.getAuthenticatedUser()).thenReturn(currentAdmin);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.existsByEmailIgnoreCase(argThat(e -> "taken@tico.com".equalsIgnoreCase(e.trim()))))
                .thenReturn(true);

        assertThrows(ConflictException.class, () -> userService.updateUser(1L, dto));

        verify(userRepository, never()).save(any());
        verify(userRepository, never()).incrementSessionVersion(any());
    }

    @Test
    void should_not_conflict_nor_bump_session_when_email_only_changes_capitals() {
        User currentAdmin = new User();
        currentAdmin.setId(2L);
        currentAdmin.setRoles(Set.of(UserRole.ADMIN));
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ANA@Tico.com", Set.of(UserRole.EMPLOYEE));

        when(authService.getAuthenticatedUser()).thenReturn(currentAdmin);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        lenient().when(userRepository.existsByEmailIgnoreCase(any())).thenReturn(true);
        when(userRepository.save(user)).thenReturn(user);
        when(userMapper.toResponseDTO(user)).thenReturn(mockResponse);

        assertDoesNotThrow(() -> userService.updateUser(1L, dto));

        verify(userRepository).save(user);
        verify(userRepository, never()).incrementSessionVersion(any());
    }

    @Test
    void should_bump_session_version_once_when_email_really_changes() {
        User currentAdmin = new User();
        currentAdmin.setId(2L);
        currentAdmin.setRoles(Set.of(UserRole.ADMIN));
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "nueva@tico.com", Set.of(UserRole.EMPLOYEE));

        when(authService.getAuthenticatedUser()).thenReturn(currentAdmin);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.existsByEmailIgnoreCase(any())).thenReturn(false);
        when(userRepository.save(user)).thenReturn(user);
        when(userMapper.toResponseDTO(user)).thenReturn(mockResponse);

        userService.updateUser(1L, dto);

        verify(userRepository, times(1)).incrementSessionVersion(1L);
    }

    @Test
    void createUser_whenEmailAlreadyUsed_throwsConflictAndSavesNothing() {
        when(userRepository.existsByEmailIgnoreCase("ana@tico.com")).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class, () -> userService.createUser(createRequest));

        assertEquals("Ya existe un usuario con ese email.", ex.getMessage());
        verify(userRepository, never()).save(any());
        verifyNoInteractions(activationService, emailService);
    }

    @Test
    void updateUser_whenEmailBelongsToAnotherUser_throwsConflictAndSavesNothing() {
        User currentAdmin = new User();
        currentAdmin.setId(2L);
        currentAdmin.setRoles(Set.of(UserRole.ADMIN));
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "otro@tico.com", Set.of(UserRole.EMPLOYEE));

        when(authService.getAuthenticatedUser()).thenReturn(currentAdmin);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.existsByEmailIgnoreCase("otro@tico.com")).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class, () -> userService.updateUser(1L, dto));

        assertEquals("Ya existe un usuario con ese email.", ex.getMessage());
        verify(userMapper, never()).updateEntity(any(), any());
        verify(userRepository, never()).save(any());
    }

    @Test
    void toggleUserActive_whenDeactivatingOwnAccount_throwsBadRequestException() {
        User currentUser = new User();
        currentUser.setId(1L);
        currentUser.setIsActive(true);
        currentUser.setRoles(Set.of(UserRole.EMPLOYEE));

        when(authService.getAuthenticatedUser()).thenReturn(currentUser);
        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));

        assertThrows(BadRequestException.class, () -> userService.toggleUserActive(1L, null));
    }

    @Test
    void toggleUserActive_whenDeactivatingLastAdmin_throwsConflictException() {
        User currentUser = new User();
        currentUser.setId(2L);
        currentUser.setIsActive(true);
        currentUser.setRoles(Set.of(UserRole.ADMIN));

        User targetAdmin = new User();
        targetAdmin.setId(1L);
        targetAdmin.setIsActive(true);
        targetAdmin.setRoles(Set.of(UserRole.ADMIN));

        when(authService.getAuthenticatedUser()).thenReturn(currentUser);
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(1L);

        assertThrows(ConflictException.class, () -> userService.toggleUserActive(1L, null));
    }

    private User admin(long id, boolean active) {
        User u = new User();
        u.setId(id);
        u.setIsActive(active);
        u.setRoles(Set.of(UserRole.ADMIN));
        return u;
    }

    private void stubToggle(User current, User target) {
        when(authService.getAuthenticatedUser()).thenReturn(current);
        when(userRepository.findById(target.getId())).thenReturn(Optional.of(target));
        when(userRepository.save(target)).thenReturn(target);
        when(userMapper.toResponseDTO(target)).thenReturn(mockResponse);
    }

    @Test
    void toggleUserActive_whenDeactivatingActivatedUser_setsDeactivatedAndKeepsIsActive() {
        user.setIsActive(true);
        user.setRoles(Set.of(UserRole.EMPLOYEE));
        stubToggle(admin(2L, true), user);

        userService.toggleUserActive(1L, null);

        assertTrue(user.getDeactivated());
        assertTrue(user.getIsActive());
    }

    @Test
    void toggleUserActive_whenDeactivatingNeverActivatedUser_setsDeactivatedAndKeepsIsActiveFalse() {
        user.setIsActive(false);
        user.setRoles(Set.of(UserRole.EMPLOYEE));
        stubToggle(admin(2L, true), user);

        userService.toggleUserActive(1L, null);

        assertTrue(user.getDeactivated());
        assertFalse(user.getIsActive());
    }

    @Test
    void toggleUserActive_whenReactivatingUserWhoHadActivated_clearsDeactivatedAndKeepsIsActive() {
        user.setIsActive(true);
        user.setDeactivated(true);
        user.setRoles(Set.of(UserRole.EMPLOYEE));
        stubToggle(admin(2L, true), user);

        userService.toggleUserActive(1L, null);

        assertFalse(user.getDeactivated());
        assertTrue(user.getIsActive());
    }

    @Test
    void toggleUserActive_whenReactivatingNeverActivatedUser_doesNotMarkThemActive() {
        user.setIsActive(false);
        user.setDeactivated(true);
        user.setRoles(Set.of(UserRole.EMPLOYEE));
        stubToggle(admin(2L, true), user);

        userService.toggleUserActive(1L, null);

        assertFalse(user.getDeactivated());
        assertFalse(user.getIsActive());
    }

    @Test
    void toggleUserActive_whenDeactivatingOwnNeverActivatedAccount_throwsBadRequestException() {
        User currentUser = admin(1L, false);
        when(authService.getAuthenticatedUser()).thenReturn(currentUser);
        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));

        assertThrows(BadRequestException.class, () -> userService.toggleUserActive(1L, null));
        assertFalse(currentUser.getDeactivated());
    }

    @Test
    void toggleUserActive_whenDeactivatingLastNeverActivatedAdmin_throwsConflictException() {
        User targetAdmin = admin(1L, false);
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(1L);

        assertThrows(ConflictException.class, () -> userService.toggleUserActive(1L, null));
        assertFalse(targetAdmin.getDeactivated());
    }

    @Test
    void toggleUserActive_whenNeverActivatedAdminHasOpenTickets_andNoReassignEmail_throwsConflictException() {
        User targetAdmin = admin(1L, false);
        Ticket openTicket = new Ticket();
        openTicket.setId(1L);
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(2L);
        when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of(openTicket));
        when(ticketRepository.findByCreatedByIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of());

        assertThrows(ConflictException.class, () -> userService.toggleUserActive(1L, null));
        assertFalse(targetAdmin.getDeactivated());
    }

    @Test
    void toggleUserActive_whenReassignTargetAdminIsDeactivated_throwsBadRequestException() {
        User targetAdmin = admin(1L, true);
        User newOwner = admin(3L, true);
        newOwner.setDeactivated(true);
        Ticket openTicket = new Ticket();
        openTicket.setId(1L);
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(3L);
        when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of(openTicket));
        when(ticketRepository.findByCreatedByIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of());
        when(userRepository.findByEmailIgnoreCase("new@test.com")).thenReturn(Optional.of(newOwner));

        assertThrows(BadRequestException.class, () -> userService.toggleUserActive(1L, "new@test.com"));
        assertFalse(targetAdmin.getDeactivated());
    }

    @Test
    void toggleUserActive_whenReassignTargetAdminIsNotActivated_throwsBadRequestException() {
        User targetAdmin = admin(1L, true);
        User newOwner = admin(3L, false);
        Ticket openTicket = new Ticket();
        openTicket.setId(1L);
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(3L);
        when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of(openTicket));
        when(ticketRepository.findByCreatedByIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of());
        when(userRepository.findByEmailIgnoreCase("new@test.com")).thenReturn(Optional.of(newOwner));

        assertThrows(BadRequestException.class, () -> userService.toggleUserActive(1L, "new@test.com"));
    }

    @Test
    void toggleUserActive_whenReassignTargetEmployeeIsDeactivated_throwsBadRequestException() {
        user.setIsActive(true);
        user.setRoles(Set.of(UserRole.EMPLOYEE));
        User newOwner = new User();
        newOwner.setId(3L);
        newOwner.setIsActive(true);
        newOwner.setDeactivated(true);
        newOwner.setRoles(Set.of(UserRole.EMPLOYEE));
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.findByEmailIgnoreCase("new@test.com")).thenReturn(Optional.of(newOwner));

        assertThrows(BadRequestException.class, () -> userService.toggleUserActive(1L, "new@test.com"));
        assertFalse(user.getDeactivated());
    }

    @Test
    void getAllUsers_keepsDeactivatedFlagInTheResponse() {
        Pageable pageable = Pageable.unpaged();
        user.setDeactivated(true);
        user.setRoles(Set.of(UserRole.EMPLOYEE));
        UserResponse deactivatedResponse = new UserResponse(1L, "Ana García", "ana@tico.com",
                Set.of("EMPLOYEE"), true, 0L, LocalDateTime.now(), true);
        when(ticketRepository.countOpenTicketsPerUser()).thenReturn(List.of());
        when(ticketRepository.countOpenTicketsPerAdmin()).thenReturn(List.of());
        when(userRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(user)));
        when(userMapper.toResponseDTO(user)).thenReturn(deactivatedResponse);

        Page<UserResponse> result = userService.getAllUsers(pageable);

        assertTrue(result.getContent().get(0).deactivated());
        assertTrue(result.getContent().get(0).isActive());
    }

    @Test
    void getAllAdmins_excludesDeactivatedAdminsThroughTheRepositoryQuery() {
        Pageable pageable = Pageable.unpaged();
        User activeAdmin = admin(2L, true);
        when(userRepository.findByRolesContainingAndIsActiveTrueAndDeactivatedFalse(UserRole.ADMIN, pageable))
                .thenReturn(new PageImpl<>(List.of(activeAdmin)));
        when(userMapper.toResponseDTO(activeAdmin)).thenReturn(mockResponse);

        Page<UserResponse> result = userService.getAllAdmins(pageable);

        assertEquals(1, result.getTotalElements());
    }

    @Test
    void toggleUserActive_whenAdminHasActiveTickets_andNoReassignEmail_throwsConflictException() {
        User currentUser = new User();
        currentUser.setId(2L);
        currentUser.setIsActive(true);
        currentUser.setRoles(Set.of(UserRole.ADMIN));

        User targetAdmin = new User();
        targetAdmin.setId(1L);
        targetAdmin.setIsActive(true);
        targetAdmin.setRoles(Set.of(UserRole.ADMIN));

        Ticket activeTicket = new Ticket();
        activeTicket.setId(1L);

        when(authService.getAuthenticatedUser()).thenReturn(currentUser);
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(2L);
        when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED))
                .thenReturn(List.of(activeTicket));
        when(ticketRepository.findByCreatedByIdAndStatusNot(1L, TicketStatus.CLOSED))
                .thenReturn(List.of());

        assertThrows(ConflictException.class,
                () -> userService.toggleUserActive(1L, null));
    }

    @Test
    void toggleUserActive_whenAdminHasActiveTickets_andReassignEmailProvided_reassignsAndDeactivates() {
        User currentUser = new User();
        currentUser.setId(2L);
        currentUser.setIsActive(true);
        currentUser.setRoles(Set.of(UserRole.ADMIN));

        User targetAdmin = new User();
        targetAdmin.setId(1L);
        targetAdmin.setIsActive(true);
        targetAdmin.setRoles(Set.of(UserRole.ADMIN));

        User newOwner = new User();
        newOwner.setId(3L);
        newOwner.setIsActive(true);
        newOwner.setRoles(Set.of(UserRole.ADMIN));

        Ticket activeTicket = new Ticket();
        activeTicket.setId(1L);
        activeTicket.setEmailSubject("Ticket test");

        when(authService.getAuthenticatedUser()).thenReturn(currentUser);
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(2L);
        when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED))
                .thenReturn(List.of(activeTicket));
        when(ticketRepository.findByCreatedByIdAndStatusNot(1L, TicketStatus.CLOSED))
                .thenReturn(List.of());
        when(userRepository.findByEmailIgnoreCase(argThat(e -> "newowner@test.com".equalsIgnoreCase(e))))
                .thenReturn(Optional.of(newOwner));
        when(userRepository.save(targetAdmin)).thenReturn(targetAdmin);
        when(userMapper.toResponseDTO(targetAdmin)).thenReturn(mockResponse);

        UserResponse result = userService.toggleUserActive(1L, "NewOwner@Test.com");

        assertNotNull(result);
        assertEquals(newOwner, activeTicket.getAssignedTo());
        verify(userRepository).save(targetAdmin);
    }

    @Test
    void toggleUserActive_whenUserNotFound_throwsResourceNotFoundException() {
        User currentUser = new User();
        currentUser.setId(2L);
        currentUser.setIsActive(true);
        currentUser.setRoles(Set.of(UserRole.ADMIN));

        when(authService.getAuthenticatedUser()).thenReturn(currentUser);
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> userService.toggleUserActive(99L, null));
    }

    @Test
    void loadUserByUsername_whenEmailExists_returnsUserDetails() {
        when(userRepository.findByEmailIgnoreCase("ana@tico.com")).thenReturn(Optional.of(user));

        UserDetails result = userService.loadUserByUsername("ana@tico.com");

        assertNotNull(result);
        assertEquals("ana@tico.com", result.getUsername());
    }

    @Test
    void loadUserByUsername_whenEmailNotFound_throwsUsernameNotFoundException() {
        when(userRepository.findByEmailIgnoreCase("noexiste@tico.com")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class,
                () -> userService.loadUserByUsername("noexiste@tico.com"));
    }

    @Test
    void should_log_user_id_and_cause_without_full_address_when_activation_email_fails() {
        ch.qos.logback.classic.Logger logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory
                .getLogger(UserServiceImpl.class);
        ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent> appender = new ch.qos.logback.core.read.ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            user.setId(31L);
            when(userMapper.toEntity(createRequest)).thenReturn(user);
            when(passwordEncoder.encode(anyString())).thenReturn("hashed_temp_password");
            when(userRepository.save(user)).thenReturn(user);
            when(activationService.generateCodeAndSaveToken(user, TokenType.ACTIVATION)).thenReturn("ABC123");
            when(userMapper.toResponseDTO(user)).thenReturn(mockResponse);
            doThrow(new IllegalStateException("SMTP caído para ana@tico.com")).when(emailService)
                    .sendActivationEmail(anyString(), anyString(), anyString());

            userService.createUser(createRequest);

            List<String> logs = appender.list.stream().map(e -> e.getFormattedMessage()
                    + (e.getThrowableProxy() == null ? "" : " " + e.getThrowableProxy().getClassName() + " "
                            + e.getThrowableProxy().getMessage()))
                    .toList();
            assertTrue(logs.stream().anyMatch(l -> l.contains("31") && l.contains("IllegalStateException")
                    && l.contains("SMTP caído")));
            assertTrue(logs.stream().noneMatch(l -> l.contains("ana@tico.com")));
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    void toggleUserActive_whenDeactivatingActiveAdmin_locksAdminsBeforeCounting() {
        User targetAdmin = admin(1L, true);
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(1L);

        assertThrows(ConflictException.class, () -> userService.toggleUserActive(1L, null));

        org.mockito.InOrder order = inOrder(userRepository);
        order.verify(userRepository).lockActiveAdmins(UserRole.ADMIN);
        order.verify(userRepository).countActiveAdmins(UserRole.ADMIN);
    }

    @Test
    void toggleUserActive_whenAdminAlreadyDeactivated_isNotBlockedByLastAdminRule() {
        User targetAdmin = admin(1L, true);
        targetAdmin.setDeactivated(true);
        stubToggle(admin(2L, true), targetAdmin);

        assertDoesNotThrow(() -> userService.toggleUserActive(1L, null));
        verify(userRepository, never()).countActiveAdmins(any());
    }

    @Test
    void updateUser_whenDemotingLastActiveAdmin_locksAdminsBeforeCountingAndThrowsConflict() {
        User targetAdmin = admin(1L, true);
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(1L);

        assertThrows(ConflictException.class, () -> userService.updateUser(1L, dto));

        org.mockito.InOrder order = inOrder(userRepository);
        order.verify(userRepository).lockActiveAdmins(UserRole.ADMIN);
        order.verify(userRepository).countActiveAdmins(UserRole.ADMIN);
        verify(userRepository, never()).save(any());
    }

    @Test
    void updateUser_whenDemotingAlreadyDeactivatedAdmin_succeedsWithoutCounting() {
        User targetAdmin = admin(1L, true);
        targetAdmin.setDeactivated(true);
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.save(targetAdmin)).thenReturn(targetAdmin);
        when(userMapper.toResponseDTO(targetAdmin)).thenReturn(mockResponse);

        assertDoesNotThrow(() -> userService.updateUser(1L, dto));
        verify(userMapper).updateEntity(dto, targetAdmin);
        verify(userRepository, never()).countActiveAdmins(any());
    }

    @Test
    void updateUser_whenDemotingOneOfTwoActiveAdmins_appliesNewRoles() {
        User targetAdmin = admin(1L, true);
        UpdateUserRequest dto = new UpdateUserRequest("Ana García", "ana@tico.com", Set.of(UserRole.EMPLOYEE));
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(2L);
        when(userRepository.save(targetAdmin)).thenReturn(targetAdmin);
        when(userMapper.toResponseDTO(targetAdmin)).thenReturn(mockResponse);

        userService.updateUser(1L, dto);

        verify(userRepository).lockActiveAdmins(UserRole.ADMIN);
        verify(userMapper).updateEntity(dto, targetAdmin);
        verify(userRepository).save(targetAdmin);
    }

    private User employeeOwner(long id, boolean active) {
        User u = new User();
        u.setId(id);
        u.setIsActive(active);
        u.setRoles(Set.of(UserRole.EMPLOYEE));
        return u;
    }

    @Test
    void toggleUserActive_whenDeactivatingEmployeeWithReassignEmail_movesCreatedTicketsAndNotifiesNewOwner() {
        user.setIsActive(true);
        user.setRoles(Set.of(UserRole.EMPLOYEE));
        User current = admin(2L, true);
        User newOwner = employeeOwner(3L, true);
        Ticket first = new Ticket();
        first.setId(10L);
        first.setEmailSubject("[TICO-10] Uno");
        Ticket second = new Ticket();
        second.setId(11L);
        second.setEmailSubject("[TICO-11] Dos");
        stubToggle(current, user);
        when(userRepository.findByEmailIgnoreCase("new@test.com")).thenReturn(Optional.of(newOwner));
        when(ticketRepository.findByCreatedByIdAndStatusNot(1L, TicketStatus.CLOSED))
                .thenReturn(List.of(first, second));

        userService.toggleUserActive(1L, "new@test.com");

        assertEquals(newOwner, first.getCreatedBy());
        assertEquals(newOwner, second.getCreatedBy());
        verify(notificationService).create(10L, current, 3L, "Se te ha transferido el ticket: [TICO-10] Uno");
        verify(notificationService).create(11L, current, 3L, "Se te ha transferido el ticket: [TICO-11] Dos");
        verify(ticketRepository, never()).findByAssignedToIdAndStatusNot(any(), any());
        assertTrue(user.getDeactivated());
    }

    @Test
    void toggleUserActive_whenDeactivatingEmployeeWithoutReassignEmail_movesNothing() {
        user.setIsActive(true);
        user.setRoles(Set.of(UserRole.EMPLOYEE));
        stubToggle(admin(2L, true), user);

        userService.toggleUserActive(1L, " ");

        verify(ticketRepository, never()).findByCreatedByIdAndStatusNot(any(), any());
        verify(notificationService, never()).create(any(), any(), any(), any());
        assertTrue(user.getDeactivated());
    }

    @Test
    void toggleUserActive_whenEmployeeReassignEmailIsUnknown_throwsNotFoundAndDoesNotDeactivate() {
        user.setIsActive(true);
        user.setRoles(Set.of(UserRole.EMPLOYEE));
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.findByEmailIgnoreCase("ghost@test.com")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> userService.toggleUserActive(1L, "ghost@test.com"));
        assertFalse(user.getDeactivated());
        verify(userRepository, never()).save(any());
    }

    @Test
    void toggleUserActive_whenEmployeeReassignTargetIsNotAnActiveEmployee_throwsBadRequestWithMessage() {
        user.setIsActive(true);
        user.setRoles(Set.of(UserRole.EMPLOYEE));
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.findByEmailIgnoreCase("admin@test.com")).thenReturn(Optional.of(admin(3L, true)));
        when(userRepository.findByEmailIgnoreCase("inactive@test.com"))
                .thenReturn(Optional.of(employeeOwner(4L, false)));

        BadRequestException notEmployee = assertThrows(BadRequestException.class,
                () -> userService.toggleUserActive(1L, "admin@test.com"));
        BadRequestException inactive = assertThrows(BadRequestException.class,
                () -> userService.toggleUserActive(1L, "inactive@test.com"));

        assertEquals("El usuario destino debe ser un empleado activo.", notEmployee.getMessage());
        assertEquals("El usuario destino debe ser un empleado activo.", inactive.getMessage());
        verify(notificationService, never()).create(any(), any(), any(), any());
    }

    @Test
    void toggleUserActive_whenAdminHasOpenTicketsAndNoReassignEmail_throwsConflictWithMessage() {
        User targetAdmin = admin(1L, true);
        Ticket openTicket = new Ticket();
        openTicket.setId(1L);
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(2L);
        when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of());
        when(ticketRepository.findByCreatedByIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of(openTicket));

        ConflictException ex = assertThrows(ConflictException.class, () -> userService.toggleUserActive(1L, null));

        assertEquals("El administrador tiene tickets activos. Proporciona un email para reasignarlos.",
                ex.getMessage());
    }

    @Test
    void toggleUserActive_whenAdminReassignEmailIsUnknown_throwsNotFound() {
        User targetAdmin = admin(1L, true);
        Ticket openTicket = new Ticket();
        openTicket.setId(1L);
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(2L);
        when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of(openTicket));
        when(ticketRepository.findByCreatedByIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of());
        when(userRepository.findByEmailIgnoreCase("ghost@test.com")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> userService.toggleUserActive(1L, "ghost@test.com"));
        assertFalse(targetAdmin.getDeactivated());
    }

    @Test
    void toggleUserActive_whenAdminReassignTargetIsNotAnActiveAdmin_throwsBadRequestWithMessage() {
        User targetAdmin = admin(1L, true);
        Ticket openTicket = new Ticket();
        openTicket.setId(1L);
        when(authService.getAuthenticatedUser()).thenReturn(admin(2L, true));
        when(userRepository.findById(1L)).thenReturn(Optional.of(targetAdmin));
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(2L);
        when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of(openTicket));
        when(ticketRepository.findByCreatedByIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of());
        when(userRepository.findByEmailIgnoreCase("emp@test.com")).thenReturn(Optional.of(employeeOwner(3L, true)));

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> userService.toggleUserActive(1L, "emp@test.com"));

        assertEquals("El usuario destino debe ser un administrador activo.", ex.getMessage());
        assertFalse(targetAdmin.getDeactivated());
    }

    @Test
    void toggleUserActive_whenAdminHasAssignedAndCreatedTickets_notifiesNewOwnerWithEachText() {
        User current = admin(2L, true);
        User targetAdmin = admin(1L, true);
        User newOwner = admin(3L, true);
        Ticket assigned = new Ticket();
        assigned.setId(20L);
        assigned.setEmailSubject("[TICO-20] A");
        Ticket created = new Ticket();
        created.setId(21L);
        created.setEmailSubject("[TICO-21] B");
        stubToggle(current, targetAdmin);
        when(userRepository.countActiveAdmins(UserRole.ADMIN)).thenReturn(2L);
        when(ticketRepository.findByAssignedToIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of(assigned));
        when(ticketRepository.findByCreatedByIdAndStatusNot(1L, TicketStatus.CLOSED)).thenReturn(List.of(created));
        when(userRepository.findByEmailIgnoreCase("new@test.com")).thenReturn(Optional.of(newOwner));

        userService.toggleUserActive(1L, "new@test.com");

        assertEquals(newOwner, assigned.getAssignedTo());
        assertEquals(newOwner, created.getCreatedBy());
        verify(notificationService).create(20L, current, 3L, "Se te ha asignado el ticket: [TICO-20] A");
        verify(notificationService).create(21L, current, 3L, "Se te ha transferido el ticket: [TICO-21] B");
    }

}
