package com.inmobiliaria.visit_calendar_service.model;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReschedulingHistory {

  private String newVisitId;

  private Instant previousStartTime;

  private Instant previousEndTime;

  private Instant newStartTime;

  private Instant newEndTime;

  private String rescheduledByAgentId;

  private Instant rescheduledAt;
}
