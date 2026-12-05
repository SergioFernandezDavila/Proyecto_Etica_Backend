package com.inmobiliaria.visit_calendar_service.controller;

import com.inmobiliaria.visit_calendar_service.dto.RegistrarResultadoRequest;
import com.inmobiliaria.visit_calendar_service.dto.RescheduleRequest;
import com.inmobiliaria.visit_calendar_service.dto.RescheduleResponse;
import com.inmobiliaria.visit_calendar_service.dto.VisitCalendarDTOs.CalendarResponse;
import com.inmobiliaria.visit_calendar_service.dto.VisitCalendarDTOs.ConflictResponse;
import com.inmobiliaria.visit_calendar_service.dto.VisitCalendarDTOs.CreateVisitRequest;
import com.inmobiliaria.visit_calendar_service.dto.response.ApiResponse;
import com.inmobiliaria.visit_calendar_service.dto.response.ResponseFactory;
import com.inmobiliaria.visit_calendar_service.dto.response.VisitHistoryResponse;
import com.inmobiliaria.visit_calendar_service.dto.response.VisitResponse;
import com.inmobiliaria.visit_calendar_service.model.Visit;
import com.inmobiliaria.visit_calendar_service.service.CalendarService;
import com.inmobiliaria.visit_calendar_service.service.RescheduleService;
import com.inmobiliaria.visit_calendar_service.service.VehicleService;
import com.inmobiliaria.visit_calendar_service.service.VisitRequestService;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/")
public class CalendarController {

  private final CalendarService calendarService;
  private final ResponseFactory responseFactory;
  private final RescheduleService rescheduleService;
  private final VehicleService vehicleService;
  private final VisitRequestService visitRequestService;

  @PatchMapping(value = {"/visits/{id}/resultado", "/visits/{id}/result"})
  public ResponseEntity<ApiResponse<VisitResponse>> registrarResultado(
      @PathVariable String id,
      @Valid @RequestBody RegistrarResultadoRequest request,
      @RequestHeader("X-Auth-User-Id") String agentId) {
    Visit updated = visitRequestService.registrarResultado(id, request, agentId);
    return ResponseEntity.ok(responseFactory.success("Resultado registrado", toResponse(updated)));
  }

  private VisitResponse toResponse(Visit visit) {
    return new VisitResponse(
        visit.getId(),
        visit.getPropertyId(),
        visit.getPropertyName(),
        visit.getClientId(),
        visit.getClientName(),
        visit.getAgentId(),
        visit.getAgentName(),
        visit.getStartTime(),
        visit.getEndTime(),
        visit.getStatus(),
        visit.getResultado(),
        visit.getObservaciones(),
        visit.getFechaRegistroResultado());
  }

  @GetMapping("/calendar")
  public ResponseEntity<ApiResponse<CalendarResponse>> getCalendar(
      @RequestHeader(value = "X-Auth-User-Id", required = false) String requestingAgentId,
      @RequestParam Instant from,
      @RequestParam Instant to,
      @RequestParam(required = false) String agentId,
      @RequestParam(required = false) String propertyId) {

    log.debug("GET /calendar: agente={}, desde={}, hasta={}", requestingAgentId, from, to);

    CalendarResponse response =
        calendarService.getCalendar(requestingAgentId, from, to, agentId, propertyId);

    return ResponseEntity.ok(
        responseFactory.success("Calendario obtenido correctamente", response));
  }

  @PostMapping("/visits")
  public ResponseEntity<ApiResponse<Visit>> createVisit(
      @Valid @RequestBody CreateVisitRequest request) {

    log.debug(
        "POST /visits: propiedad={}, agente={}, inicio={}",
        request.getPropertyId(),
        request.getAgentId(),
        request.getStartTime());

    Visit created = calendarService.createVisit(request);

    return ResponseEntity.status(HttpStatus.CREATED)
        .body(responseFactory.created("Visita programada exitosamente", created));
  }

  @GetMapping("/visits/conflict-check")
  public ResponseEntity<ApiResponse<ConflictResponse>> checkConflict(
      @RequestParam String propertyId,
      @RequestParam(required = false) String agentId,
      @RequestParam Instant startTime,
      @RequestParam Instant endTime) {

    ConflictResponse result =
        calendarService.checkConflict(propertyId, agentId, startTime, endTime);

    return ResponseEntity.ok(
        responseFactory.success(
            result.isHasConflict() ? "Conflicto detectado" : "Horario disponible", result));
  }

  @GetMapping("/visits/agenda")
  public ResponseEntity<ApiResponse<List<Visit>>> getDayAgenda(
      @RequestParam String agentId, @RequestParam Instant day) {

    List<Visit> agenda = calendarService.getAgentDayAgenda(agentId, day);

    return ResponseEntity.ok(responseFactory.success("Agenda obtenida correctamente", agenda));
  }

  @GetMapping("/visits/{id}")
  public ResponseEntity<ApiResponse<Visit>> getVisitById(
      @PathVariable String id,
      @RequestHeader(value = "X-Auth-User-Id", required = false) String agentId) {

    Visit event = calendarService.getById(id, agentId);
    return ResponseEntity.ok(responseFactory.success("Evento encontrado", event));
  }

  @GetMapping("/visits/property/{propertyId}")
  public ResponseEntity<ApiResponse<List<Visit>>> getVisitsByProperty(
      @PathVariable String propertyId) {
    List<Visit> visits = calendarService.getVisitsByProperty(propertyId);
    return ResponseEntity.ok(responseFactory.success("Historial de visitas obtenido", visits));
  }

  @GetMapping("/properties/{id}/visits/history")
  public ResponseEntity<ApiResponse<VisitHistoryResponse>> getVisitHistory(
      @PathVariable String id,
      @RequestParam(required = false) Instant date_since,
      @RequestParam(required = false) Instant date_until,
      @RequestParam(name = "page", defaultValue = "0") Integer pageNumber,
      @RequestParam(name = "page_size", defaultValue = "10") Integer pageSize) {

    log.debug(
        "GET /properties/{}/visits/history: desde={}, hasta={}, página={}, tamaño={}",
        id,
        date_since,
        date_until,
        pageNumber,
        pageSize);

    if (pageSize != 10 && pageSize != 20 && pageSize != 30) {
      return ResponseEntity.badRequest()
          .body(
              responseFactory.validationError(
                  "Parámetro inválido: page_size debe ser 10, 20 o 30",
                  "page_size",
                  "INVALID_PAGE_SIZE",
                  "El tamaño de página debe ser 10, 20 o 30 elementos"));
    }

    VisitHistoryResponse history =
        calendarService.getVisitHistory(id, date_since, date_until, pageNumber, pageSize);

    String successMessage =
        history.getVisits().isEmpty()
            ? history.getMessage()
            : String.format(
                "Historial de visitas obtenido correctamente (página %d de %d)",
                pageNumber + 1, history.getTotalPages());

    return ResponseEntity.ok(responseFactory.success(successMessage, history));
  }

  @PatchMapping("/visits/{id}/cancel")
  public ResponseEntity<ApiResponse<Visit>> cancelVisit(
      @PathVariable String id, @RequestHeader("X-Auth-User-Id") String agentId) {

    Visit cancelled = calendarService.cancelEvent(id, agentId);
    return ResponseEntity.ok(responseFactory.success("Visita cancelada", cancelled));
  }

  @GetMapping("/visits/{visitId}/vehicle-assignment")
  public ResponseEntity<ApiResponse<Visit>> getVehicleAssignment(@PathVariable String visitId) {
    Visit event = vehicleService.getVisitWithAssignment(visitId);
    return ResponseEntity.ok(responseFactory.success("Asignación de vehículo recuperada", event));
  }

  @PostMapping("/visits/{visitId}/vehicle")
  public ResponseEntity<ApiResponse<Visit>> assignVehicle(
      @PathVariable String visitId, @RequestBody VehicleAssignmentRequest request) {

    Visit updatedEvent =
        vehicleService.assignVehicleToVisit(
            visitId,
            request.getVehicleId(),
            request.getTravelTimeGo(),
            request.getTravelTimeBack());
    return ResponseEntity.ok(
        responseFactory.success("Vehículo asignado a la visita exitosamente", updatedEvent));
  }

  @PostMapping("/visits/{id}/reschedule")
  public ResponseEntity<?> rescheduleVisit(
      @PathVariable String id,
      @RequestHeader("X-Auth-User-Id") String agentId,
      @Valid @RequestBody RescheduleRequest request) {

    try {
      RescheduleResponse response = rescheduleService.reschedule(id, agentId, request);
      return ResponseEntity.status(HttpStatus.CREATED)
          .body(responseFactory.created("Visita reprogramada exitosamente", response));
    } catch (ResponseStatusException e) {
      return ResponseEntity.status(e.getStatusCode())
          .body(responseFactory.error(e.getReason() != null ? e.getReason() : e.getMessage()));
    }
  }

  @GetMapping("/visits/{id}/rescheduled")
  public ResponseEntity<List<Visit>> getRescheduledVisits(@PathVariable String id) {
    List<Visit> rescheduled = rescheduleService.getRescheduledVisits(id);
    return ResponseEntity.ok(rescheduled);
  }

  @lombok.Data
  public static class VehicleAssignmentRequest {
    private String vehicleId;
    private Integer travelTimeGo;
    private Integer travelTimeBack;
  }
}
