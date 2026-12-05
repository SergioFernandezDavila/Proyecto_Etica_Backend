package com.inmobiliaria.identity_service.service;

import com.inmobiliaria.identity_service.client.RoleFeignClient;
import com.inmobiliaria.identity_service.dto.response.ExternalRoleResponse;
import com.inmobiliaria.identity_service.exception.ValidationException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RoleClientService {

  private final RoleFeignClient roleFeignClient;

  public void validateRoleIdsExist(List<String> roleIds) {
    if (roleIds == null || roleIds.isEmpty()) {
      return;
    }
    resolveAndValidateRoles(roleIds);
  }

  /**
   * Resolves a list of role identifiers (either role IDs like {@code rol_admin} or canonical role
   * codes like {@code ADMIN}) against access-control-service, rejecting null/blank/inactive or
   * unknown roles and deduplicating by canonical role ID.
   */
  public List<ExternalRoleResponse> resolveAndValidateRoles(List<String> roleIdentifiers) {
    if (roleIdentifiers == null || roleIdentifiers.isEmpty()) {
      throw new ValidationException("At least one valid role must be provided");
    }

    List<String> cleanedInputs = new ArrayList<>(roleIdentifiers.size());
    for (String raw : roleIdentifiers) {
      if (raw == null || raw.isBlank()) {
        throw new ValidationException("Role list cannot contain null or blank values");
      }
      cleanedInputs.add(raw.trim());
    }

    List<ExternalRoleResponse> resolved = roleFeignClient.findByIds(cleanedInputs);
    if (resolved == null || resolved.isEmpty()) {
      throw new ValidationException("One or more roles do not exist or are inactive");
    }

    Map<String, ExternalRoleResponse> uniqueById = new LinkedHashMap<>();
    for (ExternalRoleResponse role : resolved) {
      if (role != null && Boolean.TRUE.equals(role.active()) && role.id() != null) {
        uniqueById.putIfAbsent(role.id(), role);
      }
    }

    Set<String> matchedIds = uniqueById.keySet();
    Set<String> matchedCodes =
        uniqueById.values().stream()
            .map(ExternalRoleResponse::code)
            .map(RoleClientService::normalizeRoleCode)
            .collect(Collectors.toSet());

    boolean allMatched =
        cleanedInputs.stream()
            .allMatch(
                input ->
                    matchedIds.contains(input) || matchedCodes.contains(normalizeRoleCode(input)));

    if (!allMatched) {
      throw new ValidationException("One or more roles do not exist or are inactive");
    }

    return new ArrayList<>(uniqueById.values());
  }

  /**
   * Converts stored role identifiers (IDs such as {@code rol_admin} or canonical codes) into
   * normalized uppercase role codes without the {@code ROLE_} prefix for JWT emission.
   */
  public List<String> resolveRoleCodes(List<String> roleIdentifiers) {
    if (roleIdentifiers == null || roleIdentifiers.isEmpty()) {
      return List.of();
    }

    List<String> cleanedInputs =
        roleIdentifiers.stream()
            .filter(r -> r != null && !r.isBlank())
            .map(String::trim)
            .distinct()
            .toList();

    if (cleanedInputs.isEmpty()) {
      return List.of();
    }

    List<ExternalRoleResponse> roles = roleFeignClient.findByIds(cleanedInputs);
    if (roles == null) {
      return List.of();
    }

    return roles.stream()
        .filter(role -> role != null && Boolean.TRUE.equals(role.active()))
        .map(ExternalRoleResponse::code)
        .map(RoleClientService::normalizeRoleCode)
        .filter(code -> !code.isEmpty())
        .distinct()
        .toList();
  }

  public static String normalizeRoleCode(String rawRole) {
    if (rawRole == null) {
      return "";
    }
    String normalized = rawRole.trim().toUpperCase();
    if (normalized.startsWith("ROLE_")) {
      normalized = normalized.substring(5);
    }
    return normalized;
  }
}
