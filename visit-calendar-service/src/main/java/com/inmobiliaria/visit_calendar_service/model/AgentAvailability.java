package com.inmobiliaria.visit_calendar_service.model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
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
@Document(collection = "agent_availabilities")
@CompoundIndexes({
  @CompoundIndex(name = "agent_recurring_idx", def = "{'agentId': 1, 'type': 1, 'dayOfWeek': 1}"),
  @CompoundIndex(name = "agent_exception_idx", def = "{'agentId': 1, 'type': 1, 'specificDate': 1}")
})
public class AgentAvailability {

  @Id private String id;
  private String agentId;

  private SlotType type;

  private DayOfWeek dayOfWeek;

  private LocalDate specificDate;

  private LocalTime startTime;
  private LocalTime endTime;

  @com.fasterxml.jackson.annotation.JsonProperty("isAvailable")
  private boolean isAvailable;

  private String notes;

  public enum SlotType {
    RECURRING,
    EXCEPTION
  }
}
