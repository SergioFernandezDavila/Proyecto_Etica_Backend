package com.inmobiliaria.identity_service.domain;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "identity_security_alerts")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SecurityAlert {
  @Id private String id;
  private String alertType;
  private String severity;
  private String message;
  private String action;
  private String performedBy;
  private String ipAddress;
  private String auditLogId;
  private Instant createdAt;
  private boolean dispatched;
}
