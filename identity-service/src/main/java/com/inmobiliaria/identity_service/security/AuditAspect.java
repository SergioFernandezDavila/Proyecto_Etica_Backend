package com.inmobiliaria.identity_service.security;

import com.inmobiliaria.identity_service.domain.AuditLog;
import com.inmobiliaria.identity_service.domain.UserDocument;
import com.inmobiliaria.identity_service.dto.request.ChangePasswordRequest;
import com.inmobiliaria.identity_service.dto.request.CreateUserRequest;
import com.inmobiliaria.identity_service.dto.request.LoginRequest;
import com.inmobiliaria.identity_service.dto.response.AuthResponse;
import com.inmobiliaria.identity_service.dto.response.UserResponse;
import com.inmobiliaria.identity_service.repository.UserRepository;
import com.inmobiliaria.identity_service.service.AuditService;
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

  private final AuditService auditService;
  private final UserRepository userRepository;

  @AfterReturning(pointcut = "@annotation(auditable)", returning = "result")
  public void auditSuccess(JoinPoint joinPoint, Auditable auditable, Object result) {
    recordAudit(joinPoint, auditable, result, "SUCCESS", null);
  }

  @AfterThrowing(pointcut = "@annotation(auditable)", throwing = "ex")
  public void auditFailure(JoinPoint joinPoint, Auditable auditable, Throwable ex) {
    recordAudit(joinPoint, auditable, null, "FAILURE", ex);
  }

  private void recordAudit(
      JoinPoint joinPoint, Auditable auditable, Object result, String status, Throwable error) {
    try {
      Authentication auth = SecurityContextHolder.getContext().getAuthentication();
      String principal =
          (auth != null && auth.getPrincipal() != null) ? auth.getPrincipal().toString() : "SYSTEM";

      String performedById = principal;

      if (("USER_LOGIN".equals(auditable.action()) || "anonymousUser".equals(principal))
          && result instanceof AuthResponse authResp) {
        performedById = authResp.userId();
      }

      String performedByEmail = "SYSTEM";
      String performedByName = "SYSTEM";

      if (!"SYSTEM".equals(performedById) && !"anonymousUser".equals(performedById)) {
        Optional<UserDocument> performer = userRepository.findById(performedById);
        if (performer.isPresent()) {
          performedByEmail = performer.get().getEmailNormalized();
          performedByName = performer.get().getFullName();
        }
      } else {
        String argEmail = extractEmailFromArgs(joinPoint);
        if (argEmail != null) {
          performedByEmail = argEmail;
        }
      }

      String affectedUserId = extractAffectedUserId(joinPoint, result);

      if ("USER_LOGOUT".equals(auditable.action()) && !"anonymousUser".equals(principal)) {
        affectedUserId = performedById;
      } else if ("UNKNOWN".equals(affectedUserId) && "USER_LOGIN".equals(auditable.action())) {
        affectedUserId = performedById;
      }

      String affectedUserEmail = extractEmailFromArgs(joinPoint);

      if (affectedUserId != null
          && !"UNKNOWN".equals(affectedUserId)
          && !"SYSTEM".equals(affectedUserId)) {
        Optional<UserDocument> affected = userRepository.findById(affectedUserId);
        if (affected.isPresent()) {
          affectedUserEmail = affected.get().getEmailNormalized();
        }
      }

      String ipAddress = getClientIp();
      String details = buildDetails(auditable, result, error);

      AuditLog auditLog =
          AuditLog.builder()
              .action(auditable.action())
              .userId(affectedUserId)
              .userEmail(affectedUserEmail)
              .performedBy(performedById)
              .performedByEmail(performedByEmail)
              .performedByName(performedByName)
              .timestamp(Instant.now())
              .details(details)
              .ipAddress(ipAddress)
              .status(status)
              .build();

      auditService.record(auditLog);
      log.debug(
          "Audit record saved [{}] for action: {} by user: {}",
          status,
          auditable.action(),
          performedByEmail);

    } catch (Exception e) {
      log.error("Failed to generate audit log: {}", e.getMessage(), e);
    }
  }

  private String extractAffectedUserId(JoinPoint joinPoint, Object result) {
    if (result instanceof AuthResponse res) {
      return res.userId();
    }
    if (result instanceof UserResponse res) {
      return res.id();
    }

    Object[] args = joinPoint.getArgs();
    if (args.length > 0 && args[0] instanceof String arg0) {
      return arg0;
    }

    String argEmail = extractEmailFromArgs(joinPoint);
    if (argEmail != null) {
      Optional<UserDocument> user = userRepository.findByEmailNormalized(argEmail);
      if (user.isPresent()) {
        return user.get().getId();
      }
    }

    return "UNKNOWN";
  }

  private String extractEmailFromArgs(JoinPoint joinPoint) {
    for (Object arg : joinPoint.getArgs()) {
      if (arg instanceof LoginRequest req && req.email() != null) {
        return req.email().trim().toLowerCase();
      }
      if (arg instanceof CreateUserRequest req && req.email() != null) {
        return req.email().trim().toLowerCase();
      }
      if (arg instanceof ChangePasswordRequest req && req.email() != null) {
        return req.email().trim().toLowerCase();
      }
    }
    return null;
  }

  private String buildDetails(Auditable auditable, Object result, Throwable error) {
    StringBuilder details = new StringBuilder();
    details.append(auditable.description());

    if (result instanceof UserResponse userResp) {
      if (!details.isEmpty() && !details.toString().endsWith(".")) {
        details.append(". ");
      }
      details.append(userResp.email()).append(" (").append(userResp.userType()).append(")");
    }

    if (error != null) {
      if (!details.isEmpty() && !details.toString().endsWith(".")) {
        details.append(". ");
      }
      details
          .append("ERROR (")
          .append(error.getClass().getSimpleName())
          .append("): ")
          .append(error.getMessage());
    }

    return details.toString();
  }

  private String getClientIp() {
    try {
      ServletRequestAttributes attributes =
          (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
      if (attributes != null) {
        HttpServletRequest request = attributes.getRequest();
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
          ip = request.getHeader("Proxy-Client-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
          ip = request.getHeader("WL-Proxy-Client-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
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
