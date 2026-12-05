package com.inmobiliaria.user_service.controller;

import com.inmobiliaria.user_service.dto.request.CreateEmployeeRequest;
import com.inmobiliaria.user_service.dto.request.CreateInterestedClientRequest;
import com.inmobiliaria.user_service.dto.request.CreateOwnerRequest;
import com.inmobiliaria.user_service.dto.request.CreatePersonRequest;
import com.inmobiliaria.user_service.dto.request.UpdatePersonRequest;
import com.inmobiliaria.user_service.dto.response.ApiResponse;
import com.inmobiliaria.user_service.dto.response.PersonResponse;
import com.inmobiliaria.user_service.dto.response.ResponseFactory;
import com.inmobiliaria.user_service.service.AdminProfileService;
import com.inmobiliaria.user_service.service.EmployeeProfileService;
import com.inmobiliaria.user_service.service.InterestedClientProfileService;
import com.inmobiliaria.user_service.service.OwnerProfileService;
import com.inmobiliaria.user_service.service.PersonService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/persons")
@RequiredArgsConstructor
public class PersonController {

  private final PersonService personService;
  private final AdminProfileService adminProfileService;
  private final EmployeeProfileService employeeProfileService;
  private final OwnerProfileService ownerProfileService;
  private final InterestedClientProfileService interestedClientProfileService;
  private final ResponseFactory responseFactory;

  @PostMapping
  @PreAuthorize("@perm.has('users', 'create')")
  public ResponseEntity<ApiResponse<PersonResponse>> create(
      @RequestBody @Valid CreatePersonRequest request) {
    PersonResponse data = adminProfileService.createAdminProfile(request);
    return ResponseEntity.status(201)
        .body(responseFactory.created("Person created successfully", data));
  }

  @PostMapping("/employees")
  @PreAuthorize("@perm.has('users', 'create')")
  public ResponseEntity<ApiResponse<PersonResponse>> createEmployee(
      @RequestBody @Valid CreateEmployeeRequest request) {
    PersonResponse data = employeeProfileService.createEmployeeProfile(request);
    return ResponseEntity.status(201)
        .body(responseFactory.created("Employee created successfully", data));
  }

  @PostMapping("/owners")
  @PreAuthorize("@perm.has('users', 'create')")
  public ResponseEntity<ApiResponse<PersonResponse>> createOwner(
      @RequestBody @Valid CreateOwnerRequest request) {
    PersonResponse data = ownerProfileService.createOwnerProfile(request);
    return ResponseEntity.status(201)
        .body(responseFactory.created("Owner created successfully", data));
  }

  @PostMapping("/clients-interested")
  @PreAuthorize("@perm.has('users', 'create')")
  public ResponseEntity<ApiResponse<PersonResponse>> createInterestedClient(
      @RequestBody @Valid CreateInterestedClientRequest request) {
    PersonResponse data = interestedClientProfileService.createInterestedClientProfile(request);
    return ResponseEntity.status(201)
        .body(responseFactory.created("Interested client created successfully", data));
  }

  @GetMapping
  @PreAuthorize("@perm.has('users', 'read')")
  public ResponseEntity<ApiResponse<List<PersonResponse>>> findAll(
      @RequestParam(required = false) String type,
      @RequestParam(required = false) Boolean activo,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "10") int pageSize) {
    Page<PersonResponse> data = personService.findAll(type, activo, PageRequest.of(page, pageSize));
    return ResponseEntity.ok(responseFactory.paginated("Persons retrieved successfully", data));
  }

  @GetMapping("/{id}")
  @PreAuthorize("@perm.has('users', 'read') or #id == authentication.name")
  public ResponseEntity<ApiResponse<PersonResponse>> findById(@PathVariable String id) {
    PersonResponse data = personService.findById(id);
    return ResponseEntity.ok(responseFactory.success("Person retrieved successfully", data));
  }

  @GetMapping("/by-auth/{authUserId}")
  @PreAuthorize("@perm.has('users', 'read') or #authUserId == authentication.name")
  public ResponseEntity<ApiResponse<PersonResponse>> findByAuthUserId(
      @PathVariable String authUserId) {
    PersonResponse data = personService.findByAuthUserId(authUserId);
    return ResponseEntity.ok(responseFactory.success("Person retrieved successfully", data));
  }

  @GetMapping("/by-taxId/{taxId}")
  @PreAuthorize("@perm.has('users', 'read')")
  public ResponseEntity<ApiResponse<PersonResponse>> findByTaxId(@PathVariable String taxId) {
    PersonResponse data = personService.findPersonByTaxId(taxId);
    return ResponseEntity.ok(responseFactory.success("Person retrieved successfully", data));
  }

  @RequestMapping(
      value = "/{id}",
      method = {RequestMethod.PUT, RequestMethod.PATCH})
  @PreAuthorize("@perm.has('users', 'update') or #id == authentication.name")
  public ResponseEntity<ApiResponse<PersonResponse>> update(
      @PathVariable String id, @RequestBody UpdatePersonRequest request) {
    PersonResponse data = personService.update(id, request);
    return ResponseEntity.ok(responseFactory.success("Person updated successfully", data));
  }

  @RequestMapping(
      value = "/by-auth/{authUserId}",
      method = {RequestMethod.PUT, RequestMethod.PATCH})
  @PreAuthorize("@perm.has('users', 'update') or #authUserId == authentication.name")
  public ResponseEntity<ApiResponse<PersonResponse>> updateByAuthUserId(
      @PathVariable String authUserId, @RequestBody UpdatePersonRequest request) {
    PersonResponse data = personService.updateByAuthUserId(authUserId, request);
    return ResponseEntity.ok(responseFactory.success("Person updated successfully", data));
  }

  @RequestMapping(
      value = {"/{id}/assign-role", "/{id}/roles"},
      method = {RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH})
  @PreAuthorize("@perm.has('users', 'update')")
  public ResponseEntity<ApiResponse<PersonResponse>> assignRoles(
      @PathVariable String id,
      @RequestBody List<String> roleIds,
      @RequestParam(defaultValue = "false") boolean isCustom,
      @RequestHeader(value = "X-Role-Sync-Source", required = false) String syncSource,
      @RequestHeader(value = "X-Service-Name", required = false) String serviceName) {
    boolean syncWithIdentity =
        !"identity-service".equalsIgnoreCase(syncSource)
            && !"identity-service".equalsIgnoreCase(serviceName);
    PersonResponse data = personService.assignRoles(id, roleIds, isCustom, syncWithIdentity);
    return ResponseEntity.ok(responseFactory.success("Roles assigned successfully", data));
  }

  @RequestMapping(
      value = "/by-auth/{authUserId}/roles",
      method = {RequestMethod.PUT, RequestMethod.PATCH})
  @PreAuthorize("@perm.has('users', 'update')")
  public ResponseEntity<ApiResponse<PersonResponse>> assignRolesByAuthUserId(
      @PathVariable String authUserId,
      @RequestBody List<String> roleIds,
      @RequestParam(defaultValue = "false") boolean isCustom,
      @RequestHeader(value = "X-Role-Sync-Source", required = false) String syncSource,
      @RequestHeader(value = "X-Service-Name", required = false) String serviceName) {
    boolean syncWithIdentity =
        !"identity-service".equalsIgnoreCase(syncSource)
            && !"identity-service".equalsIgnoreCase(serviceName);
    PersonResponse data =
        personService.assignRolesByAuthUserId(authUserId, roleIds, isCustom, syncWithIdentity);
    return ResponseEntity.ok(responseFactory.success("Roles assigned successfully", data));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("@perm.has('users', 'delete')")
  public ResponseEntity<ApiResponse<Void>> delete(@PathVariable String id) {
    personService.deleteById(id);
    return ResponseEntity.status(204).body(responseFactory.deleted("Person deleted successfully"));
  }

  @DeleteMapping("/by-auth/{authUserId}")
  @PreAuthorize("@perm.has('users', 'delete')")
  public ResponseEntity<ApiResponse<Void>> deleteByAuthUserId(@PathVariable String authUserId) {
    personService.deleteByAuthUserId(authUserId);
    return ResponseEntity.status(204).body(responseFactory.deleted("Person deleted successfully"));
  }

  @GetMapping("/agents/clients")
  @PreAuthorize("@perm.has('users', 'read')")
  public ResponseEntity<ApiResponse<List<PersonResponse>>> getClientsForAgent(
      HttpServletRequest request) {
    String agentId = request.getHeader("X-Auth-User-Id");
    if (agentId == null) {
      throw new IllegalArgumentException("Missing X-Auth-User-Id header");
    }
    List<PersonResponse> data = personService.getClientsForAgent(agentId);
    return ResponseEntity.ok(responseFactory.success("Clients retrieved successfully", data));
  }

  @GetMapping("/agents/owners")
  @PreAuthorize("@perm.has('users', 'read')")
  public ResponseEntity<ApiResponse<List<PersonResponse>>> getOwnersForAgent(
      HttpServletRequest request) {
    String agentId = request.getHeader("X-Auth-User-Id");
    if (agentId == null) {
      throw new IllegalArgumentException("Missing X-Auth-User-Id header");
    }
    List<PersonResponse> data = personService.getOwnersForAgent(agentId);
    return ResponseEntity.ok(responseFactory.success("Owners retrieved successfully", data));
  }

  @PostMapping("/agents/clients")
  @PreAuthorize("@perm.has('users', 'create')")
  public ResponseEntity<ApiResponse<PersonResponse>> createClientForAgent(
      HttpServletRequest request, @RequestBody @Valid CreateInterestedClientRequest clientRequest) {
    String agentId = request.getHeader("X-Auth-User-Id");
    if (agentId == null) {
      throw new IllegalArgumentException("Missing X-Auth-User-Id header");
    }
    PersonResponse data = personService.createClientForAgent(agentId, clientRequest);
    return ResponseEntity.status(201)
        .body(responseFactory.created("Client created and assigned to agent successfully", data));
  }

  @PutMapping("/agents/clients/{clientId}")
  @PreAuthorize("@perm.has('users', 'update')")
  public ResponseEntity<ApiResponse<PersonResponse>> updateClientForAgent(
      HttpServletRequest request,
      @PathVariable String clientId,
      @RequestBody UpdatePersonRequest updateRequest) {
    String agentId = request.getHeader("X-Auth-User-Id");
    if (agentId == null) {
      throw new IllegalArgumentException("Missing X-Auth-User-Id header");
    }
    PersonResponse data = personService.updateClientForAgent(agentId, clientId, updateRequest);
    return ResponseEntity.ok(responseFactory.success("Client updated successfully", data));
  }

  @PutMapping("/{id}/deactivate")
  @PreAuthorize("@perm.has('users', 'delete')")
  public ResponseEntity<ApiResponse<PersonResponse>> darDeBaja(
      @PathVariable String id,
      @RequestParam String motivo,
      @RequestHeader("X-Auth-User-Id") String requesterId) {
    PersonResponse data = personService.darDeBaja(id, motivo, requesterId);
    return ResponseEntity.ok(responseFactory.success("Person deactivated successfully", data));
  }

  @GetMapping("/inactivos")
  @PreAuthorize("@perm.has('users', 'read')")
  public ResponseEntity<ApiResponse<List<PersonResponse>>> findInactivos(
      @RequestParam(defaultValue = "90") int diasSinActividad) {
    java.time.LocalDate fechaLimite = java.time.LocalDate.now().minusDays(diasSinActividad);
    List<PersonResponse> data = personService.findClientesInactivos(fechaLimite);
    return ResponseEntity.ok(
        responseFactory.success("Inactive clients retrieved successfully", data));
  }
}
