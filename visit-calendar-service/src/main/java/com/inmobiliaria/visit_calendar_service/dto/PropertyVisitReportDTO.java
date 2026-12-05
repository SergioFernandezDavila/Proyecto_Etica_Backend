package com.inmobiliaria.visit_calendar_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PropertyVisitReportDTO {

  private int rank;

  private String propertyId;

  private String propertyAddress;

  private String propertyName;

  private long visitCount;

  private String agentId;

  private String agentName;
}
