package com.inmobiliaria.visit_calendar_service.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VisitReportResponse {

  private int month;

  private int year;

  private int totalProperties;

  private List<PropertyVisitReportDTO> rankings;
}
