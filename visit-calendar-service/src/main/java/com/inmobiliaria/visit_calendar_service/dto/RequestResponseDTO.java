package com.inmobiliaria.visit_calendar_service.dto;

import com.inmobiliaria.visit_calendar_service.model.ReassignmentRequest;
import jakarta.validation.constraints.NotNull;

public class RequestResponseDTO {

  @NotNull(message = "La decisión (ACEPTADA/RECHAZADA) es obligatoria.")
  private ReassignmentRequest.RequestStatus decision;

  private String comment;

  public RequestResponseDTO() {}

  public ReassignmentRequest.RequestStatus getDecision() {
    return decision;
  }

  public void setDecision(ReassignmentRequest.RequestStatus decision) {
    this.decision = decision;
  }

  public String getComment() {
    return comment;
  }

  public void setComment(String comment) {
    this.comment = comment;
  }
}
