package com.inmobiliaria.identity_service.controller;

import com.inmobiliaria.identity_service.domain.AuditLog;
import com.inmobiliaria.identity_service.domain.UserDocument;
import com.inmobiliaria.identity_service.domain.UserSession;
import com.inmobiliaria.identity_service.domain.UserStatus;
import com.inmobiliaria.identity_service.dto.response.ApiResponse;
import com.inmobiliaria.identity_service.dto.response.ResponseFactory;
import com.inmobiliaria.identity_service.dto.response.SecurityDashboardResponse;
import com.inmobiliaria.identity_service.dto.response.UserResponse;
import com.inmobiliaria.identity_service.exception.ResourceNotFoundException;
import com.inmobiliaria.identity_service.repository.UserRepository;
import com.inmobiliaria.identity_service.repository.UserSessionRepository;
import com.inmobiliaria.identity_service.service.AuditService;
import com.inmobiliaria.identity_service.service.UserService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/users/security")
@RequiredArgsConstructor
public class SecurityDashboardController {

  private final UserService userService;
  private final UserRepository userRepository;
  private final UserSessionRepository userSessionRepository;
  private final MongoTemplate mongoTemplate;
  private final AuditService auditService;
  private final ResponseFactory responseFactory;

  @GetMapping("/dashboard")
  @PreAuthorize("@perm.has('audit', 'read')")
  public ResponseEntity<ApiResponse<SecurityDashboardResponse>> getDashboard() {
    Instant now = Instant.now();
    Instant last24h = now.minus(24, ChronoUnit.HOURS);

    long totalUsers = userRepository.count();
    long activeUsers =
        mongoTemplate.count(
            new Query(Criteria.where("status").is(UserStatus.ACTIVE)), UserDocument.class);
    long inactiveUsers =
        mongoTemplate.count(
            new Query(Criteria.where("status").is(UserStatus.INACTIVE)), UserDocument.class);
    long lockedAccounts =
        mongoTemplate.count(
            new Query(Criteria.where("status").is(UserStatus.LOCKED)), UserDocument.class);
    long expiredPasswords =
        mongoTemplate.count(
            new Query(Criteria.where("passwordExpiresAt").lt(now)), UserDocument.class);
    long mfaEnabledUsers =
        mongoTemplate.count(
            new Query(Criteria.where("twoFactorEnabled").is(true)), UserDocument.class);

    List<UserResponse> lockedUsers =
        userService.findAll(UserStatus.LOCKED, "", PageRequest.of(0, 50)).getContent();

    long activeSessions =
        userSessionRepository.findByRevokedFalseAndExpiresAtAfterOrderByCreatedAtDesc(now).size();

    Query failedQuery =
        new Query(
            Criteria.where("action")
                .in("LOGIN_FAILED", "LOGIN_2FA_FAILED", "USER_LOCKED_FAILED_ATTEMPTS")
                .and("timestamp")
                .gte(last24h));
    long failedLoginsLast24h = mongoTemplate.count(failedQuery, AuditLog.class);

    Query recentEventsQuery =
        new Query(Criteria.where("category").is("SECURITY"))
            .with(PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "timestamp")));
    List<AuditLog> recentEvents = mongoTemplate.find(recentEventsQuery, AuditLog.class);

    SecurityDashboardResponse dashboard =
        new SecurityDashboardResponse(
            totalUsers,
            activeUsers,
            inactiveUsers,
            lockedAccounts,
            expiredPasswords,
            mfaEnabledUsers,
            activeSessions,
            failedLoginsLast24h,
            lockedUsers,
            recentEvents);

    return ResponseEntity.ok(responseFactory.success("Security dashboard retrieved", dashboard));
  }

  @GetMapping("/sessions")
  @PreAuthorize("@perm.has('audit', 'read')")
  public ResponseEntity<ApiResponse<List<UserSession>>> getActiveSessions(
      @RequestParam(required = false) String userId) {
    Instant now = Instant.now();
    List<UserSession> sessions =
        (userId != null && !userId.isBlank())
            ? userSessionRepository
                .findByUserIdAndRevokedFalseAndExpiresAtAfterOrderByCreatedAtDesc(userId, now)
            : userSessionRepository.findByRevokedFalseAndExpiresAtAfterOrderByCreatedAtDesc(now);

    return ResponseEntity.ok(responseFactory.success("Active sessions retrieved", sessions));
  }

  @DeleteMapping("/sessions/{sessionId}")
  @PreAuthorize("@perm.has('users', 'update')")
  public ResponseEntity<ApiResponse<Void>> revokeSession(@PathVariable String sessionId) {
    UserSession session =
        userSessionRepository
            .findById(sessionId)
            .orElseThrow(() -> new ResourceNotFoundException("Session not found: " + sessionId));

    String actorId = resolveCurrentActorId();
    session.setRevoked(true);
    session.setRevokedAt(Instant.now());
    session.setRevokedBy(actorId);
    userSessionRepository.save(session);

    userRepository
        .findById(session.getUserId())
        .ifPresent(
            user -> {
              if (session.getRefreshToken() != null
                  && session.getRefreshToken().equals(user.getRefreshToken())) {
                user.setRefreshToken(null);
                user.setRefreshTokenExpiresAt(null);
                userRepository.save(user);
              }
            });

    auditService.record(
        AuditLog.builder()
            .category("SECURITY")
            .action("SESSION_REVOKED")
            .userId(session.getUserId())
            .userEmail(session.getUserEmail())
            .performedBy(actorId)
            .details("Sesión revocada manualmente: " + sessionId)
            .status("SUCCESS")
            .build());

    return ResponseEntity.ok(responseFactory.deleted("Session revoked successfully"));
  }

  @DeleteMapping("/users/{userId}/sessions")
  @PreAuthorize("@perm.has('users', 'update')")
  public ResponseEntity<ApiResponse<Void>> revokeAllUserSessions(@PathVariable String userId) {
    String actorId = resolveCurrentActorId();
    List<UserSession> activeSessions = userSessionRepository.findByUserIdAndRevokedFalse(userId);
    Instant now = Instant.now();

    for (UserSession session : activeSessions) {
      session.setRevoked(true);
      session.setRevokedAt(now);
      session.setRevokedBy(actorId);
    }
    userSessionRepository.saveAll(activeSessions);

    userRepository
        .findById(userId)
        .ifPresent(
            user -> {
              user.setRefreshToken(null);
              user.setRefreshTokenExpiresAt(null);
              userRepository.save(user);
            });

    auditService.record(
        AuditLog.builder()
            .category("SECURITY")
            .action("USER_ALL_SESSIONS_REVOKED")
            .userId(userId)
            .performedBy(actorId)
            .details("Se revocaron " + activeSessions.size() + " sesiones activas del usuario")
            .status("SUCCESS")
            .build());

    return ResponseEntity.ok(responseFactory.deleted("All user sessions revoked successfully"));
  }

  private String resolveCurrentActorId() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    return (auth != null && auth.getName() != null) ? auth.getName() : "SYSTEM";
  }
}
