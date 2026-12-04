package com.inmobiliaria.contract_service.controller;

import com.inmobiliaria.contract_service.dto.ContractVersionResponse;
import com.inmobiliaria.contract_service.dto.CreateContractVersionRequest;
import com.inmobiliaria.contract_service.service.ContractVersionService;
import jakarta.validation.Valid;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/contracts")
@RequiredArgsConstructor
public class ContractVersionController {

  private final ContractVersionService contractVersionService;

  @PostMapping("/{operationId}/versions")
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<ContractVersionResponse> createVersion(
      @PathVariable String operationId,
      @Valid @RequestBody CreateContractVersionRequest request,
      @RequestHeader("X-Auth-User-Id") String userId,
      @RequestHeader("X-Auth-Roles") String userRoles,
      @RequestHeader(value = "X-Auth-User-Email", required = false) String userEmail) {

    log.info("POST /api/contracts/{}/versions - usuario: {}", operationId, userId);

    request.setAuthorId(userId);
    request.setAuthorName(userEmail != null && !userEmail.isBlank() ? userEmail : userId);
    request.setAuthorRole(userRoles);

    ContractVersionResponse response =
        contractVersionService.createVersion(operationId, request, "ADMIN");
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @GetMapping("/{operationId}/versions")
  @PreAuthorize("hasAnyRole('ADMIN', 'AGENT')")
  public ResponseEntity<List<ContractVersionResponse>> getVersionsByOperation(
      @PathVariable String operationId) {

    log.info("GET /api/contracts/{}/versions", operationId);
    return ResponseEntity.ok(contractVersionService.getVersionsByOperation(operationId));
  }

  @GetMapping("/versions/{versionId}")
  @PreAuthorize("hasAnyRole('ADMIN', 'AGENT')")
  public ResponseEntity<?> getVersionById(@PathVariable String versionId) {
    log.info("GET /api/contracts/versions/{}", versionId);

    try {
      return ResponseEntity.ok(contractVersionService.getVersionById(versionId));
    } catch (RuntimeException e) {
      return ResponseEntity.status(HttpStatus.NOT_FOUND)
          .body(Map.of("error", "No encontrado", "message", "Versión de contrato no encontrada"));
    }
  }

  @GetMapping("/health")
  public ResponseEntity<Map<String, String>> health() {
    Map<String, String> status = new HashMap<>();
    status.put("service", "contract-service");
    status.put("status", "UP");
    return ResponseEntity.ok(status);
  }
}
