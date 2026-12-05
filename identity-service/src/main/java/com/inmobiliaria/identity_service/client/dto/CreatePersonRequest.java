package com.inmobiliaria.identity_service.client.dto;

import java.time.LocalDate;
import java.util.List;

public record CreatePersonRequest(
    String authUserId,
    String firstName,
    String lastName,
    LocalDate birthDate,
    String phone,
    String email,
    PersonType personType,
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
