package com.inmobiliaria.visit_calendar_service.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "visits")
public class Visit {

  @Id private String id;

  private String propertyId;

  private String propertyName;

  private String propertyAddress;

  private String clientId;

  private String clientName;

  private String agentId;

  private String agentName;

  private String vehicleId;

  private Instant startTime;

  private Instant endTime;

  private Integer travelTimeGo;

  private Integer travelTimeBack;

  private EventType type;

  private EventStatus status;

  private String notes;

  private Boolean ownEvent;

  private Instant createdAt;

  private List<ReassignmentHistory> reassignmentHistory;

  private String originVisitId;

  private List<ReschedulingHistory> reschedulingHistory;

  private Boolean upcomingNotificationSent = false;

  public enum EventType {
    VISIT,
    CLIENT_REQUEST
  }

  public enum EventStatus {
    SCHEDULED,
    CONFIRMED,
    CANCELLED,
    COMPLETED,
    REALIZADA
  }

  public enum ResultadoVisita {
    INTERESADO,
    NO_INTERESADO,
    PENDIENTE
  }

  private ResultadoVisita resultado;
  private String observaciones;
  private Instant fechaRegistroResultado;

  public Visit() {
    this.createdAt = Instant.now();
    this.reassignmentHistory = new ArrayList<>();
    this.travelTimeGo = 0;
    this.travelTimeBack = 0;
    this.ownEvent = false;
    this.reschedulingHistory = new ArrayList<>();
    this.upcomingNotificationSent = false;
  }

  public String getId() {
    return id;
  }

  public void setId(String id) {
    this.id = id;
  }

  public String getPropertyId() {
    return propertyId;
  }

  public void setPropertyId(String propertyId) {
    this.propertyId = propertyId;
  }

  public String getPropertyName() {
    return propertyName;
  }

  public void setPropertyName(String propertyName) {
    this.propertyName = propertyName;
  }

  public String getPropertyAddress() {
    return propertyAddress;
  }

  public void setPropertyAddress(String propertyAddress) {
    this.propertyAddress = propertyAddress;
  }

  public String getClientId() {
    return clientId;
  }

  public void setClientId(String clientId) {
    this.clientId = clientId;
  }

  public String getClientName() {
    return clientName;
  }

  public void setClientName(String clientName) {
    this.clientName = clientName;
  }

  public String getAgentId() {
    return agentId;
  }

  public void setAgentId(String agentId) {
    this.agentId = agentId;
  }

  public String getAgentName() {
    return agentName;
  }

  public void setAgentName(String agentName) {
    this.agentName = agentName;
  }

  public String getVehicleId() {
    return vehicleId;
  }

  public void setVehicleId(String vehicleId) {
    this.vehicleId = vehicleId;
  }

  public Instant getStartTime() {
    return startTime;
  }

  public void setStartTime(Instant startTime) {
    this.startTime = startTime;
  }

  public Instant getEndTime() {
    return endTime;
  }

  public void setEndTime(Instant endTime) {
    this.endTime = endTime;
  }

  public Integer getTravelTimeGo() {
    return travelTimeGo;
  }

  public void setTravelTimeGo(Integer travelTimeGo) {
    this.travelTimeGo = travelTimeGo;
  }

  public Integer getTravelTimeBack() {
    return travelTimeBack;
  }

  public void setTravelTimeBack(Integer travelTimeBack) {
    this.travelTimeBack = travelTimeBack;
  }

  public EventType getType() {
    return type;
  }

  public void setType(EventType type) {
    this.type = type;
  }

  public EventStatus getStatus() {
    return status;
  }

  public void setStatus(EventStatus status) {
    this.status = status;
  }

  public Boolean getOwnEvent() {
    return ownEvent;
  }

  public void setOwnEvent(Boolean ownEvent) {
    this.ownEvent = ownEvent;
  }

  public String getNotes() {
    return notes;
  }

  public void setNotes(String notes) {
    this.notes = notes;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public void setCreatedAt(Instant createdAt) {
    this.createdAt = createdAt;
  }

  public List<ReassignmentHistory> getReassignmentHistory() {
    return reassignmentHistory;
  }

  public void setReassignmentHistory(List<ReassignmentHistory> reassignmentHistory) {
    this.reassignmentHistory = reassignmentHistory;
  }

  public String getOriginVisitId() {
    return originVisitId;
  }

  public void setOriginVisitId(String originVisitId) {
    this.originVisitId = originVisitId;
  }

  public List<ReschedulingHistory> getReschedulingHistory() {
    return reschedulingHistory;
  }

  public void setReschedulingHistory(List<ReschedulingHistory> reschedulingHistory) {
    this.reschedulingHistory = reschedulingHistory;
  }

  public ResultadoVisita getResultado() {
    return resultado;
  }

  public void setResultado(ResultadoVisita resultado) {
    this.resultado = resultado;
  }

  public String getObservaciones() {
    return observaciones;
  }

  public void setObservaciones(String observaciones) {
    this.observaciones = observaciones;
  }

  public Instant getFechaRegistroResultado() {
    return fechaRegistroResultado;
  }

  public void setFechaRegistroResultado(Instant fechaRegistroResultado) {
    this.fechaRegistroResultado = fechaRegistroResultado;
  }

  public Boolean isUpcomingNotificationSent() {
    return upcomingNotificationSent != null && upcomingNotificationSent;
  }

  public void setUpcomingNotificationSent(Boolean upcomingNotificationSent) {
    this.upcomingNotificationSent = upcomingNotificationSent;
  }
}
