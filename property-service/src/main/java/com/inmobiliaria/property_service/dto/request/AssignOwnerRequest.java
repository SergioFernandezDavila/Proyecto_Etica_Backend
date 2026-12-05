package com.inmobiliaria.property_service.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;

public record AssignOwnerRequest(@NotBlank @JsonProperty("ownerId") String ownerId) {}
