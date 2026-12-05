package com.inmobiliaria.visit_calendar_service.service;

import com.inmobiliaria.visit_calendar_service.dto.RescheduleRequest;
import com.inmobiliaria.visit_calendar_service.dto.RescheduleResponse;
import com.inmobiliaria.visit_calendar_service.model.CalendarEvent;
import com.inmobiliaria.visit_calendar_service.model.ReschedulingHistory;
import com.inmobiliaria.visit_calendar_service.model.Visit;
import com.inmobiliaria.visit_calendar_service.model.Visit.EventStatus;
import com.inmobiliaria.visit_calendar_service.repository.CalendarEventRepository;
import com.inmobiliaria.visit_calendar_service.repository.VisitRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@Service
public class RescheduleService {

  private static final long AVAILABILITY_BUFFER_MINUTES = 60L;

  private final VisitRepository visitRepository;
  private final CalendarEventRepository calendarEventRepository;
  private final AgentAvailabilityService agentAvailabilityService;

  public RescheduleService(
      VisitRepository visitRepository,
      CalendarEventRepository calendarEventRepository,
      AgentAvailabilityService agentAvailabilityService) {
    this.visitRepository = visitRepository;
    this.calendarEventRepository = calendarEventRepository;
    this.agentAvailabilityService = agentAvailabilityService;
  }

  public RescheduleResponse reschedule(
      String originalVisitId, String agentId, RescheduleRequest request) {

    Visit original =
        visitRepository
            .findById(originalVisitId)
            .orElseThrow(
                () ->
                    new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Visit not found: " + originalVisitId));

    if (original.getStatus() != EventStatus.CANCELLED) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT,
          "Only cancelled visits can be rescheduled. "
              + "Current status: "
              + original.getStatus().name());
    }

    Instant newEndTime =
        request.getNewEndTime() != null
            ? request.getNewEndTime()
            : request
                .getNewStartTime()
                .plus(
                    ChronoUnit.MINUTES.between(original.getStartTime(), original.getEndTime()),
                    ChronoUnit.MINUTES);
    request.setNewEndTime(newEndTime);

    agentAvailabilityService.checkAgentAvailability(
        original.getAgentId(), request.getNewStartTime(), newEndTime);

    validateAgentAvailability(original.getAgentId(), request.getNewStartTime(), null);

    validatePropertyAvailability(original.getPropertyId(), request.getNewStartTime(), null);

    Visit newVisit = buildNewVisit(original, request, agentId);
    newVisit = visitRepository.save(newVisit);
    log.info(
        "[RescheduleService] New visit created: id='{}', origin='{}'",
        newVisit.getId(),
        originalVisitId);

    CalendarEvent calendarEvent = convertVisitToCalendarEvent(newVisit);
    calendarEventRepository.save(calendarEvent);
    log.info(
        "[RescheduleService] Calendar event saved: id='{}', originVisitId='{}'",
        calendarEvent.getId(),
        originalVisitId);

    ReschedulingHistory record =
        ReschedulingHistory.builder()
            .newVisitId(newVisit.getId())
            .previousStartTime(original.getStartTime())
            .previousEndTime(original.getEndTime())
            .newStartTime(request.getNewStartTime())
            .newEndTime(request.getNewEndTime())
            .rescheduledByAgentId(agentId)
            .rescheduledAt(Instant.now())
            .build();

    if (original.getReschedulingHistory() == null) {
      original.setReschedulingHistory(new java.util.ArrayList<>());
    }
    original.getReschedulingHistory().add(record);
    visitRepository.save(original);
    log.info(
        "[RescheduleService] Rescheduling record appended to original visit '{}'", originalVisitId);

    return RescheduleResponse.from(
        newVisit, "Visit rescheduled successfully. New visit ID: " + newVisit.getId());
  }

  public List<Visit> getRescheduledVisits(String originVisitId) {
    return visitRepository.findByOriginVisitId(originVisitId);
  }

  private void validateAgentAvailability(String agentId, Instant dateTime, String excludeId) {
    Instant windowStart = dateTime.minus(AVAILABILITY_BUFFER_MINUTES, ChronoUnit.MINUTES);
    Instant windowEnd = dateTime.plus(AVAILABILITY_BUFFER_MINUTES, ChronoUnit.MINUTES);

    boolean conflict =
        visitRepository.existsByAgentIdAndStartTimeBetweenAndStatus(
            agentId, windowStart, windowEnd, EventStatus.SCHEDULED);

    if (conflict) {
      throw new ResponseStatusException(
          HttpStatus.UNPROCESSABLE_ENTITY,
          "The agent already has a scheduled visit within 1 hour of the proposed time. "
              + "Please choose a different time slot.");
    }
  }

  private void validatePropertyAvailability(String propertyId, Instant dateTime, String excludeId) {
    Instant windowStart = dateTime.minus(AVAILABILITY_BUFFER_MINUTES, ChronoUnit.MINUTES);
    Instant windowEnd = dateTime.plus(AVAILABILITY_BUFFER_MINUTES, ChronoUnit.MINUTES);

    boolean conflict =
        visitRepository.existsByPropertyIdAndStartTimeBetweenAndStatus(
            propertyId, windowStart, windowEnd, EventStatus.SCHEDULED);

    if (conflict) {
      throw new ResponseStatusException(
          HttpStatus.UNPROCESSABLE_ENTITY,
          "The property already has a scheduled visit within 1 hour of the proposed time. "
              + "Please choose a different time slot.");
    }
  }

  private Visit buildNewVisit(Visit original, RescheduleRequest request, String agentId) {
    Visit newVisit = new Visit();
    newVisit.setPropertyId(original.getPropertyId());
    newVisit.setPropertyName(original.getPropertyName());
    newVisit.setPropertyAddress(original.getPropertyAddress());
    newVisit.setAgentId(original.getAgentId());
    newVisit.setAgentName(original.getAgentName());
    newVisit.setClientId(original.getClientId());
    newVisit.setClientName(original.getClientName());
    newVisit.setStartTime(request.getNewStartTime());
    newVisit.setEndTime(request.getNewEndTime());
    newVisit.setVehicleId(original.getVehicleId());
    newVisit.setTravelTimeGo(original.getTravelTimeGo());
    newVisit.setTravelTimeBack(original.getTravelTimeBack());
    newVisit.setType(original.getType());
    newVisit.setStatus(EventStatus.SCHEDULED);
    newVisit.setNotes(request.getNotes() != null ? request.getNotes() : original.getNotes());
    newVisit.setOriginVisitId(original.getId());
    newVisit.setCreatedAt(Instant.now());
    newVisit.setReschedulingHistory(new java.util.ArrayList<>());
    newVisit.setOwnEvent(original.getOwnEvent());
    return newVisit;
  }

  private CalendarEvent convertVisitToCalendarEvent(Visit visit) {
    return CalendarEvent.builder()
        .id(visit.getId())
        .propertyId(visit.getPropertyId())
        .propertyName(visit.getPropertyName())
        .propertyAddress(visit.getPropertyAddress())
        .agentId(visit.getAgentId())
        .agentName(visit.getAgentName())
        .clientId(visit.getClientId())
        .clientName(visit.getClientName())
        .vehicleId(visit.getVehicleId())
        .travelTimeGo(visit.getTravelTimeGo())
        .travelTimeBack(visit.getTravelTimeBack())
        .startTime(visit.getStartTime())
        .endTime(visit.getEndTime())
        .type(CalendarEvent.EventType.valueOf(visit.getType().name()))
        .status(CalendarEvent.EventStatus.valueOf(visit.getStatus().name()))
        .notes(visit.getNotes())
        .createdAt(visit.getCreatedAt())
        .build();
  }
}
