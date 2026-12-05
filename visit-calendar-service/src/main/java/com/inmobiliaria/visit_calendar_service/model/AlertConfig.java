package com.inmobiliaria.visit_calendar_service.model;

import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "alert_config")
public class AlertConfig {
  @Id private String id = "DEFAULT";

  private boolean enableIndividualReminders = false;
  private int anticipationMinutes = 60;

  private boolean enableDailySummary = true;
  private LocalDate lastDailyNotificationDate;

  private String channel = "IN_APP";
}
