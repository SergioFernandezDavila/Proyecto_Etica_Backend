package com.inmobiliaria.visit_calendar_service.dto.response;

import java.math.BigDecimal;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VisitHistoryResponse {

  private List<VisitResponse> visits;

  private Long totalVisits;

  private Long interestedCount;

  private BigDecimal interestedPercentage;

  private Integer pageNumber;

  private Integer pageSize;

  private Integer totalPages;

  private String message;
}
