package com.inmobiliaria.visit_calendar_service.repository;

import com.inmobiliaria.visit_calendar_service.model.ReassignmentRequest;
import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ReassignmentRequestRepository
    extends MongoRepository<ReassignmentRequest, String> {

  List<ReassignmentRequest> findByDestinationAgentIdAndStatus(
      String destinationAgentId, ReassignmentRequest.RequestStatus status);

  List<ReassignmentRequest> findByRequestingAgentId(String requestingAgentId);

  List<ReassignmentRequest> findByVisitIdAndStatus(
      String visitId, ReassignmentRequest.RequestStatus status);

  long countByDestinationAgentIdAndStatus(
      String destinationAgentId, ReassignmentRequest.RequestStatus status);
}
