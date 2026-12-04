package com.inmobiliaria.property_service.client;

import com.inmobiliaria.property_service.config.FeignConfig;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(
    name = "access-control-service",
    url = "${access-control.service.url:}",
    configuration = FeignConfig.class)
public interface AccessControlClient {

  @GetMapping("/roles/me/permissions")
  List<EffectivePermissionDto> getMyPermissions(
      @RequestHeader("X-Auth-User-Id") String userId,
      @RequestHeader("X-Auth-Roles") String rolesHeader);

  record EffectivePermissionDto(String resource, String action, String scope, String accessType) {}
}
