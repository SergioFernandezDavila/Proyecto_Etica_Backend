package com.inmobiliaria.user_service.service;

import static org.junit.jupiter.api.Assertions.*;

import com.inmobiliaria.user_service.client.AccessControlClient;
import com.inmobiliaria.user_service.client.AccessControlClient.EffectivePermissionDto;
import com.inmobiliaria.user_service.client.AccessControlClient.ExternalRoleResponse;
import com.inmobiliaria.user_service.client.IdentityClient;
import com.inmobiliaria.user_service.domain.AdminDocument;
import com.inmobiliaria.user_service.domain.PersonDocument;
import com.inmobiliaria.user_service.dto.response.PersonResponse;
import com.inmobiliaria.user_service.exception.AccessDeniedException;
import com.inmobiliaria.user_service.exception.ResourceNotFoundException;
import com.inmobiliaria.user_service.exception.ValidationException;
import com.inmobiliaria.user_service.repository.AuditLogRepository;
import com.inmobiliaria.user_service.repository.PersonRepository;
import com.inmobiliaria.user_service.security.PermissionEvaluatorService;
import com.inmobiliaria.user_service.security.ScopeType;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class PersonServiceRoleTest {

  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  private void authenticate(String userId, String role) {
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
  }

  private static class Fixture {
    final List<Object[]> identityAssignCalls = new ArrayList<>();
    int permissionsFetchCount = 0;
    final PermissionEvaluatorService permEvaluator;
    final PersonService service;

    Fixture(
        PersonDocument person,
        List<ExternalRoleResponse> acRoles,
        List<EffectivePermissionDto> effectivePermissions) {
      PersonRepository personRepo =
          (PersonRepository)
              Proxy.newProxyInstance(
                  PersonRepository.class.getClassLoader(),
                  new Class<?>[] {PersonRepository.class},
                  (proxy, method, args) ->
                      switch (method.getName()) {
                        case "findById", "findByAuthUserId" -> Optional.ofNullable(person);
                        case "save" -> args[0];
                        default -> throw new UnsupportedOperationException(method.getName());
                      });

      AccessControlClient acClient =
          (AccessControlClient)
              Proxy.newProxyInstance(
                  AccessControlClient.class.getClassLoader(),
                  new Class<?>[] {AccessControlClient.class},
                  (proxy, method, args) ->
                      switch (method.getName()) {
                        case "findByIds" -> acRoles;
                        case "getMyPermissions" -> {
                          permissionsFetchCount++;
                          yield effectivePermissions;
                        }
                        default -> throw new UnsupportedOperationException(method.getName());
                      });

      IdentityClient idClient =
          (IdentityClient)
              Proxy.newProxyInstance(
                  IdentityClient.class.getClassLoader(),
                  new Class<?>[] {IdentityClient.class},
                  (proxy, method, args) -> {
                    if ("assignRole".equals(method.getName())) {
                      identityAssignCalls.add(args);
                      return null;
                    }
                    throw new UnsupportedOperationException(method.getName());
                  });

      AuditLogRepository auditRepo =
          (AuditLogRepository)
              Proxy.newProxyInstance(
                  AuditLogRepository.class.getClassLoader(),
                  new Class<?>[] {AuditLogRepository.class},
                  (proxy, method, args) -> args[0]);

      this.permEvaluator = new PermissionEvaluatorService(acClient);
      this.service =
          new PersonService(personRepo, acClient, idClient, auditRepo, this.permEvaluator);
    }
  }

  @Test
  void assignRolesRejectsNullEmptyBlankAndUnknownRoles() {
    authenticate("OSI-1", "OSI");
    AdminDocument person =
        AdminDocument.builder()
            .id("per-1")
            .authUserId("ADM-1")
            .firstName("Ana")
            .lastName("Perez")
            .build();
    Fixture fixture =
        new Fixture(
            person,
            List.of(),
            List.of(new EffectivePermissionDto("users", "update", "ANY", "RBAC")));

    assertThrows(
        ValidationException.class, () -> fixture.service.assignRoles("per-1", null, false));
    assertThrows(
        ValidationException.class, () -> fixture.service.assignRoles("per-1", List.of(), false));
    assertThrows(
        ValidationException.class,
        () -> fixture.service.assignRoles("per-1", Arrays.asList("rol_admin", null), false));
    assertThrows(
        ResourceNotFoundException.class,
        () -> fixture.service.assignRoles("per-1", List.of("NON_EXISTENT"), false));
  }

  @Test
  void assignRolesNormalizesDeduplicatesPersistsAndSyncsWithIdentity() {
    authenticate("OSI-1", "OSI");
    AdminDocument person =
        AdminDocument.builder()
            .id("per-1")
            .authUserId("ADM-1")
            .firstName("Ana")
            .lastName("Perez")
            .roleIds(List.of("rol_agent"))
            .build();

    Fixture fixture =
        new Fixture(
            person,
            List.of(
                new ExternalRoleResponse("rol_admin", "ADMIN", "Admin", "SYSTEM", true),
                new ExternalRoleResponse("rol_custom", "SUPERVISOR", "Supervisor", "CUSTOM", true)),
            List.of(new EffectivePermissionDto("users", "update", "ANY", "RBAC")));

    PersonResponse response =
        fixture.service.assignRoles("per-1", List.of("ADMIN", "rol_admin", "SUPERVISOR"), false);

    assertEquals(List.of("rol_admin", "rol_custom"), response.roleIds());
    assertTrue(response.customRole());
    assertEquals(1, fixture.identityAssignCalls.size());
    assertEquals("ADM-1", fixture.identityAssignCalls.get(0)[0]);
    assertEquals(
        new IdentityClient.AssignRoleRequest(List.of("rol_admin", "rol_custom")),
        fixture.identityAssignCalls.get(0)[1]);
    assertEquals("user-service", fixture.identityAssignCalls.get(0)[2]);
  }

  @Test
  void assignRolesSkipsIdentitySyncWhenOriginatedFromIdentityService() {
    authenticate("OSI-1", "OSI");
    AdminDocument person =
        AdminDocument.builder()
            .id("per-2")
            .authUserId("USR-2")
            .firstName("Luis")
            .lastName("Gomez")
            .build();

    Fixture fixture =
        new Fixture(
            person,
            List.of(new ExternalRoleResponse("rol_agent", "AGENT", "Agent", "SYSTEM", true)),
            List.of(new EffectivePermissionDto("users", "update", "ANY", "RBAC")));

    PersonResponse response =
        fixture.service.assignRolesByAuthUserId("USR-2", List.of("rol_agent"), false, false);

    assertEquals(List.of("rol_agent"), response.roleIds());
    assertFalse(response.customRole());
    assertTrue(fixture.identityAssignCalls.isEmpty());
  }

  @Test
  void permissionEvaluatorCachesAndEnforcesScopeType() {
    authenticate("AGT-1", "AGENT");
    AdminDocument otherPerson =
        AdminDocument.builder()
            .id("per-9")
            .authUserId("USR-9")
            .assignedAgentId("AGT-OTHER")
            .firstName("Mario")
            .lastName("Lopez")
            .build();

    Fixture fixture =
        new Fixture(
            otherPerson,
            List.of(new ExternalRoleResponse("rol_agent", "AGENT", "Agent", "SYSTEM", true)),
            List.of(
                new EffectivePermissionDto("users", "read", "ASSIGNED", "RBAC"),
                new EffectivePermissionDto("users", "delete", "NONE", "RBAC")));

    assertTrue(fixture.permEvaluator.has("users", "read"));
    assertEquals(ScopeType.ASSIGNED, fixture.permEvaluator.getScope("users", "read"));
    assertFalse(fixture.permEvaluator.has("users", "delete"));
    assertEquals(1, fixture.permissionsFetchCount);

    assertThrows(AccessDeniedException.class, () -> fixture.service.findById("per-9"));
  }
}
