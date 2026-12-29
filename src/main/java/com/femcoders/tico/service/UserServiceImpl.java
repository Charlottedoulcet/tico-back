package com.femcoders.tico.service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.femcoders.tico.exception.BadRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

import com.femcoders.tico.dto.request.AdminCreateUserRequest;
import com.femcoders.tico.dto.request.UpdateUserRequest;
import com.femcoders.tico.dto.response.CreateUserResponse;
import com.femcoders.tico.dto.response.UserResponse;
import com.femcoders.tico.entity.Ticket;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TicketStatus;
import com.femcoders.tico.enums.TokenType;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.exception.ConflictException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.mapper.UserMapper;
import com.femcoders.tico.repository.TicketRepository;
import com.femcoders.tico.repository.UserRepository;
import com.femcoders.tico.security.UserDetail;
import com.femcoders.tico.utils.EmailMaskingUtils;


import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private static final Logger log = LoggerFactory.getLogger(UserServiceImpl.class);
    private static final String ACTIVATION_EMAIL_FAILED_MESSAGE =
            "Usuario creado, pero no se ha podido enviar el email de activación.";

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final ActivationService activationService;
    private final EmailService emailService;
    private final TicketRepository ticketRepository;
    private final AuthService authService;
    private final NotificationService notificationService;

    @Override
    @Transactional
    public CreateUserResponse createUser(AdminCreateUserRequest userDto) {
        requireRoles(userDto.roles());
        if (userRepository.existsByEmailIgnoreCase(normalizeEmail(userDto.email()))) {
            throw new ConflictException("Ya existe un usuario con ese email.");
        }
        User user = userMapper.toEntity(userDto);
        user.setEmail(normalizeEmail(userDto.email()));
        user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        User savedUser = userRepository.save(user);

        String code = activationService.generateCodeAndSaveToken(savedUser, TokenType.ACTIVATION);

        boolean emailSent;
        try {
            emailService.sendActivationEmail(savedUser.getEmail(), savedUser.getName(), code);
            emailSent = true;
        } catch (Exception e) {
            log.warn("No se pudo enviar el email de activación al usuario {} ({}): {}", savedUser.getId(),
                    EmailMaskingUtils.maskEmail(savedUser.getEmail()),
                    EmailMaskingUtils.describeCause(e, savedUser.getEmail()));
            emailSent = false;
        }

        UserResponse base = userMapper.toResponseDTO(savedUser);
        return new CreateUserResponse(base.id(), base.name(), base.email(), base.roles(), base.isActive(),
                base.openTickets(), base.createdAt(), base.deactivated(), emailSent,
                emailSent ? null : ACTIVATION_EMAIL_FAILED_MESSAGE);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<UserResponse> getAllUsers(Pageable pageable) {
        Map<Long, Long> createdCounts = ticketRepository.countOpenTicketsPerUser()
                .stream()
                .collect(Collectors.toMap(
                        row -> (Long) row[0],
                        row -> (Long) row[1]));

        Map<Long, Long> assignedCounts = ticketRepository.countOpenTicketsPerAdmin()
                .stream()
                .collect(Collectors.toMap(
                        row -> (Long) row[0],
                        row -> (Long) row[1]));

        return userRepository.findAll(pageable)
                .map(user -> {
                    UserResponse base = userMapper.toResponseDTO(user);
                    long open = user.getRoles().contains(UserRole.ADMIN)
                            ? assignedCounts.getOrDefault(user.getId(), 0L) + createdCounts.getOrDefault(user.getId(), 0L)
                            : createdCounts.getOrDefault(user.getId(), 0L);

                    return new UserResponse(
                            base.id(), base.name(), base.email(),
                            base.roles(), base.isActive(), open, base.createdAt(), base.deactivated());
                });
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        return userRepository.findByEmailIgnoreCase(email)
                .map(UserDetail::new)
                .orElseThrow(() -> new UsernameNotFoundException("Usuario no encontrado: " + email));
    }

    @Override
    public Page<UserResponse> getAllAdmins(Pageable pageable) {
        return userRepository.findByRolesContainingAndIsActiveTrueAndDeactivatedFalse(UserRole.ADMIN, pageable)
                .map(userMapper::toResponseDTO);
    }

    @Override
    public UserResponse getUserById(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario", "id", id));
        return userMapper.toResponseDTO(user);
    }

    @Override
    @Transactional
    public UserResponse updateUser(Long id, UpdateUserRequest dto) {
        requireRoles(dto.roles());
        User currentUser = authService.getAuthenticatedUser();

        if (currentUser.getId().equals(id) && !dto.roles().contains(UserRole.ADMIN)) {
            throw new BadRequestException("No puedes eliminarte el rol de administrador");
        }

        User target = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario", "id", id));

        if (target.getRoles().contains(UserRole.ADMIN)
                && !Boolean.TRUE.equals(target.getDeactivated())
                && !dto.roles().contains(UserRole.ADMIN)
                && isLastActiveAdmin()) {
            throw new ConflictException("No puedes degradar al único administrador activo del sistema");
        }

        String email = normalizeEmail(dto.email());
        boolean emailChanged = !email.equalsIgnoreCase(target.getEmail());
        if (emailChanged && userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Ya existe un usuario con ese email.");
        }

        if (target.getRoles().contains(UserRole.ADMIN)
                && !dto.roles().contains(UserRole.ADMIN)
                && !ticketRepository.findByAssignedToIdAndStatusNot(id, TicketStatus.CLOSED).isEmpty()) {
            throw new ConflictException(
                    "El administrador tiene tickets abiertos asignados. Debes reasignarlos antes de quitarle el rol de administrador.");
        }

        userMapper.updateEntity(dto, target);
        target.setEmail(email);
        UserResponse response = userMapper.toResponseDTO(userRepository.save(target));
        if (emailChanged) {
            // Ends the sessions opened with the old email, which may later be given to someone else.
            userRepository.incrementSessionVersion(id);
        }
        return response;
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    // Locks the active admin rows first, so concurrent requests are counted one after another.
    private boolean isLastActiveAdmin() {
        userRepository.lockActiveAdmins(UserRole.ADMIN);
        return userRepository.countActiveAdmins(UserRole.ADMIN) <= 1;
    }

    private void requireRoles(Set<UserRole> roles) {
        if (roles == null || roles.isEmpty()) {
            throw new BadRequestException("Se requiere al menos un rol");
        }
    }

    @Override
    @Transactional
    public UserResponse toggleUserActive(Long id, String reassignEmail) {
        User currentUser = authService.getAuthenticatedUser();
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario", "id", id));

        boolean isCurrentlyActive = !Boolean.TRUE.equals(user.getDeactivated());

        if (currentUser.getId().equals(id) && isCurrentlyActive) {
            throw new BadRequestException("No puedes desactivar tu propia cuenta");
        }

        if (user.getRoles().contains(UserRole.ADMIN)
                && isCurrentlyActive
                && isLastActiveAdmin()) {
            throw new ConflictException("No puedes desactivar al único administrador activo del sistema");
        }

        if (isCurrentlyActive) {
            if (user.getRoles().contains(UserRole.ADMIN)) {
                List<Ticket> assignedTickets = ticketRepository.findByAssignedToIdAndStatusNot(id, TicketStatus.CLOSED);
                List<Ticket> createdTickets = ticketRepository.findByCreatedByIdAndStatusNot(id, TicketStatus.CLOSED);

                if (!assignedTickets.isEmpty() || !createdTickets.isEmpty()) {
                    if (reassignEmail == null || reassignEmail.isBlank()) {
                        throw new ConflictException(
                                "El administrador tiene tickets activos. Proporciona un email para reasignarlos.");
                    }
                    User newOwner = userRepository.findByEmailIgnoreCase(reassignEmail)
                            .orElseThrow(() -> new ResourceNotFoundException("Usuario", "email", reassignEmail));
                    if (!Boolean.TRUE.equals(newOwner.getIsActive()) || Boolean.TRUE.equals(newOwner.getDeactivated())
                            || !newOwner.getRoles().contains(UserRole.ADMIN)) {
                        throw new BadRequestException("El usuario destino debe ser un administrador activo.");
                    }
                    assignedTickets.forEach(t -> {
                        t.setAssignedTo(newOwner);
                        notificationService.create(t.getId(), currentUser, newOwner.getId(),
                                "Se te ha asignado el ticket: " + t.getEmailSubject());
                    });
                    createdTickets.forEach(t -> {
                        t.setCreatedBy(newOwner);
                        notificationService.create(t.getId(), currentUser, newOwner.getId(),
                                "Se te ha transferido el ticket: " + t.getEmailSubject());
                    });
                }
            } else {
                if (reassignEmail != null && !reassignEmail.isBlank()) {
                    User newOwner = userRepository.findByEmailIgnoreCase(reassignEmail)
                            .orElseThrow(() -> new ResourceNotFoundException("Usuario", "email", reassignEmail));
                    if (!Boolean.TRUE.equals(newOwner.getIsActive()) || Boolean.TRUE.equals(newOwner.getDeactivated())
                            || !newOwner.getRoles().contains(UserRole.EMPLOYEE)) {
                        throw new BadRequestException("El usuario destino debe ser un empleado activo.");
                    }
                    List<Ticket> createdTickets = ticketRepository.findByCreatedByIdAndStatusNot(id, TicketStatus.CLOSED);
                    createdTickets.forEach(t -> {
                        t.setCreatedBy(newOwner);
                        notificationService.create(t.getId(), currentUser, newOwner.getId(),
                                "Se te ha transferido el ticket: " + t.getEmailSubject());
                    });
                }
            }
        }

        user.setDeactivated(isCurrentlyActive);
        return userMapper.toResponseDTO(userRepository.save(user));
    }
}
