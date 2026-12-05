package com.inmobiliaria.visit_calendar_service.model;

import java.time.LocalDateTime;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "reassignment_requests")
public class ReassignmentRequest {

  @Id private String id;

  private String visitId;

  private String requestingAgentId;

  private String destinationAgentId;

  private String reason;

  private RequestStatus status;

  private LocalDateTime requestedAt;

  private LocalDateTime repliedAt;

  private String commentReply;

  public enum RequestStatus {
    PENDING,
    ACCEPTED,
    REJECTED
  }

  public ReassignmentRequest() {}

  public ReassignmentRequest(
      String visitId, String requestingAgentId, String destinationAgentId, String reason) {
    this.visitId = visitId;
    this.requestingAgentId = requestingAgentId;
    this.destinationAgentId = destinationAgentId;
    this.reason = reason;
    this.status = RequestStatus.PENDING;
    this.requestedAt = LocalDateTime.now();
  }

  public String getId() {
    return id;
  }

  public void setId(String id) {
    this.id = id;
  }

  public String getVisitId() {
    return visitId;
  }

  public void setVisitId(String visitId) {
    this.visitId = visitId;
  }

  public String getRequestingAgentId() {
    return requestingAgentId;
  }

  public void setRequestingAgentId(String requestingAgentId) {
    this.requestingAgentId = requestingAgentId;
  }

  public String getDestinationAgentId() {
    return destinationAgentId;
  }

  public void setDestinationAgentId(String destinationAgentId) {
    this.destinationAgentId = destinationAgentId;
  }

  public String getReason() {
    return reason;
  }

  public void setReason(String reason) {
    this.reason = reason;
  }

  public RequestStatus getStatus() {
    return status;
  }

  public void setStatus(RequestStatus status) {
    this.status = status;
  }

  public LocalDateTime getRequestedAt() {
    return requestedAt;
  }

  public void setRequestedAt(LocalDateTime requestedAt) {
    this.requestedAt = requestedAt;
  }

  public LocalDateTime getRepliedAt() {
    return repliedAt;
  }

  public void setRepliedAt(LocalDateTime repliedAt) {
    this.repliedAt = repliedAt;
  }

  public String getCommentReply() {
    return commentReply;
  }

  public void setCommentReply(String commentReply) {
    this.commentReply = commentReply;
  }
}
