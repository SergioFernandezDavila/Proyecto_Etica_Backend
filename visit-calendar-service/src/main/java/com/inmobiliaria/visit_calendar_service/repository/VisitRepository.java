package com.inmobiliaria.visit_calendar_service.repository;

import com.inmobiliaria.visit_calendar_service.model.Visit;
import com.inmobiliaria.visit_calendar_service.model.Visit.EventStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface VisitRepository extends MongoRepository<Visit, String> {

  List<Visit> findByAgentId(String agentId);

  List<Visit> findByAgentIdAndStartTimeBetween(String agentId, Instant start, Instant end);

  List<Visit> findByClientId(String clientId);

  List<Visit> findByPropertyId(String propertyId);

  boolean existsByAgentIdAndStartTimeBetweenAndStatus(
      String agentId, Instant windowStart, Instant windowEnd, EventStatus status);

  boolean existsByPropertyIdAndStartTimeBetweenAndStatus(
      String propertyId, Instant windowStart, Instant windowEnd, EventStatus status);

  List<Visit> findByOriginVisitId(String originVisitId);

  List<Visit> findByAgentIdAndStatus(String agentId, EventStatus status);

  @org.springframework.data.mongodb.repository.Query(
      "{ 'vehicleId': ?0, 'status': 'SCHEDULED', "
          + "$or: [ "
          + "  { 'startTime': { $lt: ?2 }, 'endTime': { $gt: ?1 } } "
          + "] }")
  List<Visit> findConflictingVehicles(String vehicleId, Instant start, Instant end);

  Optional<Visit> findByIdAndStatus(String id, EventStatus status);

  List<Visit> findByStartTimeBetweenAndStatus(Instant start, Instant end, EventStatus status);

  List<Visit> findByAgentIdAndStartTimeBetweenAndStatus(
      String agentId, Instant start, Instant end, EventStatus status);

  List<Visit> findByStartTimeBetween(Instant start, Instant end);
}
