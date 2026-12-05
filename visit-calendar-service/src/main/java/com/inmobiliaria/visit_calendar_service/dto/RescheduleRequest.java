package com.inmobiliaria.visit_calendar_service.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import lombok.Data;

@Data
public class RescheduleRequest {

  @NotNull(message = "The new date and time are required.")
  @Future(message = "The new date and time must be in the future.")
  private Instant newStartTime;

  private Instant newEndTime;

  private String notes;
}
