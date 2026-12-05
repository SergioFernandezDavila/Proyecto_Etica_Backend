package com.inmobiliaria.user_service.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;

public record CreateUserRequest(
    @NotBlank String firstName,
    @NotBlank String lastName,
    @Email @NotBlank String email,
    @NotBlank String userType,
    @NotEmpty List<String> roleIds,
    @NotNull LocalDate birthDate,
    @NotBlank String phone,
    Boolean sendTemporaryCredentials,
    String department,
    String position,
    LocalDate hireDate,
    String taxId,
    String preferredContactMethod,
    String budget,
    String assignedAgentId,
    String preferredZone,
    String preferredPropertyType,
    Integer preferredRooms) {}
