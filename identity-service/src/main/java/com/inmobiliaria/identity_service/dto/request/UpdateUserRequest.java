package com.inmobiliaria.identity_service.dto.request;

import com.inmobiliaria.identity_service.domain.UserType;
import java.time.LocalDate;
import java.util.List;

public record UpdateUserRequest(
    String firstName,
    String lastName,
    UserType userType,
    LocalDate birthDate,
    String phone,
    String department,
    String position,
    LocalDate hireDate,
    String taxId,
    String preferredContactMethod,
    String budget,
    String assignedAgentId,
    List<String> roleIds) {

  public UpdateUserRequest(
      String firstName,
      String lastName,
      UserType userType,
      LocalDate birthDate,
      String phone,
      String department,
      String position,
      LocalDate hireDate,
      String taxId,
      String preferredContactMethod,
      String budget,
      String assignedAgentId) {
    this(
        firstName,
        lastName,
        userType,
        birthDate,
        phone,
        department,
        position,
        hireDate,
        taxId,
        preferredContactMethod,
        budget,
        assignedAgentId,
        null);
  }
}
