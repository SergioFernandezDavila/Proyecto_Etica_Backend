package com.inmobiliaria.visit_calendar_service.model;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "calendar_events")
@CompoundIndexes({
  @CompoundIndex(
      name = "property_time_idx",
      def = "{'propertyId': 1, 'startTime': 1, 'endTime': 1}"),
  @CompoundIndex(name = "agent_time_idx", def = "{'agentId': 1, 'startTime': 1}"),
  @CompoundIndex(name = "vehicle_time_idx", def = "{'vehicleId': 1, 'startTime': 1, 'endTime': 1}")
})
public class CalendarEvent {

  @Id private String id;

  private String propertyId;

  private String propertyName;

  private String propertyAddress;

  private String agentId;

  private String agentName;

  private String vehicleId;

  private Integer travelTimeGo;

  private Integer travelTimeBack;

  private Instant startTime;

  private Instant endTime;

  private EventType type;

  private EventStatus status;

  private String notes;

  private Instant createdAt;

  private String clientId;

  private String clientName;

  private String resultado;
  private String observaciones;
  private Instant fechaRegistroResultado;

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
}
