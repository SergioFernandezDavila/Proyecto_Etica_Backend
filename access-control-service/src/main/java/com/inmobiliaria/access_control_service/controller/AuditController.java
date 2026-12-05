package com.inmobiliaria.access_control_service.controller;

import com.inmobiliaria.access_control_service.domain.AuditLog;
import com.inmobiliaria.access_control_service.dto.response.ApiResponse;
import com.inmobiliaria.access_control_service.dto.response.ResponseFactory;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/roles/audit")
@RequiredArgsConstructor
public class AuditController {

  private final MongoTemplate mongoTemplate;
  private final ResponseFactory responseFactory;

  @GetMapping
  @PreAuthorize("@perm.has('audit', 'read')")
  public ResponseEntity<ApiResponse<List<AuditLog>>> getAuditLogs(
      @RequestParam(required = false) String roleId,
      @RequestParam(required = false) String roleCode,
      @RequestParam(required = false) String action,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String category,
      @RequestParam(required = false) String performedBy,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int pageSize) {

    Query query = new Query();
    if (roleId != null && !roleId.isBlank()) {
      query.addCriteria(Criteria.where("roleId").is(roleId));
    }
    if (roleCode != null && !roleCode.isBlank()) {
      query.addCriteria(Criteria.where("roleCode").is(roleCode));
    }
    if (action != null && !action.isBlank()) {
      query.addCriteria(Criteria.where("action").is(action));
    }
    if (status != null && !status.isBlank()) {
      query.addCriteria(Criteria.where("status").is(status.trim().toUpperCase()));
    }
    if (category != null && !category.isBlank()) {
      query.addCriteria(Criteria.where("category").is(category.trim().toUpperCase()));
    }
    if (performedBy != null && !performedBy.isBlank()) {
      query.addCriteria(Criteria.where("performedBy").is(performedBy));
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

    long total = mongoTemplate.count(query, AuditLog.class);
    query.with(PageRequest.of(page, pageSize, Sort.by(Sort.Direction.DESC, "timestamp")));

    List<AuditLog> logs = mongoTemplate.find(query, AuditLog.class);
    Page<AuditLog> logsPage = new PageImpl<>(logs, PageRequest.of(page, pageSize), total);

    return ResponseEntity.ok(
        responseFactory.paginated("Access control audit logs retrieved", logsPage));
  }

  private static final List<String> ALERT_ACTIONS =
      List.of(
          "PERMISSION_ASSIGN",
          "PERMISSION_REVOKE",
          "ROLE_MATRIX_UPDATE",
          "ROLE_UPDATE",
          "ROLE_DELETE",
          "ROLE_CREATE");

  /** Alerta de seguridad derivada de un evento de auditoría de roles o permisos. */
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

  /**
   * Alertas por cambios de permisos y roles: cada modificación (o intento fallido) genera una
   * alerta visible en el panel de seguridad.
   */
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
    return ResponseEntity.ok(
        responseFactory.paginated("Access control security alerts retrieved", alertsPage));
  }

  private SecurityAlert toAlert(AuditLog log) {
    boolean failed = "FAILURE".equals(log.getStatus());
    boolean permission = log.getAction().startsWith("PERMISSION_");
    boolean critical =
        failed
            || "ROLE_DELETE".equals(log.getAction())
            || "ROLE_MATRIX_UPDATE".equals(log.getAction());
    String type = failed ? "FAILED_OPERATION" : permission ? "PERMISSION_CHANGE" : "ROLE_CHANGE";
    String who =
        log.getPerformedByEmail() != null ? log.getPerformedByEmail() : log.getPerformedBy();
    String message =
        (failed ? "Intento fallido: " : "Cambio: ")
            + log.getAction()
            + " sobre el rol "
            + log.getRoleCode()
            + " por "
            + who
            + (log.getDetails() != null ? " - " + log.getDetails() : "");
    return new SecurityAlert(
        log.getId(),
        type,
        critical ? "CRITICAL" : "WARNING",
        message,
        log.getAction(),
        log.getPerformedBy(),
        log.getIpAddress(),
        log.getId(),
        log.getTimestamp(),
        true);
  }

  /** Exportación CSV del historial de roles y permisos (mismos filtros que la consulta). */
  @GetMapping(value = "/export", produces = "text/csv")
  @PreAuthorize("@perm.has('audit', 'read')")
  public ResponseEntity<String> exportCsv(
      @RequestParam(required = false) String roleCode,
      @RequestParam(required = false) String action,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String category,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to) {
    Query query = new Query();
    if (roleCode != null && !roleCode.isBlank()) {
      query.addCriteria(Criteria.where("roleCode").is(roleCode));
    }
    if (action != null && !action.isBlank()) {
      query.addCriteria(Criteria.where("action").is(action));
    }
    if (status != null && !status.isBlank()) {
      query.addCriteria(Criteria.where("status").is(status.trim().toUpperCase()));
    }
    if (category != null && !category.isBlank()) {
      query.addCriteria(Criteria.where("category").is(category.trim().toUpperCase()));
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
    query.with(Sort.by(Sort.Direction.DESC, "timestamp")).limit(10000);

    StringBuilder csv = new StringBuilder("fecha,accion,estado,rol,responsable,ip,detalle\n");
    for (AuditLog l : mongoTemplate.find(query, AuditLog.class)) {
      csv.append(csvCell(String.valueOf(l.getTimestamp())))
          .append(',')
          .append(csvCell(l.getAction()))
          .append(',')
          .append(csvCell(l.getStatus()))
          .append(',')
          .append(csvCell(l.getRoleCode()))
          .append(',')
          .append(csvCell(l.getPerformedByEmail()))
          .append(',')
          .append(csvCell(l.getIpAddress()))
          .append(',')
          .append(csvCell(l.getDetails()))
          .append('\n');
    }
    return ResponseEntity.ok()
        .header("Content-Disposition", "attachment; filename=\"roles-audit.csv\"")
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
