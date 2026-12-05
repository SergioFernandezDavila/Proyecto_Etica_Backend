package com.inmobiliaria.user_service.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.inmobiliaria.user_service.config.FeignConfig;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "access-control-service", configuration = FeignConfig.class)
public interface AccessControlClient {

  @GetMapping("/roles/validate")
  Boolean validateRoleIds(@RequestParam("ids") List<String> ids);

  @GetMapping("/roles/list")
  List<ExternalRoleResponse> findByIds(@RequestParam("ids") List<String> ids);

  @GetMapping("/roles/me/permissions")
  List<EffectivePermissionDto> getMyPermissions(
      @RequestHeader("X-Auth-User-Id") String userId,
      @RequestHeader("X-Auth-Roles") String rolesHeader);

  @JsonIgnoreProperties(ignoreUnknown = true)
  record ExternalRoleResponse(String id, String code, String name, String type, Boolean active) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record EffectivePermissionDto(String resource, String action, String scope, String accessType) {}
}
