package com.inmobiliaria.visit_calendar_service.controller;

import com.inmobiliaria.visit_calendar_service.dto.VisitReportResponse;
import com.inmobiliaria.visit_calendar_service.dto.response.ApiResponse;
import com.inmobiliaria.visit_calendar_service.dto.response.ResponseFactory;
import com.inmobiliaria.visit_calendar_service.service.VisitReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/reports")
public class ReportController {

  private final VisitReportService visitReportService;
  private final ResponseFactory responseFactory;

  @GetMapping("/visits-by-property")
  @PreAuthorize("hasAnyRole('ADMIN', 'AGENT')")
  public ResponseEntity<ApiResponse<VisitReportResponse>> getVisitsByProperty(
      @RequestParam int month, @RequestParam int year) {

    log.debug("GET /reports/visits-by-property: month={}, year={}", month, year);

    if (month < 1 || month > 12) {
      return ResponseEntity.badRequest()
          .body(
              responseFactory.validationError(
                  "Parámetros inválidos: el mes debe estar entre 1 y 12",
                  "month",
                  "VALIDATION_ERROR",
                  "El mes debe estar entre 1 y 12"));
    }

    if (year < 2000 || year > 2100) {
      return ResponseEntity.badRequest()
          .body(
              responseFactory.validationError(
                  "Parámetros inválidos: el año debe estar entre 2000 y 2100",
                  "year",
                  "VALIDATION_ERROR",
                  "El año debe estar entre 2000 y 2100"));
    }

    VisitReportResponse report = visitReportService.generateMonthlyReport(month, year);

    String message =
        report.getRankings().isEmpty()
            ? "No se encontraron visitas registradas para el período seleccionado"
            : "Reporte de visitas por propiedad obtenido correctamente";

    return ResponseEntity.ok(responseFactory.success(message, report));
  }
}
