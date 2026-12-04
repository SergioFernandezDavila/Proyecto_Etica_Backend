package com.inmobiliaria.access_control_service.security;

import com.inmobiliaria.access_control_service.domain.PermissionEntry;
import com.inmobiliaria.access_control_service.service.RoleService;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component("perm")
@RequiredArgsConstructor
public class PermissionEvaluatorService {

  private final RoleService roleService;

  public boolean has(String resource, String action) {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !auth.isAuthenticated() || auth.getAuthorities() == null) {
      return false;
    }

    String rolesCsv =
        auth.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .map(r -> r.replace("ROLE_", ""))
            .collect(Collectors.joining(","));

    List<PermissionEntry> permissions = roleService.findPermissionsByRoleCodes(rolesCsv);
    return permissions.stream()
        .anyMatch(
            p ->
                resource.equalsIgnoreCase(p.getResource())
                    && action.equalsIgnoreCase(p.getAction()));
  }
}
