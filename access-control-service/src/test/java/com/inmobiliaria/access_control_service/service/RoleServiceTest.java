package com.inmobiliaria.access_control_service.service;

import static org.junit.jupiter.api.Assertions.*;

import com.inmobiliaria.access_control_service.domain.AccessType;
import com.inmobiliaria.access_control_service.domain.PermissionCatalogDocument;
import com.inmobiliaria.access_control_service.domain.PermissionEntry;
import com.inmobiliaria.access_control_service.domain.RoleDocument;
import com.inmobiliaria.access_control_service.domain.RoleType;
import com.inmobiliaria.access_control_service.domain.ScopeType;
import com.inmobiliaria.access_control_service.dto.request.CreateRoleRequest;
import com.inmobiliaria.access_control_service.dto.request.PermissionRequest;
import com.inmobiliaria.access_control_service.dto.request.RoleMatrixBatchUpdateRequest;
import com.inmobiliaria.access_control_service.dto.request.RoleMatrixBatchUpdateRequest.RoleMatrixRowUpdate;
import com.inmobiliaria.access_control_service.dto.request.RoleMatrixBatchUpdateRequest.RoleModuleAccessUpdate;
import com.inmobiliaria.access_control_service.dto.response.RoleMatrixResponse;
import com.inmobiliaria.access_control_service.dto.response.RoleResponse;
import com.inmobiliaria.access_control_service.exception.ResourceNotFoundException;
import com.inmobiliaria.access_control_service.exception.ValidationException;
import com.inmobiliaria.access_control_service.repository.PermissionCatalogRepository;
import com.inmobiliaria.access_control_service.repository.RoleRepository;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RoleServiceTest {

  private static class Fixture {
    final Map<String, RoleDocument> store = new LinkedHashMap<>();
    final List<RoleDocument> savedBatch = new ArrayList<>();
    final RoleService service;

    Fixture(RoleDocument... initialRoles) {
      for (RoleDocument r : initialRoles) {
        store.put(r.getId(), r);
      }
      RoleRepository repo =
          (RoleRepository)
              Proxy.newProxyInstance(
                  RoleRepository.class.getClassLoader(),
                  new Class<?>[] {RoleRepository.class},
                  (proxy, method, args) ->
                      switch (method.getName()) {
                        case "findById" -> Optional.ofNullable(store.get((String) args[0]));
                        case "findByCode" ->
                            store.values().stream()
                                .filter(r -> r.getCode().equalsIgnoreCase((String) args[0]))
                                .findFirst();
                        case "findByIdInAndActiveTrue" -> {
                          List<String> ids = (List<String>) args[0];
                          yield store.values().stream()
                              .filter(
                                  r ->
                                      Boolean.TRUE.equals(r.getActive()) && ids.contains(r.getId()))
                              .toList();
                        }
                        case "findByCodeInAndActiveTrue" -> {
                          List<String> codes = (List<String>) args[0];
                          yield store.values().stream()
                              .filter(
                                  r ->
                                      Boolean.TRUE.equals(r.getActive())
                                          && codes.stream()
                                              .anyMatch(c -> c.equalsIgnoreCase(r.getCode())))
                              .toList();
                        }
                        case "existsByCode" ->
                            store.values().stream()
                                .anyMatch(r -> ((String) args[0]).equalsIgnoreCase(r.getCode()));
                        case "existsByName" ->
                            store.values().stream()
                                .anyMatch(r -> ((String) args[0]).equalsIgnoreCase(r.getName()));
                        case "findAll" -> new ArrayList<>(store.values());
                        case "save" -> {
                          RoleDocument doc = (RoleDocument) args[0];
                          store.put(doc.getId(), doc);
                          yield doc;
                        }
                        case "saveAll" -> {
                          List<RoleDocument> docs = new ArrayList<>();
                          for (Object item : (Iterable<?>) args[0]) {
                            RoleDocument doc = (RoleDocument) item;
                            store.put(doc.getId(), doc);
                            savedBatch.add(doc);
                            docs.add(doc);
                          }
                          yield docs;
                        }
                        default -> throw new UnsupportedOperationException(method.getName());
                      });

      PermissionCatalogRepository catalogRepo =
          (PermissionCatalogRepository)
              Proxy.newProxyInstance(
                  PermissionCatalogRepository.class.getClassLoader(),
                  new Class<?>[] {PermissionCatalogRepository.class},
                  (proxy, method, args) ->
                      switch (method.getName()) {
                        case "findByResourceAndActionAndScope" ->
                            Optional.of(PermissionCatalogDocument.builder().build());
                        case "save" -> args[0];
                        default -> throw new UnsupportedOperationException(method.getName());
                      });

      this.service = new RoleService(repo, new PermissionCatalogService(catalogRepo));
    }
  }

  @Test
  void findPermissionsByRoleCodesNormalizesAndMergesWidestScopeAcrossRoles() {
    RoleDocument owner =
        RoleDocument.builder()
            .id("rol_owner")
            .code("OWNER")
            .active(true)
            .type(RoleType.SYSTEM)
            .permissions(
                List.of(
                    PermissionEntry.builder()
                        .resource("Properties")
                        .action("READ")
                        .scope(ScopeType.OWN)
                        .accessType(AccessType.RBAC)
                        .build()))
            .build();
    RoleDocument agent =
        RoleDocument.builder()
            .id("rol_agent")
            .code("AGENT")
            .active(true)
            .type(RoleType.SYSTEM)
            .permissions(
                List.of(
                    PermissionEntry.builder()
                        .resource("properties")
                        .action("read")
                        .scope(ScopeType.ASSIGNED)
                        .accessType(AccessType.RBAC)
                        .build(),
                    PermissionEntry.builder()
                        .resource("visits")
                        .action("create")
                        .scope(ScopeType.ASSIGNED)
                        .accessType(AccessType.RBAC)
                        .build()))
            .build();

    Fixture fixture = new Fixture(owner, agent);
    List<PermissionEntry> result =
        fixture.service.findPermissionsByRoleCodes("[ROLE_owner, AGENT, owner, ]");

    assertEquals(2, result.size());
    PermissionEntry propRead =
        result.stream().filter(p -> "properties".equals(p.getResource())).findFirst().orElseThrow();
    assertEquals("read", propRead.getAction());
    assertEquals(ScopeType.ASSIGNED, propRead.getScope());
  }

  @Test
  void areRolesValidSupportsBothIdsAndNormalizedCodes() {
    RoleDocument agent =
        RoleDocument.builder()
            .id("rol_agent")
            .code("AGENT")
            .active(true)
            .type(RoleType.SYSTEM)
            .build();

    Fixture fixture = new Fixture(agent);

    assertTrue(fixture.service.areRolesValid(List.of("ROLE_agent", "rol_agent")));
    assertFalse(fixture.service.areRolesValid(List.of("AGENT", "")));
    assertFalse(fixture.service.areRolesValid(List.of()));
  }

  @Test
  void findByIdsMergesResultsByIdAndCodeWithoutDuplicates() {
    RoleDocument owner =
        RoleDocument.builder()
            .id("rol_owner")
            .code("OWNER")
            .active(true)
            .type(RoleType.SYSTEM)
            .build();

    Fixture fixture = new Fixture(owner);
    List<RoleResponse> roles = fixture.service.findByIds(List.of("rol_owner", "OWNER"));

    assertEquals(1, roles.size());
    assertEquals("rol_owner", roles.get(0).id());
    assertEquals("OWNER", roles.get(0).code());
  }

  @Test
  void updateMatrixPersistsNormalizedChangesPreservesUntouchedModulesAndReflectsForAdmin() {
    RoleDocument admin =
        RoleDocument.builder()
            .id("rol_admin")
            .code("ADMIN")
            .name("Administrador")
            .active(true)
            .type(RoleType.SYSTEM)
            .version(1)
            .permissions(
                new ArrayList<>(
                    List.of(
                        PermissionEntry.builder()
                            .resource("users")
                            .action("read")
                            .scope(ScopeType.ANY)
                            .accessType(AccessType.MAC)
                            .build(),
                        PermissionEntry.builder()
                            .resource("audit")
                            .action("read")
                            .scope(ScopeType.ANY)
                            .accessType(AccessType.MAC)
                            .build(),
                        PermissionEntry.builder()
                            .resource("properties")
                            .action("read")
                            .scope(ScopeType.ANY)
                            .accessType(AccessType.MAC)
                            .build(),
                        PermissionEntry.builder()
                            .resource("properties")
                            .action("delete")
                            .scope(ScopeType.ANY)
                            .accessType(AccessType.MAC)
                            .build())))
            .build();

    Fixture fixture = new Fixture(admin);

    // Revoke properties:delete from ADMIN via matrix update (with uppercase & duplicate actions)
    RoleMatrixBatchUpdateRequest request =
        new RoleMatrixBatchUpdateRequest(
            List.of(
                new RoleMatrixRowUpdate(
                    "rol_admin",
                    List.of(
                        new RoleModuleAccessUpdate(
                            "Properties",
                            AccessType.MAC,
                            List.of("READ", "read"),
                            ScopeType.ASSIGNED)))));

    RoleMatrixResponse matrix = fixture.service.updateMatrix(request);

    assertEquals(1, fixture.savedBatch.size());
    assertEquals(2, admin.getVersion());

    // Untouched modules (users, audit) preserved, properties updated without duplicates
    List<PermissionEntry> effectiveAdmin = fixture.service.findPermissionsByRoleCodes("ADMIN");
    assertEquals(3, effectiveAdmin.size());
    assertTrue(
        effectiveAdmin.stream()
            .noneMatch(
                p -> "properties".equals(p.getResource()) && "delete".equals(p.getAction())));
    PermissionEntry propRead =
        effectiveAdmin.stream()
            .filter(p -> "properties".equals(p.getResource()) && "read".equals(p.getAction()))
            .findFirst()
            .orElseThrow();
    assertEquals(ScopeType.ASSIGNED, propRead.getScope());
    assertEquals(List.of("read"), matrix.roles().get(0).moduleAccess().get("properties").actions());
  }

  @Test
  void updateMatrixRejectsInvalidActionsAndMissingRolesWithoutPartialSave() {
    RoleDocument agent =
        RoleDocument.builder()
            .id("rol_agent")
            .code("AGENT")
            .active(true)
            .type(RoleType.SYSTEM)
            .version(1)
            .permissions(new ArrayList<>())
            .build();
    Fixture fixture = new Fixture(agent);

    RoleMatrixBatchUpdateRequest invalidActionReq =
        new RoleMatrixBatchUpdateRequest(
            List.of(
                new RoleMatrixRowUpdate(
                    "rol_agent",
                    List.of(
                        new RoleModuleAccessUpdate(
                            "properties", AccessType.RBAC, List.of("execute"), ScopeType.ANY)))));
    assertThrows(ValidationException.class, () -> fixture.service.updateMatrix(invalidActionReq));
    assertTrue(fixture.savedBatch.isEmpty());

    RoleMatrixBatchUpdateRequest twoRowsSecondMissing =
        new RoleMatrixBatchUpdateRequest(
            List.of(
                new RoleMatrixRowUpdate(
                    "rol_agent",
                    List.of(
                        new RoleModuleAccessUpdate(
                            "properties", AccessType.RBAC, List.of("read"), ScopeType.OWN))),
                new RoleMatrixRowUpdate("rol_non_existent", List.of())));
    assertThrows(
        ResourceNotFoundException.class, () -> fixture.service.updateMatrix(twoRowsSecondMissing));
    assertTrue(fixture.savedBatch.isEmpty());
  }

  @Test
  void assignPermissionNormalizesAndRejectsInvalidActions() {
    RoleDocument agent =
        RoleDocument.builder()
            .id("rol_agent")
            .code("AGENT")
            .active(true)
            .type(RoleType.SYSTEM)
            .version(1)
            .permissions(new ArrayList<>())
            .build();
    Fixture fixture = new Fixture(agent);

    RoleResponse updated =
        fixture.service.assignPermission(
            "rol_agent", new PermissionRequest(" Properties ", " UPDATE ", ScopeType.ASSIGNED));

    assertEquals(1, updated.permissions().size());
    assertEquals("properties", updated.permissions().get(0).getResource());
    assertEquals("update", updated.permissions().get(0).getAction());

    assertThrows(
        ValidationException.class,
        () ->
            fixture.service.assignPermission(
                "rol_agent", new PermissionRequest("properties", "drop", ScopeType.ANY)));
  }

  @Test
  void createAcceptsLoginActionOnlyForAuthResource() {
    Fixture fixture = new Fixture();

    RoleResponse created =
        fixture.service.create(
            new CreateRoleRequest(
                "supervisor",
                "Supervisor",
                "Supervisión operativa",
                List.of(
                    new PermissionRequest(" AUTH ", " Login ", ScopeType.ANY),
                    new PermissionRequest("users", "read", ScopeType.ASSIGNED))));

    assertEquals("SUPERVISOR", created.code());
    assertTrue(
        created.permissions().stream()
            .anyMatch(p -> "auth".equals(p.getResource()) && "login".equals(p.getAction())));

    ValidationException ex =
        assertThrows(
            ValidationException.class,
            () ->
                fixture.service.create(
                    new CreateRoleRequest(
                        "auditor_x",
                        "Auditor X",
                        "Login fuera de auth",
                        List.of(new PermissionRequest("users", "login", ScopeType.ANY)))));
    assertTrue(ex.getMessage().contains("'login' only for 'auth'"));
  }

  @Test
  void updateMatrixAllowsEditingAdminWithoutAuditUnderSegregationOfDuties() {
    // Mirrors the live data: ADMIN holds auth/users/properties, audit lives in OSI
    RoleDocument admin =
        RoleDocument.builder()
            .id("rol_admin")
            .code("ADMIN")
            .active(true)
            .type(RoleType.SYSTEM)
            .version(1)
            .permissions(
                new ArrayList<>(
                    List.of(
                        permission("auth", "login", ScopeType.ANY),
                        permission("users", "read", ScopeType.ANY),
                        permission("users", "create", ScopeType.ANY),
                        permission("properties", "read", ScopeType.ANY))))
            .build();
    RoleDocument agent =
        RoleDocument.builder()
            .id("rol_agent")
            .code("AGENT")
            .active(true)
            .type(RoleType.SYSTEM)
            .version(1)
            .permissions(new ArrayList<>())
            .build();
    Fixture fixture = new Fixture(admin, agent);

    fixture.service.updateMatrix(
        new RoleMatrixBatchUpdateRequest(
            List.of(
                new RoleMatrixRowUpdate(
                    "rol_admin",
                    List.of(
                        new RoleModuleAccessUpdate(
                            "properties",
                            AccessType.MAC,
                            List.of("read", "update"),
                            ScopeType.ANY))),
                new RoleMatrixRowUpdate(
                    "rol_agent",
                    List.of(
                        new RoleModuleAccessUpdate(
                            "visits", AccessType.RBAC, List.of("read"), ScopeType.ASSIGNED))))));

    assertEquals(2, fixture.savedBatch.size());
    assertTrue(
        admin.getPermissions().stream()
            .anyMatch(p -> "auth".equals(p.getResource()) && "login".equals(p.getAction())));
    assertTrue(
        admin.getPermissions().stream()
            .anyMatch(p -> "properties".equals(p.getResource()) && "update".equals(p.getAction())));
  }

  @Test
  void updateMatrixRejectsStrippingOrNarrowingCurrentCorePermissionsOfReservedRoles() {
    RoleDocument admin =
        RoleDocument.builder()
            .id("rol_admin")
            .code("ADMIN")
            .active(true)
            .type(RoleType.SYSTEM)
            .version(1)
            .permissions(
                new ArrayList<>(
                    List.of(
                        permission("users", "read", ScopeType.ANY),
                        permission("audit", "read", ScopeType.ANY))))
            .build();
    RoleDocument osi =
        RoleDocument.builder()
            .id("rol_osi")
            .code("OSI")
            .active(true)
            .type(RoleType.SYSTEM)
            .version(1)
            .permissions(
                new ArrayList<>(
                    List.of(
                        permission("roles", "read", ScopeType.ANY),
                        permission("roles", "update", ScopeType.ANY))))
            .build();
    Fixture fixture = new Fixture(admin, osi);

    RoleMatrixBatchUpdateRequest stripAudit =
        matrixUpdate("rol_admin", "audit", List.of(), ScopeType.ANY);
    ValidationException stripped =
        assertThrows(ValidationException.class, () -> fixture.service.updateMatrix(stripAudit));
    assertTrue(stripped.getMessage().contains("'audit:read'"));

    RoleMatrixBatchUpdateRequest narrowUsers =
        matrixUpdate("rol_admin", "users", List.of("read"), ScopeType.OWN);
    ValidationException narrowed =
        assertThrows(ValidationException.class, () -> fixture.service.updateMatrix(narrowUsers));
    assertTrue(narrowed.getMessage().contains("'users:read'"));

    RoleMatrixBatchUpdateRequest stripOsiRolesUpdate =
        matrixUpdate("rol_osi", "roles", List.of("read"), ScopeType.ANY);
    assertThrows(
        ValidationException.class, () -> fixture.service.updateMatrix(stripOsiRolesUpdate));

    assertTrue(fixture.savedBatch.isEmpty());
  }

  private static PermissionEntry permission(String resource, String action, ScopeType scope) {
    return PermissionEntry.builder()
        .resource(resource)
        .action(action)
        .scope(scope)
        .accessType(AccessType.RBAC)
        .build();
  }

  private static RoleMatrixBatchUpdateRequest matrixUpdate(
      String roleId, String resource, List<String> actions, ScopeType scope) {
    return new RoleMatrixBatchUpdateRequest(
        List.of(
            new RoleMatrixRowUpdate(
                roleId,
                List.of(new RoleModuleAccessUpdate(resource, AccessType.RBAC, actions, scope)))));
  }
}
