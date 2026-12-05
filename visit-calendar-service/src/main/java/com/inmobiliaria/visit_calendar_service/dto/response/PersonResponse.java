package com.inmobiliaria.visit_calendar_service.dto.response;

import java.time.LocalDate;
import java.util.List;

public record PersonResponse(
    String id,
    String authUserId,
    String firstName,
    String lastName,
    String fullName,
    LocalDate birthDate,
    String phone,
    String email,
    String personType,
    List<String> roleIds,
    boolean customRole,
    String department,
    String position,
    LocalDate hireDate,
    String taxId,
    String address,
    List<String> propertyIds,
    String preferredContactMethod,
    String budget,
    String preferredZone,
    String preferredPropertyType,
    Integer preferredRooms) {}
