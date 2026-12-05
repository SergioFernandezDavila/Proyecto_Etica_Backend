package com.inmobiliaria.identity_service.service;

import com.inmobiliaria.identity_service.client.NotificationClient;
import com.inmobiliaria.identity_service.client.UserServiceClient;
import com.inmobiliaria.identity_service.client.dto.CreatePersonRequest;
import com.inmobiliaria.identity_service.client.dto.PersonType;
import com.inmobiliaria.identity_service.domain.AuditLog;
import com.inmobiliaria.identity_service.domain.UserDocument;
import com.inmobiliaria.identity_service.domain.UserSession;
import com.inmobiliaria.identity_service.domain.UserStatus;
import com.inmobiliaria.identity_service.domain.UserType;
import com.inmobiliaria.identity_service.dto.request.ChangePasswordRequest;
import com.inmobiliaria.identity_service.dto.request.LoginRequest;
import com.inmobiliaria.identity_service.dto.request.RegisterRequest;
import com.inmobiliaria.identity_service.dto.request.ResendTempPasswordRequest;
import com.inmobiliaria.identity_service.dto.request.TwoFactorLoginRequest;
import com.inmobiliaria.identity_service.dto.response.AuthResponse;
import com.inmobiliaria.identity_service.dto.response.PasswordStatusResponse;
import com.inmobiliaria.identity_service.dto.response.TwoFactorSetupResponse;
import com.inmobiliaria.identity_service.dto.response.UserResponse;
import com.inmobiliaria.identity_service.exception.EmailSendException;
import com.inmobiliaria.identity_service.exception.ResourceAlreadyExistsException;
import com.inmobiliaria.identity_service.exception.ResourceNotFoundException;
import com.inmobiliaria.identity_service.exception.TemporaryPasswordExpiredException;
import com.inmobiliaria.identity_service.exception.UnauthorizedException;
import com.inmobiliaria.identity_service.repository.UserSessionRepository;
import com.inmobiliaria.identity_service.security.Auditable;
import com.inmobiliaria.identity_service.security.JwtService;
import com.inmobiliaria.identity_service.security.PasswordPolicyValidator;
import com.inmobiliaria.identity_service.security.UserPrincipal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

  private static final int MAX_FAILED_ATTEMPTS = 3;
  private static final long PASSWORD_LIFETIME_DAYS = 90;
  private static final long PASSWORD_EXPIRY_WARNING_DAYS = 15;
  private static final String DEFAULT_CLIENT_ROLE_ID = "rol_interested_client";

  private final UserService userService;
  private final BCryptPasswordEncoder passwordEncoder;
  private final JwtService jwtService;
  private final RoleClientService roleClientService;
  private final NotificationClient notificationClient;
  private final UserServiceClient userServiceClient;
  private final TotpService totpService;
  private final PasswordPolicyValidator passwordPolicyValidator;
  private final AuditService auditService;
  private final UserSessionRepository userSessionRepository;
  private final ReCaptchaService reCaptchaService;
  private final SequenceGeneratorService sequenceGeneratorService;

  @Auditable(action = "USER_LOGIN", description = "User logged in")
  public AuthResponse login(LoginRequest request) {
    String normalizedEmail = request.email().trim().toLowerCase();
    log.debug("Login attempt for email: {}", normalizedEmail);
    UserDocument user;
    try {
      user = userService.findByEmailNormalized(normalizedEmail);
    } catch (ResourceNotFoundException ex) {
      auditService.record(
          AuditLog.builder()
              .category("SECURITY")
              .action("LOGIN_FAILED")
              .userEmail(normalizedEmail)
              .details("Intento de login con correo inexistente")
              .status("FAILURE")
              .build());
      throw new UnauthorizedException("Invalid credentials");
    }
    log.debug("User found: ID={}, Status={}", user.getId(), user.getStatus());

    if (user.getStatus() == UserStatus.LOCKED) {
      auditService.record(
          AuditLog.builder()
              .category("SECURITY")
              .action("LOGIN_BLOCKED")
              .userId(user.getId())
              .userEmail(user.getEmailNormalized())
              .details("Intento de acceso a cuenta bloqueada")
              .status("FAILURE")
              .build());
      throw new UnauthorizedException("Account is locked. Contact the OSI administrator.");
    }

    if (user.getStatus() != UserStatus.ACTIVE) {
      log.warn("Login failed: user {} is not active (Status: {})", user.getId(), user.getStatus());
      throw new UnauthorizedException("User is not active");
    }

    if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
      int attempts =
          (user.getFailedLoginAttempts() != null ? user.getFailedLoginAttempts() : 0) + 1;
      user.setFailedLoginAttempts(attempts);

      if (attempts >= MAX_FAILED_ATTEMPTS) {
        user.setStatus(UserStatus.LOCKED);
        user.setLockedUntil(Instant.now().plus(30, ChronoUnit.MINUTES));
        userService.save(user);

        auditService.record(
            AuditLog.builder()
                .category("SECURITY")
                .action("USER_LOCKED_FAILED_ATTEMPTS")
                .userId(user.getId())
                .userEmail(user.getEmailNormalized())
                .details("Cuenta bloqueada automáticamente tras 3 intentos fallidos")
                .status("FAILURE")
                .build());
        throw new UnauthorizedException("Account locked after 3 failed login attempts");
      }

      userService.save(user);
      auditService.record(
          AuditLog.builder()
              .category("SECURITY")
              .action("LOGIN_FAILED")
              .userId(user.getId())
              .userEmail(user.getEmailNormalized())
              .details("Contraseña incorrecta. Intento " + attempts + " de " + MAX_FAILED_ATTEMPTS)
              .status("FAILURE")
              .build());
      log.warn("Login failed: invalid password for user {}", user.getId());
      throw new UnauthorizedException("Invalid credentials");
    }

    // Verificar expiración de contraseña temporal
    if (Boolean.TRUE.equals(user.getTemporaryPassword())
        && user.getTemporaryPasswordExpiresAt() != null
        && Instant.now().isAfter(user.getTemporaryPasswordExpiresAt())) {
      throw new TemporaryPasswordExpiredException("Temporary password has expired");
    }

    // Verificar tiempo de vida útil de la contraseña (90 días)
    if (user.getPasswordExpiresAt() != null && Instant.now().isAfter(user.getPasswordExpiresAt())) {
      user.setMustChangePassword(true);
    }

    // Restablecer intentos fallidos en login exitoso
    user.setFailedLoginAttempts(0);
    user.setLockedUntil(null);
    userService.save(user);

    // SEGURIDAD: Si debe cambiar contraseña (temporal o expirada), NO emitir JWT de acceso
    if (Boolean.TRUE.equals(user.getMustChangePassword())) {
      return AuthResponse.requiresPasswordChange(user.getId());
    }

    // If 2FA is enabled, return a pre-auth token requiring second factor
    if (Boolean.TRUE.equals(user.getTwoFactorEnabled())) {
      log.info("2FA required for user: {}", user.getId());
      String preAuthToken = jwtService.generatePreAuthToken(user.getId());
      return AuthResponse.requires2fa(preAuthToken);
    }

    return issueTokens(user);
  }

  @Auditable(action = "USER_LOGIN_2FA", description = "User logged in with 2FA")
  public AuthResponse verifyTwoFactorLogin(TwoFactorLoginRequest request) {
    String userId = jwtService.validatePreAuthTokenAndGetUserId(request.preAuthToken());
    UserDocument user = userService.findDocumentById(userId);

    if (user.getStatus() != UserStatus.ACTIVE) {
      throw new UnauthorizedException("User is not active");
    }

    if (!Boolean.TRUE.equals(user.getTwoFactorEnabled()) || user.getTwoFactorSecret() == null) {
      throw new UnauthorizedException("2FA is not enabled for this user");
    }

    boolean valid = totpService.verifyCode(user.getTwoFactorSecret(), request.code());
    if (!valid) {
      int attempts =
          (user.getFailedLoginAttempts() != null ? user.getFailedLoginAttempts() : 0) + 1;
      user.setFailedLoginAttempts(attempts);
      if (attempts >= MAX_FAILED_ATTEMPTS) {
        user.setStatus(UserStatus.LOCKED);
        user.setLockedUntil(Instant.now().plus(30, ChronoUnit.MINUTES));
      }
      userService.save(user);

      auditService.record(
          AuditLog.builder()
              .category("SECURITY")
              .action(
                  attempts >= MAX_FAILED_ATTEMPTS
                      ? "USER_LOCKED_FAILED_ATTEMPTS"
                      : "LOGIN_2FA_FAILED")
              .userId(user.getId())
              .userEmail(user.getEmailNormalized())
              .details("Código 2FA inválido. Intento " + attempts + " de " + MAX_FAILED_ATTEMPTS)
              .status("FAILURE")
              .build());
      log.warn("Invalid 2FA code provided for user: {}", userId);
      throw new UnauthorizedException("Invalid 2FA verification code");
    }

    user.setFailedLoginAttempts(0);
    userService.save(user);

    log.info("2FA verification succeeded for user: {}", userId);
    return issueTokens(user);
  }

  public TwoFactorSetupResponse setupTwoFactor(String userId) {
    UserDocument user = userService.findDocumentById(userId);
    String secret = totpService.generateSecret();
    user.setTwoFactorTempSecret(secret);
    userService.save(user);

    String otpAuthUrl = totpService.generateOtpAuthUrl("Inmobiliaria", user.getEmail(), secret);
    String qrCodeDataUri = totpService.generateQrCodeDataUri(otpAuthUrl);

    return new TwoFactorSetupResponse(secret, qrCodeDataUri, otpAuthUrl);
  }

  public void confirmTwoFactor(String userId, String code) {
    UserDocument user = userService.findDocumentById(userId);
    if (user.getTwoFactorTempSecret() == null) {
      throw new UnauthorizedException("No pending 2FA setup found. Please start setup again.");
    }

    boolean valid = totpService.verifyCode(user.getTwoFactorTempSecret(), code);
    if (!valid) {
      throw new UnauthorizedException("Invalid 2FA code. Please check your authenticator app.");
    }

    user.setTwoFactorSecret(user.getTwoFactorTempSecret());
    user.setTwoFactorTempSecret(null);
    user.setTwoFactorEnabled(true);
    userService.save(user);
    log.info("2FA successfully enabled for user: {}", userId);
  }

  public void disableTwoFactor(String userId, String code) {
    UserDocument user = userService.findDocumentById(userId);
    if (!Boolean.TRUE.equals(user.getTwoFactorEnabled()) || user.getTwoFactorSecret() == null) {
      throw new UnauthorizedException("2FA is not enabled for this user");
    }

    boolean valid = totpService.verifyCode(user.getTwoFactorSecret(), code);
    if (!valid) {
      throw new UnauthorizedException("Invalid 2FA code");
    }

    user.setTwoFactorEnabled(false);
    user.setTwoFactorSecret(null);
    user.setTwoFactorTempSecret(null);
    userService.save(user);
    log.info("2FA successfully disabled for user: {}", userId);
  }

  private AuthResponse issueTokens(UserDocument user) {
    if (user.getUserType() == UserType.INTERESTED_CLIENT) {
      try {
        userServiceClient.updateLastActivity(user.getId());
        log.info("Updated lastActivityDate for client: {}", user.getId());
      } catch (Exception e) {
        log.warn(
            "Could not update lastActivityDate for client {}: {}", user.getId(), e.getMessage());
      }
    }

    String refreshToken = UUID.randomUUID().toString();
    user.setRefreshToken(refreshToken);
    user.setRefreshTokenExpiresAt(Instant.now().plus(7, ChronoUnit.DAYS));
    user.setLastLoginAt(Instant.now());
    userService.save(user);

    String ipAddress = "UNKNOWN";
    String userAgent = "UNKNOWN";
    var attrs =
        (org.springframework.web.context.request.ServletRequestAttributes)
            org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
    if (attrs != null) {
      var req = attrs.getRequest();
      String forwarded = req.getHeader("X-Forwarded-For");
      ipAddress =
          (forwarded != null && !forwarded.isBlank())
              ? forwarded.split(",")[0].trim()
              : req.getRemoteAddr();
      String ua = req.getHeader("User-Agent");
      if (ua != null && !ua.isBlank()) {
        userAgent = ua;
      }
    }

    userSessionRepository.save(
        UserSession.builder()
            .userId(user.getId())
            .userEmail(user.getEmailNormalized())
            .refreshToken(refreshToken)
            .ipAddress(ipAddress)
            .userAgent(userAgent)
            .createdAt(Instant.now())
            .expiresAt(user.getRefreshTokenExpiresAt())
            .revoked(false)
            .build());

    List<String> roleCodes = roleClientService.resolveRoleCodes(user.getPrimaryRoleIds());

    UserPrincipal principal =
        new UserPrincipal(
            user.getId(),
            user.getEmailNormalized(),
            roleCodes,
            user.getUserType().name(),
            user.getStatus().name());

    PasswordStatusResponse pwdStatus = buildPasswordStatus(user);
    if (pwdStatus.expiringSoon() && !pwdStatus.expired()) {
      try {
        notificationClient.sendNotification(
            NotificationClient.GenericNotificationRequest.builder()
                .recipientId(user.getEmailNormalized())
                .type("PASSWORD_EXPIRING_SOON")
                .subject("Tu contraseña está próxima a vencer")
                .content(
                    "Hola "
                        + user.getFullName()
                        + ", tu contraseña vencerá en "
                        + pwdStatus.daysUntilExpiration()
                        + " día(s). Por favor cámbiala antes de la fecha de expiración.")
                .channel("EMAIL")
                .build());
      } catch (Exception e) {
        log.warn("Could not send password expiration warning email: {}", e.getMessage());
      }
    }

    return new AuthResponse(
        user.getId(),
        jwtService.generateAccessToken(principal),
        refreshToken,
        "Bearer",
        jwtService.getAccessTokenExpirationSeconds(),
        Boolean.TRUE.equals(user.getMustChangePassword()),
        pwdStatus.passwordAgeDays(),
        pwdStatus.daysUntilExpiration(),
        pwdStatus.expiringSoon());
  }

  @Auditable(action = "SESSION_REFRESH", description = "Session token refreshed")
  public AuthResponse refresh(String refreshToken) {
    UserDocument user = userService.findByRefreshToken(refreshToken);

    if (user == null
        || user.getStatus() != UserStatus.ACTIVE
        || user.getRefreshTokenExpiresAt() == null
        || user.getRefreshTokenExpiresAt().isBefore(Instant.now())) {
      throw new UnauthorizedException("Invalid or expired refresh token");
    }

    UserSession activeSession =
        userSessionRepository
            .findByRefreshTokenAndRevokedFalse(refreshToken)
            .orElseThrow(() -> new UnauthorizedException("Invalid or revoked refresh token"));

    if (activeSession.getExpiresAt() == null
        || activeSession.getExpiresAt().isBefore(Instant.now())) {
      throw new UnauthorizedException("Invalid or expired refresh token");
    }

    String newRefreshToken = UUID.randomUUID().toString();
    Instant newExpiresAt = Instant.now().plus(7, ChronoUnit.DAYS);
    user.setRefreshToken(newRefreshToken);
    user.setRefreshTokenExpiresAt(newExpiresAt);
    userService.save(user);

    activeSession.setRefreshToken(newRefreshToken);
    activeSession.setExpiresAt(newExpiresAt);
    userSessionRepository.save(activeSession);

    List<String> roleCodes = roleClientService.resolveRoleCodes(user.getPrimaryRoleIds());

    UserPrincipal principal =
        new UserPrincipal(
            user.getId(),
            user.getEmailNormalized(),
            roleCodes,
            user.getUserType().name(),
            user.getStatus().name());

    return new AuthResponse(
        user.getId(),
        jwtService.generateAccessToken(principal),
        newRefreshToken,
        "Bearer",
        jwtService.getAccessTokenExpirationSeconds(),
        Boolean.TRUE.equals(user.getMustChangePassword()));
  }

  @Auditable(action = "USER_LOGOUT", description = "User logged out")
  public void logout(String refreshToken) {
    UserDocument user = userService.findByRefreshToken(refreshToken);
    if (user != null) {
      user.setRefreshToken(null);
      user.setRefreshTokenExpiresAt(null);
      userService.save(user);
    }

    userSessionRepository
        .findByRefreshTokenAndRevokedFalse(refreshToken)
        .ifPresent(
            session -> {
              session.setRevoked(true);
              session.setRevokedAt(Instant.now());
              session.setRevokedBy(session.getUserId());
              userSessionRepository.save(session);
            });
  }

  @Auditable(action = "PASSWORD_CHANGE", description = "User changed password")
  public void changePassword(ChangePasswordRequest request) {
    UserDocument user;
    try {
      user = userService.findByEmailNormalized(request.email().trim().toLowerCase());
    } catch (ResourceNotFoundException ex) {
      throw new UnauthorizedException("Invalid credentials");
    }

    if (user.getStatus() == UserStatus.LOCKED) {
      throw new UnauthorizedException("Account is locked. Contact the OSI administrator.");
    }
    if (user.getStatus() != UserStatus.ACTIVE) {
      throw new UnauthorizedException("User is not active");
    }

    if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
      int attempts =
          (user.getFailedLoginAttempts() != null ? user.getFailedLoginAttempts() : 0) + 1;
      user.setFailedLoginAttempts(attempts);
      if (attempts >= MAX_FAILED_ATTEMPTS) {
        user.setStatus(UserStatus.LOCKED);
        user.setLockedUntil(Instant.now().plus(30, ChronoUnit.MINUTES));
      }
      userService.save(user);

      auditService.record(
          AuditLog.builder()
              .category("SECURITY")
              .action(
                  attempts >= MAX_FAILED_ATTEMPTS
                      ? "USER_LOCKED_FAILED_ATTEMPTS"
                      : "PASSWORD_CHANGE_FAILED")
              .userId(user.getId())
              .userEmail(user.getEmailNormalized())
              .details(
                  "Contraseña actual inválida al cambiar contraseña. Intento "
                      + attempts
                      + " de "
                      + MAX_FAILED_ATTEMPTS)
              .status("FAILURE")
              .build());
      throw new UnauthorizedException("Current password is invalid");
    }

    // Validar complejidad, longitud (12+), lista negra e histórico de las últimas 5
    passwordPolicyValidator.validate(request.newPassword(), user);

    // Guardar hash actual en histórico (máximo 5)
    List<String> history =
        user.getPreviousPasswordHashes() != null
            ? new ArrayList<>(user.getPreviousPasswordHashes())
            : new ArrayList<>();
    if (user.getPasswordHash() != null) {
      history.add(0, user.getPasswordHash());
      if (history.size() > 5) {
        history = new ArrayList<>(history.subList(0, 5));
      }
    }
    user.setPreviousPasswordHashes(history);

    user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
    user.setTemporaryPassword(false);
    user.setTemporaryPasswordExpiresAt(null);
    user.setMustChangePassword(false);
    user.setFailedLoginAttempts(0);
    user.setLockedUntil(null);
    user.setPasswordChangedAt(Instant.now());
    user.setPasswordExpiresAt(Instant.now().plus(PASSWORD_LIFETIME_DAYS, ChronoUnit.DAYS));
    // Invalidar sesión anterior (reinicio de sesión)
    user.setRefreshToken(null);
    user.setRefreshTokenExpiresAt(null);

    userService.save(user);

    List<UserSession> activeSessions =
        userSessionRepository.findByUserIdAndRevokedFalse(user.getId());
    if (!activeSessions.isEmpty()) {
      Instant now = Instant.now();
      for (UserSession session : activeSessions) {
        session.setRevoked(true);
        session.setRevokedAt(now);
        session.setRevokedBy(user.getId());
      }
      userSessionRepository.saveAll(activeSessions);
    }
  }

  @Auditable(action = "TEMP_PASSWORD_RESEND", description = "Temporary password resent (24h)")
  public void resendTemporaryPassword(ResendTempPasswordRequest request) {
    UserDocument user = userService.findByEmailNormalized(request.email().trim().toLowerCase());

    if (!Boolean.TRUE.equals(user.getTemporaryPassword())
        && !Boolean.TRUE.equals(user.getMustChangePassword())) {
      throw new UnauthorizedException("User does not require temporary password reset");
    }

    String newTemporaryPassword = userService.generateTemporaryPassword();

    user.setPasswordHash(passwordEncoder.encode(newTemporaryPassword));
    user.setTemporaryPassword(true);
    user.setTemporaryPasswordExpiresAt(Instant.now().plus(24, ChronoUnit.HOURS));
    user.setMustChangePassword(true);
    user.setPasswordChangedAt(null);
    userService.save(user);

    try {
      notificationClient.sendCredentialsEmail(
          NotificationClient.CredentialsRequest.builder()
              .to(user.getEmailNormalized())
              .fullName(user.getFullName())
              .temporaryPassword(newTemporaryPassword)
              .build());
    } catch (Exception e) {
      log.error("Failed to resend credentials email to: {}", user.getEmailNormalized(), e);
      throw new EmailSendException("Failed to send email", e);
    }
  }

  public PasswordStatusResponse getPasswordStatus(String userId) {
    UserDocument user = userService.findDocumentById(userId);
    return buildPasswordStatus(user);
  }

  private PasswordStatusResponse buildPasswordStatus(UserDocument user) {
    Instant now = Instant.now();
    Instant changedAt =
        user.getPasswordChangedAt() != null ? user.getPasswordChangedAt() : user.getCreatedAt();
    Instant expiresAt = user.getPasswordExpiresAt();
    if (expiresAt == null && changedAt != null) {
      expiresAt = changedAt.plus(PASSWORD_LIFETIME_DAYS, ChronoUnit.DAYS);
    }

    long ageDays = changedAt != null ? Math.max(0, ChronoUnit.DAYS.between(changedAt, now)) : 0;
    long daysLeft = expiresAt != null ? ChronoUnit.DAYS.between(now, expiresAt) : 0;
    boolean expired = expiresAt != null && now.isAfter(expiresAt);
    boolean expiringSoon = !expired && daysLeft <= PASSWORD_EXPIRY_WARNING_DAYS;

    return new PasswordStatusResponse(
        changedAt,
        expiresAt,
        ageDays,
        Math.max(0, daysLeft),
        expiringSoon,
        expired,
        Boolean.TRUE.equals(user.getTemporaryPassword()),
        Boolean.TRUE.equals(user.getMustChangePassword()));
  }

  /**
   * Public self-registration for interested clients. Forces INTERESTED_CLIENT and
   * rol_interested_client to prevent privilege escalation.
   */
  @Auditable(action = "USER_REGISTER", description = "Public client self-registration")
  public UserResponse register(RegisterRequest request) {
    reCaptchaService.verify(request.recaptchaToken());

    String normalizedEmail = request.email().trim().toLowerCase();
    String firstName = request.firstName().trim();
    String lastName = request.lastName().trim();

    UserDocument policyCandidate =
        UserDocument.builder()
            .firstName(firstName)
            .lastName(lastName)
            .emailNormalized(normalizedEmail)
            .build();
    passwordPolicyValidator.validate(request.password(), policyCandidate);

    if (userService.existsByEmailNormalized(normalizedEmail)) {
      throw new ResourceAlreadyExistsException(
          "Ya existe una cuenta registrada con el correo: " + normalizedEmail);
    }

    UserDocument savedUser =
        createClientIdentityUser(request, normalizedEmail, firstName, lastName);
    createClientProfileOrRollback(savedUser, request);
    sendWelcomeNotificationSafely(savedUser);

    return userService.toResponse(savedUser);
  }

  private UserDocument createClientIdentityUser(
      RegisterRequest request, String normalizedEmail, String firstName, String lastName) {
    Instant now = Instant.now();
    String passwordHash = passwordEncoder.encode(request.password());
    String standardUserId =
        sequenceGeneratorService.generateUserId(UserType.INTERESTED_CLIENT, false);

    UserDocument document =
        UserDocument.builder()
            .id(standardUserId)
            .firstName(firstName)
            .lastName(lastName)
            .fullName(firstName + " " + lastName)
            .email(request.email().trim())
            .emailNormalized(normalizedEmail)
            .passwordHash(passwordHash)
            .userType(UserType.INTERESTED_CLIENT)
            .status(UserStatus.ACTIVE)
            .temporaryPassword(false)
            .mustChangePassword(false)
            .passwordChangedAt(now)
            .passwordExpiresAt(now.plus(PASSWORD_LIFETIME_DAYS, ChronoUnit.DAYS))
            .mfaEnabled(false)
            .failedLoginAttempts(0)
            .previousPasswordHashes(new ArrayList<>(List.of(passwordHash)))
            .primaryRoleIds(List.of(DEFAULT_CLIENT_ROLE_ID))
            .metadata(Map.of("createdVia", "self_registration"))
            .build();

    document.setCreatedAt(now);
    document.setUpdatedAt(now);
    document.setCreatedBy("self_registration");
    return userService.save(document);
  }

  private void createClientProfileOrRollback(UserDocument savedUser, RegisterRequest request) {
    try {
      userServiceClient.createPersonInternal(
          "true",
          new CreatePersonRequest(
              savedUser.getId(),
              savedUser.getFirstName(),
              savedUser.getLastName(),
              request.birthDate(),
              request.phone().trim(),
              savedUser.getEmail(),
              PersonType.INTERESTED_CLIENT,
              List.of(DEFAULT_CLIENT_ROLE_ID),
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null));
    } catch (Exception ex) {
      log.error(
          "Failed to create profile in user-service during self-registration, rolling back auth user {}: {}",
          savedUser.getId(),
          ex.getMessage());
      userService.deleteById(savedUser.getId());
      throw ex;
    }
  }

  private void sendWelcomeNotificationSafely(UserDocument savedUser) {
    try {
      notificationClient.sendNotification(
          NotificationClient.GenericNotificationRequest.builder()
              .recipientId(savedUser.getEmailNormalized())
              .type("WELCOME_REGISTRATION")
              .subject("Bienvenido a TD Inmobiliaria")
              .content(
                  "Hola "
                      + savedUser.getFirstName()
                      + ", tu cuenta ha sido registrada exitosamente.")
              .channel("EMAIL")
              .build());
    } catch (Exception ex) {
      log.warn(
          "Could not send welcome email for registered user {}: {}",
          savedUser.getId(),
          ex.getMessage());
    }
  }
}
