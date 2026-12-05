package com.inmobiliaria.visit_calendar_service.controller;

import com.inmobiliaria.visit_calendar_service.dto.VisitCalendarDTOs.ClientVisitRequestDTO;
import com.inmobiliaria.visit_calendar_service.dto.VisitCalendarDTOs.VisitRequestResponse;
import com.inmobiliaria.visit_calendar_service.dto.response.ApiResponse;
import com.inmobiliaria.visit_calendar_service.dto.response.ResponseFactory;
import com.inmobiliaria.visit_calendar_service.service.VisitRequestService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/visit-requests")
public class VisitRequestController {

  private final VisitRequestService visitRequestService;
  private final ResponseFactory responseFactory;

  @PostMapping
  public ResponseEntity<ApiResponse<VisitRequestResponse>> createVisitRequest(
      @Valid @RequestBody ClientVisitRequestDTO dto) {

    log.debug(
        "POST /visit-requests: cliente={}, propiedad={}", dto.getClientId(), dto.getPropertyId());

    VisitRequestResponse response = visitRequestService.createVisitRequest(dto);

    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            responseFactory.created(
                "Solicitud de visita enviada correctamente. "
                    + "El agente responsable ha sido notificado.",
                response));
  }

  @GetMapping("/agent/{agentId}")
  public ResponseEntity<ApiResponse<List<VisitRequestResponse>>> getPendingForAgent(
      @PathVariable String agentId) {

    List<VisitRequestResponse> pending = visitRequestService.getPendingRequestsForAgent(agentId);

    return ResponseEntity.ok(responseFactory.success("Solicitudes pendientes obtenidas", pending));
  }

  @GetMapping("/client/{clientId}")
  public ResponseEntity<ApiResponse<List<VisitRequestResponse>>> getClientRequests(
      @PathVariable String clientId) {

    List<VisitRequestResponse> requests = visitRequestService.getClientRequests(clientId);

    return ResponseEntity.ok(
        responseFactory.success("Solicitudes del cliente obtenidas", requests));
  }

  @GetMapping("/count/property/{propertyId}")
  public ResponseEntity<ApiResponse<Integer>> getVisitCountForProperty(
      @PathVariable String propertyId) {

    int count = visitRequestService.getVisitCountForProperty(propertyId);
    return ResponseEntity.ok(responseFactory.success("Visit count retrieved", count));
  }

  @PatchMapping("/{id}/accept")
  public ResponseEntity<ApiResponse<VisitRequestResponse>> acceptRequest(
      @PathVariable String id,
      @RequestHeader("X-Auth-User-Id") String agentId,
      @RequestBody(required = false)
          com.inmobiliaria.visit_calendar_service.dto.VisitCalendarDTOs.AcceptVisitRequestDTO
              customTime) {

    VisitRequestResponse response = visitRequestService.acceptVisitRequest(id, agentId, customTime);

    return ResponseEntity.ok(
        responseFactory.success(
            "Solicitud aceptada. La visita fue añadida al calendario.", response));
  }

  @PatchMapping("/{id}/reject")
  public ResponseEntity<ApiResponse<VisitRequestResponse>> rejectRequest(
      @PathVariable String id, @RequestHeader("X-Auth-User-Id") String agentId) {

    VisitRequestResponse response = visitRequestService.rejectVisitRequest(id, agentId);

    return ResponseEntity.ok(responseFactory.success("Solicitud rechazada.", response));
  }
}
