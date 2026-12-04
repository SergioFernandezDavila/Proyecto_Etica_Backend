package com.inmobiliaria.identity_service.domain;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "user_sessions")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserSession {
  @Id private String id;
  @Indexed private String userId;
  private String userEmail;
  @Indexed private String refreshToken;
  private String ipAddress;
  private String userAgent;
  private Instant createdAt;
  private Instant expiresAt;
  private boolean revoked;
  private Instant revokedAt;
  private String revokedBy;
}
