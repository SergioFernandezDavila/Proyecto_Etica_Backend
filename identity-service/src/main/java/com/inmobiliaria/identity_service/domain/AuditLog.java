package com.inmobiliaria.identity_service.domain;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "identity_audit_logs")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLog {
  @Id private String id;
  private String action;
  private String userId;
  private String userEmail;
  private String performedBy;
  private String performedByEmail;
  private String performedByName;
  private Instant timestamp;
  private String details;
  private String ipAddress;
  private String status;
  private String category;
}
