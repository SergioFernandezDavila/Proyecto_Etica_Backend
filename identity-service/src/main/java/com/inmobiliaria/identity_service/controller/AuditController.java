package com.inmobiliaria.identity_service.controller;

import com.inmobiliaria.identity_service.domain.AuditLog;
import com.inmobiliaria.identity_service.dto.response.ApiResponse;
import com.inmobiliaria.identity_service.dto.response.ResponseFactory;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/users/audit")
@RequiredArgsConstructor
public class AuditController {

  private final MongoTemplate mongoTemplate;
  private final ResponseFactory responseFactory;

  @GetMapping
  @PreAuthorize("@perm.has('audit', 'read')")
  public ResponseEntity<ApiResponse<List<AuditLog>>> getAuditLogs(
      @RequestParam(required = false) String userId,
      @RequestParam(required = false) String performedBy,
      @RequestParam(required = false) String action,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String category,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int pageSize) {

    Query query = new Query();
    if (userId != null && !userId.isBlank()) query.addCriteria(Criteria.where("userId").is(userId));
    if (performedBy != null && !performedBy.isBlank())
      query.addCriteria(Criteria.where("performedBy").is(performedBy));
    if (action != null && !action.isBlank()) query.addCriteria(Criteria.where("action").is(action));
    if (status != null && !status.isBlank())
      query.addCriteria(Criteria.where("status").is(status.trim().toUpperCase()));
    if (category != null && !category.isBlank())
      query.addCriteria(Criteria.where("category").is(category.trim().toUpperCase()));

    if (from != null || to != null) {
      Criteria dateCriteria = Criteria.where("timestamp");
      if (from != null) dateCriteria.gte(from);
      if (to != null) dateCriteria.lte(to);
      query.addCriteria(dateCriteria);
    }

    long total = mongoTemplate.count(query, AuditLog.class);
    query.with(PageRequest.of(page, pageSize, Sort.by(Sort.Direction.DESC, "timestamp")));

    List<AuditLog> logs = mongoTemplate.find(query, AuditLog.class);
    Page<AuditLog> logsPage = new PageImpl<>(logs, PageRequest.of(page, pageSize), total);

    return ResponseEntity.ok(responseFactory.paginated("User audit logs retrieved", logsPage));
  }

  private static final List<String> ALERT_ACTIONS =
      List.of(
          "LOGIN_FAILED",
          "LOGIN_2FA_FAILED",
          "LOGIN_BLOCKED",
          "USER_LOCKED_FAILED_ATTEMPTS",
          "USER_BLOCK",
          "USER_UNBLOCK",
          "USER_ROLE_ASSIGN",
          "PASSWORD_RESET",
          "SESSION_REVOKED",
          "USER_ALL_SESSIONS_REVOKED",
          "USER_DELETE");

  /** Alerta de seguridad derivada de un evento de auditoría de identidad. */
  public record SecurityAlert(
      String id,
      String alertType,
      String severity,
      String message,
      String action,
      String performedBy,
      String ipAddress,
      String auditLogId,
      Instant createdAt,
      boolean dispatched) {}

  @GetMapping("/alerts")
  @PreAuthorize("@perm.has('audit', 'read')")
  public ResponseEntity<ApiResponse<List<SecurityAlert>>> getAlerts(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int pageSize) {
    int safeSize = Math.min(Math.max(pageSize, 1), 100);
    Query query = new Query(Criteria.where("action").in(ALERT_ACTIONS));
    long total = mongoTemplate.count(query, AuditLog.class);
    query.with(PageRequest.of(page, safeSize, Sort.by(Sort.Direction.DESC, "timestamp")));

    List<SecurityAlert> alerts =
        mongoTemplate.find(query, AuditLog.class).stream().map(this::toAlert).toList();
    Page<SecurityAlert> alertsPage = new PageImpl<>(alerts, PageRequest.of(page, safeSize), total);
    return ResponseEntity.ok(responseFactory.paginated("Security alerts retrieved", alertsPage));
  }

  private SecurityAlert toAlert(AuditLog log) {
    String action = log.getAction();
    boolean critical =
        "USER_LOCKED_FAILED_ATTEMPTS".equals(action)
            || "USER_BLOCK".equals(action)
            || "USER_ROLE_ASSIGN".equals(action)
            || "USER_DELETE".equals(action)
            || "USER_ALL_SESSIONS_REVOKED".equals(action);
    String type = action.startsWith("LOGIN") ? "AUTH_FAILURE" : "ACCOUNT_CHANGE";
    String target = log.getUserEmail() != null ? log.getUserEmail() : log.getUserId();
    String message =
        action
            + (target != null ? " - cuenta " + target : "")
            + (log.getDetails() != null ? " - " + log.getDetails() : "");
    return new SecurityAlert(
        log.getId(),
        type,
        critical ? "CRITICAL" : "WARNING",
        message,
        action,
        log.getPerformedBy(),
        log.getIpAddress(),
        log.getId(),
        log.getTimestamp(),
        true);
  }

  @GetMapping(value = "/export", produces = "text/csv")
  @PreAuthorize("@perm.has('audit', 'read')")
  public ResponseEntity<String> exportCsv(
      @RequestParam(required = false) String userId,
      @RequestParam(required = false) String action,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String category,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to) {
    Query query = new Query();
    if (userId != null && !userId.isBlank()) query.addCriteria(Criteria.where("userId").is(userId));
    if (action != null && !action.isBlank()) query.addCriteria(Criteria.where("action").is(action));
    if (status != null && !status.isBlank())
      query.addCriteria(Criteria.where("status").is(status.trim().toUpperCase()));
    if (category != null && !category.isBlank())
      query.addCriteria(Criteria.where("category").is(category.trim().toUpperCase()));
    if (from != null || to != null) {
      Criteria dateCriteria = Criteria.where("timestamp");
      if (from != null) dateCriteria.gte(from);
      if (to != null) dateCriteria.lte(to);
      query.addCriteria(dateCriteria);
    }
    query.with(Sort.by(Sort.Direction.DESC, "timestamp")).limit(10000);

    StringBuilder csv =
        new StringBuilder("fecha,accion,estado,usuario_afectado,responsable,ip,detalle\n");
    for (AuditLog l : mongoTemplate.find(query, AuditLog.class)) {
      csv.append(csvCell(String.valueOf(l.getTimestamp())))
          .append(',')
          .append(csvCell(l.getAction()))
          .append(',')
          .append(csvCell(l.getStatus()))
          .append(',')
          .append(csvCell(l.getUserEmail()))
          .append(',')
          .append(
              csvCell(
                  l.getPerformedByEmail() != null ? l.getPerformedByEmail() : l.getPerformedBy()))
          .append(',')
          .append(csvCell(l.getIpAddress()))
          .append(',')
          .append(csvCell(l.getDetails()))
          .append('\n');
    }
    return ResponseEntity.ok()
        .header("Content-Disposition", "attachment; filename=\"identity-audit.csv\"")
        .body(csv.toString());
  }

  /**
   * Escapa comillas y neutraliza fórmulas (=, +, -, @) para evitar inyección en hojas de cálculo.
   */
  private static String csvCell(String value) {
    String v = value == null ? "" : value;
    if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) {
      v = "'" + v;
    }
    return "\"" + v.replace("\"", "\"\"") + "\"";
  }
}
