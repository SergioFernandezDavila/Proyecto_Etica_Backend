package com.inmobiliaria.visit_calendar_service.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.Set;

public record PropertyResponse(
    String id,
    String title,
    String address,
    String zone,
    Double price,
    String type,
    String operationType,
    Double m2,
    Integer rooms,
    String status,
    String assignedAgentId,
    String agentName,
    String ownerId,
    List<String> imageUrls,
    List<AssignmentHistoryRecord> assignmentHistory,
    List<PriceHistoryRecord> priceHistory,
    List<StatusHistoryRecord> statusHistory,
    Set<String> accessPolicy,
    Double latitude,
    Double longitude,
    String motivoRetiro,
    String detalleRetiro) {}

record AssignmentHistoryRecord(String agentId, Instant assignedAt, String assignedBy) {}

record PriceHistoryRecord(Double oldPrice, Double newPrice, Instant changedAt, String changedBy) {}

record StatusHistoryRecord(
    String oldStatus, String newStatus, Instant changedAt, String changedBy) {}
