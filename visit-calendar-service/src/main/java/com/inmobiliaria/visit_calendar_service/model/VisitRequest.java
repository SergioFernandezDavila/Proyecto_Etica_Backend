package com.inmobiliaria.visit_calendar_service.model;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "visit_requests")
public class VisitRequest {

  @Id private String id;

  @Indexed private String propertyId;

  private String propertyName;

  @Indexed private String agentId;

  private String agentName;

  @Indexed private String clientId;

  private String clientName;

  private String clientEmail;

  private String clientPhone;

  private Instant preferredDateTime;

  private Instant alternativeDateTime;

  private String message;

  private RequestStatus status;

  private String calendarEventId;

  private Instant createdAt;

  private Instant updatedAt;

  private boolean notificationSent;

  public enum RequestStatus {
    PENDING,
    ACCEPTED,
    REJECTED
  }
}
