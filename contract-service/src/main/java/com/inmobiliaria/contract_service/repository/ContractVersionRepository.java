package com.inmobiliaria.contract_service.repository;

import com.inmobiliaria.contract_service.model.ContractVersion;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ContractVersionRepository extends MongoRepository<ContractVersion, String> {

  List<ContractVersion> findByOperationIdOrderByVersionNumberAsc(String operationId);

  Optional<ContractVersion> findTopByOperationIdOrderByVersionNumberDesc(String operationId);

  boolean existsByOperationId(String operationId);

  long countByOperationId(String operationId);
}
