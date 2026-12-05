package com.inmobiliaria.identity_service.security;

import static org.junit.jupiter.api.Assertions.*;

import com.inmobiliaria.identity_service.client.RoleFeignClient;
import com.inmobiliaria.identity_service.dto.response.ExternalPermissionResponse;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class PermissionEvaluatorServiceTest {

  @AfterEach
  void clearContext() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void evaluatesWidestScopeExcludesNoneAndCachesFifteenSeconds() {
    AtomicInteger calls = new AtomicInteger();
    RoleFeignClient client =
        (RoleFeignClient)
            Proxy.newProxyInstance(
                RoleFeignClient.class.getClassLoader(),
                new Class<?>[] {RoleFeignClient.class},
                (proxy, method, args) -> {
                  if ("getPermissionsByRoles".equals(method.getName())) {
                    calls.incrementAndGet();
                    return List.of(
                        new ExternalPermissionResponse("users", "read", "OWN", "RBAC"),
                        new ExternalPermissionResponse("users", "read", "ASSIGNED", "RBAC"),
                        new ExternalPermissionResponse("users", "delete", "NONE", "RBAC"));
                  }
                  throw new UnsupportedOperationException(method.getName());
                });

    PermissionEvaluatorService evaluator = new PermissionEvaluatorService(client);
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(
                "USR-10", null, List.of(new SimpleGrantedAuthority("ROLE_AGENT"))));

    assertTrue(evaluator.has("users", "read"));
    assertEquals(ScopeType.ASSIGNED, evaluator.getScope("users", "read"));
    assertFalse(evaluator.has("users", "delete"));
    assertEquals(ScopeType.NONE, evaluator.getScope("users", "delete"));
    assertEquals(1, calls.get());
  }
}
