package com.inmobiliaria.identity_service.client;

import com.inmobiliaria.identity_service.dto.response.ExternalPermissionResponse;
import com.inmobiliaria.identity_service.dto.response.ExternalRoleResponse;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "access-control-service")
public interface RoleFeignClient {

  @GetMapping("/roles/list")
  List<ExternalRoleResponse> findByIds(@RequestParam("ids") List<String> ids);

  @GetMapping("/roles/validate")
  Boolean validateRoleIds(@RequestParam("ids") List<String> ids);

  @GetMapping("/roles/me/permissions")
  List<ExternalPermissionResponse> getPermissionsByRoles(
      @RequestHeader("X-Auth-User-Id") String userId,
      @RequestHeader("X-Auth-Roles") String rolesHeader);
}
