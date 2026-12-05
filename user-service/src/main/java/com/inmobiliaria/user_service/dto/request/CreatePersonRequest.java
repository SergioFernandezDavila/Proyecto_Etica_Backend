package com.inmobiliaria.user_service.dto.request;

import com.inmobiliaria.user_service.domain.PersonType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;

public record CreatePersonRequest(
    @NotBlank String authUserId,
    @NotBlank String firstName,
    @NotBlank String lastName,
    @NotNull LocalDate birthDate,
    @NotBlank String phone,
    @NotBlank @Email String email,
    @NotNull PersonType personType,
    List<String> roleIds,
    String department,
    String position,
    LocalDate hireDate,
    String taxId,
    String address,
    List<String> propertyIds,
    String preferredContactMethod,
    String budget,
    String assignedAgentId,
    String preferredZone,
    String preferredPropertyType,
    Integer preferredRooms) {}
