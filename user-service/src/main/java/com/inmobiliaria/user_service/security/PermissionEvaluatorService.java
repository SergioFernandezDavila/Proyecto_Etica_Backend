package com.inmobiliaria.user_service.security;

import com.inmobiliaria.user_service.client.AccessControlClient;
import com.inmobiliaria.user_service.client.AccessControlClient.EffectivePermissionDto;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Slf4j
@Component("perm")
@RequiredArgsConstructor
public class PermissionEvaluatorService {

  private static final long CACHE_TTL_MS = 15_000L;

  private final AccessControlClient accessControlClient;
  private final Map<String, CachedPermissions> permissionsCache = new ConcurrentHashMap<>();

  private record CachedPermissions(long timestamp, List<EffectivePermissionDto> permissions) {
    boolean isValid() {
      return System.currentTimeMillis() - timestamp < CACHE_TTL_MS;
    }
  }

  /** Verifica si el usuario actual tiene permiso para realizar una acción sobre un recurso. */
  public boolean has(String resource, String action) {
    return getScope(resource, action) != ScopeType.NONE;
  }

  /** Obtiene el ScopeType más amplio para el recurso y acción dados. */
  public ScopeType getScope(String resource, String action) {
    if (isInternalCall()) {
      return ScopeType.ANY;
    }

    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null || !authentication.isAuthenticated()) {
      return ScopeType.NONE;
    }

    if (hasSystemRole(authentication)) {
      return ScopeType.ANY;
    }

    List<EffectivePermissionDto> permissions = getEffectivePermissions(authentication);
    ScopeType maxScope = ScopeType.NONE;
    for (EffectivePermissionDto p : permissions) {
      if (p != null
          && resource.equalsIgnoreCase(p.resource())
          && action.equalsIgnoreCase(p.action())) {
        ScopeType current = ScopeType.fromString(p.scope());
        if (current.isWiderThan(maxScope)) {
          maxScope = current;
        }
      }
    }
    return maxScope;
  }

  /** Retorna el ID del usuario autenticado en el contexto de seguridad. */
  public String getCurrentUserId() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null
        || !authentication.isAuthenticated()
        || authentication.getPrincipal() == null) {
      return null;
    }
    return authentication.getPrincipal().toString();
  }

  /** Verifica si la petición actual tiene el header X-Internal-Call con valor "true". */
  public boolean isInternalCall() {
    RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
    if (requestAttributes instanceof ServletRequestAttributes servletRequestAttributes) {
      HttpServletRequest request = servletRequestAttributes.getRequest();
      return "true".equalsIgnoreCase(request.getHeader("X-Internal-Call"));
    }
    return false;
  }

  private boolean hasSystemRole(Authentication authentication) {
    return authentication.getAuthorities() != null
        && authentication.getAuthorities().stream()
            .anyMatch(a -> "ROLE_SYSTEM".equalsIgnoreCase(a.getAuthority()));
  }

  private List<EffectivePermissionDto> getEffectivePermissions(Authentication authentication) {
    String userId = getCurrentUserId();
    if (userId == null || userId.isBlank()) {
      return Collections.emptyList();
    }

    String rolesKey =
        authentication.getAuthorities().stream()
            .map(
                a -> {
                  String auth = a.getAuthority();
                  return auth.startsWith("ROLE_") ? auth.substring(5) : auth;
                })
            .filter(r -> !r.isBlank())
            .distinct()
            .collect(Collectors.joining(","));

    if (rolesKey.isBlank()) {
      return Collections.emptyList();
    }

    String cacheKey = userId + "|" + rolesKey;
    CachedPermissions cached = permissionsCache.get(cacheKey);
    if (cached != null && cached.isValid()) {
      return cached.permissions();
    }

    try {
      List<EffectivePermissionDto> fetched = accessControlClient.getMyPermissions(userId, rolesKey);
      if (fetched == null) {
        fetched = Collections.emptyList();
      }
      permissionsCache.put(cacheKey, new CachedPermissions(System.currentTimeMillis(), fetched));
      return fetched;
    } catch (Exception ex) {
      log.error(
          "Error al consultar permisos efectivos en access-control-service para usuario {} con roles {}: {}",
          userId,
          rolesKey,
          ex.getMessage());
      return Collections.emptyList();
    }
  }
}
