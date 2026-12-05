package com.inmobiliaria.identity_service.security;

import com.inmobiliaria.identity_service.domain.AuditLog;
import com.inmobiliaria.identity_service.domain.UserDocument;
import com.inmobiliaria.identity_service.repository.AuditLogRepository;
import com.inmobiliaria.identity_service.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.AfterThrowing;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Aspect
@Component
@RequiredArgsConstructor
@Slf4j
public class AuditAspect {

  private final AuditLogRepository auditLogRepository;
  private final UserRepository userRepository;

  private String extractAffectedUserId(JoinPoint joinPoint, Object result) {
    if (result instanceof com.inmobiliaria.identity_service.dto.response.AuthResponse res) {
      return res.userId();
    }

    if (result instanceof com.inmobiliaria.identity_service.dto.response.UserResponse res) {
      return res.id();
    }

    Object[] args = joinPoint.getArgs();
    if (args.length > 0
        && args[0]
            instanceof com.inmobiliaria.identity_service.dto.request.ChangePasswordRequest req) {
      return userRepository
          .findByEmailNormalized(req.email().trim().toLowerCase())
          .map(UserDocument::getId)
          .orElse("UNKNOWN");
    }

    if (args.length > 0 && args[0] instanceof String arg0) {
      // Si es USER_LOGOUT, el argumento es el refreshToken, no el userId
      // Pero el SecurityContext tiene el principal
      return arg0;
    }

    return "UNKNOWN";
  }

  @AfterReturning(pointcut = "@annotation(auditable)", returning = "result")
  public void auditAction(JoinPoint joinPoint, Auditable auditable, Object result) {
    try {
      Authentication auth = SecurityContextHolder.getContext().getAuthentication();
      String principal = (auth != null) ? auth.getPrincipal().toString() : "SYSTEM";

      String performedById = principal;

      if (("USER_LOGIN".equals(auditable.action()) || "anonymousUser".equals(principal))
          && result
              instanceof com.inmobiliaria.identity_service.dto.response.AuthResponse authResp) {
        performedById = authResp.userId();
      }

      if ("PASSWORD_CHANGE".equals(auditable.action())
          && joinPoint.getArgs().length > 0
          && joinPoint.getArgs()[0]
              instanceof com.inmobiliaria.identity_service.dto.request.ChangePasswordRequest req) {
        Optional<UserDocument> pwdUser =
            userRepository.findByEmailNormalized(req.email().trim().toLowerCase());
        if (pwdUser.isPresent()) {
          performedById = pwdUser.get().getId();
        }
      }

      String performedByEmail = "SYSTEM";
      String performedByName = "SYSTEM";

      if (!"SYSTEM".equals(performedById) && !"anonymousUser".equals(performedById)) {
        Optional<UserDocument> performer = userRepository.findById(performedById);
        if (performer.isPresent()) {
          performedByEmail = performer.get().getEmailNormalized();
          performedByName = performer.get().getFullName();
        }
      }

      String affectedUserId = extractAffectedUserId(joinPoint, result);

      // Especial para LOGOUT: el argumento es el token, pero queremos el ID del usuario que logueó
      if ("USER_LOGOUT".equals(auditable.action()) && !"anonymousUser".equals(principal)) {
        affectedUserId = performedById;
      } else if ("UNKNOWN".equals(affectedUserId) && "USER_LOGIN".equals(auditable.action())) {
        affectedUserId = performedById;
      }

      String affectedUserEmail = null;

      if (affectedUserId != null
          && !"UNKNOWN".equals(affectedUserId)
          && !"SYSTEM".equals(affectedUserId)) {
        Optional<UserDocument> affected = userRepository.findById(affectedUserId);
        if (affected.isPresent()) {
          affectedUserEmail = affected.get().getEmailNormalized();
        }
      }

      // Obtener IP address
      String ipAddress = getClientIp();

      // Construir detalles adicionales
      String details = buildDetails(joinPoint, auditable, result);

      // Crear y guardar log de auditoría
      AuditLog auditLog =
          AuditLog.builder()
              .category(resolveCategory(auditable.action()))
              .action(auditable.action())
              .userId(affectedUserId)
              .userEmail(affectedUserEmail)
              .performedBy(performedById)
              .performedByEmail(performedByEmail)
              .performedByName(performedByName)
              .timestamp(Instant.now())
              .details(details)
              .ipAddress(ipAddress)
              .status("SUCCESS")
              .build();

      auditLogRepository.save(auditLog);
      log.debug(
          "Audit record saved for action: {} by user: {}", auditable.action(), performedByEmail);

    } catch (Exception e) {
      log.error("Failed to generate audit log: {}", e.getMessage(), e);
    }
  }

  /** Registra operaciones auditables que fallan (A09). Los logins ya se auditan en AuthService. */
  @AfterThrowing(pointcut = "@annotation(auditable)", throwing = "ex")
  public void auditFailedAction(JoinPoint joinPoint, Auditable auditable, Throwable ex) {
    try {
      if (auditable.action().startsWith("USER_LOGIN")) {
        return;
      }
      Authentication auth = SecurityContextHolder.getContext().getAuthentication();
      String performedById = (auth != null) ? String.valueOf(auth.getPrincipal()) : "SYSTEM";
      String performedByEmail = "SYSTEM";
      String performedByName = "SYSTEM";
      if (!"SYSTEM".equals(performedById) && !"anonymousUser".equals(performedById)) {
        Optional<UserDocument> performer = userRepository.findById(performedById);
        if (performer.isPresent()) {
          performedByEmail = performer.get().getEmailNormalized();
          performedByName = performer.get().getFullName();
        }
      }
      String reason = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
      AuditLog auditLog =
          AuditLog.builder()
              .category(resolveCategory(auditable.action()))
              .action(auditable.action())
              .performedBy(performedById)
              .performedByEmail(performedByEmail)
              .performedByName(performedByName)
              .timestamp(Instant.now())
              .details(auditable.description() + " | Error: " + reason)
              .ipAddress(getClientIp())
              .status("FAILURE")
              .build();
      auditLogRepository.save(auditLog);
    } catch (Exception e) {
      log.error("Failed to generate failure audit log: {}", e.getMessage(), e);
    }
  }

  private String resolveCategory(String action) {
    if (action == null) {
      return "APPLICATION";
    }
    return switch (action) {
      case "USER_LOGIN",
              "USER_LOGIN_2FA",
              "USER_LOGOUT",
              "SESSION_REFRESH",
              "PASSWORD_CHANGE",
              "TEMP_PASSWORD_RESEND",
              "USER_ROLE_ASSIGN" ->
          "SECURITY";
      default -> "APPLICATION";
    };
  }

  private String buildDetails(JoinPoint joinPoint, Auditable auditable, Object result) {
    StringBuilder details = new StringBuilder();
    details.append(auditable.description());

    // Añadir información adicional basada en la acción
    if (result != null
        && result instanceof com.inmobiliaria.identity_service.dto.response.UserResponse userResp) {
      if (details.length() > 0 && !details.toString().endsWith(".")) details.append(". ");
      details.append(userResp.email()).append(" (").append(userResp.userType()).append(")");
    }

    return details.toString();
  }

  private String getClientIp() {
    try {
      ServletRequestAttributes attributes =
          (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
      if (attributes != null) {
        HttpServletRequest request = attributes.getRequest();
        // IP fijada por el api-gateway (no se confía en X-Forwarded-For del cliente)
        String ip = request.getHeader("X-Client-IP");
        if (ip == null || ip.isBlank()) {
          ip = request.getRemoteAddr();
        }
        return ip;
      }
    } catch (Exception e) {
      log.debug("Could not get client IP: {}", e.getMessage());
    }
    return "UNKNOWN";
  }
}
