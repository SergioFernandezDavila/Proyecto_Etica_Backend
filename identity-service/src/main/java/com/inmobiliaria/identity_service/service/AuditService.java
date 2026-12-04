package com.inmobiliaria.identity_service.service;

import com.inmobiliaria.identity_service.client.NotificationClient;
import com.inmobiliaria.identity_service.domain.AuditLog;
import com.inmobiliaria.identity_service.domain.SecurityAlert;
import com.inmobiliaria.identity_service.domain.UserDocument;
import com.inmobiliaria.identity_service.domain.UserType;
import com.inmobiliaria.identity_service.dto.response.AuditIntegrityResponse;
import com.inmobiliaria.identity_service.repository.AuditLogRepository;
import com.inmobiliaria.identity_service.repository.SecurityAlertRepository;
import com.inmobiliaria.identity_service.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
@Slf4j
public class AuditService {

  public static final String GENESIS_HASH =
      "0000000000000000000000000000000000000000000000000000000000000000";
  private static final String HMAC_ALGORITHM = "HmacSHA256";
  private static final Set<String> CRITICAL_ACTIONS =
      Set.of(
          "USER_ROLE_ASSIGN",
          "USER_CREATE",
          "USER_DELETE",
          "USER_BLOCK",
          "PASSWORD_RESET",
          "USER_DEACTIVATE");

  private final AuditLogRepository auditLogRepository;
  private final SecurityAlertRepository securityAlertRepository;
  private final UserRepository userRepository;
  private final MongoTemplate mongoTemplate;
  private final NotificationClient notificationClient;
  private final String hmacSecret;
  private final int failureThreshold;
  private final int windowMinutes;

  public AuditService(
      AuditLogRepository auditLogRepository,
      SecurityAlertRepository securityAlertRepository,
      UserRepository userRepository,
      MongoTemplate mongoTemplate,
      NotificationClient notificationClient,
      @Value("${app.audit.hmac-secret:inmob-audit-hmac-secret-key-2026-change-in-prod}")
          String hmacSecret,
      @Value("${app.audit.alert.failure-threshold:3}") int failureThreshold,
      @Value("${app.audit.alert.window-minutes:10}") int windowMinutes) {
    this.auditLogRepository = auditLogRepository;
    this.securityAlertRepository = securityAlertRepository;
    this.userRepository = userRepository;
    this.mongoTemplate = mongoTemplate;
    this.notificationClient = notificationClient;
    this.hmacSecret = hmacSecret;
    this.failureThreshold = failureThreshold;
    this.windowMinutes = windowMinutes;
  }

  /**
   * Persists an audit log entry chained with HMAC-SHA256 and triggers security alerts when failures
   * or suspicious patterns are detected.
   */
  public synchronized AuditLog record(AuditLog auditLog) {
    try {
      Instant ts =
          (auditLog.getTimestamp() != null ? auditLog.getTimestamp() : Instant.now())
              .truncatedTo(ChronoUnit.MILLIS);
      auditLog.setTimestamp(ts);

      if (auditLog.getStatus() == null || auditLog.getStatus().isBlank()) {
        auditLog.setStatus("SUCCESS");
      } else {
        auditLog.setStatus(auditLog.getStatus().trim().toUpperCase());
      }

      if (auditLog.getPerformedBy() == null) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() != null) {
          String principal = auth.getPrincipal().toString();
          if (!"anonymousUser".equalsIgnoreCase(principal)) {
            auditLog.setPerformedBy(principal);
          }
        }
      }

      if (auditLog.getIpAddress() == null) {
        auditLog.setIpAddress(extractClientIp());
      }

      Optional<AuditLog> lastLogOpt = auditLogRepository.findTopByOrderBySequenceNumberDesc();
      if (lastLogOpt.isEmpty()) {
        lastLogOpt = auditLogRepository.findTopByOrderByTimestampDesc();
      }

      long nextSequence =
          lastLogOpt
              .map(last -> last.getSequenceNumber() != null ? last.getSequenceNumber() + 1L : 1L)
              .orElse(1L);
      String prevHash =
          lastLogOpt
              .map(AuditLog::getHash)
              .filter(h -> h != null && !h.isBlank())
              .orElse(GENESIS_HASH);

      auditLog.setSequenceNumber(nextSequence);
      auditLog.setPreviousHash(prevHash);
      auditLog.setHash(computeHmac(auditLog));

      AuditLog saved = auditLogRepository.save(auditLog);
      evaluateAndEmitAlert(saved);
      return saved;
    } catch (Exception e) {
      log.error("Failed to persist audit log: {}", e.getMessage(), e);
      return null;
    }
  }

  public Page<AuditLog> findLogs(
      String userId,
      String action,
      String status,
      Instant from,
      Instant to,
      int page,
      int pageSize) {
    Query query = buildQuery(userId, action, status, from, to);
    long total = mongoTemplate.count(query, AuditLog.class);
    query.with(PageRequest.of(page, pageSize, Sort.by(Sort.Direction.DESC, "timestamp")));
    List<AuditLog> logs = mongoTemplate.find(query, AuditLog.class);
    return new PageImpl<>(logs, PageRequest.of(page, pageSize), total);
  }

  /** Verifies the HMAC-SHA256 hash chain across all identity audit logs in chronological order. */
  public AuditIntegrityResponse verifyIntegrity() {
    List<AuditLog> logs = auditLogRepository.findAllByOrderBySequenceNumberAscTimestampAsc();
    List<AuditIntegrityResponse.IntegrityIssue> issues = new ArrayList<>();
    String expectedPreviousHash = GENESIS_HASH;
    long verifiedCount = 0;

    for (AuditLog entry : logs) {
      boolean entryValid = true;

      if (entry.getPreviousHash() == null
          || !entry.getPreviousHash().equals(expectedPreviousHash)) {
        issues.add(
            new AuditIntegrityResponse.IntegrityIssue(
                entry.getId(),
                entry.getSequenceNumber(),
                "Cadena rota: previousHash esperado="
                    + expectedPreviousHash
                    + ", encontrado="
                    + entry.getPreviousHash()));
        entryValid = false;
      }

      String recomputedHash = computeHmac(entry);
      if (entry.getHash() == null
          || !MessageDigest.isEqual(
              entry.getHash().getBytes(StandardCharsets.UTF_8),
              recomputedHash.getBytes(StandardCharsets.UTF_8))) {
        issues.add(
            new AuditIntegrityResponse.IntegrityIssue(
                entry.getId(),
                entry.getSequenceNumber(),
                "HMAC-SHA256 inválido: el registro pudo haber sido alterado"));
        entryValid = false;
      }

      if (entryValid) {
        verifiedCount++;
      }

      expectedPreviousHash =
          (entry.getHash() != null && !entry.getHash().isBlank())
              ? entry.getHash()
              : recomputedHash;
    }

    boolean valid = issues.isEmpty();
    Instant now = Instant.now();
    String message =
        valid
            ? "Integridad verificada correctamente: " + verifiedCount + " registros intactos."
            : "ALERTA DE INTEGRIDAD: se detectaron " + issues.size() + " anomalías en la cadena.";

    if (!valid) {
      emitAlert(
          "AUDIT_INTEGRITY_VIOLATION",
          "CRITICAL",
          message,
          "AUDIT_VERIFY",
          "SYSTEM",
          "LOCAL",
          issues.get(0).auditLogId());
    }

    return new AuditIntegrityResponse(valid, logs.size(), verifiedCount, issues, now, message);
  }

  /** Exports filtered audit logs as RFC-4180 CSV bytes with formula-injection neutralization. */
  public byte[] exportCsv(String userId, String action, String status, Instant from, Instant to) {
    Query query = buildQuery(userId, action, status, from, to);
    query.with(Sort.by(Sort.Direction.ASC, "sequenceNumber", "timestamp"));
    List<AuditLog> logs = mongoTemplate.find(query, AuditLog.class);

    StringBuilder sb = new StringBuilder();
    sb.append(
        "id,sequenceNumber,timestamp,action,status,userId,userEmail,performedBy,performedByEmail,performedByName,ipAddress,details,previousHash,hash\n");
    for (AuditLog entry : logs) {
      sb.append(escapeCsv(entry.getId()))
          .append(',')
          .append(escapeCsv(entry.getSequenceNumber()))
          .append(',')
          .append(escapeCsv(entry.getTimestamp()))
          .append(',')
          .append(escapeCsv(entry.getAction()))
          .append(',')
          .append(escapeCsv(entry.getStatus()))
          .append(',')
          .append(escapeCsv(entry.getUserId()))
          .append(',')
          .append(escapeCsv(entry.getUserEmail()))
          .append(',')
          .append(escapeCsv(entry.getPerformedBy()))
          .append(',')
          .append(escapeCsv(entry.getPerformedByEmail()))
          .append(',')
          .append(escapeCsv(entry.getPerformedByName()))
          .append(',')
          .append(escapeCsv(entry.getIpAddress()))
          .append(',')
          .append(escapeCsv(entry.getDetails()))
          .append(',')
          .append(escapeCsv(entry.getPreviousHash()))
          .append(',')
          .append(escapeCsv(entry.getHash()))
          .append('\n');
    }
    return sb.toString().getBytes(StandardCharsets.UTF_8);
  }

  public Page<SecurityAlert> findAlerts(Pageable pageable) {
    Query query = new Query();
    long total = mongoTemplate.count(query, SecurityAlert.class);
    query.with(
        PageRequest.of(
            pageable.getPageNumber(),
            pageable.getPageSize(),
            Sort.by(Sort.Direction.DESC, "createdAt")));
    List<SecurityAlert> alerts = mongoTemplate.find(query, SecurityAlert.class);
    return new PageImpl<>(alerts, pageable, total);
  }

  public String computeHmac(AuditLog entry) {
    try {
      String canonical =
          String.join(
              "|",
              safe(entry.getSequenceNumber()),
              entry.getTimestamp() != null
                  ? String.valueOf(entry.getTimestamp().toEpochMilli())
                  : "",
              safe(entry.getAction()),
              safe(entry.getStatus()),
              safe(entry.getUserId()),
              safe(entry.getUserEmail()),
              safe(entry.getPerformedBy()),
              safe(entry.getPerformedByEmail()),
              safe(entry.getDetails()),
              safe(entry.getIpAddress()),
              safe(entry.getPreviousHash()));

      Mac mac = Mac.getInstance(HMAC_ALGORITHM);
      SecretKeySpec keySpec =
          new SecretKeySpec(hmacSecret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM);
      mac.init(keySpec);
      byte[] hmacBytes = mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hmacBytes);
    } catch (Exception e) {
      throw new IllegalStateException("Failed to compute HMAC-SHA256 for audit log", e);
    }
  }

  private void evaluateAndEmitAlert(AuditLog saved) {
    if (!"FAILURE".equalsIgnoreCase(saved.getStatus())) {
      return;
    }

    Instant windowStart = Instant.now().minus(windowMinutes, ChronoUnit.MINUTES);
    long recentFailures = auditLogRepository.countByStatusAndTimestampAfter("FAILURE", windowStart);
    boolean thresholdReached = recentFailures >= failureThreshold;
    boolean isCriticalAction =
        saved.getAction() != null && CRITICAL_ACTIONS.contains(saved.getAction().toUpperCase());

    if (!thresholdReached && !isCriticalAction) {
      return;
    }

    String severity = thresholdReached ? "CRITICAL" : "HIGH";
    String alertType =
        thresholdReached ? "REPEATED_IDENTITY_FAILURES" : "CRITICAL_IDENTITY_ACTION_FAILURE";
    String msg =
        String.format(
            "Fallo en identidad [%s] por %s desde %s. %s",
            saved.getAction(),
            saved.getPerformedByEmail() != null
                ? saved.getPerformedByEmail()
                : saved.getPerformedBy(),
            saved.getIpAddress(),
            thresholdReached
                ? "Umbral de fallos alcanzado ("
                    + recentFailures
                    + " en "
                    + windowMinutes
                    + " min)."
                : saved.getDetails());

    emitAlert(
        alertType,
        severity,
        msg,
        saved.getAction(),
        saved.getPerformedBy(),
        saved.getIpAddress(),
        saved.getId());
  }

  private void emitAlert(
      String alertType,
      String severity,
      String message,
      String action,
      String performedBy,
      String ipAddress,
      String auditLogId) {
    log.warn("[SECURITY ALERT] [{}] [{}] {}", severity, alertType, message);
    boolean dispatched = dispatchAlertToNotificationService(alertType, severity, message, action);
    try {
      SecurityAlert alert =
          SecurityAlert.builder()
              .alertType(alertType)
              .severity(severity)
              .message(message)
              .action(action)
              .performedBy(performedBy)
              .ipAddress(ipAddress)
              .auditLogId(auditLogId)
              .createdAt(Instant.now().truncatedTo(ChronoUnit.MILLIS))
              .dispatched(dispatched)
              .build();
      securityAlertRepository.save(alert);
    } catch (Exception e) {
      log.error("Failed to persist security alert: {}", e.getMessage());
    }
  }

  private boolean dispatchAlertToNotificationService(
      String alertType, String severity, String message, String action) {
    try {
      Set<String> recipientIds = new LinkedHashSet<>();
      try {
        for (UserDocument u : userRepository.findByUserType(UserType.ADMIN)) {
          recipientIds.add(u.getId());
        }
        for (UserDocument u : userRepository.findByUserType(UserType.SEGURIDAD)) {
          recipientIds.add(u.getId());
        }
      } catch (Exception e) {
        log.debug("Could not resolve security recipients: {}", e.getMessage());
      }

      if (recipientIds.isEmpty()) {
        recipientIds.add("SECURITY_TEAM");
      }

      for (String recipientId : recipientIds) {
        notificationClient.sendInAppNotification(
            NotificationClient.InAppNotificationRequest.builder()
                .recipientId(recipientId)
                .type("SECURITY_ALERT")
                .interactionType("ADMIN_OP")
                .subject("[" + severity + "] Alerta de Seguridad: " + alertType)
                .content(message)
                .details(Map.of("action", safe(action), "severity", severity))
                .build());
      }
      return true;
    } catch (Exception e) {
      log.debug("Could not dispatch security alert to notification-service: {}", e.getMessage());
      return false;
    }
  }

  private Query buildQuery(String userId, String action, String status, Instant from, Instant to) {
    Query query = new Query();
    if (userId != null && !userId.isBlank()) {
      query.addCriteria(Criteria.where("userId").is(userId));
    }
    if (action != null && !action.isBlank()) {
      query.addCriteria(Criteria.where("action").is(action));
    }
    if (status != null && !status.isBlank()) {
      query.addCriteria(Criteria.where("status").is(status.trim().toUpperCase()));
    }
    if (from != null || to != null) {
      Criteria dateCriteria = Criteria.where("timestamp");
      if (from != null) {
        dateCriteria.gte(from);
      }
      if (to != null) {
        dateCriteria.lte(to);
      }
      query.addCriteria(dateCriteria);
    }
    return query;
  }

  private String safe(Object val) {
    return val != null ? val.toString() : "";
  }

  private String escapeCsv(Object value) {
    if (value == null) {
      return "";
    }
    String str = value.toString();
    if (!str.isEmpty()) {
      char first = str.charAt(0);
      if (first == '='
          || first == '+'
          || first == '-'
          || first == '@'
          || first == '\t'
          || first == '\r') {
        str = "'" + str;
      }
    }
    boolean needsQuotes =
        str.contains(",") || str.contains("\"") || str.contains("\n") || str.contains("\r");
    if (needsQuotes) {
      return "\"" + str.replace("\"", "\"\"") + "\"";
    }
    return str;
  }

  private String extractClientIp() {
    try {
      ServletRequestAttributes attrs =
          (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
      if (attrs != null) {
        HttpServletRequest req = attrs.getRequest();
        String xForwardedFor = req.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isBlank()) {
          return xForwardedFor.split(",")[0].trim();
        }
        return req.getRemoteAddr();
      }
    } catch (Exception ignored) {
    }
    return "UNKNOWN";
  }
}
