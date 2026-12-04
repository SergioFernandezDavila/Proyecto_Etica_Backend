package com.inmobiliaria.identity_service.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ExternalPermissionResponse(
    String resource, String action, String scope, String accessType) {}
