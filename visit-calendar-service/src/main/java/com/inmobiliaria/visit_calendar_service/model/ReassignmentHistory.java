package com.inmobiliaria.visit_calendar_service.model;

import java.time.LocalDateTime;

public class ReassignmentHistory {

  private String requestId;

  private String previousAgentId;

  private String newAgentId;

  private String reason;

  private LocalDateTime reassignedAt;

  public ReassignmentHistory() {}

  public ReassignmentHistory(
      String requestId, String previousAgentId, String newAgentId, String reason) {
    this.requestId = requestId;
    this.previousAgentId = previousAgentId;
    this.newAgentId = newAgentId;
    this.reason = reason;
    this.reassignedAt = LocalDateTime.now();
  }

  public String getRequestId() {
    return requestId;
  }

  public void setRequestId(String requestId) {
    this.requestId = requestId;
  }

  public String getPreviousAgentId() {
    return previousAgentId;
  }

  public void setPreviousAgentId(String previousAgentId) {
    this.previousAgentId = previousAgentId;
  }

  public String getNewAgentId() {
    return newAgentId;
  }

  public void setNewAgentId(String newAgentId) {
    this.newAgentId = newAgentId;
  }

  public String getReason() {
    return reason;
  }

  public void setReason(String reason) {
    this.reason = reason;
  }

  public LocalDateTime getReassignedAt() {
    return reassignedAt;
  }

  public void setReassignedAt(LocalDateTime reassignedAt) {
    this.reassignedAt = reassignedAt;
  }
}
