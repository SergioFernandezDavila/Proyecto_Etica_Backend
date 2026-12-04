package com.inmobiliaria.access_control_service.controller;

import com.inmobiliaria.access_control_service.domain.PermissionEntry;
import com.inmobiliaria.access_control_service.domain.ScopeType;
import com.inmobiliaria.access_control_service.dto.request.CreateRoleRequest;
import com.inmobiliaria.access_control_service.dto.request.PermissionRequest;
import com.inmobiliaria.access_control_service.dto.request.RoleMatrixBatchUpdateRequest;
import com.inmobiliaria.access_control_service.dto.request.UpdateRoleRequest;
import com.inmobiliaria.access_control_service.dto.response.ApiResponse;
import com.inmobiliaria.access_control_service.dto.response.ResponseFactory;
import com.inmobiliaria.access_control_service.dto.response.RoleMatrixResponse;
import com.inmobiliaria.access_control_service.dto.response.RoleResponse;
import com.inmobiliaria.access_control_service.service.RoleService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/roles")
@RequiredArgsConstructor
public class RoleController {

  private final RoleService roleService;
  private final ResponseFactory responseFactory;

  @GetMapping
  @PreAuthorize("@perm.has('roles', 'read')")
  public ResponseEntity<ApiResponse<List<RoleResponse>>> findAll(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int pageSize) {
    Page<RoleResponse> roles = roleService.findAll(PageRequest.of(page, pageSize));
    return ResponseEntity.ok(responseFactory.paginated("Roles retrieved successfully", roles));
  }

  @GetMapping("/matrix")
  @PreAuthorize("@perm.has('roles', 'read')")
  public ResponseEntity<ApiResponse<RoleMatrixResponse>> getMatrix() {
    RoleMatrixResponse matrix = roleService.getMatrix();
    return ResponseEntity.ok(
        responseFactory.success("Matriz de roles y permisos obtenida exitosamente", matrix));
  }

  @PutMapping("/matrix")
  @PreAuthorize("@perm.has('roles', 'update')")
  public ResponseEntity<ApiResponse<RoleMatrixResponse>> updateMatrix(
      @Valid @RequestBody RoleMatrixBatchUpdateRequest request,
      @RequestHeader(value = "X-Confirm-Sensitive-Action", required = false) String confirmation) {
    if (!"CONFIRMED".equalsIgnoreCase(confirmation)) {
      throw new com.inmobiliaria.access_control_service.exception.ValidationException(
          "Esta operación es irreversible. Envíe el header X-Confirm-Sensitive-Action: CONFIRMED para confirmar.");
    }
    RoleMatrixResponse matrix = roleService.updateMatrix(request);
    return ResponseEntity.ok(
        responseFactory.success("Matriz de roles y permisos actualizada exitosamente", matrix));
  }

  @GetMapping("/me/permissions")
  public ResponseEntity<ApiResponse<List<PermissionEntry>>> getMyPermissions(
      @RequestHeader(value = "X-Auth-Roles", required = false) String rolesHeader) {
    List<PermissionEntry> permissions = roleService.findPermissionsByRoleCodes(rolesHeader);
    return ResponseEntity.ok(
        responseFactory.success("Permisos del usuario obtenidos exitosamente", permissions));
  }

  @GetMapping("/{id}")
  @PreAuthorize("@perm.has('roles', 'read')")
  public ResponseEntity<ApiResponse<RoleResponse>> findById(@PathVariable String id) {
    RoleResponse role = roleService.findById(id);
    return ResponseEntity.ok(responseFactory.success("Role retrieved successfully", role));
  }

  @GetMapping("/list")
  public ResponseEntity<ApiResponse<List<RoleResponse>>> findByIds(@RequestParam List<String> ids) {
    List<RoleResponse> roles = roleService.findByIds(ids);
    return ResponseEntity.ok(responseFactory.success("Roles retrieved successfully", roles));
  }

  @GetMapping("/validate")
  public ResponseEntity<ApiResponse<Boolean>> validateRoleIds(@RequestParam List<String> ids) {
    if (ids == null || ids.isEmpty()) {
      return ResponseEntity.ok(responseFactory.success("Role validation completed", false));
    }
    List<RoleResponse> foundRoles = roleService.findByIds(ids);
    Set<String> foundIds = foundRoles.stream().map(RoleResponse::id).collect(Collectors.toSet());
    boolean allValid = foundIds.containsAll(ids);
    return ResponseEntity.ok(responseFactory.success("Role validation completed", allValid));
  }

  @PostMapping
  @PreAuthorize("@perm.has('roles', 'create')")
  public ResponseEntity<ApiResponse<RoleResponse>> create(
      @Valid @RequestBody CreateRoleRequest request) {
    RoleResponse role = roleService.create(request);
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(responseFactory.created("Role created successfully", role));
  }

  @PatchMapping("/{id}")
  @PreAuthorize("@perm.has('roles', 'update')")
  public ResponseEntity<ApiResponse<RoleResponse>> update(
      @PathVariable String id, @Valid @RequestBody UpdateRoleRequest request) {
    RoleResponse role = roleService.update(id, request);
    return ResponseEntity.ok(responseFactory.success("Role updated successfully", role));
  }

  @PutMapping("/{id}")
  @PreAuthorize("@perm.has('roles', 'update')")
  public ResponseEntity<ApiResponse<RoleResponse>> updatePut(
      @PathVariable String id, @Valid @RequestBody UpdateRoleRequest request) {
    RoleResponse role = roleService.update(id, request);
    return ResponseEntity.ok(responseFactory.success("Role updated successfully", role));
  }

  @DeleteMapping("/{id}")
  @PreAuthorize("@perm.has('roles', 'delete')")
  public ResponseEntity<ApiResponse<Void>> delete(
      @PathVariable String id,
      @RequestHeader(value = "X-Confirm-Sensitive-Action", required = false) String confirmation) {
    if (!"CONFIRMED".equalsIgnoreCase(confirmation)) {
      throw new com.inmobiliaria.access_control_service.exception.ValidationException(
          "Esta operación es irreversible. Envíe el header X-Confirm-Sensitive-Action: CONFIRMED para confirmar.");
    }
    roleService.delete(id);
    return ResponseEntity.ok(responseFactory.deleted("Role deleted successfully"));
  }

  @PostMapping("/{id}/permissions")
  @PreAuthorize("@perm.has('roles', 'update')")
  public ResponseEntity<ApiResponse<RoleResponse>> assignPermission(
      @PathVariable String id, @Valid @RequestBody PermissionRequest request) {
    RoleResponse role = roleService.assignPermission(id, request);
    return ResponseEntity.ok(responseFactory.success("Permission assigned successfully", role));
  }

  @DeleteMapping("/{id}/permissions")
  @PreAuthorize("@perm.has('roles', 'update')")
  public ResponseEntity<ApiResponse<RoleResponse>> revokePermission(
      @PathVariable String id,
      @RequestParam String resource,
      @RequestParam String action,
      @RequestParam(required = false) ScopeType scope) {
    RoleResponse role = roleService.revokePermission(id, resource, action, scope);
    return ResponseEntity.ok(responseFactory.success("Permission revoked successfully", role));
  }
}
