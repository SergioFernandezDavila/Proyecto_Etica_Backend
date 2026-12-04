package com.inmobiliaria.access_control_service.dto.response;

import java.time.Instant;
import java.util.List;

public record AuditIntegrityResponse(
    boolean valid,
    long totalRecords,
    long verifiedRecords,
    List<IntegrityIssue> issues,
    Instant verifiedAt,
    String message) {
  public record IntegrityIssue(String auditLogId, Long sequenceNumber, String reason) {}
}
