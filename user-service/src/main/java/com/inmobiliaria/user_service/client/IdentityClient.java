package com.inmobiliaria.user_service.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.inmobiliaria.user_service.config.FeignConfig;
import com.inmobiliaria.user_service.dto.request.CreateUserRequest;
import java.util.List;
import lombok.Builder;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(name = "identity-service", configuration = FeignConfig.class)
public interface IdentityClient {

  @PostMapping("/users")
  UserResponse createUser(@RequestBody CreateUserRequest request);

  @GetMapping("/users/{id}")
  UserResponse findById(@PathVariable("id") String id);

  @PutMapping("/users/{id}/role")
  UserResponse assignRole(
      @PathVariable("id") String id,
      @RequestBody AssignRoleRequest request,
      @RequestHeader(value = "X-Role-Sync-Source", required = false) String syncSource);

  record AssignRoleRequest(List<String> roleIds) {}

  @Builder
  @JsonIgnoreProperties(ignoreUnknown = true)
  record UserResponse(
      String id, String email, String userType, String status, List<String> primaryRoleIds) {}
}
