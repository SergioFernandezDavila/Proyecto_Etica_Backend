package com.inmobiliaria.api_gateway.service;

import com.inmobiliaria.api_gateway.config.InternalProperties;
import com.inmobiliaria.api_gateway.dto.ApiResponse;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Evaluates module and action permissions for every request routed through the API Gateway against
 * the centralized role-permission matrix in {@code access-control-service}. Any route without an
 * explicit rule is denied by default (fail-closed).
 */
@Slf4j
@Service
public class PermissionService {

  public static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";
  private static final long CACHE_TTL_MS = 15_000L;

  private final WebClient webClient;
  private final InternalProperties internalProperties;
  private final AntPathMatcher pathMatcher = new AntPathMatcher();
  private final Map<String, CachedPermissions> permissionsCache = new ConcurrentHashMap<>();

  public PermissionService(
      WebClient.Builder webClientBuilder,
      InternalProperties internalProperties,
      @Value("${app.access-control.url:http://ACCESS-CONTROL-SERVICE}") String accessControlUrl) {
    this.webClient = webClientBuilder.baseUrl(accessControlUrl).build();
    this.internalProperties = internalProperties;
  }

  public record PermissionEntryDto(
      String resource, String action, String scope, String accessType) {}

  public record PermissionCheckResult(
      boolean allowed, String reason, String module, String action) {
    public static PermissionCheckResult allowed(String module, String action) {
      return new PermissionCheckResult(true, null, module, action);
    }

    public static PermissionCheckResult denied(String reason, String module, String action) {
      return new PermissionCheckResult(false, reason, module, action);
    }
  }

  public record RouteRule(
      HttpMethod method, String pattern, String module, String action, boolean authenticatedOnly) {
    static RouteRule authenticatedOnly(HttpMethod method, String pattern) {
      return new RouteRule(method, pattern, null, null, true);
    }

    static RouteRule of(HttpMethod method, String pattern, String module, String action) {
      return new RouteRule(method, pattern, module, action, false);
    }

    static RouteRule crud(String pattern, String module) {
      return new RouteRule(null, pattern, module, null, false);
    }
  }

  private record CachedPermissions(long timestamp, List<PermissionEntryDto> permissions) {
    boolean isValid() {
      return System.currentTimeMillis() - timestamp < CACHE_TTL_MS;
    }
  }

  private static final List<RouteRule> ROUTE_RULES =
      List.of(
          // 1. Authenticated self-service endpoints (explicitly allowed for any valid JWT)
          RouteRule.authenticatedOnly(HttpMethod.GET, "/api/v1/roles/me/permissions"),
          RouteRule.authenticatedOnly(HttpMethod.POST, "/api/v1/auth/change-password"),
          RouteRule.authenticatedOnly(HttpMethod.POST, "/api/v1/auth/2fa/setup"),
          RouteRule.authenticatedOnly(HttpMethod.POST, "/api/v1/auth/2fa/confirm"),
          RouteRule.authenticatedOnly(HttpMethod.POST, "/api/v1/auth/2fa/disable"),
          RouteRule.authenticatedOnly(HttpMethod.GET, "/api/v1/notifications/in-app"),
          RouteRule.authenticatedOnly(HttpMethod.GET, "/api/v1/notifications/in-app/**"),
          RouteRule.authenticatedOnly(HttpMethod.PUT, "/api/v1/notifications/in-app/*/read"),

          // 2. Audit endpoints across services -> module "audit"
          RouteRule.crud("/api/v1/roles/audit", "audit"),
          RouteRule.crud("/api/v1/roles/audit/**", "audit"),
          RouteRule.crud("/api/v1/users/audit", "audit"),
          RouteRule.crud("/api/v1/users/audit/**", "audit"),
          RouteRule.crud("/api/v1/properties/audit", "audit"),
          RouteRule.crud("/api/v1/properties/audit/**", "audit"),
          RouteRule.crud("/api/v1/persons/audit", "audit"),
          RouteRule.crud("/api/v1/persons/audit/**", "audit"),

          // 3. Reports & dashboard endpoints -> module "reports"
          RouteRule.crud("/api/v1/reports", "reports"),
          RouteRule.crud("/api/v1/reports/**", "reports"),
          RouteRule.of(HttpMethod.GET, "/api/v1/properties/reporte-gerencial", "reports", "read"),
          RouteRule.of(HttpMethod.GET, "/api/v1/properties/metrics/**", "reports", "read"),
          RouteRule.of(HttpMethod.GET, "/api/v1/operations/reports/**", "reports", "read"),
          RouteRule.of(HttpMethod.GET, "/api/v1/dashboard/**", "reports", "read"),
          RouteRule.of(HttpMethod.GET, "/api/v1/vehicles/usage-report", "reports", "read"),
          RouteRule.of(HttpMethod.GET, "/api/v1/vehicles/usage-report/**", "reports", "read"),

          // 4. Specific action overrides for properties & documents
          RouteRule.of(HttpMethod.POST, "/api/v1/properties/*/generate-pdf", "properties", "read"),
          RouteRule.of(HttpMethod.POST, "/api/v1/properties/*/send-pdf", "properties", "read"),
          RouteRule.of(
              HttpMethod.POST, "/api/v1/properties/*/reincorporate", "properties", "create"),
          RouteRule.of(HttpMethod.POST, "/api/v1/properties/*/retirar", "properties", "delete"),
          RouteRule.of(HttpMethod.POST, "/api/v1/documents/*/refresh-url", "properties", "read"),

          // 5. Auth administrative endpoints
          RouteRule.of(HttpMethod.POST, "/api/v1/auth/resend-temp-password", "users", "update"),

          // 6. Users, roles, permissions, persons -> module "users"
          RouteRule.crud("/api/v1/users", "users"),
          RouteRule.crud("/api/v1/users/**", "users"),
          RouteRule.crud("/api/v1/roles", "users"),
          RouteRule.crud("/api/v1/roles/**", "users"),
          RouteRule.crud("/api/v1/permissions", "users"),
          RouteRule.crud("/api/v1/permissions/**", "users"),
          RouteRule.crud("/api/v1/persons", "users"),
          RouteRule.crud("/api/v1/persons/**", "users"),
          RouteRule.crud("/api/v1/buscadores", "users"),
          RouteRule.crud("/api/v1/buscadores/**", "users"),

          // 7. Properties, documents, catalogs, favorites -> module "properties"
          RouteRule.crud("/api/v1/properties", "properties"),
          RouteRule.crud("/api/v1/properties/**", "properties"),
          RouteRule.crud("/api/v1/documents", "properties"),
          RouteRule.crud("/api/v1/documents/**", "properties"),
          RouteRule.of(HttpMethod.GET, "/api/v1/catalogos/**", "properties", "read"),
          RouteRule.of(null, "/api/v1/favoritos", "properties", "read"),
          RouteRule.of(null, "/api/v1/favoritos/**", "properties", "read"),

          // 8. Visits, calendar, reassignments, availability, alerts -> module "visits"
          RouteRule.crud("/api/v1/calendar", "visits"),
          RouteRule.crud("/api/v1/calendar/**", "visits"),
          RouteRule.crud("/api/v1/visits", "visits"),
          RouteRule.crud("/api/v1/visits/**", "visits"),
          RouteRule.crud("/api/v1/visit-requests", "visits"),
          RouteRule.crud("/api/v1/visit-requests/**", "visits"),
          RouteRule.crud("/api/v1/reassignments", "visits"),
          RouteRule.crud("/api/v1/reassignments/**", "visits"),
          RouteRule.crud("/api/v1/agents/**", "visits"),
          RouteRule.crud("/api/v1/availability-templates/**", "visits"),
          RouteRule.crud("/api/v1/alertas/**", "visits"),

          // 9. Vehicles -> module "vehicles"
          RouteRule.crud("/api/v1/vehicles", "vehicles"),
          RouteRule.crud("/api/v1/vehicles/**", "vehicles"),

          // 10. Operations -> module "operations"
          RouteRule.crud("/api/v1/operations", "operations"),
          RouteRule.crud("/api/v1/operations/**", "operations"),

          // 11. Contracts -> module "contracts"
          RouteRule.crud("/api/v1/contracts/**", "contracts"),

          // 12. Notifications -> module "notifications"
          RouteRule.crud("/api/v1/notifications", "notifications"),
          RouteRule.crud("/api/v1/notifications/**", "notifications"));

  /** Resolves the route rule for the given HTTP method and request path. */
  public RouteRule resolveRule(HttpMethod method, String rawPath) {
    if (method == null || rawPath == null || rawPath.isBlank()) {
      return null;
    }
    String path = normalizePath(rawPath);
    for (RouteRule rule : ROUTE_RULES) {
      if (rule.method() != null && !rule.method().equals(method)) {
        continue;
      }
      if (pathMatcher.match(rule.pattern(), path)) {
        if (rule.authenticatedOnly()) {
          return rule;
        }
        String resolvedAction = rule.action() != null ? rule.action() : mapMethodToAction(method);
        if (resolvedAction == null) {
          return null;
        }
        return new RouteRule(method, rule.pattern(), rule.module(), resolvedAction, false);
      }
    }
    return null;
  }

  /**
   * Validates that the caller's roles grant access to the module and action required by the route.
   * Denies access if no rule exists for the route, if roles are missing, or if the matrix does not
   * grant the required module/action permission.
   */
  public Mono<PermissionCheckResult> checkPermission(
      String rolesHeader, HttpMethod method, String path) {
    RouteRule rule = resolveRule(method, path);
    if (rule == null) {
      log.warn("Denying request without permission rule: {} {}", method, path);
      return Mono.just(
          PermissionCheckResult.denied(
              "Acceso denegado: la ruta solicitada no cuenta con regla de autorización ("
                  + method
                  + " "
                  + path
                  + ")",
              null,
              null));
    }

    if (rule.authenticatedOnly()) {
      return Mono.just(PermissionCheckResult.allowed("auth", "read"));
    }

    if (rolesHeader == null || rolesHeader.isBlank()) {
      return Mono.just(
          PermissionCheckResult.denied(
              "Acceso denegado: usuario sin roles asignados para "
                  + rule.module()
                  + ":"
                  + rule.action(),
              rule.module(),
              rule.action()));
    }

    return fetchPermissionsForRoles(rolesHeader)
        .map(
            permissions -> {
              boolean hasPerm =
                  permissions.stream()
                      .anyMatch(
                          p ->
                              p.resource() != null
                                  && p.action() != null
                                  && p.resource().equalsIgnoreCase(rule.module())
                                  && p.action().equalsIgnoreCase(rule.action()));
              if (hasPerm) {
                return PermissionCheckResult.allowed(rule.module(), rule.action());
              }
              return PermissionCheckResult.denied(
                  "Acceso denegado: no tiene permiso para '"
                      + rule.module()
                      + ":"
                      + rule.action()
                      + "'",
                  rule.module(),
                  rule.action());
            });
  }

  /** Clears cached role permissions (e.g. after updating the role matrix). */
  public void evictCache() {
    permissionsCache.clear();
  }

  private Mono<List<PermissionEntryDto>> fetchPermissionsForRoles(String rolesHeader) {
    String cacheKey = rolesHeader.trim().toUpperCase();
    CachedPermissions cached = permissionsCache.get(cacheKey);
    if (cached != null && cached.isValid()) {
      return Mono.just(cached.permissions());
    }

    return webClient
        .get()
        .uri("/roles/me/permissions")
        .header("X-Auth-Roles", rolesHeader)
        .header(INTERNAL_TOKEN_HEADER, internalProperties.token())
        .retrieve()
        .bodyToMono(new ParameterizedTypeReference<ApiResponse<List<PermissionEntryDto>>>() {})
        .map(
            resp -> {
              List<PermissionEntryDto> perms =
                  (resp != null && resp.data() != null) ? resp.data() : Collections.emptyList();
              permissionsCache.put(
                  cacheKey, new CachedPermissions(System.currentTimeMillis(), perms));
              return perms;
            })
        .onErrorResume(
            ex -> {
              log.error(
                  "Error consultando permisos en access-control-service para roles [{}]: {}",
                  rolesHeader,
                  ex.getMessage());
              return Mono.just(Collections.emptyList());
            });
  }

  private String normalizePath(String rawPath) {
    if (rawPath.length() > 1 && rawPath.endsWith("/")) {
      return rawPath.substring(0, rawPath.length() - 1);
    }
    return rawPath;
  }

  private String mapMethodToAction(HttpMethod method) {
    if (HttpMethod.GET.equals(method) || HttpMethod.HEAD.equals(method)) {
      return "read";
    }
    if (HttpMethod.POST.equals(method)) {
      return "create";
    }
    if (HttpMethod.PUT.equals(method) || HttpMethod.PATCH.equals(method)) {
      return "update";
    }
    if (HttpMethod.DELETE.equals(method)) {
      return "delete";
    }
    return null;
  }
}
