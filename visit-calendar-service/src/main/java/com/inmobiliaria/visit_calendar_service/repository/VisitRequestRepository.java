package com.inmobiliaria.visit_calendar_service.repository;

import com.inmobiliaria.visit_calendar_service.model.VisitRequest;
import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface VisitRequestRepository extends MongoRepository<VisitRequest, String> {

  List<VisitRequest> findByAgentIdAndStatus(String agentId, VisitRequest.RequestStatus status);

  List<VisitRequest> findByAgentId(String agentId);

  List<VisitRequest> findByClientId(String clientId);

  List<VisitRequest> findByPropertyId(String propertyId);

  List<VisitRequest> findByPropertyIdAndStatus(
      String propertyId, VisitRequest.RequestStatus status);
}
