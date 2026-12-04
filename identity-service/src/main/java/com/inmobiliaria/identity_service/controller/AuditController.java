package com.inmobiliaria.identity_service.controller;

import com.inmobiliaria.identity_service.domain.AuditLog;
import com.inmobiliaria.identity_service.domain.SecurityAlert;
import com.inmobiliaria.identity_service.dto.response.ApiResponse;
import com.inmobiliaria.identity_service.dto.response.AuditIntegrityResponse;
import com.inmobiliaria.identity_service.dto.response.ResponseFactory;
import com.inmobiliaria.identity_service.service.AuditService;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/users/audit")
@RequiredArgsConstructor
public class AuditController {

  private final AuditService auditService;
  private final ResponseFactory responseFactory;

  @GetMapping
  @PreAuthorize("hasRole('ADMIN') or hasRole('SEGURIDAD')")
  public ResponseEntity<ApiResponse<List<AuditLog>>> getAuditLogs(
      @RequestParam(required = false) String userId,
      @RequestParam(required = false) String action,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int pageSize) {

    Page<AuditLog> logsPage =
        auditService.findLogs(userId, action, status, from, to, page, pageSize);

    return ResponseEntity.ok(responseFactory.paginated("User audit logs retrieved", logsPage));
  }

  @GetMapping("/verify")
  @PreAuthorize("hasRole('ADMIN') or hasRole('SEGURIDAD')")
  public ResponseEntity<ApiResponse<AuditIntegrityResponse>> verifyIntegrity() {
    AuditIntegrityResponse integrity = auditService.verifyIntegrity();
    return ResponseEntity.ok(responseFactory.success(integrity.message(), integrity));
  }

  @GetMapping("/export")
  @PreAuthorize("hasRole('ADMIN') or hasRole('SEGURIDAD')")
  public ResponseEntity<byte[]> exportCsv(
      @RequestParam(required = false) String userId,
      @RequestParam(required = false) String action,
      @RequestParam(required = false) String status,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to) {

    byte[] csvBytes = auditService.exportCsv(userId, action, status, from, to);
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"identity-audit-logs.csv\"")
        .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
        .body(csvBytes);
  }

  @GetMapping("/alerts")
  @PreAuthorize("hasRole('ADMIN') or hasRole('SEGURIDAD')")
  public ResponseEntity<ApiResponse<List<SecurityAlert>>> getAlerts(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int pageSize) {
    Page<SecurityAlert> alertsPage = auditService.findAlerts(PageRequest.of(page, pageSize));
    return ResponseEntity.ok(
        responseFactory.paginated("Identity security alerts retrieved", alertsPage));
  }
}
