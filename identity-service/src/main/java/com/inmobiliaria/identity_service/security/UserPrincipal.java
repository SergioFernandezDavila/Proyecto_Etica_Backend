package com.inmobiliaria.identity_service.security;

import java.util.List;

/**
 * Authenticated principal used to mint JWT access tokens.
 *
 * @param roleCodes Canonical uppercase role codes without the {@code ROLE_} prefix (e.g. {@code
 *     ADMIN}, {@code AGENT}), matching {@code RoleDocument.code} in access-control-service.
 */
public record UserPrincipal(
    String userId, String email, List<String> roleCodes, String userType, String status) {}
