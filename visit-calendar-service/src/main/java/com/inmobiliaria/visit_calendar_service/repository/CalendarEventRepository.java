package com.inmobiliaria.visit_calendar_service.repository;

import com.inmobiliaria.visit_calendar_service.model.CalendarEvent;
import java.time.Instant;
import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface CalendarEventRepository extends MongoRepository<CalendarEvent, String> {

  @Query("{ 'startTime': { $gte: ?0 }, 'endTime': { $lte: ?1 } }")
  List<CalendarEvent> findByDateRange(Instant from, Instant to);

  @Query("{ 'agentId': ?0, 'startTime': { $gte: ?1 }, 'endTime': { $lte: ?2 } }")
  List<CalendarEvent> findByAgentIdAndDateRange(String agentId, Instant from, Instant to);

  @Query("{ 'propertyId': ?0 }")
  List<CalendarEvent> findByPropertyId(String propertyId);

  @Query("{ 'propertyId': ?0, 'startTime': { $gte: ?1 }, 'endTime': { $lte: ?2 } }")
  List<CalendarEvent> findByPropertyIdAndDateRange(String propertyId, Instant from, Instant to);

  @Query(
      "{ "
          + "  'propertyId': ?0, "
          + "  'status': { $nin: ['CANCELLED'] }, "
          + "  '_id': { $ne: ?3 }, "
          + "  '$or': [ "
          + "    { 'startTime': { $lt: ?2 }, 'endTime': { $gt: ?1 } } "
          + "  ] "
          + "}")
  List<CalendarEvent> findConflictingEvents(
      String propertyId, Instant newStart, Instant newEnd, String excludeId);

  @Query(
      "{ "
          + "  'propertyId': ?0, "
          + "  'status': { $nin: ['CANCELLED'] }, "
          + "  '$or': [ "
          + "    { 'startTime': { $lt: ?2 }, 'endTime': { $gt: ?1 } } "
          + "  ] "
          + "}")
  List<CalendarEvent> findConflictingEventsForNew(
      String propertyId, Instant newStart, Instant newEnd);

  @Query(
      "{ "
          + "  'agentId': ?0, "
          + "  'status': { $nin: ['CANCELLED'] }, "
          + "  '$or': [ "
          + "    { 'startTime': { $lt: ?2 }, 'endTime': { $gt: ?1 } } "
          + "  ] "
          + "}")
  List<CalendarEvent> findConflictingEventsForAgent(
      String agentId, Instant newStart, Instant newEnd);

  List<CalendarEvent> findByAgentId(String agentId);

  @Query("{ 'startTime': { $gte: ?0, $lt: ?1 }, 'agentId': ?2 }")
  List<CalendarEvent> findByDayAndAgent(Instant dayStart, Instant dayEnd, String agentId);

  @Query(
      "{ "
          + "  'vehicleId': ?0, "
          + "  'status': { $in: ['CONFIRMED', 'SCHEDULED'] }, "
          + "  '$or': [ "
          + "    { 'startTime': { $lt: ?2 }, 'endTime': { $gt: ?1 } } "
          + "  ] "
          + "}")
  List<CalendarEvent> findConflictingVehicles(
      String vehicleId, Instant occupancyStart, Instant occupancyEnd);

  @Query("{ 'propertyId': ?0, 'status': 'COMPLETED' }")
  List<CalendarEvent> findCompletedVisitsByProperty(String propertyId);

  @Query("{ 'propertyId': ?0, 'status': 'COMPLETED', 'startTime': { $gte: ?1, $lte: ?2 } }")
  List<CalendarEvent> findCompletedVisitsByPropertyAndDateRange(
      String propertyId, Instant dateSince, Instant dateUntil);

  long countByPropertyIdAndStatus(String propertyId, CalendarEvent.EventStatus status);

  @Query("{ 'propertyId': ?0, 'status': 'COMPLETED', 'resultado': 'INTERESADO' }")
  long countCompletedInterestedByProperty(String propertyId);

  @Query(
      "{ 'propertyId': ?0, 'status': 'COMPLETED', 'resultado': 'INTERESADO', 'startTime': { $gte: ?1, $lte: ?2 } }")
  long countCompletedInterestedByPropertyAndDateRange(
      String propertyId, Instant dateSince, Instant dateUntil);
}
