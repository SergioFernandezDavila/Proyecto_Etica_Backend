package com.inmobiliaria.access_control_service.service;

import com.inmobiliaria.access_control_service.domain.AccessType;
import com.inmobiliaria.access_control_service.domain.PermissionEntry;
import com.inmobiliaria.access_control_service.domain.RoleDocument;
import com.inmobiliaria.access_control_service.domain.RoleType;
import com.inmobiliaria.access_control_service.domain.ScopeType;
import com.inmobiliaria.access_control_service.dto.request.CreateRoleRequest;
import com.inmobiliaria.access_control_service.dto.request.PermissionRequest;
import com.inmobiliaria.access_control_service.dto.request.RoleMatrixBatchUpdateRequest;
import com.inmobiliaria.access_control_service.dto.request.UpdateRoleRequest;
import com.inmobiliaria.access_control_service.dto.response.RoleMatrixResponse;
import com.inmobiliaria.access_control_service.dto.response.RoleResponse;
import com.inmobiliaria.access_control_service.exception.ResourceAlreadyExistsException;
import com.inmobiliaria.access_control_service.exception.ResourceNotFoundException;
import com.inmobiliaria.access_control_service.exception.ValidationException;
import com.inmobiliaria.access_control_service.repository.RoleRepository;
import com.inmobiliaria.access_control_service.security.Auditable;
import jakarta.annotation.PostConstruct;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoleService {

  private static final Set<String> CRUD_ACTIONS = Set.of("create", "read", "update", "delete");

  /** Canonical non-CRUD action, valid only on the {@code auth} resource (see AGENTS.md). */
  private static final String AUTH_RESOURCE = "auth";

  private static final String LOGIN_ACTION = "login";

  /**
   * Core permissions ({@code resource:action}) that reserved roles must never lose or see narrowed.
   * The rule is relative to the role's current state: a permission the role does not hold today
   * (e.g. ADMIN without {@code audit} under segregation of duties) is not required.
   */
  private static final Map<String, List<String>> PROTECTED_CORE_PERMISSIONS =
      Map.of(
          "ADMIN", List.of("users:read", "audit:read"),
          "OSI", List.of("users:read", "roles:read", "roles:update", "audit:read"));

  private static final List<RoleMatrixResponse.ModuleInfo> MATRIX_MODULES =
      List.of(
          new RoleMatrixResponse.ModuleInfo(
              "users",
              "Agentes y Usuarios",
              "Gestión de perfiles, agentes inmobiliarios, propietarios y clientes",
              "Administración"),
          new RoleMatrixResponse.ModuleInfo(
              "roles",
              "Gestión de Roles y Matriz",
              "Altas, bajas, modificación de roles y configuración granular de permisos",
              "Seguridad"),
          new RoleMatrixResponse.ModuleInfo(
              "properties",
              "Propiedades e Inventario",
              "Fichas técnicas, inventario, precios y estados de inmuebles",
              "Inmobiliaria"),
          new RoleMatrixResponse.ModuleInfo(
              "visits",
              "Calendario y Visitas",
              "Agenda, asignación y seguimiento de visitas a inmuebles",
              "Operaciones"),
          new RoleMatrixResponse.ModuleInfo(
              "operations",
              "Operaciones y Negocios",
              "Transacciones comerciales de venta, arriendo y reservas",
              "Operaciones"),
          new RoleMatrixResponse.ModuleInfo(
              "contracts",
              "Contratos Legales",
              "Generación de borradores, revisión y control de versiones",
              "Legal"),
          new RoleMatrixResponse.ModuleInfo(
              "vehicles",
              "Gestión Vehicular",
              "Flota de transporte para visitas y control de kilometraje",
              "Logística"),
          new RoleMatrixResponse.ModuleInfo(
              "audit",
              "Auditoría del Sistema",
              "Pistas de auditoría, registro inmutable de acciones y seguridad",
              "Gobernanza"),
          new RoleMatrixResponse.ModuleInfo(
              "reports",
              "Reportes y Estadísticas",
              "Métricas gerenciales, rendimiento de agentes y conversión",
              "Inteligencia"),
          new RoleMatrixResponse.ModuleInfo(
              "notifications",
              "Notificaciones y Alertas",
              "Alertas en tiempo real y recordatorios de visitas",
              "Comunicación"));

  private static final List<RoleMatrixResponse.AccessTypeDefinition> ACCESS_TYPE_DEFINITIONS =
      List.of(
          new RoleMatrixResponse.AccessTypeDefinition(
              AccessType.MAC,
              "MAC (Mandatory Access Control)",
              "Función / Área general",
              "Acceso obligatorio determinado por la política central y el área funcional u organigrama general de la organización."),
          new RoleMatrixResponse.AccessTypeDefinition(
              AccessType.RBAC,
              "RBAC (Role-Based Access Control)",
              "Segregación / Restricción de funciones",
              "Acceso gobernado estrictamente por el rol asignado, asegurando segregación de funciones operativas y responsabilidades."),
          new RoleMatrixResponse.AccessTypeDefinition(
              AccessType.DAC,
              "DAC (Discretionary Access Control)",
              "Temporal / Puntual",
              "Acceso discrecional conferido para una necesidad temporal o puntual, por delegación directa de facultades."));

  private final RoleRepository roleRepository;
  private final PermissionCatalogService permissionCatalogService;

  @Cacheable("roles")
  public Page<RoleResponse> findAll(Pageable pageable) {
    return roleRepository.findAll(pageable).map(this::toResponse);
  }

  public RoleResponse findById(String id) {
    return toResponse(findDocumentById(id));
  }

  /**
   * Resolves active roles matching either their MongoDB ID or their canonical uppercase code
   * (without ROLE_ prefix). Preserves input order without duplicates.
   */
  public List<RoleResponse> findByIds(List<String> ids) {
    return findActiveRolesByIdentifiers(ids).stream().map(this::toResponse).toList();
  }

  public boolean areRolesValid(List<String> identifiers) {
    if (identifiers == null || identifiers.isEmpty()) {
      return false;
    }
    List<String> trimmed = new ArrayList<>(identifiers.size());
    for (String identifier : identifiers) {
      if (identifier == null || identifier.isBlank()) {
        return false;
      }
      trimmed.add(identifier.trim());
    }

    List<RoleDocument> matchedRoles = findActiveRolesByIdentifiers(trimmed);
    Set<String> matchedIds =
        matchedRoles.stream().map(RoleDocument::getId).collect(Collectors.toSet());
    Set<String> matchedCodes =
        matchedRoles.stream()
            .map(RoleDocument::getCode)
            .map(RoleService::normalizeRoleCode)
            .collect(Collectors.toSet());

    return trimmed.stream()
        .allMatch(
            input -> matchedIds.contains(input) || matchedCodes.contains(normalizeRoleCode(input)));
  }

  public List<PermissionEntry> findPermissionsByRoleCodes(String rolesHeader) {
    if (rolesHeader == null || rolesHeader.isBlank()) {
      return List.of();
    }
    Set<String> normalizedCodes = new LinkedHashSet<>();
    String cleaned = rolesHeader.replace("[", "").replace("]", "");
    for (String rawCode : cleaned.split(",")) {
      String normalized = normalizeRoleCode(rawCode);
      if (!normalized.isEmpty()) {
        normalizedCodes.add(normalized);
      }
    }
    if (normalizedCodes.isEmpty()) {
      return List.of();
    }

    List<PermissionEntry> collected = new ArrayList<>();
    for (RoleDocument role :
        roleRepository.findByCodeInAndActiveTrue(new ArrayList<>(normalizedCodes))) {
      if (role.getPermissions() != null) {
        collected.addAll(role.getPermissions());
      }
    }
    return mergePermissionsKeepingWidestScope(collected);
  }

  private List<RoleDocument> findActiveRolesByIdentifiers(List<String> identifiers) {
    if (identifiers == null || identifiers.isEmpty()) {
      return List.of();
    }
    List<String> trimmedIds = new ArrayList<>();
    List<String> normalizedCodes = new ArrayList<>();
    for (String raw : identifiers) {
      if (raw != null && !raw.isBlank()) {
        String trimmed = raw.trim();
        trimmedIds.add(trimmed);
        normalizedCodes.add(normalizeRoleCode(trimmed));
      }
    }
    if (trimmedIds.isEmpty()) {
      return List.of();
    }

    Map<String, RoleDocument> byId = new LinkedHashMap<>();
    roleRepository
        .findByIdInAndActiveTrue(trimmedIds)
        .forEach(role -> byId.putIfAbsent(role.getId(), role));
    roleRepository
        .findByCodeInAndActiveTrue(normalizedCodes)
        .forEach(role -> byId.putIfAbsent(role.getId(), role));

    return new ArrayList<>(byId.values());
  }

  public static String normalizeRoleCode(String rawRole) {
    if (rawRole == null) {
      return "";
    }
    String normalized = rawRole.trim().toUpperCase();
    if (normalized.startsWith("ROLE_")) {
      normalized = normalized.substring(5);
    }
    return normalized;
  }

  @Auditable(action = "ROLE_CREATE", description = "Creación de nuevo rol en el sistema")
  @CacheEvict(
      value = {"roles", "rolesMatrix"},
      allEntries = true)
  public RoleResponse create(CreateRoleRequest request) {
    String normalizedCode = request.code().trim().toUpperCase();
    if (roleRepository.existsByCode(normalizedCode)) {
      throw new ResourceAlreadyExistsException("Role code already exists: " + normalizedCode);
    }

    if (roleRepository.existsByName(request.name().trim())) {
      throw new ResourceAlreadyExistsException("Role name already exists: " + request.name());
    }

    List<PermissionEntry> permissions = mapPermissions(request.permissions());
    permissionCatalogService.validatePermissionsExist(permissions);
    validatePrivilegeEscalation(null, permissions);

    RoleDocument document =
        RoleDocument.builder()
            .code(normalizedCode)
            .name(request.name().trim())
            .description(request.description().trim())
            .type(RoleType.CUSTOM)
            .active(true)
            .permissions(permissions)
            .version(1)
            .build();

    document.setCreatedAt(Instant.now());
    document.setUpdatedAt(Instant.now());
    document.setCreatedBy("system");

    return toResponse(roleRepository.save(document));
  }

  @Auditable(
      action = "ROLE_UPDATE",
      description = "Actualización de información y permisos del rol")
  @CacheEvict(
      value = {"roles", "rolesMatrix"},
      allEntries = true)
  public RoleResponse update(String id, UpdateRoleRequest request) {
    RoleDocument existing = findDocumentById(id);

    if (Boolean.FALSE.equals(request.active())
        && (existing.getType() == RoleType.SYSTEM
            || "ADMIN".equalsIgnoreCase(existing.getCode())
            || "OSI".equalsIgnoreCase(existing.getCode()))) {
      throw new ValidationException(
          "Regla de seguridad: Los roles reservados del sistema no pueden ser desactivados: "
              + existing.getCode());
    }

    List<PermissionEntry> permissions = mapPermissions(request.permissions());
    permissionCatalogService.validatePermissionsExist(permissions);
    validatePrivilegeEscalation(existing, permissions);

    existing.setName(request.name().trim());
    existing.setDescription(request.description().trim());
    existing.setPermissions(permissions);
    existing.setActive(request.active() != null ? request.active() : existing.getActive());
    existing.setVersion(existing.getVersion() != null ? existing.getVersion() + 1 : 1);
    existing.setUpdatedAt(Instant.now());

    return toResponse(roleRepository.save(existing));
  }

  @Auditable(action = "ROLE_DELETE", description = "Eliminación de rol personalizado del sistema")
  @CacheEvict(
      value = {"roles", "rolesMatrix"},
      allEntries = true)
  public void delete(String id) {
    RoleDocument existing = findDocumentById(id);

    if (existing.getType() == RoleType.SYSTEM
        || "ADMIN".equalsIgnoreCase(existing.getCode())
        || "OSI".equalsIgnoreCase(existing.getCode())) {
      throw new ValidationException(
          "Regla de seguridad: No se pueden eliminar los roles reservados del sistema: "
              + existing.getCode());
    }

    roleRepository.delete(existing);
    log.info("Rol con ID {} ({}) eliminado exitosamente", id, existing.getCode());
  }

  @Auditable(
      action = "PERMISSION_ASSIGN",
      description = "Asignación individual de permiso a un rol")
  @CacheEvict(
      value = {"roles", "rolesMatrix"},
      allEntries = true)
  public RoleResponse assignPermission(String roleId, PermissionRequest request) {
    RoleDocument existing = findDocumentById(roleId);

    String resource = normalizeResource(request.resource());
    String action = normalizeAndValidateAction(resource, request.action());
    if (request.scope() == null) {
      throw new ValidationException("Permission scope is required");
    }

    PermissionEntry newEntry =
        PermissionEntry.builder()
            .resource(resource)
            .action(action)
            .scope(request.scope())
            .accessType(request.accessType() != null ? request.accessType() : AccessType.RBAC)
            .build();

    List<PermissionEntry> updated =
        existing.getPermissions() != null
            ? new ArrayList<>(existing.getPermissions())
            : new ArrayList<>();

    updated.removeIf(
        p ->
            p.getResource() != null
                && p.getAction() != null
                && p.getResource().equalsIgnoreCase(resource)
                && p.getAction().equalsIgnoreCase(action));
    updated.add(newEntry);

    permissionCatalogService.validatePermissionsExist(List.of(newEntry));
    validatePrivilegeEscalation(existing, updated);

    existing.setPermissions(updated);
    existing.setVersion(existing.getVersion() != null ? existing.getVersion() + 1 : 1);
    existing.setUpdatedAt(Instant.now());

    return toResponse(roleRepository.save(existing));
  }

  @Auditable(
      action = "PERMISSION_REVOKE",
      description = "Revocación individual de permiso de un rol")
  @CacheEvict(
      value = {"roles", "rolesMatrix"},
      allEntries = true)
  public RoleResponse revokePermission(
      String roleId, String resource, String action, ScopeType scope) {
    RoleDocument existing = findDocumentById(roleId);

    String normalizedResource = normalizeResource(resource);
    String normalizedAction = normalizeAndValidateAction(normalizedResource, action);

    List<PermissionEntry> updated =
        existing.getPermissions() != null
            ? new ArrayList<>(existing.getPermissions())
            : new ArrayList<>();

    boolean removed =
        updated.removeIf(
            p ->
                p.getResource() != null
                    && p.getAction() != null
                    && p.getResource().equalsIgnoreCase(normalizedResource)
                    && p.getAction().equalsIgnoreCase(normalizedAction)
                    && (scope == null || p.getScope() == scope));

    if (!removed) {
      throw new ResourceNotFoundException(
          "Permission not found on role: " + normalizedResource + ":" + normalizedAction);
    }

    validatePrivilegeEscalation(existing, updated);

    existing.setPermissions(updated);
    existing.setVersion(existing.getVersion() != null ? existing.getVersion() + 1 : 1);
    existing.setUpdatedAt(Instant.now());

    return toResponse(roleRepository.save(existing));
  }

  @Cacheable("rolesMatrix")
  public RoleMatrixResponse getMatrix() {
    List<String> availableActions = List.of("create", "read", "update", "delete");
    List<RoleDocument> allRoles = roleRepository.findAll();
    List<RoleMatrixResponse.RoleMatrixRowResponse> rows = new ArrayList<>();

    for (RoleDocument role : allRoles) {
      Map<String, RoleMatrixResponse.RoleMatrixModuleAccess> moduleAccessMap = new HashMap<>();

      if (role.getPermissions() != null) {
        Map<String, List<PermissionEntry>> groupedByResource = new HashMap<>();
        for (PermissionEntry entry : role.getPermissions()) {
          if (entry.getResource() != null && !entry.getResource().isBlank()) {
            groupedByResource
                .computeIfAbsent(entry.getResource().trim().toLowerCase(), k -> new ArrayList<>())
                .add(entry);
          }
        }

        for (Map.Entry<String, List<PermissionEntry>> entry : groupedByResource.entrySet()) {
          String resource = entry.getKey();
          List<PermissionEntry> entries = entry.getValue();

          List<String> actions =
              entries.stream()
                  .map(PermissionEntry::getAction)
                  .filter(a -> a != null && !a.isBlank())
                  .map(a -> a.trim().toLowerCase())
                  .distinct()
                  .toList();

          AccessType accessType =
              entries.stream()
                  .map(PermissionEntry::getAccessType)
                  .filter(at -> at != null)
                  .findFirst()
                  .orElseGet(
                      () ->
                          "ADMIN".equalsIgnoreCase(role.getCode())
                              ? AccessType.MAC
                              : AccessType.RBAC);

          ScopeType scope =
              entries.stream()
                  .map(PermissionEntry::getScope)
                  .filter(s -> s != null)
                  .max((s1, s2) -> Integer.compare(scopeRank(s1), scopeRank(s2)))
                  .orElse(ScopeType.ANY);

          moduleAccessMap.put(
              resource,
              new RoleMatrixResponse.RoleMatrixModuleAccess(resource, accessType, actions, scope));
        }
      }

      rows.add(
          new RoleMatrixResponse.RoleMatrixRowResponse(
              role.getId(),
              role.getCode(),
              role.getName(),
              role.getDescription(),
              role.getType(),
              role.getActive(),
              moduleAccessMap));
    }

    return new RoleMatrixResponse(MATRIX_MODULES, availableActions, ACCESS_TYPE_DEFINITIONS, rows);
  }

  @Auditable(
      action = "ROLE_MATRIX_UPDATE",
      description = "Actualización masiva de matriz de roles y permisos")
  @CacheEvict(
      value = {"roles", "rolesMatrix"},
      allEntries = true)
  public RoleMatrixResponse updateMatrix(RoleMatrixBatchUpdateRequest request) {
    if (request == null || request.updates() == null || request.updates().isEmpty()) {
      throw new ValidationException("Matrix updates list cannot be empty");
    }

    List<RoleDocument> rolesToSave = new ArrayList<>();
    Instant now = Instant.now();

    for (RoleMatrixBatchUpdateRequest.RoleMatrixRowUpdate rowUpdate : request.updates()) {
      RoleDocument role = findDocumentById(rowUpdate.roleId());
      List<PermissionEntry> updatedPermissions = buildUpdatedPermissions(role, rowUpdate.modules());

      permissionCatalogService.validatePermissionsExist(updatedPermissions);
      validatePrivilegeEscalation(role, updatedPermissions);

      role.setPermissions(updatedPermissions);
      role.setVersion(role.getVersion() != null ? role.getVersion() + 1 : 1);
      role.setUpdatedAt(now);
      rolesToSave.add(role);
    }

    roleRepository.saveAll(rolesToSave);
    return getMatrix();
  }

  private List<PermissionEntry> buildUpdatedPermissions(
      RoleDocument role, List<RoleMatrixBatchUpdateRequest.RoleModuleAccessUpdate> modules) {
    List<PermissionEntry> rawPermissions = new ArrayList<>();
    Set<String> handledModules = new LinkedHashSet<>();

    if (modules != null) {
      for (RoleMatrixBatchUpdateRequest.RoleModuleAccessUpdate moduleUpdate : modules) {
        String normalizedResource = normalizeResource(moduleUpdate.resource());
        handledModules.add(normalizedResource);

        if (moduleUpdate.actions() == null) {
          continue;
        }
        for (String action : moduleUpdate.actions()) {
          String normalizedAction = normalizeAndValidateAction(normalizedResource, action);

          Optional<PermissionEntry> existingPerm =
              findExistingPermission(role, normalizedResource, normalizedAction);

          AccessType accessType =
              moduleUpdate.accessType() != null
                  ? moduleUpdate.accessType()
                  : existingPerm
                      .map(PermissionEntry::getAccessType)
                      .orElseGet(
                          () ->
                              "ADMIN".equalsIgnoreCase(role.getCode())
                                  ? AccessType.MAC
                                  : AccessType.RBAC);

          ScopeType scope =
              moduleUpdate.scope() != null
                  ? moduleUpdate.scope()
                  : existingPerm.map(PermissionEntry::getScope).orElse(ScopeType.ANY);

          rawPermissions.add(
              PermissionEntry.builder()
                  .resource(normalizedResource)
                  .action(normalizedAction)
                  .scope(scope)
                  .accessType(accessType)
                  .build());
        }
      }
    }

    // Preserve any permissions outside the modules touched in this update
    if (role.getPermissions() != null) {
      for (PermissionEntry existingEntry : role.getPermissions()) {
        if (existingEntry.getResource() == null || existingEntry.getAction() == null) {
          continue;
        }
        String existingResource = existingEntry.getResource().trim().toLowerCase();
        if (!handledModules.contains(existingResource)) {
          rawPermissions.add(existingEntry);
        }
      }
    }

    return mergePermissionsKeepingWidestScope(rawPermissions);
  }

  private Optional<PermissionEntry> findExistingPermission(
      RoleDocument role, String resource, String action) {
    if (role.getPermissions() == null) {
      return Optional.empty();
    }
    return role.getPermissions().stream()
        .filter(
            p ->
                p.getResource() != null
                    && p.getAction() != null
                    && p.getResource().equalsIgnoreCase(resource)
                    && p.getAction().equalsIgnoreCase(action))
        .findFirst();
  }

  private void validatePrivilegeEscalation(
      RoleDocument targetRole, List<PermissionEntry> newPermissions) {
    if (newPermissions == null) {
      return;
    }
    // Regla 3 / 3b: ADMIN y OSI no pueden perder ni reducir sus permisos centrales actuales
    validateReservedRoleNotDegraded(targetRole, newPermissions);
    // Regla 2: Un administrador solo puede asignar o modificar permisos que él mismo posea
    validateCallerOwnsGrantedPermissions(newPermissions);
  }

  /**
   * Rejects any change that removes a protected core permission currently held by a reserved role
   * (ADMIN / OSI) or narrows its scope. Permissions the role does not hold today are not demanded,
   * so editing a role under segregation of duties (e.g. ADMIN without {@code audit}) is allowed.
   */
  private void validateReservedRoleNotDegraded(
      RoleDocument targetRole, List<PermissionEntry> newPermissions) {
    if (targetRole == null || targetRole.getCode() == null) {
      return;
    }
    String roleCode = targetRole.getCode().trim().toUpperCase();
    List<String> corePermissions = PROTECTED_CORE_PERMISSIONS.getOrDefault(roleCode, List.of());

    for (String coreKey : corePermissions) {
      Optional<PermissionEntry> current = findPermissionByKey(targetRole.getPermissions(), coreKey);
      if (current.isEmpty()) {
        continue;
      }
      Optional<PermissionEntry> requested = findPermissionByKey(newPermissions, coreKey);
      boolean removed = requested.isEmpty();
      boolean narrowed =
          !removed && scopeRank(requested.get().getScope()) < scopeRank(current.get().getScope());
      if (removed || narrowed) {
        throw new ValidationException(
            "Regla de seguridad: El rol "
                + roleCode
                + " no puede ser degradado ni despojado del permiso central '"
                + coreKey
                + "'.");
      }
    }
  }

  private static Optional<PermissionEntry> findPermissionByKey(
      List<PermissionEntry> permissions, String resourceActionKey) {
    if (permissions == null) {
      return Optional.empty();
    }
    String[] parts = resourceActionKey.split(":", 2);
    return permissions.stream()
        .filter(
            p ->
                p != null
                    && parts[0].equalsIgnoreCase(trimOrEmpty(p.getResource()))
                    && parts[1].equalsIgnoreCase(trimOrEmpty(p.getAction())))
        .findFirst();
  }

  private static String trimOrEmpty(String value) {
    return value == null ? "" : value.trim();
  }

  private void validateCallerOwnsGrantedPermissions(List<PermissionEntry> newPermissions) {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth != null && auth.getAuthorities() != null && !auth.getAuthorities().isEmpty()) {
      boolean isSuperAdmin =
          auth.getAuthorities().stream()
              .anyMatch(
                  a ->
                      "ROLE_ADMIN".equalsIgnoreCase(a.getAuthority())
                          || "ADMIN".equalsIgnoreCase(a.getAuthority())
                          || "ROLE_OSI".equalsIgnoreCase(a.getAuthority())
                          || "OSI".equalsIgnoreCase(a.getAuthority()));

      String callerName = auth.getName() != null ? auth.getName() : "";
      if (!isSuperAdmin && !"SYSTEM".equalsIgnoreCase(callerName)) {
        String userRoles =
            auth.getAuthorities().stream()
                .map(a -> a.getAuthority().replace("ROLE_", ""))
                .collect(Collectors.joining(","));

        List<PermissionEntry> callerPermissions = findPermissionsByRoleCodes(userRoles);
        for (PermissionEntry reqPerm : newPermissions) {
          int reqScopeRank = scopeRank(reqPerm.getScope());
          boolean callerHasPerm =
              callerPermissions.stream()
                  .anyMatch(
                      cp ->
                          cp != null
                              && trimOrEmpty(cp.getResource())
                                  .equalsIgnoreCase(trimOrEmpty(reqPerm.getResource()))
                              && trimOrEmpty(cp.getAction())
                                  .equalsIgnoreCase(trimOrEmpty(reqPerm.getAction()))
                              && scopeRank(cp.getScope()) >= reqScopeRank);

          if (!callerHasPerm) {
            throw new ValidationException(
                "Prevención de escalación de privilegios: No posee el permiso '"
                    + reqPerm.getResource()
                    + ":"
                    + reqPerm.getAction()
                    + " ("
                    + reqPerm.getScope()
                    + ")' para otorgarlo a otro rol.");
          }
        }
      }
    }
  }

  private int scopeRank(ScopeType scope) {
    if (scope == null) {
      return 0;
    }
    return switch (scope) {
      case OWN -> 1;
      case ASSIGNED -> 2;
      case MATCHED -> 3;
      case ANY -> 4;
    };
  }

  private RoleDocument findDocumentById(String id) {
    if (id == null || id.isBlank()) {
      throw new ValidationException("Role identifier is required");
    }
    String trimmed = id.trim();
    return roleRepository
        .findById(trimmed)
        .or(() -> roleRepository.findByCode(normalizeRoleCode(trimmed)))
        .orElseThrow(() -> new ResourceNotFoundException("Role not found: " + id));
  }

  private List<PermissionEntry> mapPermissions(List<PermissionRequest> permissions) {
    if (permissions == null) {
      return List.of();
    }
    List<PermissionEntry> mapped =
        permissions.stream()
            .map(
                permission -> {
                  if (permission.scope() == null) {
                    throw new ValidationException("Permission scope is required");
                  }
                  String resource = normalizeResource(permission.resource());
                  return PermissionEntry.builder()
                      .resource(resource)
                      .action(normalizeAndValidateAction(resource, permission.action()))
                      .scope(permission.scope())
                      .accessType(
                          permission.accessType() != null
                              ? permission.accessType()
                              : AccessType.RBAC)
                      .build();
                })
            .toList();
    return mergePermissionsKeepingWidestScope(mapped);
  }

  private List<PermissionEntry> mergePermissionsKeepingWidestScope(List<PermissionEntry> entries) {
    if (entries == null || entries.isEmpty()) {
      return List.of();
    }
    Map<String, PermissionEntry> merged = new LinkedHashMap<>();
    for (PermissionEntry entry : entries) {
      if (entry == null
          || entry.getResource() == null
          || entry.getResource().isBlank()
          || entry.getAction() == null
          || entry.getAction().isBlank()) {
        continue;
      }
      String resource = entry.getResource().trim().toLowerCase();
      String action = entry.getAction().trim().toLowerCase();
      String key = resource + ":" + action;

      PermissionEntry normalizedEntry =
          PermissionEntry.builder()
              .resource(resource)
              .action(action)
              .scope(entry.getScope() != null ? entry.getScope() : ScopeType.OWN)
              .accessType(entry.getAccessType() != null ? entry.getAccessType() : AccessType.RBAC)
              .build();

      merged.merge(
          key,
          normalizedEntry,
          (existing, candidate) ->
              scopeRank(candidate.getScope()) > scopeRank(existing.getScope())
                  ? candidate
                  : existing);
    }
    return new ArrayList<>(merged.values());
  }

  private String normalizeResource(String resource) {
    if (resource == null || resource.isBlank()) {
      throw new ValidationException("Permission resource cannot be blank");
    }
    return resource.trim().toLowerCase();
  }

  /**
   * Validates an action against the canonical catalog: CRUD actions for every resource, plus {@code
   * login} exclusively for the {@code auth} resource.
   *
   * @param normalizedResource resource already normalized by {@link #normalizeResource(String)}
   */
  private String normalizeAndValidateAction(String normalizedResource, String action) {
    if (action == null || action.isBlank()) {
      throw new ValidationException("Permission action cannot be blank");
    }
    String normalized = action.trim().toLowerCase();
    if (CRUD_ACTIONS.contains(normalized) || isLoginOnAuth(normalizedResource, normalized)) {
      return normalized;
    }
    throw new ValidationException(
        "Invalid permission action '"
            + action
            + "' for resource '"
            + normalizedResource
            + "'. Allowed values: "
            + CRUD_ACTIONS
            + " (and '"
            + LOGIN_ACTION
            + "' only for '"
            + AUTH_RESOURCE
            + "')");
  }

  private static boolean isLoginOnAuth(String normalizedResource, String normalizedAction) {
    return AUTH_RESOURCE.equals(normalizedResource) && LOGIN_ACTION.equals(normalizedAction);
  }

  private RoleResponse toResponse(RoleDocument document) {
    return new RoleResponse(
        document.getId(),
        document.getCode(),
        document.getName(),
        document.getDescription(),
        document.getType(),
        document.getActive(),
        document.getPermissions(),
        document.getVersion());
  }

  @PostConstruct
  public void initDefaultRoles() {
    try {
      boolean dbEmpty = roleRepository.count() == 0;
      List<String> crudActions = List.of("create", "read", "update", "delete");

      // 0. OSI (Oficial de Seguridad de la Información - Segregación de funciones)
      if (roleRepository.findByCode("OSI").isEmpty()) {
        List<PermissionEntry> osiPerms = new ArrayList<>();
        for (String mod : List.of("users", "roles", "audit")) {
          for (String act : crudActions) {
            osiPerms.add(
                PermissionEntry.builder()
                    .resource(mod)
                    .action(act)
                    .scope(ScopeType.ANY)
                    .accessType(AccessType.RBAC)
                    .build());
          }
        }
        RoleDocument osi =
            RoleDocument.builder()
                .id("rol_osi")
                .code("OSI")
                .name("Oficial de Seguridad de la Información")
                .description(
                    "Administración de usuarios, roles, matriz de accesos y auditoría de seguridad")
                .type(RoleType.SYSTEM)
                .active(true)
                .permissions(osiPerms)
                .version(1)
                .build();
        osi.setCreatedAt(Instant.now());
        osi.setUpdatedAt(Instant.now());
        osi.setCreatedBy("system");
        roleRepository.save(osi);
        log.info("Role OSI seeded successfully.");
      }

      if (dbEmpty) {
        log.info("Seeding initial default roles with theoretical access types...");

        List<String> allModules =
            List.of(
                "users",
                "roles",
                "properties",
                "visits",
                "operations",
                "contracts",
                "vehicles",
                "audit",
                "reports",
                "notifications");

        // 1. ADMIN (MAC: Función/Área General)
        List<PermissionEntry> adminPerms = new ArrayList<>();
        for (String mod : allModules) {
          for (String act : crudActions) {
            adminPerms.add(
                PermissionEntry.builder()
                    .resource(mod)
                    .action(act)
                    .scope(ScopeType.ANY)
                    .accessType(AccessType.MAC)
                    .build());
          }
        }
        RoleDocument admin =
            RoleDocument.builder()
                .id("rol_admin")
                .code("ADMIN")
                .name("Administrador General")
                .description("Acceso de gobierno general del sistema inmobiliario (MAC)")
                .type(RoleType.SYSTEM)
                .active(true)
                .permissions(adminPerms)
                .version(1)
                .build();
        admin.setCreatedAt(Instant.now());
        admin.setUpdatedAt(Instant.now());
        admin.setCreatedBy("system");
        roleRepository.save(admin);

        // 2. AGENT (RBAC: Segregación/Restricción de funciones y mínimo privilegio)
        List<PermissionEntry> agentPerms = new ArrayList<>();
        for (String mod : List.of("properties", "visits", "operations")) {
          for (String act : List.of("read", "create", "update")) {
            agentPerms.add(
                PermissionEntry.builder()
                    .resource(mod)
                    .action(act)
                    .scope(ScopeType.ASSIGNED)
                    .accessType(AccessType.RBAC)
                    .build());
          }
        }
        // El agente solo puede leer y crear clientes, nunca administrar/bloquear usuarios
        for (String act : List.of("read", "create")) {
          agentPerms.add(
              PermissionEntry.builder()
                  .resource("users")
                  .action(act)
                  .scope(ScopeType.ASSIGNED)
                  .accessType(AccessType.RBAC)
                  .build());
        }
        // Lectura de roles para consultar opciones al abrir formularios
        agentPerms.add(
            PermissionEntry.builder()
                .resource("roles")
                .action("read")
                .scope(ScopeType.ANY)
                .accessType(AccessType.RBAC)
                .build());
        RoleDocument agent =
            RoleDocument.builder()
                .id("rol_agent")
                .code("AGENT")
                .name("Agente Inmobiliario")
                .description("Operación comercial y visitas de inmuebles (RBAC)")
                .type(RoleType.SYSTEM)
                .active(true)
                .permissions(agentPerms)
                .version(1)
                .build();
        agent.setCreatedAt(Instant.now());
        agent.setUpdatedAt(Instant.now());
        agent.setCreatedBy("system");
        roleRepository.save(agent);

        // 3. OWNER (RBAC: Propietario de Inmuebles)
        List<PermissionEntry> ownerPerms = new ArrayList<>();
        for (String act : List.of("read", "update")) {
          ownerPerms.add(
              PermissionEntry.builder()
                  .resource("properties")
                  .action(act)
                  .scope(ScopeType.OWN)
                  .accessType(AccessType.RBAC)
                  .build());
        }
        ownerPerms.add(
            PermissionEntry.builder()
                .resource("operations")
                .action("read")
                .scope(ScopeType.OWN)
                .accessType(AccessType.RBAC)
                .build());
        RoleDocument owner =
            RoleDocument.builder()
                .id("rol_owner")
                .code("OWNER")
                .name("Propietario")
                .description("Consulta de sus propiedades y liquidaciones (RBAC)")
                .type(RoleType.SYSTEM)
                .active(true)
                .permissions(ownerPerms)
                .version(1)
                .build();
        owner.setCreatedAt(Instant.now());
        owner.setUpdatedAt(Instant.now());
        owner.setCreatedBy("system");
        roleRepository.save(owner);

        // 4. CLIENT (RBAC: Cliente Interesado)
        List<PermissionEntry> clientPerms = new ArrayList<>();
        clientPerms.add(
            PermissionEntry.builder()
                .resource("properties")
                .action("read")
                .scope(ScopeType.ANY)
                .accessType(AccessType.RBAC)
                .build());
        clientPerms.add(
            PermissionEntry.builder()
                .resource("visits")
                .action("create")
                .scope(ScopeType.OWN)
                .accessType(AccessType.RBAC)
                .build());
        RoleDocument client =
            RoleDocument.builder()
                .id("rol_interested_client")
                .code("INTERESTED_CLIENT")
                .name("Cliente Interesado")
                .description("Búsqueda de inmuebles y solicitud de visitas (RBAC)")
                .type(RoleType.SYSTEM)
                .active(true)
                .permissions(clientPerms)
                .version(1)
                .build();
        client.setCreatedAt(Instant.now());
        client.setUpdatedAt(Instant.now());
        client.setCreatedBy("system");
        roleRepository.save(client);

        log.info("Default roles seeded successfully.");
      }
    } catch (Exception e) {
      log.warn("Default role seeding skipped: {}", e.getMessage());
    }
  }
}
