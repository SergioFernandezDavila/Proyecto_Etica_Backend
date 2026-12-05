package com.inmobiliaria.identity_service.service;

import com.inmobiliaria.identity_service.client.NotificationClient;
import com.inmobiliaria.identity_service.client.UserServiceClient;
import com.inmobiliaria.identity_service.client.dto.CreatePersonRequest;
import com.inmobiliaria.identity_service.client.dto.PersonType;
import com.inmobiliaria.identity_service.client.dto.UpdatePersonRequest;
import com.inmobiliaria.identity_service.domain.AuditLog;
import com.inmobiliaria.identity_service.domain.UserDocument;
import com.inmobiliaria.identity_service.domain.UserStatus;
import com.inmobiliaria.identity_service.domain.UserType;
import com.inmobiliaria.identity_service.dto.request.AssignRoleRequest;
import com.inmobiliaria.identity_service.dto.request.CreateUserRequest;
import com.inmobiliaria.identity_service.dto.request.UpdateUserRequest;
import com.inmobiliaria.identity_service.dto.response.ExternalRoleResponse;
import com.inmobiliaria.identity_service.dto.response.UserResponse;
import com.inmobiliaria.identity_service.exception.ResourceAlreadyExistsException;
import com.inmobiliaria.identity_service.exception.ResourceNotFoundException;
import com.inmobiliaria.identity_service.exception.UnauthorizedException;
import com.inmobiliaria.identity_service.repository.UserRepository;
import com.inmobiliaria.identity_service.security.Auditable;
import com.inmobiliaria.identity_service.security.PasswordPolicyValidator;
import com.inmobiliaria.identity_service.security.PermissionEvaluatorService;
import com.inmobiliaria.identity_service.security.ScopeType;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

  private final UserRepository userRepository;
  private final BCryptPasswordEncoder passwordEncoder;
  private final RoleClientService roleClientService;
  private final NotificationClient notificationClient;
  private final UserServiceClient userServiceClient;
  private final PasswordPolicyValidator passwordPolicyValidator;
  private final AuditService auditService;
  private final SequenceGeneratorService sequenceGeneratorService;
  private final PermissionEvaluatorService permissionEvaluatorService;

  @Auditable(action = "USER_CREATE", description = "New user created")
  public UserResponse create(CreateUserRequest request) {
    assertCreateScope(request.assignedAgentId());
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    String currentUserId = auth != null ? auth.getName() : null;
    List<String> currentRoles =
        auth != null
            ? auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .map(role -> role.startsWith("ROLE_") ? role.substring(5) : role)
                .toList()
            : List.of();

    List<ExternalRoleResponse> resolvedRoles =
        roleClientService.resolveAndValidateRoles(request.roleIds());

    boolean isAdminOrOsi = currentRoles.contains("ADMIN") || currentRoles.contains("OSI");
    if (currentRoles.contains("AGENT") && !isAdminOrOsi) {
      if (request.userType() != UserType.INTERESTED_CLIENT
          && request.userType() != UserType.OWNER) {
        throw new UnauthorizedException("Agents can only create INTERESTED_CLIENT or OWNER users");
      }
      if (request.assignedAgentId() == null || !request.assignedAgentId().equals(currentUserId)) {
        throw new UnauthorizedException("You can only assign clients to yourself");
      }
      boolean invalidRoleForAgent =
          resolvedRoles.stream()
              .map(ExternalRoleResponse::code)
              .anyMatch(
                  code ->
                      !"INTERESTED_CLIENT".equalsIgnoreCase(code)
                          && !"OWNER".equalsIgnoreCase(code));
      if (invalidRoleForAgent) {
        throw new UnauthorizedException(
            "Prevención de escalación de privilegios: Un agente solo puede asignar roles de cliente o propietario.");
      }
    }

    if (!isAdminOrOsi
        && resolvedRoles.stream()
            .map(ExternalRoleResponse::code)
            .anyMatch(code -> "ADMIN".equalsIgnoreCase(code) || "OSI".equalsIgnoreCase(code))) {
      throw new UnauthorizedException(
          "Prevención de escalación de privilegios: No tiene autorización para asignar roles administrativos.");
    }
    String normalizedEmail = request.email().trim().toLowerCase();

    if (userRepository.existsByEmailNormalized(normalizedEmail)) {
      throw new ResourceAlreadyExistsException("Email already exists: " + normalizedEmail);
    }

    if (request.taxId() != null && !request.taxId().isBlank()) {
      try {
        // Realiza la llamada para verificar si la persona existe por taxId
        Map<String, Object> personData = userServiceClient.getPersonByTaxId(request.taxId());

        // Si no se lanza una excepción, significa que la persona existe.
        // Ahora, necesitamos verificar el estado del usuario en el identity-service.
        if (personData != null) {
          String authUserId = (String) personData.get("authUserId");
          if (authUserId != null) {
            UserDocument existingUser = userRepository.findById(authUserId).orElse(null);
            if (existingUser != null) {
              if (existingUser.getStatus() == UserStatus.INACTIVE) {
                throw new ResourceAlreadyExistsException("User inactive.");
              } else {
                throw new ResourceAlreadyExistsException(
                    "A user with CI/NIT " + request.taxId() + " already exists.");
              }
            }
          } else {
            // Si no hay authUserId, podría ser un registro inconsistente, pero aun así,
            // el taxId está en uso.
            throw new ResourceAlreadyExistsException(
                "A user with CI/NIT " + request.taxId() + " already exists.");
          }
        }

      } catch (ResourceAlreadyExistsException e) {
        throw e;
      } catch (Exception e) {
        // Si la excepción es porque el recurso no fue encontrado (404),
        // entonces podemos proceder con la creación.
        String msg = e.getMessage() != null ? e.getMessage() : "";
        if (!(msg.contains("404") || msg.toLowerCase().contains("not found"))) {
          // Si es cualquier otra excepción, la relanzamos porque es un error inesperado.
          throw new RuntimeException("Error while verifying user by CI/NIT: " + e.getMessage(), e);
        }
        // Si es "Not Found", el flujo continúa y el usuario se crea.
      }
    }
    List<String> canonicalRoleIds =
        resolvedRoles.stream().map(ExternalRoleResponse::id).distinct().toList();

    String temporaryPassword = passwordPolicyValidator.generateCompliantPassword();

    boolean isOsi = resolvedRoles.stream().anyMatch(r -> "OSI".equalsIgnoreCase(r.code()));
    String standardUserId = sequenceGeneratorService.generateUserId(request.userType(), isOsi);

    UserDocument document =
        UserDocument.builder()
            .id(standardUserId)
            .firstName(request.firstName().trim())
            .lastName(request.lastName().trim())
            .fullName(request.firstName().trim() + " " + request.lastName().trim())
            .email(request.email().trim())
            .emailNormalized(normalizedEmail)
            .passwordHash(passwordEncoder.encode(temporaryPassword))
            .userType(request.userType())
            .status(UserStatus.ACTIVE)
            .temporaryPassword(true)
            .temporaryPasswordExpiresAt(Instant.now().plus(24, ChronoUnit.HOURS))
            .mustChangePassword(true)
            .passwordChangedAt(Instant.now())
            .mfaEnabled(false)
            .failedLoginAttempts(0)
            .previousPasswordHashes(new ArrayList<>())
            .primaryRoleIds(canonicalRoleIds)
            .assignedAgentId(request.assignedAgentId())
            .metadata(Map.of("createdVia", "admin_panel"))
            .build();

    document.setCreatedAt(Instant.now());
    document.setUpdatedAt(Instant.now());
    document.setCreatedBy("system");

    UserDocument savedDocument = userRepository.save(document);

    try {
      userServiceClient.createPerson(
          new CreatePersonRequest(
              savedDocument.getId(),
              savedDocument.getFirstName(),
              savedDocument.getLastName(),
              request.birthDate(),
              request.phone(),
              savedDocument.getEmail(),
              mapToPersonType(savedDocument.getUserType()),
              savedDocument.getPrimaryRoleIds(),
              request.department(),
              request.position(),
              request.hireDate(),
              request.taxId(),
              null,
              null,
              request.preferredContactMethod(),
              request.budget(),
              request.assignedAgentId(),
              request.preferredZone(),
              request.preferredPropertyType(),
              request.preferredRooms()));
      log.info("Profile created in user-service for authUserId: {}", savedDocument.getId());
    } catch (Exception e) {
      log.error(
          "Failed to propagate profile creation to user-service, rolling back auth user {}: {}",
          savedDocument.getId(),
          e.getMessage());
      userRepository.deleteById(savedDocument.getId());
      throw e;
    }

    if (Boolean.TRUE.equals(request.sendTemporaryCredentials())) {
      sendWelcomeEmail(savedDocument, temporaryPassword);
    }

    return toResponse(savedDocument);
  }

  @Auditable(action = "USER_UPDATE", description = "User information updated")
  public UserResponse update(String id, UpdateUserRequest request) {
    UserDocument user =
        userRepository
            .findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    assertScopeAccess(user, "update", true);

    boolean identityUpdated = false;

    if (request.firstName() != null) {
      user.setFirstName(request.firstName().trim());
      identityUpdated = true;
    }
    if (request.lastName() != null) {
      user.setLastName(request.lastName().trim());
      identityUpdated = true;
    }
    if (request.userType() != null) {
      user.setUserType(request.userType());
      identityUpdated = true;
    }
    if (request.assignedAgentId() != null) {
      user.setAssignedAgentId(request.assignedAgentId());
      identityUpdated = true;
    }

    if (identityUpdated) {
      user.setFullName(user.getFirstName() + " " + user.getLastName());
      user.setUpdatedAt(Instant.now());
      userRepository.save(user);
    }

    UpdatePersonRequest profileUpdate =
        new UpdatePersonRequest(
            request.firstName(),
            request.lastName(),
            request.birthDate(),
            request.phone(),
            request.department(),
            request.position(),
            request.hireDate(),
            request.taxId(),
            request.preferredContactMethod(),
            request.budget(),
            request.assignedAgentId());

    if (profileUpdate.firstName() != null
        || profileUpdate.lastName() != null
        || profileUpdate.birthDate() != null
        || profileUpdate.phone() != null
        || profileUpdate.department() != null
        || profileUpdate.position() != null
        || profileUpdate.hireDate() != null
        || profileUpdate.taxId() != null
        || profileUpdate.preferredContactMethod() != null
        || profileUpdate.budget() != null
        || profileUpdate.assignedAgentId() != null) {

      try {
        userServiceClient.updatePersonByAuth(id, profileUpdate);
        log.info("Profile updated in user-service for authUserId: {}", id);
      } catch (ResourceAlreadyExistsException e) {
        throw e;
      } catch (Exception e) {
        log.error("CRITICAL: Failed to sync update with user-service: {}", e.getMessage());
      }
    }

    if (request.roleIds() != null) {
      return assignRole(id, new AssignRoleRequest(request.roleIds()), true);
    }

    return toResponse(user);
  }

  @Auditable(action = "USER_DEACTIVATE", description = "User deactivated")
  public UserResponse deactivate(String id) {
    UserDocument user =
        userRepository
            .findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    assertScopeAccess(user, "delete", false);

    user.setStatus(UserStatus.INACTIVE);
    user.setUpdatedAt(Instant.now());

    log.info("User {} deactivated (logical delete)", id);
    return toResponse(userRepository.save(user));
  }

  @Auditable(action = "USER_REACTIVATE", description = "User reactivated")
  public UserResponse reactivate(String id) {
    UserDocument user =
        userRepository
            .findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    assertScopeAccess(user, "update", false);

    user.setStatus(UserStatus.ACTIVE);
    user.setUpdatedAt(Instant.now());

    log.info("User {} reactivated", id);
    return toResponse(userRepository.save(user));
  }

  @Auditable(action = "USER_DELETE", description = "User permanently deleted")
  public void delete(String id) {
    UserDocument user =
        userRepository
            .findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    assertScopeAccess(user, "delete", false);

    try {
      userServiceClient.deleteByAuthUserId(id);
    } catch (Exception e) {
      log.warn(
          "Failed to delete profile in user-service, proceeding with auth deletion: {}",
          e.getMessage());
    }

    userRepository.deleteById(id);
  }

  @Auditable(action = "USER_ROLE_ASSIGN", description = "User roles assigned/updated")
  public UserResponse assignRole(String userId, AssignRoleRequest request) {
    return assignRole(userId, request, true);
  }

  @Auditable(action = "USER_ROLE_ASSIGN", description = "User roles assigned/updated")
  public UserResponse assignRole(
      String userId, AssignRoleRequest request, boolean syncWithUserService) {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    String currentUserId = (auth != null) ? auth.getName() : null;
    if (currentUserId != null && currentUserId.equals(userId)) {
      throw new UnauthorizedException(
          "Regla de seguridad: Un usuario no puede auto-asignarse o modificar sus propios roles.");
    }

    List<ExternalRoleResponse> resolvedRoles =
        roleClientService.resolveAndValidateRoles(request.roleIds());
    List<String> canonicalRoleIds =
        resolvedRoles.stream().map(ExternalRoleResponse::id).distinct().toList();

    List<String> callerRoles =
        auth != null
            ? auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .map(r -> r.startsWith("ROLE_") ? r.substring(5) : r)
                .toList()
            : List.of();
    boolean isAdminOrOsi = callerRoles.contains("ADMIN") || callerRoles.contains("OSI");
    if (!isAdminOrOsi
        && resolvedRoles.stream()
            .map(ExternalRoleResponse::code)
            .anyMatch(code -> "ADMIN".equalsIgnoreCase(code) || "OSI".equalsIgnoreCase(code))) {
      throw new UnauthorizedException(
          "Prevención de escalación de privilegios: Solo ADMIN u OSI pueden asignar roles administrativos.");
    }

    UserDocument user =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
    assertScopeAccess(user, "update", false);

    user.setPrimaryRoleIds(canonicalRoleIds);
    user.setUpdatedAt(Instant.now());
    UserDocument saved = userRepository.save(user);

    if (syncWithUserService) {
      try {
        userServiceClient.updateRolesByAuthUserId(userId, canonicalRoleIds, "identity-service");
        log.info("Roles synchronized with user-service for authUserId: {}", userId);
      } catch (feign.FeignException.NotFound e) {
        log.warn(
            "No person profile found in user-service for authUserId {} during role sync", userId);
      } catch (Exception e) {
        log.error(
            "CRITICAL: Failed to sync role assignment with user-service for authUserId {}: {}",
            userId,
            e.getMessage());
      }
    }

    try {
      notificationClient.sendNotification(
          NotificationClient.GenericNotificationRequest.builder()
              .recipientId(saved.getEmailNormalized())
              .type("USER_ROLES_MODIFIED")
              .subject("Actualización de roles y permisos en tu cuenta")
              .content(
                  "Hola "
                      + saved.getFullName()
                      + ", se han modificado los roles asignados a tu cuenta ("
                      + String.join(", ", canonicalRoleIds)
                      + "). Si no reconoces este cambio, contacta al Oficial de Seguridad (OSI).")
              .channel("EMAIL")
              .build());
    } catch (Exception e) {
      log.warn(
          "Could not send role modification alert to {}: {}",
          saved.getEmailNormalized(),
          e.getMessage());
    }

    return toResponse(saved);
  }

  public UserResponse blockUser(String id, String reason) {
    UserDocument user =
        userRepository
            .findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    assertScopeAccess(user, "update", false);

    user.setStatus(UserStatus.LOCKED);
    user.setUpdatedAt(Instant.now());
    UserDocument saved = userRepository.save(user);

    auditService.record(
        AuditLog.builder()
            .category("SECURITY")
            .action("USER_BLOCK")
            .userId(user.getId())
            .userEmail(user.getEmailNormalized())
            .details(
                "Usuario bloqueado por administrador. Motivo: "
                    + (reason != null && !reason.isBlank()
                        ? reason
                        : "Bloqueado por administrador"))
            .status("SUCCESS")
            .build());

    return toResponse(saved);
  }

  public UserResponse unblockUser(String id) {
    UserDocument user =
        userRepository
            .findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    assertScopeAccess(user, "update", false);

    user.setStatus(UserStatus.ACTIVE);
    user.setFailedLoginAttempts(0);
    user.setLockedUntil(null);
    user.setUpdatedAt(Instant.now());
    UserDocument saved = userRepository.save(user);

    auditService.record(
        AuditLog.builder()
            .category("SECURITY")
            .action("USER_UNBLOCK")
            .userId(user.getId())
            .userEmail(user.getEmailNormalized())
            .details("Usuario desbloqueado por administrador. Intentos fallidos restablecidos.")
            .status("SUCCESS")
            .build());

    return toResponse(saved);
  }

  public void adminResetPassword(String id) {
    UserDocument user =
        userRepository
            .findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    assertScopeAccess(user, "update", false);

    String temporaryPassword = passwordPolicyValidator.generateCompliantPassword();

    // Guardar hash anterior en histórico si existía
    List<String> history = user.getPreviousPasswordHashes();
    if (history == null) {
      history = new ArrayList<>();
    } else {
      history = new ArrayList<>(history);
    }
    if (user.getPasswordHash() != null) {
      history.add(0, user.getPasswordHash());
      if (history.size() > 5) {
        history = history.subList(0, 5);
      }
    }
    user.setPreviousPasswordHashes(history);

    user.setPasswordHash(passwordEncoder.encode(temporaryPassword));
    user.setTemporaryPassword(true);
    user.setTemporaryPasswordExpiresAt(Instant.now().plus(24, ChronoUnit.HOURS));
    user.setMustChangePassword(true);
    user.setPasswordChangedAt(null);
    user.setStatus(UserStatus.ACTIVE);
    user.setFailedLoginAttempts(0);
    user.setLockedUntil(null);
    user.setRefreshToken(null);
    user.setRefreshTokenExpiresAt(null);
    user.setUpdatedAt(Instant.now());

    userRepository.save(user);

    try {
      notificationClient.sendCredentialsEmail(
          NotificationClient.CredentialsRequest.builder()
              .to(user.getEmailNormalized())
              .fullName(user.getFullName())
              .temporaryPassword(temporaryPassword)
              .build());
    } catch (Exception e) {
      log.error("Failed to send credentials email on admin password reset: {}", e.getMessage());
    }

    auditService.record(
        AuditLog.builder()
            .category("SECURITY")
            .action("PASSWORD_RESET")
            .userId(user.getId())
            .userEmail(user.getEmailNormalized())
            .details("Contraseña restablecida administrativamente con vigencia de 24 horas")
            .status("SUCCESS")
            .build());
  }

  public UserResponse setMfaEnabled(String id, boolean enabled) {
    UserDocument user =
        userRepository
            .findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    assertScopeAccess(user, "update", false);

    user.setMfaEnabled(enabled);
    user.setUpdatedAt(Instant.now());
    UserDocument saved = userRepository.save(user);

    auditService.record(
        AuditLog.builder()
            .action("USER_UPDATE")
            .userId(user.getId())
            .userEmail(user.getEmailNormalized())
            .details(
                "Doble factor de autenticación (MFA por correo) "
                    + (enabled ? "habilitado" : "deshabilitado"))
            .status("SUCCESS")
            .build());

    return toResponse(saved);
  }

  private void sendWelcomeEmail(UserDocument user, String password) {
    try {
      notificationClient.sendCredentialsEmail(
          NotificationClient.CredentialsRequest.builder()
              .to(user.getEmailNormalized())
              .fullName(user.getFullName())
              .temporaryPassword(password)
              .build());
    } catch (Exception e) {
      log.error("Failed to send credentials email: {}", e.getMessage());
    }
  }

  public Page<UserResponse> findAll(UserStatus status, String query, Pageable pageable) {
    ScopeType scope = permissionEvaluatorService.getScope("users", "read");
    if (scope == ScopeType.NONE) {
      throw new AccessDeniedException("No tiene permisos para listar usuarios");
    }

    String safeQuery =
        (query != null && !query.isBlank()) ? java.util.regex.Pattern.quote(query.trim()) : "";
    if (scope == ScopeType.ANY) {
      return userRepository.findAllFiltered(status, safeQuery, pageable).map(this::toResponse);
    }

    String currentUserId = permissionEvaluatorService.getCurrentUserId();
    List<UserResponse> filtered =
        userRepository.findAllFiltered(status, safeQuery, Pageable.unpaged()).stream()
            .filter(u -> matchesReadScope(u, scope, currentUserId))
            .map(this::toResponse)
            .toList();

    int start = (int) pageable.getOffset();
    int end = Math.min(start + pageable.getPageSize(), filtered.size());
    if (start > filtered.size()) {
      return new PageImpl<>(List.of(), pageable, filtered.size());
    }
    return new PageImpl<>(filtered.subList(start, end), pageable, filtered.size());
  }

  public UserResponse findById(String id) {
    UserDocument user =
        userRepository
            .findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    assertScopeAccess(user, "read", true);
    return toResponse(user);
  }

  private void assertCreateScope(String assignedAgentId) {
    ScopeType scope = permissionEvaluatorService.getScope("users", "create");
    if (scope == ScopeType.ANY) {
      return;
    }
    String currentUserId = permissionEvaluatorService.getCurrentUserId();
    if (scope == ScopeType.ASSIGNED
        && currentUserId != null
        && currentUserId.equals(assignedAgentId)) {
      return;
    }
    throw new AccessDeniedException("No tiene permisos para crear este usuario");
  }

  private void assertScopeAccess(UserDocument user, String action, boolean allowSelf) {
    String currentUserId = permissionEvaluatorService.getCurrentUserId();
    boolean isSelf = currentUserId != null && currentUserId.equals(user.getId());
    if (allowSelf && isSelf) {
      return;
    }

    ScopeType scope = permissionEvaluatorService.getScope("users", action);
    if (scope == ScopeType.ANY) {
      return;
    }
    if (scope == ScopeType.ASSIGNED
        && currentUserId != null
        && currentUserId.equals(user.getAssignedAgentId())) {
      return;
    }
    throw new AccessDeniedException(
        "No tiene permisos suficientes para ejecutar '" + action + "' sobre este usuario");
  }

  private boolean matchesReadScope(UserDocument user, ScopeType scope, String currentUserId) {
    if (scope == ScopeType.ANY) {
      return true;
    }
    if (currentUserId == null) {
      return false;
    }
    boolean isSelf = currentUserId.equals(user.getId());
    if (scope == ScopeType.ASSIGNED) {
      return isSelf || currentUserId.equals(user.getAssignedAgentId());
    }
    if (scope == ScopeType.OWN || scope == ScopeType.MATCHED) {
      return isSelf;
    }
    return false;
  }

  public UserDocument findDocumentById(String id) {
    return userRepository
        .findById(id)
        .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
  }

  public List<UserResponse> findAllByUserType(UserType userType) {
    return userRepository.findByUserType(userType).stream()
        .map(this::toResponse)
        .collect(Collectors.toList());
  }

  public UserDocument findByEmailNormalized(String emailNormalized) {
    return userRepository
        .findByEmailNormalized(emailNormalized)
        .orElseThrow(
            () -> new ResourceNotFoundException("User not found with email: " + emailNormalized));
  }

  public UserDocument findByRefreshToken(String refreshToken) {
    return userRepository.findByRefreshToken(refreshToken).orElse(null);
  }

  public UserDocument save(UserDocument userDocument) {
    userDocument.setUpdatedAt(Instant.now());
    return userRepository.save(userDocument);
  }

  public String generateTemporaryPassword() {
    return passwordPolicyValidator.generateCompliantPassword();
  }

  private PersonType mapToPersonType(UserType userType) {
    return switch (userType) {
      case ADMIN -> PersonType.ADMIN;
      case EMPLOYEE -> PersonType.EMPLOYEE;
      case OWNER -> PersonType.OWNER;
      case INTERESTED_CLIENT -> PersonType.INTERESTED_CLIENT;
    };
  }

  public boolean existsByEmailNormalized(String normalizedEmail) {
    return userRepository.existsByEmailNormalized(normalizedEmail);
  }

  public void deleteById(String id) {
    userRepository.deleteById(id);
  }

  public UserResponse toResponse(UserDocument document) {
    return new UserResponse(
        document.getId(),
        document.getFirstName(),
        document.getLastName(),
        document.getFullName(),
        document.getEmail(),
        document.getUserType(),
        document.getStatus(),
        document.getTemporaryPassword(),
        document.getTemporaryPasswordExpiresAt(),
        document.getMustChangePassword(),
        document.getPrimaryRoleIds(),
        document.getAssignedAgentId(),
        Boolean.TRUE.equals(document.getMfaEnabled()),
        document.getFailedLoginAttempts() != null ? document.getFailedLoginAttempts() : 0,
        document.getLockedUntil(),
        document.getPasswordExpiresAt());
  }
}
