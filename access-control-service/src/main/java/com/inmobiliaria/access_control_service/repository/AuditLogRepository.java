package com.inmobiliaria.access_control_service.repository;

import com.inmobiliaria.access_control_service.domain.AuditLog;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AuditLogRepository extends MongoRepository<AuditLog, String> {
  Optional<AuditLog> findTopByOrderBySequenceNumberDesc();

  Optional<AuditLog> findTopByOrderByTimestampDesc();

  List<AuditLog> findAllByOrderBySequenceNumberAscTimestampAsc();

  long countByStatusAndTimestampAfter(String status, Instant after);
}
