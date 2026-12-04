package com.inmobiliaria.identity_service.security;

import com.inmobiliaria.identity_service.client.RoleFeignClient;
import com.inmobiliaria.identity_service.dto.response.ExternalPermissionResponse;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Slf4j
@Component("perm")
@RequiredArgsConstructor
public class PermissionEvaluatorService {

  private final RoleFeignClient roleFeignClient;

  public boolean has(String resource, String action) {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !auth.isAuthenticated() || auth.getAuthorities() == null) {
      return false;
    }

    String rolesCsv =
        auth.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .map(r -> r.replace("ROLE_", ""))
            .filter(r -> !r.isBlank())
            .collect(Collectors.joining(","));

    if (rolesCsv.isBlank()) {
      return false;
    }

    try {
      List<ExternalPermissionResponse> permissions =
          roleFeignClient.getPermissionsByRoles(rolesCsv);
      if (permissions == null) {
        return false;
      }
      return permissions.stream()
          .anyMatch(
              p -> resource.equalsIgnoreCase(p.resource()) && action.equalsIgnoreCase(p.action()));
    } catch (Exception ex) {
      log.error(
          "Error al consultar permisos en access-control-service para roles {}: {}",
          rolesCsv,
          ex.getMessage());
      return false;
    }
  }
}
